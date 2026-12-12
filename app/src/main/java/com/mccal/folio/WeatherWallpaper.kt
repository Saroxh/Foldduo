package com.mccal.folio

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.sin

/** Fold Duo: what the Weather wallpaper draws, from the forecast (or the clock alone, before there is one). */
internal enum class WeatherScene { CLEAR, CLOUDS, OVERCAST, FOG, RAIN, SNOW, STORM }

internal fun weatherScene(condition: WeatherCondition?): WeatherScene = when (condition) {
    WeatherCondition.CLEAR_DAY, WeatherCondition.CLEAR_NIGHT, WeatherCondition.MAINLY_CLEAR, null -> WeatherScene.CLEAR
    WeatherCondition.PARTLY_CLOUDY -> WeatherScene.CLOUDS
    WeatherCondition.OVERCAST, WeatherCondition.UNKNOWN -> WeatherScene.OVERCAST
    WeatherCondition.FOG -> WeatherScene.FOG
    WeatherCondition.DRIZZLE, WeatherCondition.RAIN, WeatherCondition.SHOWERS -> WeatherScene.RAIN
    WeatherCondition.SNOW, WeatherCondition.SNOW_SHOWERS -> WeatherScene.SNOW
    WeatherCondition.THUNDERSTORM -> WeatherScene.STORM
}

/** The sky's top and bottom colors for [scene], by day or night. */
internal fun weatherSky(scene: WeatherScene, day: Boolean): Pair<Color, Color> = when (scene) {
    WeatherScene.CLEAR -> if (day) Color(0xFF2E7BD6) to Color(0xFF8CC8F2) else Color(0xFF0B1530) to Color(0xFF283E6B)
    WeatherScene.CLOUDS -> if (day) Color(0xFF4A88C9) to Color(0xFFA7C8E3) else Color(0xFF141F3A) to Color(0xFF36486E)
    WeatherScene.OVERCAST -> if (day) Color(0xFF6E7C8C) to Color(0xFFB3BCC6) else Color(0xFF1E242C) to Color(0xFF3B444F)
    WeatherScene.FOG -> if (day) Color(0xFF8A939C) to Color(0xFFC9CED3) else Color(0xFF23282E) to Color(0xFF474E56)
    WeatherScene.RAIN -> if (day) Color(0xFF4E5D6E) to Color(0xFF8A97A5) else Color(0xFF121820) to Color(0xFF2C3642)
    WeatherScene.SNOW -> if (day) Color(0xFF8FA3B8) to Color(0xFFDCE5EE) else Color(0xFF1F2A3A) to Color(0xFF4A5A70)
    WeatherScene.STORM -> if (day) Color(0xFF2E323C) to Color(0xFF5A5F6E) else Color(0xFF15171D) to Color(0xFF34373F)
}

/** The forecast's scene and whether it is day: the saved answer when it is less than three hours old, else a clear sky by the clock. */
@Composable
private fun rememberWeatherLook(): Pair<WeatherScene, Boolean> {
    val context = LocalContext.current
    remember(context) { WeatherRepository.restore(context); true }
    val cache by WeatherRepository.answer.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The same forecast the Weather widget uses, kept fresh while Home is showing (the repository waits 30 minutes between asks).
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { WeatherRepository.refresh(context); delay(15 * 60_000L) } }
    }
    val tick by rememberMinuteTick()
    val weather = cache?.weather?.takeIf { System.currentTimeMillis() - it.fetchedAt < 3 * 60 * 60_000L }
    val hour = remember(tick) { LocalTime.now().hour }
    val day = weather?.isDay ?: (hour in 7..18)
    return weatherScene(weather?.let { weatherCondition(it.code, it.isDay) }) to day
}

/** Fold Duo: the Weather wallpaper's tone, so Home's text reads white over its sky. */
@Composable
internal fun weatherWallpaperTone(): WallpaperTone {
    val (scene, day) = rememberWeatherLook()
    val sky = weatherSky(scene, day)
    val light = day && (scene == WeatherScene.SNOW || scene == WeatherScene.FOG)
    return WallpaperTone(prefersDarkText = light, primary = android.graphics.Color.argb(255,
        (sky.first.red * 255).toInt(), (sky.first.green * 255).toInt(), (sky.first.blue * 255).toInt()))
}

/**
 * Fold Duo: a Home background that follows the weather outside, like iOS's Weather wallpaper: the sky's colors by day and
 * night, the sun or the moon and stars, drifting clouds, and falling rain or snow, lightly animated. It animates only while
 * Home is in front and motion is on; it draws in a layer of its own, so nothing else on Home redraws with it.
 */
/**
 * Fold Duo: the Weather sky as a still picture, for Liquid Glass. The sky is drawn live and animated, so there is no file
 * for the edge to bend; without this it would bend the photo saved as Fold Duo's background, which is not what is on screen
 * (brown edges on a blue sky). This draws the parts that do not move — the gradient, and the sun or the moon with its glow —
 * which is all a rim reflects anyway.
 */
internal object WeatherSky {
    /** Whether Home is drawing the Weather sky right now, set by [WeatherWallpaper] while it is on screen. */
    @Volatile var showing = false
        private set
    @Volatile private var scene = WeatherScene.CLEAR
    @Volatile private var day = true
    /** Moves when the sky changes (the scene, day or night, or it comes and goes), so the edge draws it again. */
    val revision = mutableIntStateOf(0)

    fun show(scene: WeatherScene, day: Boolean) {
        if (showing && scene == this.scene && day == this.day) return
        this.scene = scene; this.day = day; showing = true; revision.intValue++
    }

    fun hide() { if (showing) { showing = false; revision.intValue++ } }

    /** The still sky at this size, or null when Home is not showing it. */
    fun picture(density: Float, width: Int, height: Int): Bitmap? {
        if (!showing || width <= 0 || height <= 0) return null
        val scene = scene; val day = day
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(android.graphics.Canvas(bitmap)),
            Size(width.toFloat(), height.toFloat())) {
            val (top, bottom) = weatherSky(scene, day)
            drawRect(Brush.verticalGradient(listOf(top, bottom)))
            when {
                scene == WeatherScene.CLEAR && day -> sun(0f)
                scene == WeatherScene.CLEAR || (scene == WeatherScene.CLOUDS && !day) -> moon()
                scene == WeatherScene.CLOUDS -> sun(0f, dim = .6f)
                else -> Unit
            }
        }
        return bitmap
    }
}

@Composable
internal fun WeatherWallpaper(modifier: Modifier = Modifier, scrim: HomeScrim = HomeScrim.None) {
    val (scene, day) = rememberWeatherLook()
    // While this is what Home shows, Liquid Glass's edge bends this sky instead of the photo saved as the background.
    DisposableEffect(scene, day) { WeatherSky.show(scene, day); onDispose { WeatherSky.hide() } }
    val reduceMotion = LocalReduceMotion.current
    val covered = LocalHomeCovered.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduceMotion, covered) {
        // Nothing to animate while it stands still, or while something covers Home and the sky cannot be seen.
        if (reduceMotion || covered) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch {
                val start = androidx.compose.runtime.withFrameNanos { it }
                val base = seconds
                var last = start
                // Clouds drift and rain falls slowly, so the whole sky is redrawn at WEATHER_FPS rather than at every frame
                // of a 120 Hz screen: the same to the eye, a quarter of the drawing.
                while (true) androidx.compose.runtime.withFrameNanos { now ->
                    if (now - last < 1_000_000_000L / WEATHER_FPS) return@withFrameNanos
                    last = now
                    seconds = base + (now - start) / 1_000_000_000f
                }
            }
        }
    }
    val particles = remember { List(WEATHER_PARTICLES) { i -> Particle(rand(i * 3), rand(i * 3 + 1), rand(i * 3 + 2)) } }
    val (top, bottom) = weatherSky(scene, day)
    Canvas(Modifier.fillMaxSize().then(modifier).graphicsLayer { }.homeScrim(scrim)) {
        val t = seconds
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        when {
            scene == WeatherScene.CLEAR && day -> sun(t)
            scene == WeatherScene.CLEAR || (scene == WeatherScene.CLOUDS && !day) -> { stars(particles, t); moon() }
            scene == WeatherScene.CLOUDS -> sun(t, dim = .6f)
        }
        val cloudCount = when (scene) { WeatherScene.CLEAR -> 0; WeatherScene.CLOUDS -> 3; WeatherScene.FOG -> 0; else -> 5 }
        clouds(cloudCount, t, if (day) Color.White else Color(0xFFB8C2D6), if (scene == WeatherScene.STORM) .32f else .5f)
        when (scene) {
            WeatherScene.RAIN -> rain(particles, t, heavy = false)
            WeatherScene.STORM -> { rain(particles, t, heavy = true); lightning(t) }
            WeatherScene.SNOW -> snow(particles, t)
            WeatherScene.FOG -> fog(t)
            else -> Unit
        }
    }
}

private class Particle(val x: Float, val y: Float, val z: Float)

/** A fixed pseudo-random number in 0..1 for [i], so particles keep their places between frames and starts. */
private fun rand(i: Int): Float {
    val v = sin(i * 12.9898 + 78.233) * 43758.5453
    return (v - kotlin.math.floor(v)).toFloat()
}

private fun DrawScope.sun(t: Float, dim: Float = 1f) {
    val c = Offset(size.width * .78f, size.height * .14f)
    val r = size.minDimension * .09f
    val pulse = 1f + .04f * sin(t * .6f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF4C2).copy(alpha = .55f * dim), Color.Transparent), c, r * 4.2f * pulse), r * 4.2f * pulse, c)
    drawCircle(Color(0xFFFFF7D6).copy(alpha = .95f * dim), r, c)
}

private fun DrawScope.moon() {
    val c = Offset(size.width * .76f, size.height * .13f)
    val r = size.minDimension * .06f
    drawCircle(Brush.radialGradient(listOf(Color(0xFFE8ECF5).copy(alpha = .35f), Color.Transparent), c, r * 4f), r * 4f, c)
    drawCircle(Color(0xFFF1F3F8), r, c)
}

private fun DrawScope.stars(particles: List<Particle>, t: Float) {
    particles.take(60).forEach { p ->
        val twinkle = .45f + .55f * (.5f + .5f * sin(t * (0.8f + p.z * 1.6f) + p.x * 20f))
        drawCircle(Color.White.copy(alpha = .75f * twinkle), 1.2f + p.z * 1.6f, Offset(p.x * size.width, p.y * size.height * .6f))
    }
}

private fun DrawScope.clouds(count: Int, t: Float, color: Color, alpha: Float) {
    for (i in 0 until count) {
        val speed = 6f + 5f * rand(100 + i)
        val w = size.width * (.45f + .3f * rand(110 + i))
        val travel = size.width + w
        val x = ((rand(120 + i) * travel + t * speed) % travel) - w / 2
        val y = size.height * (.06f + .32f * rand(130 + i))
        val h = w * .32f
        val shade = color.copy(alpha = alpha * (.7f + .3f * rand(140 + i)))
        drawOval(shade, Offset(x - w / 2, y - h / 2), Size(w, h))
        drawOval(shade, Offset(x - w * .3f, y - h * .95f), Size(w * .55f, h * 1.1f))
        drawOval(shade, Offset(x + w * .02f, y - h * .75f), Size(w * .42f, h * .9f))
    }
}

private fun DrawScope.rain(particles: List<Particle>, t: Float, heavy: Boolean) {
    val drops = if (heavy) particles.size else particles.size * 2 / 3
    particles.take(drops).forEach { p ->
        val speed = size.height * (.9f + .8f * p.z)
        val y = ((p.y * size.height + t * speed) % (size.height + 60f)) - 30f
        val x = p.x * size.width - (y * .08f)
        val length = 16f + 22f * p.z
        drawLine(Color.White.copy(alpha = .22f + .3f * p.z), Offset(x, y), Offset(x - length * .08f, y + length), 1.4f + p.z, StrokeCap.Round)
    }
}

private fun DrawScope.snow(particles: List<Particle>, t: Float) {
    particles.forEach { p ->
        val speed = size.height * (.04f + .07f * p.z)
        val y = ((p.y * size.height + t * speed) % (size.height + 20f)) - 10f
        val x = p.x * size.width + 18f * sin(t * (.5f + p.z) + p.x * 30f)
        drawCircle(Color.White.copy(alpha = .55f + .4f * p.z), 1.6f + 3.2f * p.z, Offset(x, y))
    }
}

private fun DrawScope.fog(t: Float) {
    for (i in 0 until 5) {
        val y = size.height * (.2f + .15f * i)
        val drift = 40f * sin(t * .08f + i)
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .18f), Color.Transparent),
            startX = drift - size.width * .2f, endX = drift + size.width * 1.2f), Offset(0f, y), Size(size.width, size.height * .09f))
    }
}

/** A flash every few seconds, quick and soft: a storm far off, never a strobe. */
private fun DrawScope.lightning(t: Float) {
    val cycle = t % 7f
    val flash = if (cycle < .12f) (1f - cycle / .12f) else if (cycle in .2f..(.28f)) .5f * (1f - (cycle - .2f) / .08f) else 0f
    if (flash > 0f) drawRect(Color.White.copy(alpha = .22f * flash))
}

/** How many raindrops, snowflakes and stars the Weather wallpaper keeps. */
/** How many times a second the sky is redrawn. Enough for drifting clouds and falling rain, far below a 120 Hz screen. */
private const val WEATHER_FPS = 24L

private const val WEATHER_PARTICLES = 140
