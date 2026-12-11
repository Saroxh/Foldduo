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
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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

/**
 * Fold Duo: a kind of tile the Shortcuts widget can hold. [key] is what is saved (an app pair's is "pair:<id>"), and the
 * rest is how the tile is drawn. The user picks which of these show, and in which order (Settings › Shortcuts).
 */
internal enum class ShortcutKind(val key: String, @androidx.annotation.StringRes val label: Int, val icon: ImageVector) {
    TORCH("torch", R.string.flashlight, Icons.Rounded.FlashlightOn),
    FOCUS("focus", R.string.focus, Icons.Rounded.WorkOutline),
    POMODORO("pomodoro", R.string.shortcut_pomodoro, Icons.Rounded.Timer),
    INTERNET("internet", R.string.shortcut_internet, Icons.Rounded.Wifi),
    BLUETOOTH("bluetooth", R.string.bluetooth, Icons.Rounded.Bluetooth),
    ALARMS("alarms", R.string.shortcut_alarms, Icons.Rounded.Alarm),
    DO_NOT_DISTURB("dnd", R.string.do_not_disturb, Icons.Rounded.DoNotDisturbOn),
    ROTATION("rotation", R.string.shortcut_rotation, Icons.Rounded.ScreenRotation),
    CAMERA("camera", R.string.camera, Icons.Rounded.PhotoCamera),
    LOCK("lock", R.string.shortcut_lock, Icons.Rounded.Lock);

    companion object {
        fun of(key: String): ShortcutKind? = entries.firstOrNull { it.key == key }
    }
}

/** What the Shortcuts widget holds until the user picks: the ones most reached for. */
internal val SHORTCUT_TILES_DEFAULT = listOf(ShortcutKind.TORCH.key, ShortcutKind.FOCUS.key, ShortcutKind.POMODORO.key, ShortcutKind.INTERNET.key,
    ShortcutKind.ALARMS.key, ShortcutKind.DO_NOT_DISTURB.key, ShortcutKind.CAMERA.key, ShortcutKind.LOCK.key)

/** Every tile that can be picked: the kinds above, then one for each app pair. */
internal fun shortcutChoices(pairs: List<AppEntry>): List<String> = ShortcutKind.entries.map { it.key } + pairs.map { "pair:${it.id}" }

/** The tiles to draw: the ones picked, dropping any whose app pair is gone, else the default set. */
internal fun shortcutTilesFor(picked: List<String>, pairs: List<AppEntry>): List<String> {
    val available = shortcutChoices(pairs).toSet()
    return picked.filter { it in available }.ifEmpty { SHORTCUT_TILES_DEFAULT }
}

/** One tile as drawn: its label, what it shows, whether it is switched on, and what a tap does. */
private class ShortcutTile(val key: String, val label: String, val icon: ImageVector?, val picture: android.graphics.Bitmap?, val on: Boolean,
    val onColor: Color, val run: () -> Unit)

/**
 * Fold Duo: the Shortcuts widget. Four tiles at 2 × 2, eight when as wide as the page, picked and ordered in Settings ›
 * Home Screen & Dock › Shortcuts (a tap on the widget in edit mode opens that page). Tiles that switch something — the
 * flashlight, a Focus, Do Not Disturb, auto-rotate — light up while they are on.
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
    val notifications = remember(context) { context.getSystemService(android.app.NotificationManager::class.java) }
    val resolver = context.contentResolver
    val tiles = shortcutTilesFor(state?.shortcutTiles.orEmpty(), pairs).mapNotNull { key ->
        if (key.startsWith("pair:")) {
            val pair = pairs.firstOrNull { "pair:${it.id}" == key } ?: return@mapNotNull null
            return@mapNotNull ShortcutTile(key, pair.label, null, pair.icon, false, Color.White) { activity?.launchFromWidget(pair) }
        }
        val kind = ShortcutKind.of(key) ?: return@mapNotNull null
        val label = stringResource(kind.label)
        when (kind) {
            ShortcutKind.TORCH -> if (!torch.available) null else ShortcutTile(key, label, kind.icon, null, torch.on, Color(0xFFFFD60A)) { torch.toggle() }
            ShortcutKind.FOCUS -> {
                val focus = state?.focusModes?.firstOrNull { it.id == "work" } ?: state?.focusModes?.firstOrNull()
                if (focus == null || state == null || activity == null) null
                else ShortcutTile(key, focus.name, kind.icon, null, state.activeFocus == focus.id, Color(focus.color)) {
                    activity.launcherModel.setFocus(if (state.activeFocus == focus.id) null else focus.id)
                }
            }
            ShortcutKind.POMODORO -> ShortcutTile(key, label, kind.icon, null, false, Color(0xFFFF9F0A)) {
                runCatching {
                    context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, 25 * 60)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, label).putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            ShortcutKind.INTERNET -> ShortcutTile(key, label, kind.icon, null, false, Color.White) {
                runCatching { context.startActivity(Intent(android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            ShortcutKind.BLUETOOTH -> ShortcutTile(key, label, kind.icon, null, false, Color.White) {
                runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            ShortcutKind.ALARMS -> ShortcutTile(key, label, kind.icon, null, false, Color.White) {
                runCatching { context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            // Android lets only an app with Do Not Disturb access switch it, so the first tap opens that setting.
            ShortcutKind.DO_NOT_DISTURB -> {
                val filter = notifications?.currentInterruptionFilter ?: android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                ShortcutTile(key, label, kind.icon, null, filter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL, Color(0xFF5E5CE6)) {
                    if (notifications?.isNotificationPolicyAccessGranted == true) runCatching {
                        notifications.setInterruptionFilter(if (filter == android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
                            android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY else android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
                    } else runCatching {
                        context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            // Auto-rotate is a system setting, so the first tap opens Modify System Settings.
            ShortcutKind.ROTATION -> {
                val auto = runCatching { android.provider.Settings.System.getInt(resolver, android.provider.Settings.System.ACCELEROMETER_ROTATION) == 1 }.getOrDefault(false)
                ShortcutTile(key, label, kind.icon, null, auto, Color(0xFF0A84FF)) {
                    if (android.provider.Settings.System.canWrite(context)) runCatching {
                        android.provider.Settings.System.putInt(resolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, if (auto) 0 else 1)
                    } else runCatching {
                        context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            ShortcutKind.CAMERA -> ShortcutTile(key, label, kind.icon, null, false, Color.White) {
                runCatching { context.startActivity(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            ShortcutKind.LOCK -> if (!SystemShadeAccessibilityService.isConnected()) null
                else ShortcutTile(key, label, kind.icon, null, false, Color.White) {
                    SystemShadeAccessibilityService.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                }
        }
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
