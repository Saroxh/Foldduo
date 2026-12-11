package com.mccal.folio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Fold Duo: StandBy's screens, swiped through sideways like iPhone's. */
/** How long StandBy's Widgets screen (or a paused song) stays untouched before it goes back to the clock. */
internal const val STANDBY_IDLE_BACK_MS = 5 * 60_000L

internal enum class StandByScreen { WIDGETS, LIVE, CLOCK, STUDY, MUSIC }

/**
 * Fold Duo: StandBy as iPhone has it: screens swiped sideways. Widgets (two stacks side by side), the clock (Folio's faces,
 * [face]), Study (a Pomodoro timer) and Music while something plays. A live activity (a timer, a trip, a call, a download)
 * gets a screen of its own, shown by itself when it starts, as iPhone puts a Live Activity full screen in StandBy. At night
 * every screen takes StandBy's night color, as the clock does.
 */
@Composable
internal fun StandByPager(night: Boolean, nightColor: String, onStudyFocus: (Boolean) -> Unit, modifier: Modifier, face: @Composable () -> Unit) {
    val live by IslandListenerService.activity.collectAsStateWithLifecycle()
    val media by IslandListenerService.media.collectAsStateWithLifecycle()
    val liveShown = live?.takeUnless { it is IslandActivity.Media }
    val screens = remember(liveShown != null, media != null) {
        listOfNotNull(StandByScreen.WIDGETS, StandByScreen.LIVE.takeIf { liveShown != null }, StandByScreen.CLOCK, StandByScreen.STUDY,
            StandByScreen.MUSIC.takeIf { media != null })
    }
    val pager = rememberPagerState(initialPage = screens.indexOf(StandByScreen.CLOCK)) { screens.size }
    val scope = rememberCoroutineScope()
    // Keep the same screen in view as screens come and go; a live activity that starts is brought into view.
    var showing by remember { mutableStateOf(StandByScreen.CLOCK) }
    LaunchedEffect(pager.currentPage, screens) { screens.getOrNull(pager.currentPage)?.let { if (!pager.isScrollInProgress) showing = it } }
    LaunchedEffect(screens) {
        val target = if (liveShown != null && StandByScreen.LIVE in screens && showing != StandByScreen.LIVE) StandByScreen.LIVE else showing
        val index = screens.indexOf(target).takeIf { it >= 0 } ?: screens.indexOf(StandByScreen.CLOCK)
        if (index != pager.currentPage) pager.scrollToPage(index)
    }
    // Burn-in: widgets and a paused song are still pictures, so after a while untouched StandBy goes back to the clock,
    // which moves and dims. A live activity, Study and playing music stay, as they change on their own.
    var touched by remember { mutableIntStateOf(0) }
    LaunchedEffect(pager.currentPage, touched, media?.playing, screens) {
        val screen = screens.getOrNull(pager.currentPage)
        if (screen == StandByScreen.WIDGETS || (screen == StandByScreen.MUSIC && media?.playing != true)) {
            kotlinx.coroutines.delay(STANDBY_IDLE_BACK_MS)
            screens.indexOf(StandByScreen.CLOCK).takeIf { it >= 0 }?.let { pager.animateScrollToPage(it) }
        }
    }
    // Night: everything in StandBy's night color, dim, like the clock's own night look.
    val nightEffect = remember(night, nightColor) {
        if (!night) null else android.graphics.RenderEffect.createColorFilterEffect(
            android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(nightArtColorMatrix(nightColor)))).asComposeRenderEffect()
    }
    Box(modifier.pointerInput(Unit) {
        awaitPointerEventScope { while (true) { awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); touched++ } }
    }) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { screens.getOrNull(it)?.name ?: it }, beyondViewportPageCount = 0) { page ->
            when (screens.getOrNull(page)) {
                StandByScreen.CLOCK -> face()
                null -> Unit
                else -> Box(Modifier.fillMaxSize().graphicsLayer { renderEffect = nightEffect; alpha = if (night) .8f else 1f }) {
                    when (screens[page]) {
                        StandByScreen.WIDGETS -> StandByWidgets()
                        StandByScreen.LIVE -> liveShown?.let { StandByLive(it) }
                        StandByScreen.STUDY -> StandByStudy(onStudyFocus)
                        StandByScreen.MUSIC -> media?.let { StandByMusic(it) }
                        StandByScreen.CLOCK -> Unit
                    }
                }
            }
        }
        // Where you are among the screens, small and low, like iPhone's dots.
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            screens.indices.forEach { i ->
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == pager.currentPage) .7f else .22f))
                    .clickable { scope.launch { pager.animateScrollToPage(i) } })
            }
        }
    }
}

/** Fold Duo: StandBy's Widgets screen: two stacks side by side, each swiped up and down, like iPhone's Smart Stacks there. */
@Composable
private fun StandByWidgets() {
    val left = listOf(WEATHER_WIDGET, BIG_CLOCK_WIDGET, CLAUDE_WIDGET)
    val right = listOf(UP_NEXT_WIDGET, BATTERIES_WIDGET, DISCOVER_WIDGET)
    Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp).testTag("standby-widgets"), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(left, right).forEachIndexed { side, stack ->
            val state = rememberPagerState { stack.size }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                VerticalPager(state, Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)), pageSpacing = 12.dp) { i ->
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(Color(0xFF1C1C1E))) {
                        BuiltinWidgetCard(stack[i], -100 - side * 10 - i, opensApp = true) {}
                    }
                }
                // The stack's own dots, on its edge.
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    stack.indices.forEach { i -> Box(Modifier.size(4.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == state.currentPage) .7f else .2f))) }
                }
            }
        }
    }
}

/** Fold Duo: a live activity full screen in StandBy: a timer large with its buttons, a trip's next turn, a call, a download. */
@Composable
private fun StandByLive(activity: IslandActivity) {
    Row(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp).testTag("standby-live"), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        val picture = (activity as? IslandActivity.Navigation)?.maneuver ?: activity.icon
        picture?.let { Image(it.asImageBitmap(), null, Modifier.size(if (activity is IslandActivity.Navigation) 120.dp else 72.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Fit) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(activity.title, color = Color.White.copy(alpha = .75f), fontSize = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            when (activity) {
                is IslandActivity.Timer -> {
                    if (activity.paused) Text(activity.text.orEmpty(), color = IslandOrange, fontSize = 96.sp, fontWeight = FontWeight.Light, maxLines = 1)
                    else Chronometer(activity.base, activity.countDown, IslandOrange, 96.sp)
                    if (activity.actions.isNotEmpty()) TimerButtons(activity.actions)
                }
                is IslandActivity.Navigation -> {
                    activity.subtitle?.let { Text(it, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    activity.eta?.let { Text(it, color = IslandGreen, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                    activity.progress?.let { TripProgress(it) }
                }
                is IslandActivity.Call -> {
                    if (!activity.incoming) Chronometer(remember(activity.key) { activity.since ?: System.currentTimeMillis() }, false, IslandGreen, 72.sp)
                    CallButtons(activity)
                }
                is IslandActivity.Progress -> activity.fraction?.let { f ->
                    Text("${(f * 100).toInt()} %", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Light)
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = .2f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(IslandGreen))
                    }
                }
                else -> Unit
            }
        }
    }
}

/** Fold Duo: StandBy's Study screen phases: work, a short break, and a longer one after every fourth session. */
internal enum class StudyPhase(val minutes: Int) { WORK(25), BREAK(5), LONG_BREAK(15) }

/** The phase after [phase], with [done] work sessions finished so far. */
internal fun nextStudyPhase(phase: StudyPhase, done: Int): StudyPhase = when (phase) {
    StudyPhase.WORK -> if (done > 0 && done % 4 == 0) StudyPhase.LONG_BREAK else StudyPhase.BREAK
    else -> StudyPhase.WORK
}

/**
 * Fold Duo: StandBy's Study screen, a Pomodoro timer: 25 minutes of work, 5 of rest, 15 after every fourth session. A ring
 * empties as time runs; start, pause and reset below; the sessions done today as dots. While working, the Work Focus goes
 * on if no other Focus is ([onStudyFocus]), and a tick and a buzz mark each change of phase.
 */
@Composable
private fun StandByStudy(onStudyFocus: (Boolean) -> Unit) {
    var phase by rememberSaveable { mutableStateOf(StudyPhase.WORK) }
    var running by rememberSaveable { mutableStateOf(false) }
    var endsAt by rememberSaveable { mutableLongStateOf(0L) }
    var leftMs by rememberSaveable { mutableLongStateOf(StudyPhase.WORK.minutes * 60_000L) }
    var done by rememberSaveable { mutableIntStateOf(0) }
    val tick by rememberSecondTick()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val now = remember(tick, running) { System.currentTimeMillis() }
    val remaining = if (running) (endsAt - now).coerceAtLeast(0L) else leftMs
    val total = phase.minutes * 60_000L
    LaunchedEffect(running, phase) { onStudyFocus(running && phase == StudyPhase.WORK) }
    DisposableEffect(Unit) { onDispose { onStudyFocus(false) } }
    LaunchedEffect(remaining == 0L && running) {
        if (!(remaining == 0L && running)) return@LaunchedEffect
        if (phase == StudyPhase.WORK) done++
        phase = nextStudyPhase(phase, done)
        leftMs = phase.minutes * 60_000L
        endsAt = System.currentTimeMillis() + leftMs
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        runCatching { android.media.RingtoneManager.getRingtone(context, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION))?.play() }
    }
    val accent = if (phase == StudyPhase.WORK) Color(0xFFFF9F0A) else Color(0xFF30D158)
    val fraction by animateFloatAsState(if (total > 0) remaining.toFloat() / total else 0f, label = "study ring")
    Row(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 16.dp).testTag("standby-study"), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Box(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                val stroke = size.minDimension * .07f
                val inset = stroke / 2
                val arc = Size(size.width - stroke, size.height - stroke)
                drawArc(Color.White.copy(alpha = .12f), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                drawArc(accent, -90f, 360f * fraction, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            val minutes = remaining / 60_000; val seconds = remaining / 1000 % 60
            Text("%d:%02d".format(minutes, seconds), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Light)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(stringResource(when (phase) { StudyPhase.WORK -> R.string.study_work; StudyPhase.BREAK -> R.string.study_break; StudyPhase.LONG_BREAK -> R.string.study_long_break }),
                color = accent, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { i -> Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < done % 4 || (done > 0 && done % 4 == 0 && phase == StudyPhase.LONG_BREAK)) accent else Color.White.copy(alpha = .18f))) }
                if (done >= 4) Text("×${done}", color = Color.White.copy(alpha = .5f), fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                StudyButton(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (running) R.string.pause else R.string.play), accent) {
                    if (running) { leftMs = (endsAt - System.currentTimeMillis()).coerceAtLeast(0L); running = false }
                    else { endsAt = System.currentTimeMillis() + leftMs; running = true }
                }
                StudyButton(Icons.Rounded.Replay, stringResource(R.string.study_reset), Color.White.copy(alpha = .6f)) {
                    running = false; phase = StudyPhase.WORK; leftMs = StudyPhase.WORK.minutes * 60_000L; done = 0
                }
                StudyButton(Icons.Rounded.SkipNext, stringResource(R.string.study_skip), Color.White.copy(alpha = .6f)) {
                    if (phase == StudyPhase.WORK) done++
                    phase = nextStudyPhase(phase, done); leftMs = phase.minutes * 60_000L
                    if (running) endsAt = System.currentTimeMillis() + leftMs
                }
            }
        }
    }
}

@Composable
private fun StudyButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.size(64.dp).clip(CircleShape).background(color.copy(alpha = .2f)).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center) { Icon(icon, label, tint = color.copy(alpha = 1f), modifier = Modifier.size(30.dp)) }
}

/** Fold Duo: StandBy's Music screen: the cover large on a blur of itself, the title, a progress line and the controls. */
@Composable
private fun StandByMusic(media: IslandActivity.Media) {
    val art = media.art ?: media.icon
    val (elapsed, duration) = rememberMediaPosition(media)
    val t = runCatching { media.controller.transportControls }.getOrNull()
    Box(Modifier.fillMaxSize().testTag("standby-music")) {
        art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().blur(60.dp).graphicsLayer { alpha = .55f }, contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .35f)))
        Row(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            art?.let { Image(it.asImageBitmap(), media.title, Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Crop) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(media.title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                media.subtitle?.let { Text(it, color = Color.White.copy(alpha = .7f), fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (duration > 0) {
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = .25f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((elapsed.toFloat() / duration).coerceIn(0f, 1f)).background(Color.White))
                    }
                    Row { Text(formatMediaTime(elapsed), color = Color.White.copy(alpha = .6f), fontSize = 13.sp); Spacer(Modifier.weight(1f)); Text(formatMediaTime(duration), color = Color.White.copy(alpha = .6f), fontSize = 13.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FastRewind, stringResource(R.string.previous), tint = Color.White, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { t?.skipToPrevious() })
                    Icon(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (media.playing) R.string.pause else R.string.play), tint = Color.White,
                        modifier = Modifier.size(60.dp).clip(CircleShape).clickable { if (media.playing) t?.pause() else t?.play() })
                    Icon(Icons.Rounded.FastForward, stringResource(R.string.next), tint = Color.White, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { t?.skipToNext() })
                }
            }
        }
    }
}
