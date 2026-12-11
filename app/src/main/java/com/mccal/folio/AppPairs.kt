package com.mccal.folio

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader

/**
 * Fold Duo: app pairs. Two apps saved as one icon on Home; a tap opens both side by side (Open Beside), like One UI's app
 * pairs. A pair is an entry in the app list whose id names both apps, so it goes on Home, in folders and the dock like an app.
 */
internal object AppPairs {
    /** The class part of a pair's component: the prefix, then the two app ids with [SEPARATOR] between them. */
    const val CLASS_PREFIX = "#foldduo-pair:"
    private const val SEPARATOR = "\u001F"

    fun id(firstId: String, secondId: String) = "foldduo-pair:" + firstId + SEPARATOR + secondId

    /** The two app ids of a pair [id], or null for anything else. */
    fun parts(id: String): Pair<String, String>? = id.takeIf { it.startsWith("foldduo-pair:") }?.removePrefix("foldduo-pair:")
        ?.split(SEPARATOR)?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    /** The entries for [pairs] whose two apps are both in [apps]; a pair missing one of its apps is left out (and so leaves Home). */
    fun entries(pairs: List<String>, apps: List<AppEntry>, ownPackage: String): List<AppEntry> {
        val byId = apps.associateBy { it.id }
        return pairs.mapNotNull { pairId ->
            val (a, b) = parts(pairId) ?: return@mapNotNull null
            val first = byId[a] ?: return@mapNotNull null
            val second = byId[b] ?: return@mapNotNull null
            AppEntry(pairId, label(first.label, second.label), icon(first.icon, second.icon),
                ComponentName(ownPackage, CLASS_PREFIX + pairId), first.user, first.userSerial, first.profileLabel, first.isWork,
                available = true, kind = first.kind)
        }
    }

    private fun label(a: String, b: String) = "${a.take(12)} + ${b.take(12)}"

    /** One icon for the pair: a dark squircle holding the two apps' icons side by side, the second a little lower, as One UI draws pairs. */
    fun icon(a: Bitmap, b: Bitmap, size: Int = 144): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.clipPath(iosIconPath(size.toFloat()))
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, size.toFloat(), 0xFF3A3A3C.toInt(), 0xFF1C1C1E.toInt(), Shader.TileMode.CLAMP)
        })
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val mini = size * .46f
        canvas.drawBitmap(a, Rect(0, 0, a.width, a.height), RectF(size * .05f, size * .14f, size * .05f + mini, size * .14f + mini), paint)
        canvas.drawBitmap(b, Rect(0, 0, b.width, b.height), RectF(size * .49f, size * .40f, size * .49f + mini, size * .40f + mini), paint)
        return out
    }
}

/** Fold Duo: an app pair (two apps that open side by side) rather than an app. */
internal val AppEntry.isPair: Boolean get() = component.className.startsWith(AppPairs.CLASS_PREFIX)
