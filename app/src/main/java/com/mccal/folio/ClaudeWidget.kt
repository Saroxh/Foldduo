package com.mccal.folio

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

/** Fold Duo's Claude widget, laid out like Claude's iOS widget: a Chat pill over Camera and Voice buttons. */
const val CLAUDE_WIDGET = -14

/** Opens Claude at what a button of its widget names: its own app shortcut for it when Claude offers one, else the app itself. */
internal object ClaudeWidgetActions {
    const val PACKAGE = "com.anthropic.claude"

    enum class Kind(val words: List<String>) {
        CHAT(listOf("new chat", "chat")),
        CAMERA(listOf("camera", "photo", "picture", "image")),
        VOICE(listOf("voice", "talk", "speak", "dictat")),
    }

    fun installed(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    /**
     * Fold Duo: Spotlight's "Ask Claude". The words go to the Claude app as shared text, which starts a chat with them;
     * without the app, claude.ai opens a new chat with them in the browser.
     */
    fun ask(context: Context, text: String) {
        val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").setPackage(PACKAGE)
            .putExtra(android.content.Intent.EXTRA_TEXT, text).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        if (installed(context) && runCatching { context.startActivity(share) }.isSuccess) return
        runCatching {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://claude.ai/new?q=" + android.net.Uri.encode(text))).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun open(context: Context, kind: Kind) {
        shortcut(context, kind)?.let { info ->
            val started = runCatching { context.getSystemService(LauncherApps::class.java).startShortcut(info, null, null) }.isSuccess
            if (started) return
        }
        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return
        runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun shortcut(context: Context, kind: Kind): ShortcutInfo? = runCatching {
        val apps = context.getSystemService(LauncherApps::class.java)
        if (!apps.hasShortcutHostPermission()) return@runCatching null
        val query = LauncherApps.ShortcutQuery().setPackage(PACKAGE)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC)
        val shortcuts = apps.getShortcuts(query, Process.myUserHandle()).orEmpty().filter { it.isEnabled }
        kind.words.firstNotNullOfOrNull { word ->
            shortcuts.firstOrNull { s -> listOfNotNull(s.shortLabel, s.longLabel).any { it.toString().lowercase().contains(word) } }
        }
    }.getOrNull()
}

/**
 * The Claude widget: the same dark glass card as Home's other widgets, a Chat pill with Claude's icon on top and two round
 * buttons, Camera and Voice, under it. While Home is being edited every tap does [onEdit] instead.
 */
@Composable
internal fun ClaudeWidgetCard(live: Boolean, onEdit: () -> Unit) {
    val context = LocalContext.current
    val edit = LocalHomeEdit.current
    val ink = LocalHomeInk.current
    val icon = remember { runCatching { context.packageManager.getApplicationIcon(ClaudeWidgetActions.PACKAGE).toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    fun run(kind: ClaudeWidgetActions.Kind) { if (live && !edit.active) ClaudeWidgetActions.open(context, kind) else onEdit() }
    val chat = stringResource(R.string.claude_widget_chat)
    val camera = stringResource(R.string.claude_widget_camera)
    val voice = stringResource(R.string.claude_widget_voice)
    GlassCard(onClick = { run(ClaudeWidgetActions.Kind.CHAT) }, contentPadding = PaddingValues(14.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().weight(1f).clip(CircleShape).background(Color.White.copy(alpha = .08f))
                .border(1.dp, Color.White.copy(alpha = .22f), CircleShape)
                .clickable(role = Role.Button, onClickLabel = chat) { run(ClaudeWidgetActions.Kind.CHAT) }
                .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) Image(icon, null, Modifier.size(26.dp).clip(CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(chat, color = ink.primary, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth().weight(1.25f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((kind, label) in listOf(ClaudeWidgetActions.Kind.CAMERA to camera, ClaudeWidgetActions.Kind.VOICE to voice)) {
                    Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = .10f))
                        .clickable(role = Role.Button, onClickLabel = label) { run(kind) }, contentAlignment = Alignment.Center) {
                        Icon(if (kind == ClaudeWidgetActions.Kind.CAMERA) Icons.Rounded.PhotoCamera else Icons.Rounded.GraphicEq, label,
                            tint = ink.primary.copy(alpha = .85f), modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}
