package com.mccal.folio

import android.graphics.Rect
import android.view.ViewTreeObserver
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

/**
 * Fold Duo: a Dynamic Island standing upright on the right edge, about level with the side key (the fingerprint sensor),
 * shown only while a live activity runs: music, a call, a timer, directions. It is iOS's island turned on its side
 * ([VerticalIsland]): it grows out of the edge when an activity starts, a tap opens its app (Now Playing opens its controls),
 * and it goes away when the activity ends. Nothing shows the rest of the time.
 */
@Composable
internal fun SideKeyIsland(activity: IslandActivity?, onOpen: (IslandActivity) -> Unit) {
    val view = LocalView.current
    var windowWidth by remember { mutableIntStateOf(view.rootView.width) }
    var windowHeight by remember { mutableIntStateOf(view.rootView.height) }
    DisposableEffect(view) {
        val update = ViewTreeObserver.OnGlobalLayoutListener { windowWidth = view.rootView.width; windowHeight = view.rootView.height }
        view.viewTreeObserver.addOnGlobalLayoutListener(update)
        update.onGlobalLayout()
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(update) }
    }
    // The last activity, so the island can shrink back into the edge with it after it ends.
    var shown by remember { mutableStateOf(activity) }
    if (activity != null) SideEffect { shown = activity }
    if (windowWidth <= 0 || windowHeight <= 0) return
    val hole = with(LocalDensity.current) { SIDE_KEY_GAP_DP.dp.roundToPx() }
    val centerY = (windowHeight * SIDE_KEY_HEIGHT).toInt()
    // Where the island stands: a sliver at the right edge, level with the side key (no real camera here; VerticalIsland
    // centers on this and leaves only a small gap between what leads and what trails).
    val anchor = Rect(windowWidth - hole, centerY - hole / 2, windowWidth, centerY + hole / 2)
    val reduceMotion = LocalReduceMotion.current
    AnimatedVisibility(activity != null,
        enter = if (reduceMotion) fadeIn() else fadeIn() + scaleIn(initialScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT)),
        exit = if (reduceMotion) fadeOut() else fadeOut() + scaleOut(targetScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT))) {
        shown?.let { live ->
            VerticalIsland(IslandContent.Live(live), anchor, side = 1, windowWidth = windowWidth, windowHeight = windowHeight,
                onOpen = onOpen, onMessage = {})
        }
    }
}

/** How far down the window the side key sits on the Galaxy Z Fold 7, as a share of its height. */
internal const val SIDE_KEY_HEIGHT = .4f

/** The gap left in the middle of the upright island, in dp: there is no camera to go around, only a hairline. */
private const val SIDE_KEY_GAP_DP = 4
