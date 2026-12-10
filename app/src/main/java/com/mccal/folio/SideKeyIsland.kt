package com.mccal.folio

import android.graphics.Rect
import android.view.ViewTreeObserver
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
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
    // Fold Duo: a Bluetooth device connecting shows here for a moment with its battery, like AirPods on an iPhone.
    val context = LocalContext.current
    val eventPair by IslandEvents.latest.collectAsStateWithLifecycle()
    var connected by remember { mutableStateOf<Pair<String?, Int?>?>(null) }
    LaunchedEffect(eventPair) {
        val (event, at) = eventPair ?: return@LaunchedEffect
        val device = event as? IslandEvent.Bluetooth ?: return@LaunchedEffect
        if (System.currentTimeMillis() - at > 3_000) return@LaunchedEffect
        // A device often reports its charge a moment after it connects: keep asking for a few seconds.
        var level = BluetoothBatteries.levelFor(context, device.name)
        connected = device.name to level
        repeat(6) { if (level == null) { delay(500); level = BluetoothBatteries.levelFor(context, device.name); connected = device.name to level } }
        delay(BLUETOOTH_PILL_MS)
        connected = null
    }
    val density = LocalDensity.current
    AnimatedVisibility(connected != null,
        enter = if (reduceMotion) fadeIn() else fadeIn() + scaleIn(initialScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT)),
        exit = if (reduceMotion) fadeOut() else fadeOut() + scaleOut(targetScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT))) {
        val (name, level) = connected ?: (null to null)
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.align(Alignment.TopEnd).offset(y = with(density) { centerY.toDp() } - 66.dp).padding(end = 6.dp)
                .width(46.dp).height(132.dp).clip(RoundedCornerShape(23.dp)).background(Color.Black).padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                Icon(BluetoothBatteries.Kind.HEADPHONES.icon, name, tint = Color.White, modifier = Modifier.size(22.dp))
                if (level != null) {
                    BatteryRing(level, BluetoothBatteries.Kind.OTHER.icon, 30.dp, Color.White)
                    Text("$level%", color = batteryColor(level), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                } else Icon(BluetoothBatteries.Kind.OTHER.icon, null, tint = Color.White.copy(alpha = .7f), modifier = Modifier.size(20.dp))
            }
        }
    }
    AnimatedVisibility(activity != null && connected == null,
        enter = if (reduceMotion) fadeIn() else fadeIn() + scaleIn(initialScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT)),
        exit = if (reduceMotion) fadeOut() else fadeOut() + scaleOut(targetScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT))) {
        shown?.let { live ->
            VerticalIsland(IslandContent.Live(live), anchor, side = 1, windowWidth = windowWidth, windowHeight = windowHeight,
                onOpen = onOpen, onMessage = {})
        }
    }
}

/** How long the island shows a device that connected, once its battery is known. */
private const val BLUETOOTH_PILL_MS = 3_500L

/** How far down the window the side key sits on the Galaxy Z Fold 7, as a share of its height. */
internal const val SIDE_KEY_HEIGHT = .4f

/** The gap left in the middle of the upright island, in dp: there is no camera to go around, only a hairline. */
private const val SIDE_KEY_GAP_DP = 4
