@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mccal.folio

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.dismiss
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter


// ---------------------------------------------------------------------------------------------
// Notification Center

/**
 * The notification the preview pane shows, out of [shown] (in the order the list draws them): the one [pickedKey] names while it is still
 * there, otherwise the first, and null when there is none. Pure, so the fallback when the picked one is cleared can be tested.
 */
internal fun previewPick(shown: List<NotificationItem>, pickedKey: String?): NotificationItem? =
    shown.firstOrNull { it.key == pickedKey } ?: shown.firstOrNull()

/**
 * An item that slides to its new place and fades in or out, the way a card does, so a section opening or closing is not a jump.
 * With Reduce Motion it only fades: it takes its new place at once (DYN-11).
 */
@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.settle(): Modifier {
    val reduce = LocalReduceMotion.current
    return Modifier.animateItem(fadeInSpec = FolioMotion.spring(FolioMotion.Settle),
        placementSpec = if (reduce) androidx.compose.animation.core.snap<androidx.compose.ui.unit.IntOffset>() else FolioMotion.spring<androidx.compose.ui.unit.IntOffset>(FolioMotion.Settle))
}

/** How long a swiped-off card waits for the service to remove it before it slides back (it never stays off screen where it cannot be grabbed). */
internal const val SWIPE_DISMISS_WAIT_MS = 600L

/** A card's swipe is drawn only when it has something to reveal: over another app there is no Options menu, so a card that cannot be cleared has nothing behind it. */
internal fun swipeEnabled(overApps: Boolean, clearable: Boolean): Boolean = !overApps || clearable

/** Where a released swipe goes: cleared, held open on its buttons, or closed. */
internal enum class SwipeTarget { CLEAR, REVEAL, CLOSED }

/** A swipe left clears past 55 percent of the width or when flicked left faster than [SWIPE_FLICK_PX_S]; it stays open past half of [reveal]. [velocity] is negative going left. */
internal fun swipeTarget(offset: Float, velocity: Float, widthPx: Float, reveal: Float, clearable: Boolean): SwipeTarget = when {
    clearable && (offset < -widthPx * .55f || (velocity < -SWIPE_FLICK_PX_S && offset < -reveal / 2)) -> SwipeTarget.CLEAR
    offset < -reveal / 2 || velocity < -SWIPE_FLICK_PX_S && offset < -1f -> SwipeTarget.REVEAL
    else -> SwipeTarget.CLOSED
}

/** A flick this fast (px per second) leftward is a decision, whatever the distance. */
internal const val SWIPE_FLICK_PX_S = 1500f

/** True while the panels are drawn over another app from the gestures service rather than on Home: no dialogs, no typing, no fold information. */
internal val LocalShadeOverApps = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Whether the window behind the panels is really blurred (the phone allows it and Settings › Blur is on); over an app without it the dim is stronger. */
internal val LocalShadeBackdropBlur = androidx.compose.runtime.staticCompositionLocalOf { true }

/** The shrunk, blurred picture of the app behind the panels, when one could be taken; null draws Folio's frosted glass instead. */
internal val LocalShadeBackdropImage = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.graphics.ImageBitmap?> { null }

/**
 * True from the moment a panel starts opening on Home until the blurred picture behind it exists (or cannot be made). The picture is
 * taken after the panel has begun to open, so for a few frames the tiles would sit on sharp Home and the blur would arrive after them:
 * while this is true the frosted glass stands in, and hands over to the picture as it fades in ([shadeStandInAlpha]).
 */
internal val LocalShadeBackdropPending = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * How strong the blurred picture is once it has faded in. It is the whole backdrop, so it covers what is behind it completely: at anything
 * less, sharp Home (or the app) shows through the blur by the difference, and bright text behind the panel stays readable. It was .94, which
 * measured as 3.5% of sharp Home through the dim on a Fold 8.
 */
internal const val SHADE_PICTURE_ALPHA = 1f

/** How strong the frosted stand-in is while it holds the place of the picture; the same as over an app, where it is all there is. */
internal const val SHADE_STAND_IN_ALPHA = .86f

/**
 * The stand-in's strength: full while the picture is pending, then eased out as the picture fades in ([fade] runs 0 to
 * [fadeEnd]), so the hand-over is one continuous change with no step at the moment the picture arrives. Nothing when there is neither.
 */
internal fun shadeStandInAlpha(pending: Boolean, hasPicture: Boolean, fade: Float, fadeEnd: Float = SHADE_PICTURE_ALPHA): Float = when {
    pending -> SHADE_STAND_IN_ALPHA
    hasPicture -> SHADE_STAND_IN_ALPHA * (1f - (fade / fadeEnd).coerceIn(0f, 1f))
    else -> 0f
}

/** Over another app, what Reply does: starts a box to type in (the overlay cannot take the keyboard). Null on Home, where the card has its own field. */
internal val LocalShadeReply = androidx.compose.runtime.staticCompositionLocalOf<((NotificationItem) -> Unit)?> { null }

/** How Notification Center sits on a wide screen: filling it with the clock beside the list, a card under the corner pulled from, or beside Control Center. */
enum class NcLayout(@androidx.annotation.StringRes val label: Int) {
    FULL_SCREEN(R.string.nc_layout_full), CARD(R.string.nc_layout_card), SIDE_BY_SIDE(R.string.nc_layout_both)
}

/** Control Center size choice (the largest a small control can be). */
enum class PanelSize(@androidx.annotation.StringRes val label: Int, val cell: Dp) {
    SMALL(R.string.small, 50.dp), COMPACT(R.string.compact, 58.dp), STANDARD(R.string.standard, 66.dp), LARGE(R.string.large, 76.dp), EXTRA_LARGE(R.string.extra_large, 88.dp)
}

/**
 * How Control Center's tiles are drawn (McCal 25 Oct 2026, from the Lab's options A to C): Clear glass is see-through with a bright edge
 * (3.5:1 for white text on the Lab's backdrop, so best on a dark wallpaper), Frosted gives them dark smoky tiles with no plate behind (about 9:1), Solid is the
 * opaque look it had before (10.6:1).
 */
enum class CcLook(@androidx.annotation.StringRes val label: Int) {
    CLEAR(R.string.cc_look_clear), FROSTED(R.string.cc_look_frosted), SOLID(R.string.cc_look_solid),
    /**
     * iOS 26's Control Center: Clear glass's see-through tiles (with the same contrast-safe tone), plus a rim of light that is bright on
     * the top-left edge and fades around the tile, a soft sheen inside its top half, and controls that are switched on turned bright white
     * with their symbol in its color. Tiles swell a little under the finger, the way Liquid Glass answers a touch.
     */
    LIQUID(R.string.cc_look_liquid),
}

internal val LocalCcLook = androidx.compose.runtime.compositionLocalOf { CcLook.CLEAR }

/** What Clear glass uses over the backdrop at hand (its dim and its tiles), worked out from how bright the backdrop is; see [ccClearTone]. */
private val LocalCcTone = androidx.compose.runtime.staticCompositionLocalOf { CC_DEFAULT_TONE }

/** The page a swipe up goes back to from page [current] (in the order of the pages), or null on the first, where the same swipe closes the panel. */
internal fun ccBackTarget(current: Int): Int? = if (current > 0) current - 1 else null

/** What a swipe up in the empty space under the controls does: end editing, go back a page, or (on the first page, not editing) close the panel. */
internal sealed interface CcSwipeUp {
    object StopEditing : CcSwipeUp
    data class GoBack(val page: Int) : CcSwipeUp
    object Close : CcSwipeUp
}

internal fun ccSwipeUp(editing: Boolean, current: Int): CcSwipeUp =
    if (editing) CcSwipeUp.StopEditing else ccBackTarget(current)?.let { CcSwipeUp.GoBack(it) } ?: CcSwipeUp.Close

/**
 * Lets the scrim behind the panels ask Control Center to go back a page before it closes the panel: a swipe up that starts in the
 * empty space under the controls lands on the scrim, not on the pager, and used to close the panel from the Media and Connectivity pages.
 */
internal class CcPageBack {
    var back: (() -> Boolean)? = null
    /** True if Control Center took the swipe by going back a page. */
    fun goBack(): Boolean = back?.invoke() == true
}

/**
 * How big Control Center is at [progress] 0 (closed) to 1 (open): it grows from [CC_OPEN_FROM] on an ease-out-back curve, so it passes full size
 * by about 1 percent near the end and comes back, as the iPhone's does. Under Reduce Motion it is the plain line it was. Pure, so the ends are tested.
 */
internal fun ccOpenScale(progress: Float, reduce: Boolean): Float {
    val t = progress.coerceIn(0f, 1f)
    if (reduce) return .92f + .08f * t
    val c1 = 1.4f
    val c3 = c1 + 1f
    val u = t - 1f
    val eased = 1f + c3 * u * u * u + c1 * u * u
    return CC_OPEN_FROM + (1f - CC_OPEN_FROM) * eased
}

internal const val CC_OPEN_FROM = .9f

/** One page of Control Center: Controls pages are numbered from 0 when the controls need more than one. */
internal data class CcPageSpec(val page: CcPage, val index: Int)

/** The pages in order, as the pager and the strip both read them: [controlsPages] Controls pages, then [extra] (see [ccExtraPages]). */
internal fun ccPageSpecs(controlsPages: Int, extra: List<CcPage>): List<CcPageSpec> = List(controlsPages) { CcPageSpec(CcPage.CONTROLS, it) } + extra.map { CcPageSpec(it, 0) }

private val CcLook.tile: Color
    @Composable get() = when (this) {
        CcLook.CLEAR, CcLook.LIQUID -> {
            // The tile's black and white fills as one color: black first, then white over it (see CcGlassTone).
            val t = LocalCcTone.current
            val alpha = 1f - (1f - t.tileBlack) * (1f - t.tileWhite)
            val gray = if (alpha > 0f) t.tileWhite / alpha else 1f
            Color(gray, gray, gray, alpha)
        }
        CcLook.FROSTED -> FolioGlass.frostedTile
        CcLook.SOLID -> FolioGlass.module
    }
/** A round toggle at rest: Solid keeps the lighter disc it always had on its dark modules. */
private val CcLook.toggleOff: Color @Composable get() = if (this == CcLook.SOLID) Color.White.copy(alpha = .16f) else tile
private val CcLook.edge: androidx.compose.foundation.BorderStroke get() = when (this) {
    CcLook.CLEAR -> androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.White.copy(alpha = .42f), Color.White.copy(alpha = .12f))))
    CcLook.FROSTED -> androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .14f))
    CcLook.SOLID -> FolioGlass.edge
    // Light from the top left: bright on that edge, almost gone along the sides, catching again at the bottom right.
    CcLook.LIQUID -> androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(Color.White.copy(alpha = .78f), Color.White.copy(alpha = .10f), Color.White.copy(alpha = .06f), Color.White.copy(alpha = .40f))))
}

/**
 * The inside of a Liquid Glass tile: a sheen across its top half, the way light lies on curved glass, and a faint glow along its bottom edge.
 * Drawn behind the tile's content and inside its clip, with nothing animated, so it costs one cached gradient per tile.
 */
private fun Modifier.ccLiquidSheen(): Modifier = drawWithCache {
    val top = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = .16f), Color.Transparent), startY = 0f, endY = size.height * .55f)
    val bottom = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .07f)), startY = size.height * .7f, endY = size.height)
    onDrawBehind { drawRect(top); drawRect(bottom) }
}

/** The Liquid Glass sheen and rim on a control of [shape], or nothing in the other looks. */
@Composable
private fun Modifier.ccGlass(shape: androidx.compose.ui.graphics.Shape): Modifier {
    val look = LocalCcLook.current
    return if (look == CcLook.LIQUID) ccLiquidSheen().border(look.edge, shape) else this
}

/** The width of "00:00" in bold, in em, with air (measured about 2.72 at 112 sp): the time is sized by the room it has. */
private const val SPLIT_CLOCK_EM_WIDTH = 2.95f

/**
 * How long ago a notification was posted, in whole minutes, never negative: a phone whose clock has just been
 * corrected can hand back a notification posted in the future, and "-3m ago" is not a thing to show anybody.
 */
internal fun relativeMinutes(time: Long, now: Long): Long = ((now - time) / 60_000).coerceAtLeast(0L)

// ---------------------------------------------------------------------------------------------
// Control Center: a strict 4-column grid; every module is a whole number of cells.

/** Small (1×1) controls the user can add, remove and order. */
internal enum class CcControl(@androidx.annotation.StringRes val label: Int) {
    ROTATION(R.string.rotation_lock), DND(R.string.do_not_disturb), FLASHLIGHT(R.string.flashlight), CAMERA(R.string.camera), TIMER(R.string.timer),
    ALARM(R.string.alarm), CALCULATOR(R.string.calculator), SCREENSHOT(R.string.screenshot), LOCK(R.string.lock_screen), WALLET(R.string.wallet),
    NOTES(R.string.notes), HOTSPOT(R.string.hotspot), BATTERY_SAVER(R.string.battery_saver), SETTINGS(R.string.settings), SYSTEM(R.string.android_quick_settings),
    // Apple's other tiles that open a system page or app without any special permission.
    CAST(R.string.screen_mirroring), DISPLAY(R.string.display), ACCESSIBILITY(R.string.accessibility), RECORDER(R.string.recorder), LOCATION(R.string.location), VPN(R.string.vpn),
    // Tiles that show a value and step through it on a tap (see [CcValue]), or switch something Android keeps behind a permission (see [DeviceControls]).
    SOUND_MODE(R.string.sound_mode), SCREEN_TIMEOUT(R.string.screen_timeout), NIGHT_LIGHT(R.string.night_light);

    companion object {
        val DEFAULTS = listOf(ROTATION, DND, FLASHLIGHT, CAMERA, TIMER, CALCULATOR, SCREENSHOT, SYSTEM).map { it.name }
        val WALLETS = listOf("com.google.android.apps.walletnfcrel", "com.samsung.android.spay")
        val NOTE_APPS = listOf("com.samsung.android.app.notes", "com.google.android.keep")
    }
}

private fun CcControl.icon(): ImageVector = when (this) {
    CcControl.ROTATION -> Icons.Rounded.ScreenLockRotation
    CcControl.DND -> Icons.Rounded.DarkMode
    CcControl.FLASHLIGHT -> Icons.Rounded.FlashlightOn
    CcControl.CAMERA -> Icons.Rounded.PhotoCamera
    CcControl.TIMER -> Icons.Rounded.Timer
    CcControl.ALARM -> Icons.Rounded.Alarm
    CcControl.CALCULATOR -> Icons.Rounded.Calculate
    CcControl.SCREENSHOT -> Icons.Rounded.Screenshot
    CcControl.LOCK -> Icons.Rounded.Lock
    CcControl.WALLET -> Icons.Rounded.Wallet
    CcControl.NOTES -> Icons.Rounded.EditNote
    CcControl.HOTSPOT -> Icons.Rounded.WifiTethering
    CcControl.BATTERY_SAVER -> Icons.Rounded.BatterySaver
    CcControl.SETTINGS -> Icons.Rounded.Settings
    CcControl.SYSTEM -> Icons.Rounded.Tune
    CcControl.CAST -> Icons.Rounded.Cast
    CcControl.DISPLAY -> Icons.Rounded.BrightnessMedium
    CcControl.ACCESSIBILITY -> Icons.Rounded.Accessibility
    CcControl.RECORDER -> Icons.Rounded.Mic
    CcControl.LOCATION -> Icons.Rounded.LocationOn
    CcControl.VPN -> Icons.Rounded.VpnKey
    CcControl.SOUND_MODE -> Icons.Rounded.NotificationsActive
    CcControl.SCREEN_TIMEOUT -> Icons.Rounded.Timelapse
    CcControl.NIGHT_LIGHT -> Icons.Rounded.WbTwilight
}

/**
 * What a control shows beyond its icon and name: a [caption] for the value it holds (Ring, 30s) and an [icon] when the picture follows
 * that value. Controls that only do one thing have none ([CcValue.NONE]). Drawn under the icon on a one-cell tile and beside the name on a wide one.
 */
internal data class CcValue(val icon: ImageVector? = null, val caption: String? = null) {
    companion object { val NONE = CcValue() }
}

/**
 * The two connection marks on the rail beside the grid, as the Duo draws Wi-Fi and signal under the battery: a mark dims when it has no
 * signal, and TalkBack reads each as its name and state. They are read-only; the Connectivity page changes them.
 */
@Composable
internal fun RailReadouts(status: DeviceStatus) {
    val wifiOn = status.wifiConnected && !status.airplane
    val cellOn = !status.airplane && (status.cellularLevel ?: 0) > 0
    val wifiWords = stringResource(R.string.cc_rail_mark, stringResource(R.string.wi_fi), stringResource(if (wifiOn) R.string.state_on else R.string.state_off))
    val cellWords = if (status.cellularLevel == null) stringResource(R.string.cellular_signal_unavailable) else stringResource(R.string.cc_rail_mark, stringResource(R.string.cellular_data), stringResource(if (cellOn) R.string.state_on else R.string.state_off))
    // Words under the marks, as on the Duo: the network's name when Android gives it (else "Wi-Fi"), and SOS when the phone has no signal at all.
    val noService = !status.airplane && status.cellularLevel == 0
    // A name too long for the rail slides sideways to show all of it (still ellipsized when the person asked for less motion).
    val reduceMotion = LocalReduceMotion.current
    val slide = if (reduceMotion) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 600, velocity = 24.dp)
    val slideEnd = if (reduceMotion) TextOverflow.Ellipsis else TextOverflow.Clip
    val wordSize = FolioType.GROUP_LABEL.sp
    // A set line height, so ccRailReadoutsHeight knows how tall the marks are before the rail places its page buttons.
    val wordLine = CC_RAIL_WORD_LINE_SP.sp
    Column(Modifier.widthIn(max = 56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
        Icon(Icons.Rounded.Wifi, null, tint = Color.White.copy(alpha = if (wifiOn) 1f else .35f), modifier = Modifier.size(CC_RAIL_MARK_DP.dp).semantics { contentDescription = wifiWords })
        if (wifiOn) Text(status.wifiName ?: stringResource(R.string.wi_fi), color = Color.White, fontSize = wordSize, lineHeight = wordLine, maxLines = 1, overflow = slideEnd,
            modifier = slide.clearAndSetSemantics {})
        Icon(Icons.Rounded.SignalCellularAlt, null, tint = Color.White.copy(alpha = if (cellOn) 1f else .35f), modifier = Modifier.size(CC_RAIL_MARK_DP.dp).semantics { contentDescription = cellWords })
        // No service: SOS. Otherwise the network the phone is on.
        if (noService) Text(stringResource(R.string.status_sos), color = Color.White, fontSize = wordSize, lineHeight = wordLine, fontWeight = FontWeight.SemiBold, maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {})
        else if (cellOn && status.carrierName != null) Text(status.carrierName!!, color = Color.White, fontSize = wordSize, lineHeight = wordLine, maxLines = 1, overflow = slideEnd,
            modifier = slide.clearAndSetSemantics {})
    }
}

/** A column is wide enough for a pill (icon beside two lines of text) from this many dp. */
private const val CC_CONNECTIVITY_PILL_MIN_WIDTH = 150

/** How long after the control before it a control starts to settle in, and how many controls count (the rest start with the last). */
private const val CC_SETTLE_STAGGER_MS = 6
private const val CC_SETTLE_COUNT = 8

/**
 * How a control looks while it arrives: [alpha] fades in, [scale] grows from [SCALE_FROM] to 1, and [blurRadiusDp] clears from [BLUR_DP] to nothing, all on
 * the same 0 to 1 progress, so a control comes in small, ghosted and soft and sharpens as it lands. Pure, so the ends can be tested.
 * Measured on a screen recording of an iPhone's Control Center (23 Nov 2026): tiles arrive together a few frames after the swipe, slightly small and
 * blurred, and are settled by about a quarter of a second.
 */
internal object CcSettle {
    const val SCALE_FROM = .92f
    const val BLUR_DP = 6f
    fun alpha(progress: Float): Float = progress.coerceIn(0f, 1f)
    fun scale(progress: Float): Float = SCALE_FROM + (1f - SCALE_FROM) * progress.coerceIn(0f, 1f)
    fun blurRadiusDp(progress: Float): Float = BLUR_DP * (1f - progress.coerceIn(0f, 1f))
    /** The extra size while the spring carries a control past 1 (at most about 3 percent), so it lands with a small bounce. */
    fun overshoot(progress: Float): Float = if (progress > 1f) (progress - 1f) * (1f - SCALE_FROM) * 4f else 0f
}

/** The settle-in spring: a little under-damped, so the grid lands with the faint bounce iOS's Control Center has. */
private val CC_SETTLE_SPRING = .62f to 420f

/** [detail] is the network or carrier name shown instead of "On" while the connection is on (null when Android does not give one). */
private data class ConnectivityItem(val icon: ImageVector, val label: String, val on: Boolean, val accent: Color, val detail: String? = null, val onClick: () -> Unit)

/** Elapsed and total position for a playing track, ticking once a second while playing. */
@Composable
internal fun rememberMediaPosition(media: IslandActivity.Media): Pair<Long, Long> {
    val tick by rememberSecondTick()
    return remember(tick, media) {
        val controller = runCatching { media.controller }.getOrNull()
        val state = controller?.playbackState
        val duration = controller?.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val elapsed = state?.let {
            if (it.state == android.media.session.PlaybackState.STATE_PLAYING)
                it.position + ((android.os.SystemClock.elapsedRealtime() - it.lastPositionUpdateTime) * it.playbackSpeed).toLong()
            else it.position
        } ?: 0L
        elapsed.coerceIn(0L, duration.coerceAtLeast(0L)) to duration
    }
}

internal fun formatMediaTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

/**
 * Now Playing: album art, title and transport controls in its [modifier]-sized place on the page. With [slimWhenIdle], nothing playing shrinks it to one
 * cell high (the title alone, no dead buttons) at the top of that place; the place keeps its size, so nothing else on the page moves when playback starts
 * or stops. The height follows a FolioMotion spring and snaps under Reduce Motion. [slot] is the place's full height.
 */
@Composable
private fun MediaModule(media: IslandActivity.Media?, modifier: Modifier, cell: Dp, onOpen: () -> Unit, slimWhenIdle: Boolean = false, slot: Dp = cell) {
    if (!slimWhenIdle) return MediaTile(media, modifier, cell, onOpen, slim = false)
    val reduce = LocalReduceMotion.current
    val height by androidx.compose.animation.core.animateDpAsState(if (media == null) cell else slot, if (reduce) androidx.compose.animation.core.snap() else FolioMotion.spring(FolioMotion.Sheet), label = "media tile height")
    val shown = height.coerceIn(minOf(cell, slot), maxOf(cell, slot))
    // The full card takes over once the tile has grown past a cell and a half, and the slim row again when it shrinks back below that.
    Box(modifier) { MediaTile(media, Modifier.fillMaxWidth().height(shown), cell, onOpen, slim = shown < cell * 1.5f) }
}

/** Now Playing (2×2): album art, title and transport controls; or, [slim], one row with the title alone. */
@Composable
internal fun MediaTile(media: IslandActivity.Media?, modifier: Modifier, cell: Dp, onOpen: () -> Unit, slim: Boolean) {
    val artAccent = if (LocalTintOptions.current.media) rememberAccent(media?.art) else null
    val tint by androidx.compose.animation.animateColorAsState(mixColor(LocalCcLook.current.tile, artAccent, .45f), label = "music tint")
    val context = LocalContext.current
    val appLabel = media?.packageName?.let { pkg ->
        remember(pkg) { runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull() }
    }
    val nowPlayingLabel = stringResource(R.string.now_playing)
    val playingLabel = stringResource(R.string.playing)
    val pausedLabel = stringResource(R.string.paused)
    val playLabel = stringResource(R.string.play)
    val pauseLabel = stringResource(R.string.pause)
    val notPlayingLabel = stringResource(R.string.not_playing)
    val description = if (media != null) "$nowPlayingLabel, ${media.title}" +
        (media.subtitle?.let { ", $it" } ?: "") + (appLabel?.let { ", $it" } ?: "") + ", " + (if (media.playing) playingLabel else pausedLabel)
    else notPlayingLabel
    Module(modifier.clickable(enabled = media != null, onClick = onOpen)
        .semantics(mergeDescendants = true) {
            contentDescription = description
        }, color = tint) {
        if (slim) Row(Modifier.fillMaxSize().padding(horizontal = cell * .16f), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(cell * .34f))
            Spacer(Modifier.width(FolioSpace.SMALL.dp))
            // Two lines, so "Not Playing" stays whole at large text instead of shortening to "Not Playi…".
            Text(media?.title ?: stringResource(R.string.not_playing), color = if (media != null) Color.White else FolioGlass.secondary,
                fontSize = FolioType.FOOTNOTE.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        } else Column(Modifier.fillMaxSize().padding(top = cell * .16f), verticalArrangement = Arrangement.SpaceBetween) {
            // The sides are padded row by row: the transport row below runs the full width, so each of its three controls is a third of the tile.
            Row(Modifier.padding(horizontal = cell * .16f), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(cell * .58f).clip(RoundedCornerShape(cell * .13f)).background(FolioGlass.raised), contentAlignment = Alignment.Center) {
                    val image = media?.art ?: media?.icon
                    if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(cell * .26f))
                }
                Spacer(Modifier.width(cell * .1f))
                Column(Modifier.weight(1f)) {
                    Text(media?.title ?: stringResource(R.string.not_playing), color = if (media != null) Color.White else FolioGlass.secondary,
                        fontSize = FolioType.FOOTNOTE.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    media?.subtitle?.let { Text(it, color = FolioGlass.secondary, fontSize = FolioType.GROUP_LABEL.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            if (media != null) Box(Modifier.padding(horizontal = cell * .16f)) { MediaScrubber(media, artAccent?.let { Color(vividTint(it.toArgb())) }) } else Spacer(Modifier.height(1.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val t = media?.controller?.transportControls
                val tint = Color.White.copy(alpha = if (t != null) 1f else .35f)
                // Each control draws as small as before and takes a third of the tile's width and at least 48 dp of height (A11Y-1): the glyph is not the only part that answers a tap.
                Box(Modifier.testTag("cc-previous").weight(1f).heightIn(min = FolioTouch.MIN.dp).clip(CircleShape).clickable(t != null) { t?.skipToPrevious() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FastRewind, stringResource(R.string.previous), tint = tint, modifier = Modifier.size(cell * .34f))
                }
                Box(Modifier.testTag("cc-play").weight(1f).heightIn(min = FolioTouch.MIN.dp).clip(CircleShape).clickable(t != null) { if (media?.playing == true) t?.pause() else t?.play() },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(cell * .46f).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Icon(if (media?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (media?.playing == true) R.string.pause else R.string.play),
                            tint = if (t != null) Color.Black else Color.Black.copy(alpha = .35f), modifier = Modifier.size(cell * .26f))
                    }
                }
                Box(Modifier.testTag("cc-next").weight(1f).heightIn(min = FolioTouch.MIN.dp).clip(CircleShape).clickable(t != null) { t?.skipToNext() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FastForward, stringResource(R.string.next), tint = tint, modifier = Modifier.size(cell * .34f))
                }
            }
        }
    }
}

/** The scrub line plus elapsed and remaining times, so the control center shows real progress, not just a bare line. */
@Composable
private fun MediaScrubber(media: IslandActivity.Media, accent: Color?) {
    val (position, duration) = rememberMediaPosition(media)
    if (duration <= 0L) return
    var scrub by remember { mutableStateOf<Float?>(null) }
    val shown = scrub?.let { (it * duration).toLong() } ?: position
    // The line and the times under it are one place to tap or drag, so the touch area is more than the 3 dp the line is drawn with.
    Column(Modifier.padding(top = 3.dp).mediaSeekable(media, duration) { scrub = it }) {
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = .22f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((shown.toFloat() / duration).coerceIn(0f, 1f)).background(accent ?: Color.White))
        }
        Row(Modifier.fillMaxWidth().padding(top = 1.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatMediaTime(shown), color = FolioGlass.secondary, fontSize = FolioType.GROUP_LABEL.sp)
            Text("-" + formatMediaTime(duration - shown), color = FolioGlass.secondary, fontSize = FolioType.GROUP_LABEL.sp)
        }
    }
}

/** Whether the player lets a track be moved to a place ([PlaybackState.ACTION_SEEK_TO]); some, like a live stream, do not. */
internal fun mediaCanSeek(actions: Long?): Boolean = ((actions ?: 0L) and android.media.session.PlaybackState.ACTION_SEEK_TO) != 0L

/** The track position, in milliseconds, a finger at [x] of [width] points to on a line [duration] long; always inside the track. */
internal fun mediaSeekTarget(x: Float, width: Float, duration: Long): Long =
    if (width <= 0f || duration <= 0L) 0L else (duration * (x / width).coerceIn(0f, 1f)).toLong()

/**
 * Lets a finger tap or drag along a progress line to move the track there, when the player allows it. [onScrub] gets the finger's place (0 to 1)
 * while it is down, so the line and times follow it, and null when it lifts, which is when the player is asked to seek. Right to left layouts
 * mirror the line, so the finger's place is mirrored back.
 */
@Composable
private fun Modifier.mediaSeekable(media: IslandActivity.Media, duration: Long, onScrub: (Float?) -> Unit): Modifier {
    if (!mediaCanSeek(runCatching { media.controller.playbackState?.actions }.getOrNull())) return this
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val latestScrub = androidx.compose.runtime.rememberUpdatedState(onScrub)
    fun seek(x: Float, width: Int) {
        val at = if (rtl) width - x else x
        runCatching { media.controller.transportControls.seekTo(mediaSeekTarget(at, width.toFloat(), duration)) }
    }
    return this
        .pointerInput(media, duration, rtl) { detectTapGestures { seek(it.x, size.width) } }
        .pointerInput(media, duration, rtl) {
            var last = 0f
            detectHorizontalDragGestures(
                onDragStart = { last = if (rtl) size.width - it.x else it.x; latestScrub.value((last / size.width).coerceIn(0f, 1f)) },
                onHorizontalDrag = { change, by -> change.consume(); last = (last + (if (rtl) -by else by)).coerceIn(0f, size.width.toFloat()); latestScrub.value(last / size.width) },
                onDragEnd = { latestScrub.value(null); seek(if (rtl) size.width - last else last, size.width) },
                onDragCancel = { latestScrub.value(null) },
            )
        }
}

@Composable
private fun Module(modifier: Modifier, color: Color? = null, content: @Composable BoxScope.() -> Unit) {
    val look = LocalCcLook.current
    Box(modifier.clip(RoundedCornerShape(26.dp)).background(color ?: look.tile)
        .then(if (look == CcLook.LIQUID) Modifier.ccLiquidSheen() else Modifier)
        .border(look.edge, RoundedCornerShape(26.dp)), content = content)
}

/**
 * A tile dips a little under the finger and springs back (McCal 25 Oct 2026, finishing touches): a spring from FolioMotion that follows the finger and
 * can be interrupted, scale and alpha read while drawing, and under Reduce Motion no scale at all, only the dim (DYN-6, DYN-11).
 */
@Composable
private fun Modifier.ccPress(pressed: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    // Liquid Glass swells a little under the finger and stays bright, the way iOS 26's glass answers a touch; the other looks dip and dim.
    val liquid = LocalCcLook.current == CcLook.LIQUID
    val down = if (liquid) CC_LIQUID_PRESS_SCALE else CC_PRESS_SCALE
    // Like iOS: the press goes in quickly and firmly, and the release springs back past rest a touch before it settles.
    val spec = if (pressed) FolioMotion.spring<Float>(FolioMotion.Quick) else FolioMotion.spring<Float>(CC_RELEASE_SPRING)
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed && !reduce) down else 1f, spec, label = "tile press")
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (pressed && !liquid) .88f else 1f, FolioMotion.spring(FolioMotion.Quick), label = "tile press alpha")
    return graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
}

private const val CC_PRESS_SCALE = .94f
private const val CC_LIQUID_PRESS_SCALE = 1.06f
/** The release spring: under-damped, so a tile overshoots its size a little and settles, as iOS's controls do. */
private val CC_RELEASE_SPRING = .5f to 520f

/**
 * The page a swipe along the page strip lands on: a drag of [travel] pixels (down is positive) that is at least [threshold] moves one page, down to
 * the next and up back, and never past either end. Shorter drags stay where they are.
 */
internal fun ccStripSwipeTarget(current: Int, count: Int, travel: Float, threshold: Float): Int = when {
    travel >= threshold -> (current + 1).coerceAtMost(count - 1)
    travel <= -threshold -> (current - 1).coerceAtLeast(0)
    else -> current
}

/** The leaving page thins out as it goes (a quarter of its weight left a whole page away), so a page half-way is still readable. */
internal fun ccPageAlpha(away: Float): Float = 1f - .75f * away.coerceIn(0f, 1f)

/** How far up the panel has to be pulled to close, and how fast a flick (px per second) closes it from less. */
internal const val CC_SWIPE_AWAY_DP = 96f
/** A flick up faster than this closes Control Center, in dp per second (about what 1400 px per second was on the Fold's 2.6 density), so a dense screen needs no lighter a flick. */
internal const val CC_SWIPE_AWAY_FLICK_DP = 530f
private const val CC_PAGE_SHRINK = .05f

@Composable
internal fun RoundToggle(icon: ImageVector, label: String, on: Boolean, accent: Color, size: Dp, onClick: () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val stateText = stringResource(if (on) R.string.state_on else R.string.state_off)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(Modifier.size(size).ccPress(pressed).clip(CircleShape).background(if (on) accent else LocalCcLook.current.toggleOff).ccGlass(CircleShape)
        .clickable(interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current) { haptic.toggle(!on); onClick() }
        .semantics { contentDescription = label; stateDescription = stateText; role = androidx.compose.ui.semantics.Role.Switch },
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * .46f))
    }
}

/** The narrowest grid that has room for the two-icon pill between the edit, close and power buttons (three 48 dp targets, the pill, and a little air). */
private const val CC_SWITCH_PILL_MIN_GRID_DP = 280

/** The height of the row the switch stands in at the top of a panel (the 48 dp touch target of its buttons), kept free where the switch is drawn once above both panels. */
private const val PANEL_SWITCH_ROW_DP = 48

/** The widest the preview pane's Notification Center grows: past it, on a big tablet or a monitor, the list and the pane stop stretching. */
private const val LIST_DETAIL_MAX_DP = 1100

/** The list's share of the width beside the preview pane; the pane takes the rest (the Lab's wide-panels-live split). */
private const val LIST_DETAIL_LIST_SHARE = .42f

/** A window shorter than this keeps the switch inside each panel: the extra row would cost Control Center a page. */
private const val HOIST_SWITCH_MIN_HEIGHT_DP = 480

/** Narrower than that and the header holds only its three buttons and one more: the switch becomes a single round button. */
private const val CC_SWITCH_BUTTON_MIN_GRID_DP = 200

/**
 * Moves between Notification Center and Control Center (FeatureGate.PANEL_SWITCH): two icons in a glass pill, the panel that is open filled. Each is a 48 dp
 * target with its own name for TalkBack; the fill eases in unless Reduce Motion is on, and the icons follow the font size like the other header buttons.
 */
@Composable
internal fun PanelSwitch(current: ShadePanel, onSwitch: (ShadePanel) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    // Where the header has no room for the pill, one round button opens the other panel (its icon says which).
    if (compact) {
        val other = if (current == ShadePanel.NOTIFICATIONS) ShadePanel.QUICK_SETTINGS else ShadePanel.NOTIFICATIONS
        Box(modifier.testTag("panel-switch")) {
            GlassIconButton(if (other == ShadePanel.NOTIFICATIONS) Icons.Rounded.Notifications else Icons.Rounded.Tune,
                stringResource(if (other == ShadePanel.NOTIFICATIONS) R.string.open_notification_center else R.string.open_control_center)) { onSwitch(other) }
        }
        return
    }
    val grow = ccIconScale(LocalDensity.current.fontScale)
    val reduce = LocalReduceMotion.current
    val segments = listOf(
        Triple(ShadePanel.NOTIFICATIONS, Icons.Rounded.Notifications, stringResource(R.string.notification_center)),
        Triple(ShadePanel.QUICK_SETTINGS, Icons.Rounded.Tune, stringResource(R.string.control_center)),
    )
    Row(modifier.clip(CircleShape).background(NotifGlass).padding(horizontal = FolioSpace.TINY.dp).selectableGroup().testTag("panel-switch"), verticalAlignment = Alignment.CenterVertically) {
        segments.forEach { (panel, icon, label) ->
            val on = panel == current
            val fill by androidx.compose.animation.core.animateFloatAsState(if (on) .3f else 0f, if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(220), label = "panel switch fill")
            Box(Modifier.minimumInteractiveComponentSize().selectable(selected = on, role = Role.Tab, onClick = { if (!on) onSwitch(panel) }).semantics { contentDescription = label },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size((34 * grow).dp).clip(CircleShape).background(Color.White.copy(alpha = fill)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = Color.White, modifier = Modifier.size((18 * grow).dp))
                }
            }
        }
    }
}

@Composable
private fun GlassIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    // The drawn circle and its icon follow the font size the person chose (up to a third larger), inside a target that never drops below 48 dp.
    val grow = ccIconScale(LocalDensity.current.fontScale)
    Box(Modifier.minimumInteractiveComponentSize().clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) { Box(Modifier.size((34 * grow).dp).clip(CircleShape).background(NotifGlass), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size((18 * grow).dp))
    } }
}

/** The Notification Center's clock sizes in sp; the system font size grows them only up to the chrome cap (A11Y-13), and they stay on one line. */
internal const val NOTIFICATION_CLOCK_SP = 76
internal const val NOTIFICATION_CLOCK_SMALL_SP = 38

private val NotifGlass = FolioGlass.card
private val AccentBlue = FolioColors.Blue
private val AccentGreen = FolioColors.Green
private val AccentOrange = FolioColors.Orange
private val AccentPurple = FolioColors.Indigo
private val AccentRed = FolioColors.Red

private class DeviceControls(private val context: Context) {
    private val camera = context.getSystemService(CameraManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val torchId = runCatching {
        camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }.getOrNull()

    val hasTorch get() = torchId != null
    var torchOn by mutableStateOf(false); private set
    // Both sliders follow the phone while the panel is up (SystemLevels.kt): the side keys, the system volume panel, a mute,
    // automatic brightness. The volume slider is the music stream. A held slider ignores outside changes until release.
    private val volumeLevel = LiveLevel(0f)
    private val brightnessLevel = LiveLevel(.5f)
    val volume get() = volumeLevel.value
    val brightness get() = brightnessLevel.value
    /** Whether the phone sets the brightness by itself, and whether it says (the setting is missing on some). Follows the system, like the sliders. */
    var brightnessAuto by mutableStateOf(false); private set
    var autoBrightnessKnown by mutableStateOf(false); private set
    private var manualModeSet = false
    private fun applyMode(reading: SystemReading) {
        brightnessAuto = reading.brightnessMode == BrightnessMode.AUTO
        autoBrightnessKnown = reading.brightnessMode != BrightnessMode.UNKNOWN
        // Automatic brightness, or another app, took the mode: the next drag must switch it back to manual.
        manualModeSet = reading.brightnessManual
    }
    var rotationLocked by mutableStateOf(false); private set
    var dndOn by mutableStateOf(false); private set
    var bluetoothOn by mutableStateOf(false); private set
    var powerSaveOn by mutableStateOf(false); private set
    /** Fold Duo: what the direct switches read, so a tile shows the radio itself and not only whether it is connected. */
    var wifiOn by mutableStateOf(false); private set
    var dataOn by mutableStateOf(false); private set
    var locationOn by mutableStateOf(false); private set
    var darkOn by mutableStateOf(false); private set

    /** Reads every switch the direct toggles change, after a switch and whenever Control Center opens. */
    fun readRadios() {
        bluetoothOn = runCatching { context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(bluetoothOn)
        powerSaveOn = runCatching { context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true }.getOrDefault(powerSaveOn)
        wifiOn = runCatching { context.getSystemService(android.net.wifi.WifiManager::class.java)?.isWifiEnabled == true }.getOrDefault(wifiOn)
        dataOn = runCatching { Settings.Global.getInt(context.contentResolver, "mobile_data", 1) == 1 }.getOrDefault(dataOn)
        locationOn = runCatching { context.getSystemService(android.location.LocationManager::class.java)?.isLocationEnabled == true }.getOrDefault(locationOn)
        darkOn = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    /** The ringer (AudioManager.RINGER_MODE_*), the screen timeout in ms (0 when unknown) and Night Light, re-read whenever the volume observers fire. */
    var ringer by mutableStateOf(AudioManager.RINGER_MODE_NORMAL); private set
    var screenTimeoutMs by mutableStateOf(0); private set
    var nightLightOn by mutableStateOf(false); private set

    private fun readValues() {
        ringer = runCatching { audio.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)
        screenTimeoutMs = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrDefault(0)
        nightLightOn = runCatching { Settings.Secure.getInt(context.contentResolver, NIGHT_LIGHT_KEY, 0) == 1 }.getOrDefault(false)
    }

    /** Steps Ring, Vibrate, (Silent where Do Not Disturb access lets Folio set it). False when nothing could be set, so the tile can open the access page. */
    fun cycleRinger(): Boolean {
        val next = ccNextRinger(ringer, notifications.isNotificationPolicyAccessGranted)
        val set = runCatching { audio.ringerMode = next }.isSuccess
        if (set) ringer = runCatching { audio.ringerMode }.getOrDefault(next)
        return set
    }

    /** Steps the screen timeout through [CC_TIMEOUTS]. False when "Modify system settings" has not been granted. */
    fun cycleScreenTimeout(): Boolean {
        if (!Settings.System.canWrite(context)) return false
        val next = ccNextTimeout(screenTimeoutMs)
        val set = runCatching { Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, next) }.isSuccess
        if (set) screenTimeoutMs = next
        return set
    }

    /** Switches Night Light when Folio holds WRITE_SECURE_SETTINGS; false when it does not (the tile then opens Night Light's own page). */
    fun toggleNightLight(): Boolean {
        if (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        val set = runCatching { Settings.Secure.putInt(context.contentResolver, NIGHT_LIGHT_KEY, if (nightLightOn) 0 else 1) }.isSuccess
        if (set) nightLightOn = !nightLightOn
        return set
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchId) {
                val was = torchOn
                torchOn = enabled
                if (enabled != was) IslandEvents.post(IslandEvent.Torch(enabled))
            }
        }
    }

    private val levels = SystemLevels(context) { reading ->
        volumeLevel.fromOutside(reading.volume)
        brightnessLevel.fromOutside(reading.brightness)
        applyMode(reading)
        readValues()
    }

    fun start() {
        runCatching { camera.registerTorchCallback(torchCallback, null) }
        levels.read().let { volumeLevel.fromOutside(it.volume); brightnessLevel.fromOutside(it.brightness); applyMode(it) }
        levels.start()
        rotationLocked = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 0 }.getOrDefault(false)
        dndOn = notifications.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        bluetoothOn = runCatching { context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)
        powerSaveOn = runCatching { context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true }.getOrDefault(false)
        readRadios()
        readValues()
    }

    /** Unregisters everything start() registered: the torch callback and the volume, brightness and screen observers. */
    fun stop() { levels.stop(); runCatching { camera.unregisterTorchCallback(torchCallback) } }

    /** A finger went down on, or came up from, a slider. On release the latest outside change lands, then the real value is read. */
    fun holdVolume(down: Boolean) { if (down) volumeLevel.hold() else { volumeLevel.release(); levels.requestRefresh() } }
    fun holdBrightness(down: Boolean) { if (down) brightnessLevel.hold() else { brightnessLevel.release(); levels.requestRefresh() } }

    /** A stream's volume as 0 to 1 (Ring and Alarm as well as Media, for the volume card). */
    fun streamFraction(stream: Int): Float {
        val max = audio.getStreamMaxVolume(stream); val min = audio.getStreamMinVolume(stream)
        return if (max <= min) 0f else ((audio.getStreamVolume(stream) - min).toFloat() / (max - min)).coerceIn(0f, 1f)
    }

    /** Sets a stream other than Media; Android may refuse Ring while Do Not Disturb is on, which is left as it was. */
    fun setStreamVolume(stream: Int, value: Float) {
        val max = audio.getStreamMaxVolume(stream); val min = audio.getStreamMinVolume(stream)
        runCatching { audio.setStreamVolume(stream, volumeStep(value, min, max), 0) }
    }

    /** Shows Android's own volume panel. */
    fun showVolumePanel() { runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) } }

    fun toggleTorch() { torchId?.let { id -> runCatching { camera.setTorchMode(id, !torchOn) } } }

    fun changeVolume(value: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val min = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeStep(value, min, max), 0); volumeLevel.fromUser(value) }
    }

    /** Returns false when "Modify system settings" hasn't been granted yet. */
    fun changeBrightness(value: Float): Boolean {
        if (!Settings.System.canWrite(context)) return false
        val level = (value * 255).toInt().coerceIn(1, 255)
        if (level == (brightness * 255).toInt()) return true // skip identical writes while dragging
        brightnessLevel.fromUser(value)
        runCatching {
            // Dragging the slider means the person is choosing the level, so Auto goes off (the Auto chip shows it and turns it back on).
            if (!manualModeSet) {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                manualModeSet = true
                brightnessAuto = false
            }
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
        }
        return true
    }

    /** Turns Auto brightness on or off from the chip. Returns false when "Modify system settings" hasn't been granted yet. */
    fun setBrightnessAuto(on: Boolean): Boolean {
        if (!Settings.System.canWrite(context)) return false
        runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            brightnessAuto = on
            manualModeSet = !on
        }
        levels.requestRefresh()
        return true
    }

    fun toggleRotationLock(): Boolean {
        if (!Settings.System.canWrite(context)) return false
        runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotationLocked) 1 else 0)
            rotationLocked = !rotationLocked
        }
        return true
    }

    /** Returns false when Do Not Disturb access hasn't been granted yet. */
    fun toggleDnd(): Boolean {
        if (!notifications.isNotificationPolicyAccessGranted) return false
        notifications.setInterruptionFilter(if (dndOn) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        dndOn = !dndOn
        return true
    }

    fun writeSettingsIntent() = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
}


private fun androidx.compose.ui.hapticfeedback.HapticFeedback.toggle(on: Boolean) = performHapticFeedback(
    if (on) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff)

internal enum class MusicShape { STRIP, CARD, POSTER }

/** Which of the three shapes the Music widget draws at this size (dp). Pure, so the thresholds are tested. */
internal fun musicShape(widthDp: Float, heightDp: Float): MusicShape = when {
    heightDp < 110f -> MusicShape.STRIP
    widthDp >= 160f && heightDp >= 180f -> MusicShape.POSTER
    else -> MusicShape.CARD
}

/**
 * The playing track as a placeable Home widget: a compact Strip at short spans, a big Poster at tall or square
 * ones. One widget that morphs with its size, like the Big Clock, rather than two things to pick between.
 * LW audit 2026-10-02 Style B and C. Hides itself (shows "Nothing Playing") when there is no media session.
 */
@Composable
internal fun MusicWidgetCard(onEdit: () -> Unit) {
    val media = IslandListenerService.media.collectAsStateWithLifecycle().value
    val artAccent = if (LocalTintOptions.current.media) rememberAccent(media?.art) else null
    // Lifted the same way MediaModule's scrubber is: raw album-art colors are often too dark to read as a thin
    // line or a bar of wave bars against the Poster's blurred backdrop.
    val accent = artAccent?.let { Color(vividTint(it.toArgb())) } ?: Color.White
    val notPlayingLabel = stringResource(R.string.not_playing)
    val playingLabel = stringResource(R.string.playing)
    val pausedLabel = stringResource(R.string.paused)
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(FolioRadius.PANEL.dp))
        // Tappable either way: empty, it opens widget options the same as every other built-in widget does when
        // there's nothing to show. It used to do nothing at all when nothing was playing.
        .background(FolioGlass.module).clickable(onClick = onEdit)
        .semantics(mergeDescendants = true) {
            contentDescription = media?.let { "${it.title}${it.subtitle?.let { s -> ", $s" } ?: ""}, ${if (it.playing) playingLabel else pausedLabel}" } ?: notPlayingLabel
        }) {
        // Strip below ~110dp; Poster once there's room for big centered art and a wave; Card in between, the same
        // shape as the Control Center's own now-playing tile. Nothing playing uses the same three shapes, not one small
        // icon floating in whatever space a resized widget happens to have.
        val shape = musicShape(maxWidth.value, maxHeight.value)
        if (media == null) when (shape) {
            MusicShape.STRIP -> EmptyMusicStrip(notPlayingLabel)
            MusicShape.POSTER -> EmptyMusicPoster(notPlayingLabel)
            MusicShape.CARD -> EmptyMusicCard(notPlayingLabel)
        } else when (shape) {
            MusicShape.STRIP -> MusicStrip(media, accent)
            MusicShape.POSTER -> MusicPoster(media, accent)
            MusicShape.CARD -> MusicCard(media, accent)
        }
    }
}

/** Sp to dp at the person's font size and display size, for the Music widget's text rows (see [musicCardPlan]). */
@Composable
private fun rememberSpToDp(): (Float) -> Float {
    val density = LocalDensity.current
    return remember(density) { { sp: Float -> with(density) { sp.sp.toDp().value } } }
}

@Composable
private fun MusicCard(media: IslandActivity.Media, accent: Color) {
    val t = media.controller.transportControls
    val (_, duration) = rememberMediaPosition(media)
    val spToDp = rememberSpToDp()
    BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
        // Same fixed-budget approach as the Poster: the art gets whatever height is left over after everything
        // else, never a weight negotiation that starved it to zero the first time this was tried.
        // The text rows are worked out from their type tokens at the font size in use, so a large font takes its room from the art, then the scrubber and the artist, and never from the title or the controls.
        val plan = musicCardPlan(maxHeight.value, minOf(maxWidth * .3f, 64.dp).value, FolioType.SUBHEAD, FolioType.FOOTNOTE, media.subtitle != null, duration > 0L,
            fixedDp = 8f, controlsDp = FolioTouch.MIN.toFloat(), spToDp = spToDp)
        val art = plan.artDp.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(art).clip(RoundedCornerShape(art * .2f)).background(FolioGlass.raised), contentAlignment = Alignment.Center) {
                    val image = media.art ?: media.icon
                    if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(art * .4f))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(media.title, color = Color.White, fontSize = FolioType.SUBHEAD.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    media.subtitle?.takeIf { plan.subtitle }?.let { Text(it, color = FolioGlass.secondary, fontSize = FolioType.FOOTNOTE.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            if (plan.scrubber) MediaScrubber(media, accent)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                // Each control is a 48 dp touch box (A11Y-1) around its glyph, so the small glyphs are not the only tappable part.
                Box(Modifier.size(FolioTouch.MIN.dp).clip(CircleShape).clickable { t.skipToPrevious() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FastRewind, stringResource(R.string.previous), tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Box(Modifier.size(FolioTouch.MIN.dp).clip(CircleShape).clickable { if (media.playing) t.pause() else t.play() }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Icon(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (media.playing) R.string.pause else R.string.play),
                            tint = Color.Black, modifier = Modifier.size(18.dp))
                    }
                }
                Box(Modifier.size(FolioTouch.MIN.dp).clip(CircleShape).clickable { t.skipToNext() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FastForward, stringResource(R.string.next), tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun MusicStrip(media: IslandActivity.Media, accent: Color) {
    val t = media.controller.transportControls
    val (position, duration) = rememberMediaPosition(media)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A narrow Strip (a cover screen, a split window) keeps its title: the next button goes first, then the art (see musicStripPlan).
        val plan = musicStripPlan(maxWidth.value)
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (plan.art) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp)).background(FolioGlass.raised), contentAlignment = Alignment.Center) {
                    val image = media.art ?: media.icon
                    if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(media.title, color = Color.White, fontSize = FolioType.SUBHEAD.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                media.subtitle?.let { Text(it, color = FolioGlass.secondary, fontSize = FolioType.GROUP_LABEL.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Box(Modifier.size(FolioTouch.MIN.dp).clip(CircleShape).clickable { if (media.playing) t.pause() else t.play() }, contentAlignment = Alignment.Center) {
                Icon(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (media.playing) R.string.pause else R.string.play),
                    tint = Color.White, modifier = Modifier.size(28.dp))
            }
            if (plan.next) Box(Modifier.size(FolioTouch.MIN.dp).clip(CircleShape).clickable { t.skipToNext() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.FastForward, stringResource(R.string.next), tint = Color.White.copy(alpha = .85f), modifier = Modifier.size(22.dp))
            }
        }
        if (duration > 0L) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f)).background(accent))
        }
    }
}

@Composable
private fun MusicPoster(media: IslandActivity.Media, accent: Color) {
    val t = media.controller.transportControls
    val (position, duration) = rememberMediaPosition(media)
    val reduceMotion = LocalReduceMotion.current
    val image = media.art ?: media.icon
    // Built once: the graphics layer block runs on every draw, and a blur effect is not free to make.
    val backdropBlur = remember { android.graphics.RenderEffect.createBlurEffect(60f, 60f, android.graphics.Shader.TileMode.CLAMP).asComposeRenderEffect() }
    val spToDp = rememberSpToDp()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize()
            .graphicsLayer { renderEffect = backdropBlur; alpha = .55f }
            .background(Color.Black), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .3f)))
        // Everything but the art has a fixed height, so the art gets whatever is left over (never a weight
        // negotiation, which can starve it to zero when the rest of the card already fills the box). The wave
        // only shows once there is enough left over for a worthwhile art size with it still on screen.
        val plan = musicCardPlan(maxHeight.value, Float.MAX_VALUE, FolioType.BODY, FolioType.FOOTNOTE, media.subtitle != null, duration > 0L,
            fixedDp = 8f + 8f + 28f, controlsDp = 52f, spToDp = spToDp)
        val art = plan.artDp.dp
        val showWave = art - 26.dp >= 56.dp
        val artSize = (if (showWave) art - 26.dp else art).coerceIn(32.dp, maxOf(32.dp, minOf(maxWidth * .6f, 120.dp)))
        Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(artSize).clip(RoundedCornerShape(artSize * .12f)).background(FolioGlass.raised).shadow(8.dp, RoundedCornerShape(artSize * .12f)), contentAlignment = Alignment.Center) {
                if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(artSize * .36f))
            }
            Spacer(Modifier.height(8.dp))
            Text(media.title, color = Color.White, fontSize = FolioType.BODY.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            media.subtitle?.takeIf { plan.subtitle }?.let { Text(it, color = Color.White.copy(alpha = .72f), fontSize = FolioType.FOOTNOTE.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            if (showWave) MusicWave(media.playing && !reduceMotion, accent)
            var scrub by remember { mutableStateOf<Float?>(null) }
            val shown = scrub?.let { (it * duration).toLong() } ?: position
            if (plan.scrubber) Column(Modifier.fillMaxWidth(.84f).padding(top = 4.dp).mediaSeekable(media, duration) { scrub = it }) {
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = .22f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((shown.toFloat() / duration).coerceIn(0f, 1f)).background(Color.White))
                }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatMediaTime(shown), color = Color.White.copy(alpha = .72f), fontSize = FolioType.GROUP_LABEL.sp)
                    Text("-" + formatMediaTime(duration - shown), color = Color.White.copy(alpha = .72f), fontSize = FolioType.GROUP_LABEL.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            // The Poster has room to spare, so previous and next get a real 48 dp touch box (A11Y-1) around their
            // smaller glyph, instead of the glyph itself being the only tappable area.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(FolioTouch.MIN.dp).clip(CircleShape).clickable { t.skipToPrevious() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FastRewind, stringResource(R.string.previous), tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White).clickable { if (media.playing) t.pause() else t.play() }, contentAlignment = Alignment.Center) {
                    Icon(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (media.playing) R.string.pause else R.string.play),
                        tint = Color.Black, modifier = Modifier.size(26.dp))
                }
                Box(Modifier.size(FolioTouch.MIN.dp).clip(CircleShape).clickable { t.skipToNext() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FastForward, stringResource(R.string.next), tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

/** Nothing playing, at Strip size: the same icon box and row [MusicStrip] uses, just without a title or controls. */
@Composable
private fun EmptyMusicStrip(label: String) {
    Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp)).background(FolioGlass.raised), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(label, color = FolioGlass.secondary, fontSize = FolioType.SUBHEAD.sp)
    }
}

/** Nothing playing, at Card size: the same art box and title row [MusicCard] uses, just without a subtitle, scrubber or transport. */
@Composable
private fun EmptyMusicCard(label: String) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
        val art = (maxHeight * .5f).coerceIn(32.dp, maxOf(32.dp, minOf(maxWidth * .3f, 64.dp)))
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(art).clip(RoundedCornerShape(art * .2f)).background(FolioGlass.raised), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(art * .4f))
            }
            Spacer(Modifier.width(10.dp))
            Text(label, color = FolioGlass.secondary, fontSize = FolioType.SUBHEAD.sp)
        }
    }
}

/** Nothing playing, at Poster size: the same centered art square [MusicPoster] uses, just without a wave, scrubber or transport. */
@Composable
private fun EmptyMusicPoster(label: String) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
        val artSize = (minOf(maxWidth, maxHeight) * .32f).coerceIn(40.dp, 96.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(artSize).clip(RoundedCornerShape(artSize * .12f)).background(FolioGlass.raised), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, tint = FolioGlass.secondary, modifier = Modifier.size(artSize * .4f))
            }
            Spacer(Modifier.height(10.dp))
            Text(label, color = FolioGlass.secondary, fontSize = FolioType.BODY.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * A decorative wave: it moves with play and pause, not the audio, since reading the mic would need RECORD_AUDIO.
 * Freezes on Reduce Motion or while paused, per LW's always-on and motion rules.
 */
@Composable
private fun MusicWave(animate: Boolean, accent: Color) {
    val bars = remember { List(24) { i -> (.3 + .7 * kotlin.math.abs(kotlin.math.sin(i * .7)) * kotlin.math.abs(kotlin.math.cos(i * .23))).toFloat() } }
    // Nothing runs while it is still (paused, or Reduce Motion): no transition is created, so no frames are spent on it.
    val phase = if (animate) rememberInfiniteTransition(label = "music wave")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "phase").value else 0f
    Row(Modifier.fillMaxWidth(.7f).height(22.dp).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEachIndexed { i, base ->
            val wobble = if (animate) (kotlin.math.sin((phase * 2 * Math.PI).toFloat() + i).let { (it + 1f) / 2f }) else 0f
            val h = (base * .6f + wobble * .4f).coerceIn(.12f, 1f)
            Box(Modifier.weight(1f).fillMaxHeight(h).clip(CircleShape).background(accent))
        }
    }
}

/** How far a drag has to take a Control Center page (as a fraction of its height) before letting go turns it. */
private const val CC_PAGE_TURN = .12f

/** How much Control Center's header and strip icons grow with the font size: never smaller than drawn, never past a third larger, so they stay inside their 48 dp targets. */
internal fun ccIconScale(fontScale: Float): Float = fontScale.coerceIn(1f, 4f / 3f)

/** The settings a Control Center tile names; with Android's Control Center (Fold Duo) a tap opens its system panel. */
private enum class DirectSwitch { BLUETOOTH, WIFI, MOBILE_DATA, AIRPLANE, LOCATION, LOW_POWER, DARK_MODE }
