package com.mccal.folio

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.provider.AlarmClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Fold Duo's Shortcuts widget: one-tap actions on Home, like iOS's Shortcuts widget. */
const val SHORTCUTS_WIDGET = -16

/** One tile of the Shortcuts widget. */
private class ShortcutTile(val key: String, val label: String, val icon: ImageVector?, val picture: android.graphics.Bitmap?, val on: Boolean,
    val onColor: Color, val run: () -> Unit)

/**
 * Fold Duo: the Shortcuts widget. Four tiles at 2 × 2, eight when as wide as the page: the flashlight, the Work Focus, a
 * 25-minute Pomodoro timer (Android's clock runs it, so it shows on the island), your app pairs, then the Internet panel,
 * the alarms and locking the screen (with Fold Duo's accessibility service on). Tiles that switch something light up while on.
 */
@Composable
internal fun ShortcutsWidgetCard(live: Boolean, onEdit: () -> Unit) {
    val context = LocalContext.current
    val edit = LocalHomeEdit.current
    val ink = LocalHomeInk.current.primary
    val activity = remember(context) { context.findMainActivity() }
    val state = activity?.launcherModel?.state?.collectAsState()?.value
    val torch = rememberTorch(context)
    val pairs = state?.apps.orEmpty().filter { it.isPair }
    val workFocus = state?.focusModes?.firstOrNull { it.id == "work" }
    val tiles = buildList {
        if (torch.available) add(ShortcutTile("torch", stringResource(R.string.flashlight), Icons.Rounded.FlashlightOn, null, torch.on, Color(0xFFFFD60A)) { torch.toggle() })
        if (state != null && activity != null && workFocus != null) add(ShortcutTile("focus", workFocus.name, Icons.Rounded.WorkOutline, null, state.activeFocus == "work", Color(workFocus.color)) {
            activity.launcherModel.setFocus(if (state.activeFocus == "work") null else "work")
        })
        add(ShortcutTile("pomodoro", stringResource(R.string.shortcut_pomodoro), Icons.Rounded.Timer, null, false, Color(0xFFFF9F0A)) {
            runCatching {
                context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, 25 * 60)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, context.getString(R.string.shortcut_pomodoro)).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        })
        pairs.take(2).forEach { pair -> add(ShortcutTile("pair:${pair.id}", pair.label, null, pair.icon, false, Color.White) { activity?.launchFromWidget(pair) }) }
        add(ShortcutTile("internet", stringResource(R.string.shortcut_internet), Icons.Rounded.Wifi, null, false, Color.White) {
            runCatching { context.startActivity(Intent(android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
        add(ShortcutTile("alarms", stringResource(R.string.shortcut_alarms), Icons.Rounded.Alarm, null, false, Color.White) {
            runCatching { context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
        if (SystemShadeAccessibilityService.isConnected()) add(ShortcutTile("lock", stringResource(R.string.shortcut_lock), Icons.Rounded.Lock, null, false, Color.White) {
            SystemShadeAccessibilityService.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        })
    }
    GlassCard(onClick = onEdit, contentPadding = PaddingValues(10.dp), modifier = Modifier.testTag("shortcuts-widget")) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight * 1.4f
            val shown = tiles.take(if (wide) 8 else 4)
            val columns = if (wide) 4 else 2
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { tile ->
                            ShortcutTileView(tile, ink, Modifier.weight(1f).fillMaxHeight()) { if (!live || edit.active) onEdit() else tile.run() }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                repeat(2 - (shown.size + columns - 1) / columns) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShortcutTileView(tile: ShortcutTile, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val content = if (tile.on) Color.Black else ink
    Column(modifier.clip(shape).background(if (tile.on) tile.onColor else Color.White.copy(alpha = .14f))
        .clickable(onClickLabel = tile.label, onClick = onClick).padding(8.dp).testTag("shortcut-${tile.key}"),
        verticalArrangement = Arrangement.SpaceBetween) {
        if (tile.picture != null) Image(tile.picture.asImageBitmap(), null, Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)))
        else if (tile.icon != null) Icon(tile.icon, null, tint = content, modifier = Modifier.size(22.dp))
        Text(tile.label, color = content, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The flashlight: whether the phone has one, whether it's on (kept in step with Quick Settings), and switching it. */
private class TorchState(val available: Boolean, val on: Boolean, val toggle: () -> Unit)

@Composable
private fun rememberTorch(context: Context): TorchState {
    val camera = remember(context) { context.getSystemService(CameraManager::class.java) }
    val id = remember(camera) {
        runCatching { camera?.cameraIdList?.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrNull()
    }
    var on by remember { mutableStateOf(false) }
    DisposableEffect(camera, id) {
        if (camera == null || id == null) return@DisposableEffect onDispose {}
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) on = enabled }
        }
        runCatching { camera.registerTorchCallback(callback, android.os.Handler(android.os.Looper.getMainLooper())) }
        onDispose { runCatching { camera.unregisterTorchCallback(callback) } }
    }
    return TorchState(id != null, on) { if (id != null) runCatching { camera?.setTorchMode(id, !on) } }
}
