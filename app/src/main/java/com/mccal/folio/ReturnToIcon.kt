package com.mccal.folio

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/**
 * Fold Duo: where an app was opened from, so Home can put it away there when you come back: the icon's bounds in Home's
 * window, the icon, and the window's size then (a fold or turn since makes the bounds stale).
 */
internal class ReturnTarget(val bounds: android.graphics.Rect, val icon: Bitmap, val windowWidth: Int, val windowHeight: Int, val at: Long) {
    /** The icon's main color, for the card that shrinks into it. */
    val color: Color by lazy { averageColor(icon) }
}

/** Whether coming back now should put the app away into [target]: recent enough, and the window still the same size. */
internal fun returnTargetValid(target: ReturnTarget?, width: Int, height: Int, now: Long): Boolean =
    target != null && !target.bounds.isEmpty && target.windowWidth == width && target.windowHeight == height && now - target.at < RETURN_TARGET_MAX_AGE_MS

/** Coming back after this long, the icon is not where the eye expects the app to go any more. */
internal const val RETURN_TARGET_MAX_AGE_MS = 6 * 60 * 60 * 1000L

/**
 * Fold Duo: iPhone's put-away. Coming back to Home, a card in the app's color with its icon shrinks from the middle of the
 * screen into the icon it was opened from and melts into it, while Home settles back (Home's own zoom). Android lets only
 * the phone's own launcher move the app's real window, so this card takes its place right after Android's close.
 */
@Composable
internal fun ReturnToIconOverlay(target: ReturnTarget, onDone: () -> Unit) {
    val progress = remember(target) { Animatable(0f) }
    LaunchedEffect(target) {
        progress.animateTo(1f, spring(dampingRatio = .9f, stiffness = 380f))
        onDone()
    }
    val icon = remember(target) { target.icon.asImageBitmap() }
    Canvas(Modifier.fillMaxSize()) {
        val p = progress.value.coerceIn(0f, 1f)
        val end = target.bounds
        val startW = size.width * START_FRACTION; val startH = size.height * START_FRACTION
        val startLeft = (size.width - startW) / 2f; val startTop = (size.height - startH) / 2f
        val left = lerp(startLeft, end.left.toFloat(), p); val top = lerp(startTop, end.top.toFloat(), p)
        val w = lerp(startW, end.width().toFloat(), p); val h = lerp(startH, end.height().toFloat(), p)
        val radius = lerp(36.dp.toPx(), end.width() * .225f, p)
        // Fully there while it travels, then gone over the last quarter so the real icon shows through.
        val alpha = if (p < .75f) 1f else (1f - (p - .75f) / .25f).coerceIn(0f, 1f)
        drawRoundRect(target.color, Offset(left, top), Size(w, h), CornerRadius(radius), alpha = alpha * .96f)
        val iconSide = lerp(minOf(96.dp.toPx(), w * .5f), minOf(w, h), p)
        drawImage(icon, srcOffset = IntOffset.Zero, srcSize = IntSize(icon.width, icon.height),
            dstOffset = IntOffset((left + (w - iconSide) / 2f).toInt(), (top + (h - iconSide) / 2f).toInt()),
            dstSize = IntSize(iconSide.toInt().coerceAtLeast(1), iconSide.toInt().coerceAtLeast(1)), alpha = alpha)
    }
}

private const val START_FRACTION = .62f

/** The mean of an icon's opaque pixels, from a small copy, and a little darker so white glyphs stay legible on it. */
private fun averageColor(bitmap: Bitmap): Color {
    val small = runCatching { Bitmap.createScaledBitmap(bitmap.copy(Bitmap.Config.ARGB_8888, false), 12, 12, true) }.getOrNull() ?: return Color(0xFF2C2C2E)
    var r = 0L; var g = 0L; var b = 0L; var n = 0
    for (x in 0 until small.width) for (y in 0 until small.height) {
        val c = small.getPixel(x, y)
        if (android.graphics.Color.alpha(c) < 200) continue
        r += android.graphics.Color.red(c); g += android.graphics.Color.green(c); b += android.graphics.Color.blue(c); n++
    }
    if (n == 0) return Color(0xFF2C2C2E)
    return Color((r / n * .85f).toInt(), (g / n * .85f).toInt(), (b / n * .85f).toInt())
}

/** If Home already has focus when it resumes (no focus change comes), the put-away starts after this long. */
internal const val RETURN_FOCUS_FALLBACK_MS = 350L
