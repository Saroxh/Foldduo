package com.mccal.folio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build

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
    /** Whether the phone is in dark mode, for Automatic; set each time the icons load. */
    @Volatile var systemDark: Boolean = false

    /** Takes Home's icon look; true when it changed what the icons look like, so they must be drawn again. */
    fun update(style: IconStyle, tint: Int, darkAuto: Boolean): Boolean {
        val before = key()
        this.style = style; this.tint = tint; this.darkAuto = darkAuto
        return key() != before
    }

    /** Whether [style] is drawn into the icon bitmaps here, so the draw-time filter must not be added on top. */
    fun bakes(style: IconStyle): Boolean = FOLDDUO_IOS_ICONS && (style == IconStyle.DARK || style == IconStyle.TINTED)

    fun key(): String = "$style|${if (style == IconStyle.TINTED) Integer.toHexString(tint) else ""}|${if (style == IconStyle.DARK && darkAuto) "auto$systemDark" else ""}"

    /** The icon as Home's Dark or Tinted draws it, or null for the app's own artwork. */
    fun render(drawable: Drawable, size: Int = 144): Bitmap? = if (!FOLDDUO_IOS_ICONS) null else runCatching {
        when (style) {
            IconStyle.TINTED -> tinted(drawable, size)
            IconStyle.DARK -> if (!darkAuto || systemDark) darkIcon(drawable, size) else null
            else -> null
        }
    }.getOrNull()

    /** The near-black squircle both styles draw on: a little lighter at the top, as iOS's dark icons are. */
    private fun base(size: Int): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.clipPath(iosIconPath(size.toFloat()))
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, size.toFloat(), 0xFF3A3A3C.toInt(), 0xFF1C1C1E.toInt(), Shader.TileMode.CLAMP)
        })
        return bitmap to canvas
    }

    private fun monochrome(drawable: Drawable): Drawable? =
        if (Build.VERSION.SDK_INT >= 33 && drawable is AdaptiveIconDrawable) drawable.monochrome else null

    /**
     * Dark: the app's foreground on near-black. A foreground that is mostly dark (a black glyph meant for a white
     * background) would vanish, so it is drawn from the monochrome icon in white instead. An icon that comes as one flat
     * picture (many do on One UI) has its background color taken out instead ([withoutBackground]).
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
                mono.setBounds(0, 0, size, size)
                mono.colorFilter = PorterDuffColorFilter(0xFFF2F2F7.toInt(), PorterDuff.Mode.SRC_IN)
                mono.draw(canvas)
                mono.colorFilter = null
                return bitmap
            }
        }
        return withoutBackground(drawable, size)
    }

    /**
     * A flat icon on near-black: the color around its edge (its background) is taken out, and what is left keeps its
     * colors; if what is left is mostly dark, it is lightened so it reads on black.
     */
    private fun withoutBackground(drawable: Drawable, size: Int): Bitmap {
        val art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(art))
        val pixels = IntArray(size * size)
        art.getPixels(pixels, 0, size, 0, 0, size, size)
        // The background: the average opaque color on a ring a little inside the edge.
        val inset = (size * .14f).toInt()
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (i in inset until size - inset step 4) for ((x, y) in listOf(i to inset, i to size - 1 - inset, inset to i, size - 1 - inset to i)) {
            val p = pixels[y * size + x]
            if ((p ushr 24) < 200) continue
            r += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF; n++
        }
        if (n > 0) {
            val br = (r / n).toInt(); val bg = (g / n).toInt(); val bb = (b / n).toInt()
            var keptLight = 0f; var kept = 0
            for (i in pixels.indices) {
                val p = pixels[i]
                val dr = (p shr 16 and 0xFF) - br; val dg = (p shr 8 and 0xFF) - bg; val db = (p and 0xFF) - bb
                val distance = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat())
                // Near the background color fades out; a soft edge keeps anti-aliasing.
                val keep = ((distance - 28f) / 40f).coerceIn(0f, 1f)
                val alpha = ((p ushr 24) * keep).toInt()
                pixels[i] = (alpha shl 24) or (p and 0xFFFFFF)
                if (alpha > 128) { kept++; keptLight += (.2126f * (p shr 16 and 0xFF) + .7152f * (p shr 8 and 0xFF) + .0722f * (p and 0xFF)) / 255f }
            }
            art.setPixels(pixels, 0, size, 0, 0, size, size)
            val (bitmap, canvas) = base(size)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            // A dark glyph left on black is lifted toward white.
            if (kept > 0 && keptLight / kept < .3f) paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                .4f, 0f, 0f, 0f, 150f, 0f, .4f, 0f, 0f, 150f, 0f, 0f, .4f, 0f, 150f, 0f, 0f, 0f, 1f, 0f)))
            canvas.drawBitmap(art, 0f, 0f, paint)
            art.recycle()
            return bitmap
        }
        // Nothing opaque at the edge: the icon is already a shape on transparency, so it goes on black as it is.
        val (bitmap, canvas) = base(size)
        canvas.drawBitmap(art, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        art.recycle()
        return bitmap
    }

    /** Tinted: the monochrome icon in the tint; without one, the artwork's lightness in the tint. */
    private fun tinted(drawable: Drawable, size: Int): Bitmap {
        val (bitmap, canvas) = base(size)
        drawable.setBounds(0, 0, size, size)
        val mono = monochrome(drawable)
        if (mono != null) {
            mono.setBounds(0, 0, size, size)
            mono.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
            mono.draw(canvas)
            mono.colorFilter = null
            return bitmap
        }
        val art = (drawable as? AdaptiveIconDrawable)?.foreground ?: drawable
        art.setBounds(0, 0, size, size)
        art.colorFilter = ColorMatrixColorFilter(tintMatrix(tint))
        art.draw(canvas)
        art.colorFilter = null
        return bitmap
    }

    /** Lightness (Rec. 709) times the tint's channels: white becomes the tint, black stays black. */
    private fun tintMatrix(tint: Int): ColorMatrix {
        val r = (tint shr 16 and 0xFF) / 255f; val g = (tint shr 8 and 0xFF) / 255f; val b = (tint and 0xFF) / 255f
        val l = floatArrayOf(.2126f, .7152f, .0722f)
        return ColorMatrix(floatArrayOf(
            l[0] * r, l[1] * r, l[2] * r, 0f, 0f,
            l[0] * g, l[1] * g, l[2] * g, 0f, 0f,
            l[0] * b, l[1] * b, l[2] * b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
    }

    /** Whether the drawn pixels of [layer] are mostly dark, sampled small. */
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
