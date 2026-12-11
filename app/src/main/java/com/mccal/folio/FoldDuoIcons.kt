package com.mccal.folio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * Fold Duo: Folio's Dark and Tinted icon styles (Settings › Icons) drawn the iOS 18 way. Dark puts the artwork on a
 * near-black squircle (Automatic: only while the phone is in dark mode); Tinted draws each icon in one color on near-black,
 * from the app's monochrome (themed) icon when it has one. Folio drew them with a color filter over the whole icon.
 *
 * Icons are drawn once when they load, so the look is read here from what Home last set, and [key] goes into the icon
 * cache's key: a change redraws them all.
 */
internal object IconAppearance {
    @Volatile private var style: IconStyle = IconStyle.DEFAULT
    @Volatile private var tint: Int = 0xFFFFB340.toInt()
    @Volatile private var darkAuto: Boolean = false
    /** Whether Home has given its look yet; a model made later (Settings, a widget) must not put an older one back. */
    @Volatile var initialized: Boolean = false; private set
    /** Whether the phone is in dark mode, for Automatic; set each time the icons load. */
    @Volatile var systemDark: Boolean = false

    /** Takes Home's icon look; true when it changed what the icons look like, so they must be drawn again. */
    fun update(style: IconStyle, tint: Int, darkAuto: Boolean): Boolean {
        val before = key()
        this.style = style; this.tint = tint; this.darkAuto = darkAuto
        initialized = true
        return key() != before
    }

    /** Whether [style] is drawn into the icon bitmaps here, so the draw-time filter must not be added on top. */
    fun bakes(style: IconStyle): Boolean = FOLDDUO_IOS_ICONS && (style == IconStyle.DARK || style == IconStyle.TINTED)

    fun key(): String = "$style|${if (style == IconStyle.TINTED) Integer.toHexString(tint) else ""}|${if (style == IconStyle.DARK && darkAuto) "auto$systemDark" else ""}|v2"

    /** The icon as Home's Dark or Tinted draws it, or null for the app's own artwork. */
    fun render(drawable: Drawable, size: Int = 144): Bitmap? = if (!FOLDDUO_IOS_ICONS) null else runCatching {
        when (style) {
            IconStyle.TINTED -> tinted(drawable, size)
            IconStyle.DARK -> if (!darkAuto || systemDark) darkIcon(drawable, size) else null
            else -> null
        }
    }.getOrNull()

    /** A squircle filled top to bottom from [top] to [bottom], with iOS's soft light along its upper edge. */
    private fun base(size: Int, top: Int = 0xFF3A3A3C.toInt(), bottom: Int = 0xFF1C1C1E.toInt()): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val shape = iosIconPath(size.toFloat())
        canvas.clipPath(shape)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, size.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        })
        canvas.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = size * .028f
            shader = LinearGradient(0f, 0f, 0f, size * .45f, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        })
        return bitmap to canvas
    }

    private fun monochrome(drawable: Drawable): Drawable? =
        if (Build.VERSION.SDK_INT >= 33 && drawable is AdaptiveIconDrawable) drawable.monochrome else null

    /** [layer] drawn alone into a bitmap of its own. */
    private fun alone(layer: Drawable, size: Int): Bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        layer.setBounds(0, 0, size, size); layer.draw(Canvas(it))
    }

    /** [glyph]'s shape filled with a top-to-bottom gradient, drawn onto [canvas]. */
    private fun fillShape(canvas: Canvas, glyph: Bitmap, top: Int, bottom: Int) {
        val size = glyph.width
        val layer = canvas.saveLayer(0f, 0f, size.toFloat(), size.toFloat(), null)
        canvas.drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply {
            xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            shader = LinearGradient(0f, size * .15f, 0f, size * .85f, top, bottom, Shader.TileMode.CLAMP)
        })
        canvas.restoreToCount(layer)
    }

    /**
     * Dark: the app's foreground on near-black. A foreground that is mostly dark (a black glyph meant for a white
     * background) is drawn from the monochrome icon in white instead. An icon that comes as one flat picture (many do on
     * One UI) has its background color taken out ([cutBackground]).
     */
    private fun darkIcon(drawable: Drawable, size: Int): Bitmap {
        val foreground = (drawable as? AdaptiveIconDrawable)?.foreground
        drawable.setBounds(0, 0, size, size)
        if (foreground != null) {
            if (!mostlyDark(foreground, size)) {
                val (bitmap, canvas) = base(size)
                foreground.draw(canvas)
                return bitmap
            }
            monochrome(drawable)?.let { mono ->
                val (bitmap, canvas) = base(size)
                val glyph = alone(mono, size)
                fillShape(canvas, glyph, 0xFFF2F2F7.toInt(), 0xFFD1D1D6.toInt())
                glyph.recycle()
                return bitmap
            }
        }
        val (art, darkGlyph) = cutBackground(drawable, size)
        val (bitmap, canvas) = base(size)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        // A dark glyph left on black is lifted toward white.
        if (darkGlyph) paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            .4f, 0f, 0f, 0f, 150f, 0f, .4f, 0f, 0f, 150f, 0f, 0f, .4f, 0f, 150f, 0f, 0f, 0f, 1f, 0f)))
        canvas.drawBitmap(art, 0f, 0f, paint)
        art.recycle()
        return bitmap
    }

    /**
     * Tinted, like iOS 18: a deep shade of the tint, lighter at the top, with a pale tint for the symbol. The symbol is the
     * app's monochrome (themed) icon when it has one; otherwise the artwork without its background, its lightness mapped
     * from the deep shade up to the pale one, so its details still show.
     */
    private fun tinted(drawable: Drawable, size: Int): Bitmap {
        val (bitmap, canvas) = base(size, mix(tint, 0xFF000000.toInt(), .58f), mix(tint, 0xFF000000.toInt(), .80f))
        val light = mix(tint, 0xFFFFFFFF.toInt(), .78f)
        val lighter = mix(tint, 0xFFFFFFFF.toInt(), .58f)
        drawable.setBounds(0, 0, size, size)
        val mono = monochrome(drawable)
        if (mono != null) {
            val glyph = alone(mono, size)
            fillShape(canvas, glyph, light, lighter)
            glyph.recycle()
            return bitmap
        }
        val (art, _) = cutBackground(drawable, size)
        val deep = mix(tint, 0xFF000000.toInt(), .45f)
        canvas.drawBitmap(art, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(lightnessBetween(deep, light)) })
        art.recycle()
        return bitmap
    }

    /** [a] blended toward [b] by [amount], opaque. */
    private fun mix(a: Int, b: Int, amount: Float): Int {
        fun ch(shift: Int) = ((a shr shift and 0xFF) + ((b shr shift and 0xFF) - (a shr shift and 0xFF)) * amount).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Lightness (Rec. 709) mapped onto a line from [dark] (black) to [light] (white). */
    private fun lightnessBetween(dark: Int, light: Int): ColorMatrix {
        val l = floatArrayOf(.2126f, .7152f, .0722f)
        fun row(shift: Int): FloatArray {
            val d = (dark shr shift and 0xFF).toFloat(); val span = (light shr shift and 0xFF) - d
            return floatArrayOf(l[0] * span / 255f, l[1] * span / 255f, l[2] * span / 255f, 0f, d)
        }
        return ColorMatrix(row(16) + row(8) + row(0) + floatArrayOf(0f, 0f, 0f, 1f, 0f))
    }

    /**
     * The artwork of a flat icon with its background color taken out (the average color on a ring a little inside the
     * edge), and whether what is left is mostly dark. An icon with nothing opaque at its edge comes back as it is.
     */
    private fun cutBackground(drawable: Drawable, size: Int): Pair<Bitmap, Boolean> {
        val art = alone(drawable, size)
        val pixels = IntArray(size * size)
        art.getPixels(pixels, 0, size, 0, 0, size, size)
        val inset = (size * .14f).toInt()
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (i in inset until size - inset step 4) for ((x, y) in listOf(i to inset, i to size - 1 - inset, inset to i, size - 1 - inset to i)) {
            val p = pixels[y * size + x]
            if ((p ushr 24) < 200) continue
            r += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF; n++
        }
        val br = if (n > 0) (r / n).toInt() else -1; val bg = if (n > 0) (g / n).toInt() else 0; val bb = if (n > 0) (b / n).toInt() else 0
        var keptLight = 0f; var kept = 0
        for (i in pixels.indices) {
            val p = pixels[i]
            var alpha = p ushr 24
            if (br >= 0) {
                val dr = (p shr 16 and 0xFF) - br; val dg = (p shr 8 and 0xFF) - bg; val db = (p and 0xFF) - bb
                val distance = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat())
                // Near the background color fades out; a soft edge keeps anti-aliasing.
                alpha = (alpha * ((distance - 28f) / 40f).coerceIn(0f, 1f)).toInt()
                pixels[i] = (alpha shl 24) or (p and 0xFFFFFF)
            }
            if (alpha > 128) { kept++; keptLight += (.2126f * (p shr 16 and 0xFF) + .7152f * (p shr 8 and 0xFF) + .0722f * (p and 0xFF)) / 255f }
        }
        if (br >= 0) art.setPixels(pixels, 0, size, 0, 0, size, size)
        return art to (kept > 0 && keptLight / kept < .3f)
    }

    private fun mostlyDark(layer: Drawable, size: Int): Boolean {
        val sample = 24
        val bitmap = Bitmap.createBitmap(sample, sample, Bitmap.Config.ARGB_8888)
        layer.setBounds(0, 0, sample, sample)
        layer.draw(Canvas(bitmap))
        layer.setBounds(0, 0, size, size)
        var weight = 0f; var light = 0f
        for (y in 0 until sample) for (x in 0 until sample) {
            val p = bitmap.getPixel(x, y)
            val a = (p ushr 24) / 255f
            if (a < .2f) continue
            val lum = (.2126f * (p shr 16 and 0xFF) + .7152f * (p shr 8 and 0xFF) + .0722f * (p and 0xFF)) / 255f
            weight += a; light += a * lum
        }
        bitmap.recycle()
        return weight > 0f && light / weight < .3f
    }
}

/**
 * Fold Duo: the accent color taken from the wallpaper (Settings › Icons › Accent From Wallpaper), or null when that is off.
 * Badges, Tinted icons and the Today View's day follow it.
 */
internal val LocalFoldDuoAccent = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.graphics.Color?> { null }

/** Fold Duo: Open Beside from an app's menu (provided by MainActivity; null when off). */
internal val LocalOpenBeside = androidx.compose.runtime.staticCompositionLocalOf<((AppEntry) -> Unit)?> { null }

/** Fold Duo: the locked apps and the way to lock or unlock one, for an app's menu (provided by MainActivity). */
internal class AppLockAccess(val locked: Set<String>, val set: (AppEntry, Boolean) -> Unit)
internal val LocalAppLock = androidx.compose.runtime.staticCompositionLocalOf<AppLockAccess?> { null }

/**
 * Fold Duo: the tint when Home's icons are Tinted (drawn the iOS way), or null. Widgets and folders on Home follow it, as
 * iOS 18 tints its widgets with its icons.
 */
internal val LocalTintedLook = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.graphics.Color?> { null }

/** Fold Duo: the deep shade of [tint] a Tinted widget or folder sits on. */
internal fun tintedDeep(tint: androidx.compose.ui.graphics.Color) = androidx.compose.ui.graphics.lerp(tint, androidx.compose.ui.graphics.Color.Black, .62f)

/** Fold Duo: the pale shade of [tint] a Tinted widget's text and symbols take. */
internal fun tintedPale(tint: androidx.compose.ui.graphics.Color) = androidx.compose.ui.graphics.lerp(tint, androidx.compose.ui.graphics.Color.White, .74f)

/**
 * Fold Duo: a Tinted widget's colors, applied to everything drawn in it: lightness mapped from a deep shade of the tint up to
 * a pale one, as iOS 18 does with tinted widgets (Android 12+ render effect, so third-party widgets follow too).
 */
internal fun tintedWidgetEffect(tint: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.RenderEffect {
    val dark = androidx.compose.ui.graphics.lerp(tint, androidx.compose.ui.graphics.Color.Black, .45f)
    val light = tintedPale(tint)
    val l = floatArrayOf(.2126f, .7152f, .0722f)
    fun row(d: Float, li: Float): FloatArray { val span = (li - d) * 255f; return floatArrayOf(l[0] * span / 255f, l[1] * span / 255f, l[2] * span / 255f, 0f, d * 255f) }
    val matrix = android.graphics.ColorMatrix(row(dark.red, light.red) + row(dark.green, light.green) + row(dark.blue, light.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f))
    return android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(matrix)).asComposeRenderEffect()
}

/** Fold Duo: Create Pair and Delete Pair, for an app's menu (provided by MainActivity). */
internal class AppPairingAccess(val start: (AppEntry) -> Unit, val remove: (AppEntry) -> Unit)
internal val LocalAppPairing = androidx.compose.runtime.staticCompositionLocalOf<AppPairingAccess?> { null }
