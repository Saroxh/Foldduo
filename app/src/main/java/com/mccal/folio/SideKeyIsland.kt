package com.mccal.folio

import android.graphics.Rect
import android.view.ViewTreeObserver
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.combinedClickable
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
    // Fold Duo: plugging in shows the charge for a moment, as on iPhone.
    var charging by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(eventPair) {
        val (event, at) = eventPair ?: return@LaunchedEffect
        val plugged = event as? IslandEvent.Charging ?: return@LaunchedEffect
        if (System.currentTimeMillis() - at > 3_000) return@LaunchedEffect
        charging = plugged.level ?: BluetoothBatteries.phone(context)?.level
        delay(BLUETOOTH_PILL_MS)
        charging = null
    }
    // Fold Duo: the screen being recorded (Android 15+), with how long it has been going.
    val recording by PrivateRecording.recording.collectAsStateWithLifecycle()
    val recorder by IslandListenerService.recorder.collectAsStateWithLifecycle()
    var recordingSince by remember { mutableLongStateOf(0L) }
    LaunchedEffect(recording) { if (recording) recordingSince = System.currentTimeMillis() }
    // Fold Duo: the Wi-Fi hotspot on, from Android's sticky hotspot broadcast.
    val hotspot = rememberHotspotOn()
    // Fold Duo: a connected device (earbuds, a watch) dropping to 10% or less shows here for a moment, in red.
    val devices = rememberBatteries()
    val lastLevels = remember { mutableMapOf<String, Int>() }
    var low by remember { mutableStateOf<BluetoothBatteries.Device?>(null) }
    LaunchedEffect(devices) {
        val crossed = devices.filter { it.kind != BluetoothBatteries.Kind.PHONE && !it.charging }
            .firstOrNull { d -> d.level <= LOW_BATTERY_AT && (lastLevels[d.name] ?: 100) > LOW_BATTERY_AT }
        devices.forEach { lastLevels[it.name] = it.level }
        if (crossed != null) { low = crossed; delay(LOW_BATTERY_PILL_MS); low = null }
    }
    val density = LocalDensity.current
    val transient = connected != null || charging != null || low != null
    // Fold Duo: where the island's black shape is, so a second activity sits right under it as on iPhone.
    var islandShape by remember { mutableStateOf<IslandShape?>(null) }
    SidePill(connected != null, centerY, 132, reduceMotion) {
        val (name, level) = connected ?: (null to null)
        Icon(BluetoothBatteries.Kind.HEADPHONES.icon, name, tint = Color.White, modifier = Modifier.size(22.dp))
        if (level != null) {
            BatteryRing(level, BluetoothBatteries.Kind.OTHER.icon, 30.dp, Color.White)
            Text("$level%", color = batteryColor(level), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        } else Icon(BluetoothBatteries.Kind.OTHER.icon, null, tint = Color.White.copy(alpha = .7f), modifier = Modifier.size(20.dp))
    }
    SidePill(low != null && connected == null && charging == null, centerY, 132, reduceMotion) {
        val device = low
        if (device != null) {
            Icon(device.kind.icon, device.name, tint = Color.White, modifier = Modifier.size(22.dp))
            BatteryRing(device.level, BluetoothBatteries.Kind.OTHER.icon, 30.dp, Color.White)
            Text("${device.level}%", color = Color(0xFFFF3B30), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
    SidePill(charging != null && connected == null, centerY, 104, reduceMotion) {
        val level = charging ?: 0
        Icon(androidx.compose.material.icons.Icons.Rounded.Bolt, null, tint = Color(0xFF34C759), modifier = Modifier.size(24.dp))
        Text("$level%", color = Color(0xFF34C759), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
    // Fold Duo: the second activity, opened in the island by a long press on its circle (iPhone's), until it closes again.
    var swapped by remember { mutableStateOf<IslandActivity?>(null) }
    val islandLive = swapped ?: shown
    AnimatedVisibility(activity != null && !transient,
        enter = if (reduceMotion) fadeIn() else fadeIn() + scaleIn(initialScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT)),
        exit = if (reduceMotion) fadeOut() else fadeOut() + scaleOut(targetScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT))) {
        islandLive?.let { live -> key(live.packageName) {
            VerticalIsland(IslandContent.Live(live), anchor, side = 1, windowWidth = windowWidth, windowHeight = windowHeight,
                onOpen = onOpen, onMessage = {}, onShape = { top, bottom, width, open ->
                    val next = IslandShape(top, bottom, width, open)
                    if (islandShape != next) islandShape = next
                }, startExpanded = swapped != null, onCollapsed = { swapped = null })
        } }
    }
    SidePill(recording && activity == null && !transient, centerY, 96, reduceMotion) {
        Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFFFF3B30)))
        Chronometer(recordingSince, false, Color(0xFFFF3B30), 10.sp)
    }
    SidePill(hotspot && !recording && activity == null && !transient, centerY, 76, reduceMotion, onClick = {
        runCatching { context.startActivity(android.content.Intent("android.settings.TETHER_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }) {
        Icon(androidx.compose.material.icons.Icons.Rounded.WifiTethering, null, tint = Color(0xFF34C759), modifier = Modifier.size(22.dp))
    }
    // Fold Duo: two things at once, like iPhone's island splitting off a small circle. The main one shows above; the next
    // one waiting (music under a trip, a timer, the screen being recorded, the hotspot) shows as a circle just below it.
    if (FOLDDUO_ISLAND_SECOND) {
        val media by IslandListenerService.media.collectAsStateWithLifecycle()
        val timer by IslandListenerService.timer.collectAsStateWithLifecycle()
        val second: SecondItem? = when {
            transient -> null
            activity != null -> when {
                // A timer comes before the music: it is the one that ends.
                activity !is IslandActivity.Timer && timer != null -> SecondItem.Live(timer!!)
                activity !is IslandActivity.Media && media != null -> SecondItem.Live(media!!)
                recording -> SecondItem.Recording(recorder)
                hotspot -> SecondItem.Hotspot
                else -> null
            }
            recording && hotspot -> SecondItem.Hotspot
            else -> null
        }
        // Right under whatever shows first, as wide as it: the island (its measured shape), or the recording pill.
        val shape = islandShape
        val (top, width) = with(density) {
            if (activity != null && shape != null) (shape.bottom + SECOND_GAP_DP.dp.roundToPx()) to shape.width.toDp()
            else (centerY + 48.dp.roundToPx() + SECOND_GAP_DP.dp.roundToPx()) to 46.dp
        }
        // The activity opened from the circle has ended: the island goes back to the main one.
        if (swapped != null && (second as? SecondItem.Live)?.activity?.packageName != swapped?.packageName) SideEffect { swapped = null }
        var lastSecond by remember { mutableStateOf<SecondItem?>(null) }
        if (second != null) SideEffect { lastSecond = second }
        // An open island has the room to itself, as on iPhone.
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        SecondBubble(second != null && shape?.open != true && swapped == null, top, width, reduceMotion,
            // As on iPhone: a long press opens its controls in the island, where the main one was.
            onLongClick = ((second as? SecondItem.Live)?.activity ?: (second as? SecondItem.Recording)?.activity)
                ?.takeIf { FOLDDUO_ISLAND_IOS_GESTURES && expandable(it) }?.let { live -> {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); swapped = live
            } },
            onClick = {
            when (val item = second) {
                is SecondItem.Live -> onOpen(item.activity)
                // A tap opens the recorder's own app, as a tap on anything else in the island opens its app.
                is SecondItem.Recording -> item.activity?.let(onOpen)
                SecondItem.Hotspot -> runCatching { context.startActivity(android.content.Intent("android.settings.TETHER_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                else -> Unit
            }
        }) {
            when (val item = second ?: lastSecond) {
                is SecondItem.Live -> {
                    val live = item.activity
                    val picture = (live as? IslandActivity.Media)?.art ?: (live as? IslandActivity.Navigation)?.maneuver ?: live.icon
                    when {
                        live is IslandActivity.Timer -> Icon(androidx.compose.material.icons.Icons.Rounded.Timer, live.title, tint = Color(0xFFFF9F0A), modifier = Modifier.fillMaxSize(.55f))
                        picture != null -> androidx.compose.foundation.Image(picture.asImageBitmap(), live.title,
                            Modifier.fillMaxSize(.66f).clip(androidx.compose.foundation.shape.CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        else -> Icon(androidx.compose.material.icons.Icons.Rounded.MusicNote, live.title, tint = Color.White, modifier = Modifier.fillMaxSize(.55f))
                    }
                }
                is SecondItem.Recording -> Box(Modifier.fillMaxSize(.34f).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFFFF3B30)))
                SecondItem.Hotspot -> Icon(androidx.compose.material.icons.Icons.Rounded.WifiTethering, null, tint = Color(0xFF34C759), modifier = Modifier.fillMaxSize(.55f))
                null -> Unit
            }
        }
    }
}

/** Whether an activity has controls to open in the island (a long press shows them). */
private fun expandable(live: IslandActivity): Boolean = live is IslandActivity.Media || live is IslandActivity.Call ||
    live is IslandActivity.Navigation || live is IslandActivity.Timer

/** Fold Duo: what the island's second circle holds. */
private sealed interface SecondItem {
    data class Live(val activity: IslandActivity) : SecondItem
    data class Recording(val activity: IslandActivity?) : SecondItem
    data object Hotspot : SecondItem
}

/** Fold Duo: where the side island's black shape is, in px, and whether it is open. */
private data class IslandShape(val top: Int, val bottom: Int, val width: Int, val open: Boolean)

/**
 * Fold Duo: the island's second circle, like iPhone's: as wide as the island and right under it. It comes out of the island
 * like a drop of liquid: it starts inside the island's end, moves down to its place, and a neck of black joins the two,
 * thinning and snapping as they part (and closing up again as it goes back in).
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun SecondBubble(visible: Boolean, topPx: Int, width: androidx.compose.ui.unit.Dp, reduceMotion: Boolean, onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(visible, reduceMotion) {
        val target = if (visible) 1f else 0f
        if (reduceMotion) progress.snapTo(target)
        else progress.animateTo(target, if (visible) androidx.compose.animation.core.spring(dampingRatio = .58f, stiffness = 260f)
            else androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 420f))
    }
    val f = progress.value
    if (f <= .001f && !visible) return
    // The island grows and shrinks with what it holds (a trip's distance appearing, say). Following its end straight away
    // made the circle jump; it slides to its new place instead.
    val top by androidx.compose.animation.core.animateFloatAsState(topPx.toFloat(),
        androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 700f), label = "second circle")
    val wPx = with(density) { width.toPx() }
    val r = wPx / 2f
    val gap = with(density) { SECOND_GAP_DP.dp.toPx() }
    val edge = with(density) { 6.dp.toPx() }
    val islandBottom = top - gap
    // The circle's center: from just inside the island's end to its own place below.
    val startCy = islandBottom - r * .35f
    val endCy = top + r
    val cy = startCy + (endCy - startCy) * f
    Box(Modifier.fillMaxSize()) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val cx = size.width - edge - r
            val radius = r * (.5f + .5f * f.coerceAtMost(1f))
            // The neck: full width where it leaves the island, narrowing in the middle, gone once the circle is clear.
            val neck = ((1f - f) / .55f).coerceIn(0f, 1f)
            if (neck > .02f && cy - radius > islandBottom - 1f) {
                val top = islandBottom - 1f
                val joinY = cy
                val midY = (top + joinY) / 2f
                val waist = r * (.18f + .62f * neck)
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(cx - r * .92f, top)
                    cubicTo(cx - r * .92f, midY, cx - waist, midY, cx - radius * .96f, joinY)
                    lineTo(cx + radius * .96f, joinY)
                    cubicTo(cx + waist, midY, cx + r * .92f, midY, cx + r * .92f, top)
                    close()
                }
                drawPath(path, Color.Black)
            }
            drawCircle(Color.Black, radius, androidx.compose.ui.geometry.Offset(cx, cy))
        }
        Box(Modifier.align(Alignment.TopEnd).offset(y = with(density) { (cy - r).toDp() }).padding(end = 6.dp)
            .size(width).graphicsLayer { alpha = ((f - .35f) / .65f).coerceIn(0f, 1f) }
            .clip(androidx.compose.foundation.shape.CircleShape).combinedClickable(onLongClick = onLongClick, onClick = onClick),
            contentAlignment = Alignment.Center) { content() }
    }
}

/** Fold Duo: the gap between the island and its second circle, in dp: close, as on iPhone. */
private const val SECOND_GAP_DP = 4

/** Fold Duo: a small upright black pill at the side key, growing out of the edge like the island, holding [content] in a column. */
@Composable
private fun SidePill(visible: Boolean, centerY: Int, heightDp: Int, reduceMotion: Boolean, onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    AnimatedVisibility(visible,
        enter = if (reduceMotion) fadeIn() else fadeIn() + scaleIn(initialScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT)),
        exit = if (reduceMotion) fadeOut() else fadeOut() + scaleOut(targetScale = .3f, transformOrigin = TransformOrigin(1f, SIDE_KEY_HEIGHT))) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.align(Alignment.TopEnd).offset(y = with(density) { centerY.toDp() } - (heightDp / 2).dp).padding(end = 6.dp)
                .width(46.dp).height(heightDp.dp).clip(RoundedCornerShape(23.dp)).background(Color.Black)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly, content = content)
        }
    }
}

/** Fold Duo: whether the Wi-Fi hotspot is on. Android's hotspot broadcast is sticky, so registering answers at once. */
@Composable
private fun rememberHotspotOn(): Boolean {
    val context = LocalContext.current
    var on by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: android.content.Intent) {
                on = intent.getIntExtra("wifi_state", 0) == HOTSPOT_ENABLED
            }
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(context, receiver, android.content.IntentFilter(HOTSPOT_STATE_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return on
}

/** Android's (hidden) hotspot broadcast and its "enabled" state (WifiManager.WIFI_AP_STATE_ENABLED). */
private const val HOTSPOT_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
private const val HOTSPOT_ENABLED = 13

/** Fold Duo: the charge at which a device's low battery shows on the island, and for how long. */
private const val LOW_BATTERY_AT = 10
private const val LOW_BATTERY_PILL_MS = 4_500L

/** How long the island shows a device that connected, once its battery is known. */
private const val BLUETOOTH_PILL_MS = 3_500L

/** How far down the window the side key sits on the Galaxy Z Fold 7, as a share of its height. */
internal const val SIDE_KEY_HEIGHT = .4f

/** The gap left in the middle of the upright island, in dp: there is no camera to go around, only a hairline. */
private const val SIDE_KEY_GAP_DP = 4
