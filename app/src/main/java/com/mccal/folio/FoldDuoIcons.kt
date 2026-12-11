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
 * Fold Duo: iOS 18's icon appearance. Default keeps every icon as its app drew it; Dark puts the artwork on a near-black
 * squircle; Automatic is Dark while the phone is in dark mode; Tinted draws each icon in one color on near-black, using the
 * app's monochrome (themed) icon when it has one, as iOS does with an app's tinted icon.
 *
 * Icons are drawn once when they load, so the choice is read here from what the model last set, and [key] goes into the
 * icon cache's key: a change redraws them all.
 */
internal object IconAppearance {
    enum class Mode { DEFAULT, DARK, AUTO, TINTED }

    /** The tints offered, like iOS's color picker reduced to a row: amber (iOS's first), blue, green, pink, purple, white. */
    val tints = listOf(0xFFFFB340, 0xFF5AC8FA, 0xFF34C759, 0xFFFF6482, 0xFFBF5AF2, 0xFFE5E5EA).map { it.toInt() }

    @Volatile var mode: Mode = Mode.DEFAULT; private set
    @Volatile var tint: Int = tints.first(); private set
    /** Whether the phone is in dark mode, for Automatic; set each time the icons load. */
    @Volatile var systemDark: Boolean = false

    fun apply(mode: String, tint: Int) {
        this.mode = Mode.entries.firstOrNull { it.name == mode } ?: Mode.DEFAULT
        this.tint = tint
    }

    fun key(): String = "$mode|${Integer.toHexString(tint)}|${if (mode == Mode.AUTO) systemDark else ""}"

    private val dark get() = mode == Mode.DARK || (mode == Mode.AUTO && systemDark)

    /** The icon as the appearance draws it, or null for Default (the caller draws it as before). */
    fun render(drawable: Drawable, size: Int = 144): Bitmap? = runCatching {
        when {
            mode == Mode.TINTED -> tinted(drawable, size)
            dark -> darkIcon(drawable, size)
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
     * background) would vanish, so it is drawn from the monochrome icon in white instead, or left as the app drew it.
     */
    private fun darkIcon(drawable: Drawable, size: Int): Bitmap? {
        if (drawable !is AdaptiveIconDrawable) return null
        val foreground = drawable.foreground ?: return null
        val (bitmap, canvas) = base(size)
        drawable.setBounds(0, 0, size, size)
        if (mostlyDark(foreground, size)) {
            val mono = monochrome(drawable) ?: return null
            mono.setBounds(0, 0, size, size)
            mono.colorFilter = PorterDuffColorFilter(0xFFF2F2F7.toInt(), PorterDuff.Mode.SRC_IN)
            mono.draw(canvas)
            mono.colorFilter = null
        } else foreground.draw(canvas)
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
