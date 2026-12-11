package com.mccal.folio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Fold Duo: Settings › Shortcuts. Which tiles the Shortcuts widget holds and in which order: the first four show at 2 × 2,
 * all eight when the widget is as wide as the page. Shown tiles can be moved up or down or taken out; the rest are below,
 * to add. App pairs are offered as tiles too.
 */
@Composable
internal fun ShortcutsPage(state: LauncherState, model: LauncherModel) {
    val pairs = state.apps.filter { it.isPair }
    val shown = shortcutTilesFor(state.shortcutTiles, pairs)
    val rest = shortcutChoices(pairs).filterNot { it in shown }
    fun name(key: String): String = if (key.startsWith("pair:")) pairs.firstOrNull { "pair:${it.id}" == key }?.label.orEmpty() else ""
    CardNote(stringResource(R.string.shortcuts_note))
    SettingsCard(stringResource(R.string.shortcuts_shown)) {
        shown.forEachIndexed { index, key ->
            if (index > 0) MenuDivider()
            val label = name(key).ifEmpty { ShortcutKind.of(key)?.label?.let { stringResource(it) } ?: key }
            ShortcutRow(label, index < SHORTCUT_TILES_SMALL, "shortcut-row-$key") {
                IconButtonSmall(Icons.Rounded.ArrowUpward, stringResource(R.string.move_up), index > 0, "shortcut-up-$key") {
                    model.setShortcutTiles(shown.toMutableList().also { it.add(index - 1, it.removeAt(index)) })
                }
                IconButtonSmall(Icons.Rounded.ArrowDownward, stringResource(R.string.move_down), index < shown.size - 1, "shortcut-down-$key") {
                    model.setShortcutTiles(shown.toMutableList().also { it.add(index + 1, it.removeAt(index)) })
                }
                IconButtonSmall(Icons.Rounded.RemoveCircle, stringResource(R.string.remove), shown.size > 1, "shortcut-remove-$key", Color(0xFFFF453A)) {
                    model.setShortcutTiles(shown - key)
                }
            }
        }
    }
    if (rest.isNotEmpty()) SettingsCard(stringResource(R.string.shortcuts_more)) {
        rest.forEachIndexed { index, key ->
            if (index > 0) MenuDivider()
            val label = name(key).ifEmpty { ShortcutKind.of(key)?.label?.let { stringResource(it) } ?: key }
            ShortcutRow(label, false, "shortcut-add-row-$key") {
                IconButtonSmall(Icons.Rounded.AddCircle, stringResource(R.string.shortcut_add), true, "shortcut-add-$key", Color(0xFF30D158)) {
                    model.setShortcutTiles(shown + key)
                }
            }
        }
    }
    SheetGroup {
        IosActionRow(stringResource(R.string.shortcuts_reset), "shortcuts-reset") { model.setShortcutTiles(emptyList()) }
    }
}

/** How many of the Shortcuts widget's tiles show at its smallest size (2 × 2); the rest need the full width. */
private const val SHORTCUT_TILES_SMALL = 4

@Composable
private fun ShortcutRow(label: String, small: Boolean, tag: String, buttons: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.TINY.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = FolioType.BODY.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        // The first four are the ones a small widget has room for, so the rest are marked as needing the wide one.
        if (!small) Text(stringResource(R.string.shortcuts_wide_only), color = Color.White.copy(alpha = .45f), fontSize = FolioType.FOOTNOTE.sp,
            modifier = Modifier.padding(end = FolioSpace.SMALL.dp))
        buttons()
    }
}

@Composable
private fun IconButtonSmall(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, tag: String,
    tint: Color = Color.White.copy(alpha = .75f), onClick: () -> Unit) {
    Icon(icon, label, tint = if (enabled) tint else Color.White.copy(alpha = .2f),
        modifier = Modifier.padding(start = FolioSpace.SMALL.dp).size(28.dp)
            .clickable(enabled = enabled, onClickLabel = label, onClick = onClick).testTag(tag))
}

/**
 * Fold Duo: Settings › General › Island Diagnostics. What the island is reading right now: the activity it picked, the
 * music and timer it found beside it, and every ongoing notification with what Fold Duo made of it. It is how to tell
 * why the island shows what it shows — an app whose notification Fold Duo reads as the wrong kind, say.
 */
@Composable
internal fun IslandDiagnosticsPage() {
    val context = LocalContext.current
    val connected by IslandListenerService.connected.collectAsStateWithLifecycle()
    val activity by IslandListenerService.activity.collectAsStateWithLifecycle()
    val media by IslandListenerService.media.collectAsStateWithLifecycle()
    val timer by IslandListenerService.timer.collectAsStateWithLifecycle()
    val notifications by IslandListenerService.notifications.collectAsStateWithLifecycle()
    CardNote(stringResource(R.string.island_diagnostics_note))
    SettingsCard(stringResource(R.string.island_diagnostics_now)) {
        DiagnosticRow(stringResource(R.string.notification_access), stringResource(if (connected) R.string.state_on else R.string.state_off))
        MenuDivider()
        DiagnosticRow(stringResource(R.string.island_diagnostics_showing), activity?.let { describeActivity(context, it) } ?: stringResource(R.string.none))
        MenuDivider()
        DiagnosticRow(stringResource(R.string.music), media?.let { describeActivity(context, it) } ?: stringResource(R.string.none))
        MenuDivider()
        DiagnosticRow(stringResource(R.string.timer), timer?.let { describeActivity(context, it) } ?: stringResource(R.string.none))
    }
    val ongoing = notifications.filter { it.ongoing }
    SettingsCard(stringResource(R.string.island_diagnostics_ongoing)) {
        if (ongoing.isEmpty()) DiagnosticRow(stringResource(R.string.none), "")
        ongoing.forEachIndexed { index, note ->
            if (index > 0) MenuDivider()
            DiagnosticRow(note.appLabel, listOfNotNull(note.title, note.text).joinToString(" · ").ifEmpty { note.packageName })
        }
    }
}

/** One line of the diagnostics page: what it is on the left, what Fold Duo sees on the right. */
@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.TINY.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = FolioType.BODY.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color.White.copy(alpha = .55f), fontSize = FolioType.FOOTNOTE.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1.3f))
    }
}

/** An activity as the diagnostics page shows it: what Fold Duo read it as, then its app and its title. */
private fun describeActivity(context: android.content.Context, live: IslandActivity): String {
    val kind = when (live) {
        is IslandActivity.Call -> context.getString(R.string.island_call)
        is IslandActivity.Media -> context.getString(R.string.music)
        is IslandActivity.Timer -> context.getString(if (live.paused) R.string.paused else R.string.timer)
        is IslandActivity.Navigation -> context.getString(R.string.island_navigating)
        else -> context.getString(R.string.island_diagnostics_progress)
    }
    return "$kind · ${live.title} · ${live.packageName}"
}
