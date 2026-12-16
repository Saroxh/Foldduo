package com.mccal.folio

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A notification as shown in Folio's Notification Center. */
data class NotificationItem(val key: String, val packageName: String, val appLabel: String, val icon: Bitmap?,
    val title: String?, val text: String?, val postTime: Long, val clearable: Boolean,
    val contentIntent: android.app.PendingIntent?,
    /** Messaging notifications: whether quick reply / mark-as-read are offered by the app. */
    val canReply: Boolean = false, val canMarkRead: Boolean = false, val channelId: String? = null,
    /** From Android's ranking, for sections: how loud the channel is ([IMPORTANCE_UNKNOWN] when not ranked), and the flags below. */
    val importance: Int = IMPORTANCE_UNKNOWN, val conversation: Boolean = false, val ongoing: Boolean = false, val urgent: Boolean = false,
    /** For StandBy 2 notification dots and glow: accent color, lock-screen visibility, badge allowance, and DND/visual suppression. */
    val color: Int? = null, val visibility: Int = Notification.VISIBILITY_PUBLIC, val canShowBadge: Boolean = true, val silenced: Boolean = false,
    /** The profile it was posted for, null for the one Folio runs in: a Dual Messenger copy has the same package name as the original. */
    val user: android.os.UserHandle? = null,
    /** For badge numbers (see [UnreadCount]): a count Folio can trust for this notification alone, 0 when it cannot tell. Never message text. */
    val unread: Int = 0,
    /** Its group, and the count its group summary gives (a summary is never listed here), 0 when the summary has none. */
    val group: String? = null, val groupUnread: Int = 0)

/** A messaging app's notification channel and whether Android pops it up itself (importance HIGH or above). */
data class MessageChannel(val packageName: String, val appLabel: String, val channelId: String, val channelName: String?, val importance: Int,
    /** False for other apps' notification channels (Brief pop-ups › Other Notifications). */
    val isMessage: Boolean = true) {
    val popsUp get() = importance >= android.app.NotificationManager.IMPORTANCE_HIGH
    fun settingsIntent(): Intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** What the side-rail island shows: now playing wins over ongoing progress. */
sealed interface IslandActivity {
    val packageName: String
    val title: String
    val icon: Bitmap?

    data class Media(override val packageName: String, override val title: String, val subtitle: String?,
        override val icon: Bitmap?, val playing: Boolean, val token: android.media.session.MediaSession.Token,
        /** Album art (scaled down), when the app provides it. */
        val art: Bitmap? = null,
        val canSkipPrevious: Boolean = true,
        val canSkipNext: Boolean = true,
        val durationMs: Long = 0L,
        val positionMs: Long = 0L) : IslandActivity {
        /** Excluded from equality: a fresh controller object per query must not look like a change. */
        lateinit var controller: MediaController; internal set
    }

    data class Progress(override val packageName: String, override val title: String, val subtitle: String?,
        override val icon: Bitmap?, val fraction: Float?, val key: String) : IslandActivity

    /** Ongoing phone or VoIP call; [since] is when it started (for the running timer). */
    data class Call(override val packageName: String, override val title: String, override val icon: Bitmap?,
        val since: Long?, val key: String,
        /** Ringing (not yet answered). */
        val incoming: Boolean = false,
        /** Caller photo from the call notification, when the app provides one. */
        val avatar: Bitmap? = null,
        val canAnswer: Boolean = false, val canDecline: Boolean = false, val canHangUp: Boolean = false,
        val canMute: Boolean = false, val canSpeaker: Boolean = false) : IslandActivity

    /** Countdown timer or stopwatch from a chronometer notification. [base] is wall-clock millis. */
    data class Timer(override val packageName: String, override val title: String, override val icon: Bitmap?,
        val base: Long, val countDown: Boolean, val key: String,
        /** Fold Duo: the notification's own buttons (pause, resume, cancel, lap, +1 min), for the island's timer card. */
        val actions: List<IslandButton> = emptyList(),
        /** Fold Duo: a paused timer or stopwatch: its notification stops counting and shows the time left as text ([text]). */
        val paused: Boolean = false, val text: String? = null) : IslandActivity

    /**
     * Turn-by-turn navigation, or a trip under way in a transit or ride app (Fold Duo). [maneuver] is the picture the app
     * puts in its notification: Google Maps' turn arrow, a line's badge in Transit. [eta] is its small line (arrival time).
     */
    data class Navigation(override val packageName: String, override val title: String, val subtitle: String?,
        override val icon: Bitmap?, val key: String, val maneuver: Bitmap? = null, val eta: String? = null,
        /** Fold Duo: how far along the trip is (0..1), when the app's notification carries a progress bar. */
        val progress: Float? = null) : IslandActivity
}

/** Short-lived system moments the island briefly shows, like iPhone's Dynamic Island. */
sealed interface IslandEvent {
    data class Charging(val level: Int?) : IslandEvent
    data class Silent(val on: Boolean) : IslandEvent
    data class Focus(val on: Boolean) : IslandEvent
    data class Torch(val on: Boolean) : IslandEvent
    /** Bluetooth headphones or a speaker connected; [name] is the device's own name. */
    data class Bluetooth(val name: String?, val speaker: Boolean = false) : IslandEvent
    /**
     * A new message from any messaging app (OpenBubbles, WhatsApp, Signal, Messages...). With [alert], any other app's
     * notification shown the same way: [sender] is its title (or the app's name) and [avatar] its large icon.
     */
    data class Message(val key: String, val packageName: String, val appLabel: String, val sender: String, val text: String?,
        val avatar: Bitmap?, val appIcon: Bitmap?, val canReply: Boolean, val alert: Boolean = false) : IslandEvent
    /** Brief feedback from Folio itself ("Calendar is unavailable"), with the app's icon when it's about an app. */
    data class Notice(val text: String, val appIcon: Bitmap? = null, val action: NoticeAction? = null) : IslandEvent
}

/** A button on a notice, like Undo. It runs once; the notice then goes. */
class NoticeAction(val label: String, val run: () -> Unit)

/**
 * Reads ongoing activities (calls, timers, navigation, progress), the active media session, new messages and, when
 * turned on, other apps' new notifications. Nothing is stored or sent anywhere; the island simply mirrors what the
 * system already shows in the shade.
 */
class IslandListenerService : NotificationListenerService() {
    private var sessions: MediaSessionManager? = null
    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { publish() }
    // All reading happens off the main thread, coalesced so bursts of posts cost one pass.
    private val worker = android.os.HandlerThread("folio-island").apply { start() }
    private val workerHandler = android.os.Handler(worker.looper)
    private val publishPass = Runnable { publishNow() }
    private val controllerCallbacks = mutableMapOf<android.media.session.MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

    override fun onListenerConnected() {
        connected.value = true
        sessions = getSystemService(MediaSessionManager::class.java)
        runCatching { sessions?.addOnActiveSessionsChangedListener(sessionListener, component(this), workerHandler) }
        instance = this
        publish()
    }

    override fun onListenerDisconnected() {
        connected.value = false
        runCatching { sessions?.removeOnActiveSessionsChangedListener(sessionListener) }
        workerHandler.removeCallbacks(publishPass) // a pass queued before access went must not publish it back
        clearControllerCallbacks()
        if (instance === this) instance = null
        clearPublished()
    }

    /** Set before anything is torn down, so a pass already running on the worker cannot register callbacks afterwards. */
    @Volatile private var destroyed = false

    override fun onDestroy() {
        destroyed = true
        workerHandler.removeCallbacksAndMessages(null)
        clearControllerCallbacks()
        worker.quitSafely()
        if (instance === this) instance = null
        clearPublished()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = publish()
    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        publish()
        if (Messaging.isMessage(sbn.notification)) workerHandler.post { runCatching { announceMessage(sbn, rankingMap) } }
        else if (isAlert(sbn)) workerHandler.post { runCatching { announceAlert(sbn, rankingMap) } }
    }

    /** Last alerting post time per notification key, so updates that don't alert don't pop up again. */
    private val announced = RecentMap<String, Long>(64)

    /** What each notification last popped up with, so an app re-posting the same warning doesn't pop up again. */
    private val shownContent = RecentMap<String, Pair<Int, Long>>(64)
    private fun isRepeat(key: String, title: String?, text: String?, posted: Long): Boolean {
        // The time the app itself posted goes into the signature: an app re-posting one warning keeps its own
        // `when`, while a person sending "ok" twice in a conversation makes a new notification with a new one —
        // and messaging apps reuse a single key per conversation, so without this the second "ok" never appeared.
        val signature = (title to text).hashCode() * 31 + posted.hashCode()
        val now = System.currentTimeMillis()
        val last = shownContent[key]
        if (last != null && last.first == signature && now - last.second < REPEAT_QUIET_MS) return true
        shownContent[key] = signature to now
        return false
    }

    /**
     * The rules every island pop-up follows: the app's own alert settings, Do Not Disturb, nothing old or repeated,
     * and (when [avoidDouble]) no second banner on top of Android's own pop-up.
     */
    private fun shouldPopUp(sbn: StatusBarNotification, rankingMap: RankingMap?, avoidDouble: Boolean): Boolean {
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        if (System.currentTimeMillis() - sbn.postTime > 10_000) return false
        val ranking = Ranking().takeIf { rankingMap?.getRanking(sbn.key, it) == true }
        if (ranking != null && (!ranking.matchesInterruptionFilter() || ranking.isSuspended ||
                ranking.importance < android.app.NotificationManager.IMPORTANCE_DEFAULT)) return false
        // Android shows its own pop-up for high-importance channels; don't stack a second banner on it.
        if (ranking != null && ranking.importance >= android.app.NotificationManager.IMPORTANCE_HIGH && avoidDouble) return false
        val previous = announced[sbn.key]
        if (previous == sbn.postTime || (previous != null && n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)) return false
        announced[sbn.key] = sbn.postTime
        return true
    }

    /** Pops a new message into the island, following the app's own alert settings and Do Not Disturb. */
    private fun announceMessage(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val n = sbn.notification
        if (!shouldPopUp(sbn, rankingMap, popUpSettings().avoidDouble)) return
        val style = androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val last = style?.messages?.lastOrNull()
        // Our own reply echoed back into the conversation isn't news.
        if (style != null && last != null && (last.person == null || last.person?.name == style.user.name)) return
        val extras = n.extras
        val group = style?.conversationTitle?.toString()?.takeIf { style.isGroupConversation }
        val person = last?.person?.name?.toString() ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val sender = if (group != null && group != person) "$person · $group" else person
        val text = (last?.text ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        val avatar = runCatching { last?.person?.icon?.loadDrawable(this)?.toBitmap(96, 96) }.getOrNull()
            ?: runCatching { n.getLargeIcon()?.loadDrawable(this)?.toBitmap(96, 96) }.getOrNull()
        IslandEvents.post(IslandEvent.Message(sbn.key, sbn.packageName, appLabel(sbn.packageName), sender, text, avatar,
            appIcon(sbn.packageName), Messaging.replyAction(n) != null))
    }
    /** Pops any other app's new notification into the island, when Other Notifications is on for that app. */
    private fun announceAlert(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val settings = popUpSettings()
        if (!settings.alerts || sbn.packageName in settings.alertAppsOff) return
        if (!shouldPopUp(sbn, rankingMap, settings.avoidDouble)) return
        val n = sbn.notification
        val extras = n.extras
        val label = appLabel(sbn.packageName)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.takeIf { it.isNotBlank() }
        if (title == null && text == null) return
        // `when` is the app's own idea of when this was posted; postTime is Android's, and stands in when an app leaves it unset.
        if (isRepeat(sbn.key, title, text, n.`when`.takeIf { it > 0L } ?: sbn.postTime)) return
        val picture = runCatching { n.getLargeIcon()?.loadDrawable(this)?.toBitmap(96, 96) }.getOrNull()
        IslandEvents.post(IslandEvent.Message(sbn.key, sbn.packageName, label, title ?: label, text, picture,
            appIcon(sbn.packageName), Messaging.replyAction(n) != null, alert = true))
    }

    /** A notification someone would want to see pop up: not media, a call, progress or a background service. */
    private fun isAlert(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.isOngoing || !sbn.isClearable) return false
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_FOREGROUND_SERVICE) != 0) return false
        if (n.category in QUIET_CATEGORIES || CallControls.isCall(n) || hasProgress(n)) return false
        if (n.extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MediaStyle") == true) return false
        return n.extras.getCharSequence(Notification.EXTRA_TITLE) != null || n.extras.getCharSequence(Notification.EXTRA_TEXT) != null
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Swiping one away ends its quiet window: what comes back after that is new, not a re-post.
        shownContent.remove(sbn.key)
        publish()
    }
    // Fires when a channel's importance changes (e.g. its pop-up was turned off), so the settings list updates.
    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) = publish()

    /** When the last full pass ran, for the floor below. */
    private var lastPassAt = 0L

    private fun publish() {
        // A pass reads every ongoing notification, its icons and the message channels, so during a trip — where an app
        // updates its notification several times a second — it may not run more often than PUBLISH_MIN_GAP_MS. The pass is
        // delayed, never dropped, so the island still ends up on the newest state.
        val wait = (lastPassAt + PUBLISH_MIN_GAP_MS - android.os.SystemClock.uptimeMillis()).coerceAtLeast(PUBLISH_COALESCE_MS)
        workerHandler.removeCallbacks(publishPass)
        workerHandler.postDelayed(publishPass, wait)
    }

    private fun publishNow() {
        if (destroyed || !connected.value) return
        lastPassAt = android.os.SystemClock.uptimeMillis()
        val controllers = runCatching { sessions?.getActiveSessions(component(this)) }.getOrNull().orEmpty()
        watch(controllers) // every pass, so ended sessions are unregistered even during a call
        // The island shows one thing at a time (a call or timer comes before the music), but the Music widget shows the track
        // whatever else is going on, so the media is read on its own as well.
        val media = runCatching { currentMedia(controllers) }.getOrNull()
        mediaMutable.value = media
        val ongoing = runCatching { currentOngoing() }.getOrNull()
        timerMutable.value = (ongoing as? IslandActivity.Timer) ?: runCatching { currentTimer() }.getOrNull()
        mutable.value = ongoing ?: media ?: runCatching { currentProgress() }.getOrNull()
        recorderMutable.value = runCatching { currentRecorder() }.getOrNull()
        notificationsMutable.value = runCatching { currentNotifications() }.getOrDefault(emptyList())
        runCatching { rememberMessageChannels() }
    }

    private data class PopUpSettings(val avoidDouble: Boolean, val alerts: Boolean, val alertAppsOff: Set<String>)

    private fun popUpSettings(): PopUpSettings = runCatching {
        val j = org.json.JSONObject(getSharedPreferences(SettingKeys.PREFS, 0).getString(SettingKeys.STATE, "{}") ?: "{}")
        PopUpSettings(j.optBoolean(SettingKeys.MESSAGES_AVOID_DOUBLE, true), j.optBoolean(SettingKeys.ISLAND_ALERTS, false),
            j.optJSONArray(SettingKeys.ISLAND_ALERT_APPS_OFF)?.let { a -> (0 until a.length()).map(a::getString).toSet() }.orEmpty())
    }.getOrDefault(PopUpSettings(avoidDouble = true, alerts = false, alertAppsOff = emptySet()))

    /**
     * Which apps' channels Folio has seen, and whether Android pops each up on its own: for the "turn off Android
     * pop-ups" helper and the Other Notifications app list in Settings.
     */
    private fun rememberMessageChannels() {
        val ranking = Ranking()
        val map = currentRanking ?: return
        val seen = activeNotifications.orEmpty().filter { it.packageName != packageName }
            .mapNotNull { sbn ->
                val message = Messaging.isMessage(sbn.notification)
                if (!message && !isAlert(sbn)) return@mapNotNull null
                if (!map.getRanking(sbn.key, ranking)) return@mapNotNull null
                val channel = ranking.channel ?: return@mapNotNull null
                MessageChannel(sbn.packageName, appLabel(sbn.packageName), channel.id, channel.name?.toString(), ranking.importance, message)
            }
        if (seen.isEmpty()) return
        messageChannelsMutable.value = messageChannelsMutable.value + seen.associateBy { "${it.packageName}|${it.channelId}" }
    }

    private fun currentNotifications(): List<NotificationItem> {
        val active = activeNotifications.orEmpty()
        // A group summary is not listed, but a count it carries stands for the whole group's badge.
        val summaryCounts = active.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 && it.notification.number > 0 }
            .associate { it.groupKey to it.notification.number }
        return active
        .filter { sbn ->
            val n = sbn.notification
            sbn.packageName != packageName && n.flags and Notification.FLAG_GROUP_SUMMARY == 0 && !isOverflowPlaceholder(sbn) &&
                (n.extras.getCharSequence(Notification.EXTRA_TITLE) != null || n.extras.getCharSequence(Notification.EXTRA_TEXT) != null)
        }
        .sortedByDescending { it.postTime }
        .map { sbn ->
            val n = sbn.notification
            val extras = n.extras
            val ranking = Ranking()
            val ranked = currentRanking?.getRanking(sbn.key, ranking) == true
            val lockOverride = if (ranked) ranking.lockscreenVisibilityOverride else Ranking.VISIBILITY_NO_OVERRIDE
            val effectiveVisibility = if (lockOverride != Ranking.VISIBILITY_NO_OVERRIDE && lockOverride < n.visibility) lockOverride else n.visibility
            val suppressedVisual = ranked && (ranking.suppressedVisualEffects and (
                android.app.NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS or
                    android.app.NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
                    android.app.NotificationManager.Policy.SUPPRESSED_EFFECT_AMBIENT
                )) != 0
            val silenced = ranked && (!ranking.matchesInterruptionFilter() || ranking.isSuspended || suppressedVisual)
            NotificationItem(sbn.key, sbn.packageName, appLabel(sbn.packageName), appIcon(sbn.packageName),
                extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString(),
                sbn.postTime, sbn.isClearable, n.contentIntent,
                canReply = Messaging.replyAction(n) != null, canMarkRead = Messaging.markReadAction(n) != null,
                channelId = n.channelId, importance = if (ranked) ranking.importance else IMPORTANCE_UNKNOWN,
                conversation = ranked && ranking.isConversation,
                ongoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0,
                urgent = n.category in URGENT_CATEGORIES || (ranked && ranking.channel?.canBypassDnd() == true),
                color = n.color.takeIf { it != Notification.COLOR_DEFAULT },
                visibility = effectiveVisibility,
                canShowBadge = !ranked || ranking.canShowBadge(),
                silenced = silenced, user = sbn.user,
                unread = UnreadCount.of(n),
                group = sbn.groupKey.takeIf { sbn.isGroup }, groupUnread = summaryCounts[sbn.groupKey] ?: 0)
        }
    }

    /** Calls, alarms, timers and the like: never put in Quiet, whatever the channel's importance says. */
    private val URGENT_CATEGORIES = setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM, Notification.CATEGORY_REMINDER,
        Notification.CATEGORY_EVENT, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_ERROR)

    /** Samsung's System UI posts a "1 more notification" stand-in for its own overflow; it isn't a real notification. */
    private fun isOverflowPlaceholder(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != "com.android.systemui") return false
        val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return false
        return OVERFLOW_TITLE.matches(title)
    }

    /** Fold Duo: a notification for a trip under way: navigation, a transit ride, a car on its way. */
    private fun tripNotification(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        // Fold Duo: a screen recording is never a trip, whatever it marks itself as; the island shows it by itself.
        if (screenRecorder(sbn)) return false
        if (n.category == Notification.CATEGORY_NAVIGATION) return true
        // Media sessions, calls and timers have their own island; a download or upload is not a trip.
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) || CallControls.isCall(n) || n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) return false
        if (n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_PROGRESS) return false
        // Fold Duo: a Clock app's timer or stopwatch may be a Live Update too; it is a timer, not a trip.
        if (sbn.packageName in CLOCK_APPS) return false
        if (sbn.packageName in TRIP_APPS && n.extras.getCharSequence(Notification.EXTRA_TITLE) != null) return true
        // Android 16 Live Updates (Notification.FLAG_PROMOTED_ONGOING). Fold Duo: any app may send one for anything, so one
        // counts as a trip only with a trip's own signs — an arrival time, or how far along it is.
        if (n.flags and FLAG_PROMOTED_ONGOING == 0 || n.extras.getCharSequence(Notification.EXTRA_TITLE) == null) return false
        val eta = n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.isNotBlank() == true
        val progress = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0
        return eta || progress
    }

    /**
     * Fold Duo: the screen recorder's own notification as a timer, so the island's red circle can be opened and its Stop and
     * Pause buttons reached. It is published on its own and never enters the island's own choice, where the recording already
     * has its circle.
     */
    private fun currentRecorder(): IslandActivity.Timer? {
        val sbn = runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.isOngoing && it.packageName != packageName && screenRecorder(it) }.maxByOrNull { it.postTime } ?: return null
        val n = sbn.notification
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() } ?: appLabel(sbn.packageName)
        return if (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            IslandActivity.Timer(sbn.packageName, title, appIcon(sbn.packageName), n.`when`,
                n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN), sbn.key, actions = islandActions(n))
        else IslandActivity.Timer(sbn.packageName, title, appIcon(sbn.packageName), n.`when`, false, sbn.key,
            actions = islandActions(n), paused = true, text = title)
    }

    /**
     * Fold Duo: whether a notification is something playing rather than a timer. A player that shows how far into a track or
     * an episode it is sets the same chronometer a timer does, so Plex playing an episode came out as "Plex timer" on the
     * island, beside the same episode as music. A media session, or a transport style, says it is a player.
     */
    private fun playing(sbn: StatusBarNotification): Boolean {
        val extras = sbn.notification.extras
        if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return true
        if (Notification.MediaStyle::class.java.name == extras.getString(Notification.EXTRA_TEMPLATE)) return true
        return runCatching { sessions?.getActiveSessions(component(this)) }.getOrNull().orEmpty().any { it.packageName == sbn.packageName }
    }

    /** Calls, navigation and timers outrank media, as on iPhone. */
    private fun currentOngoing(): IslandActivity? {
        val ongoing = runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.isOngoing && it.packageName != packageName }.sortedByDescending { it.postTime }
        fun title(sbn: StatusBarNotification) = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        // Calls first (ringing ones may not be marked ongoing), like iPhone.
        (runCatching { activeNotifications }.getOrNull().orEmpty().filter { it.packageName != packageName && CallControls.isCall(it.notification) }
            .sortedWith(compareByDescending<StatusBarNotification> { CallControls.isIncoming(it.notification) }.thenByDescending { it.postTime })
            .firstOrNull())?.let { sbn ->
            val n = sbn.notification
            val incoming = CallControls.isIncoming(n)
            val since = n.`when`.takeIf { !incoming && (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || it > 0) }
            val person = runCatching { androidx.core.os.BundleCompat.getParcelable(n.extras, Notification.EXTRA_CALL_PERSON, android.app.Person::class.java) }.getOrNull()
            val avatar = runCatching { person?.icon?.loadDrawable(this)?.toBitmap(96, 96) }.getOrNull()
                ?: runCatching { n.getLargeIcon()?.loadDrawable(this)?.toBitmap(96, 96) }.getOrNull()
            return IslandActivity.Call(sbn.packageName, person?.name?.toString() ?: title(sbn) ?: getString(R.string.island_call), appIcon(sbn.packageName), since, sbn.key,
                incoming = incoming, avatar = avatar,
                canAnswer = CallControls.intent(n, CallControls.Kind.ANSWER) != null,
                canDecline = CallControls.intent(n, CallControls.Kind.DECLINE) != null,
                canHangUp = CallControls.intent(n, CallControls.Kind.HANG_UP) != null,
                canMute = CallControls.intent(n, CallControls.Kind.MUTE) != null,
                canSpeaker = CallControls.intent(n, CallControls.Kind.SPEAKER) != null)
        }
        // Fold Duo: navigation, and trips in maps, transit and ride apps (Transit, Citymapper, Uber…), which don't all mark
        // their notification as navigation; Android 16's Live Updates (promoted ongoing notifications) count too.
        // Fold Duo: the one already on the island stays on it while it lasts. An app in the middle of a trip posts several
        // notifications that keep being updated, so picking the newest each pass made the island swap between them twice a
        // second — the pill kept growing and shrinking as one carried the distance and the other did not.
        val shownKey = (mutable.value as? IslandActivity.Navigation)?.key
        val trips = ongoing.filter { tripNotification(it) }
        (trips.firstOrNull { it.key == shownKey } ?: trips.firstOrNull())?.let { sbn ->
            val n = sbn.notification
            val extras = n.extras
            val before = (mutable.value as? IslandActivity.Navigation)?.takeIf { it.key == sbn.key }
            // An update that leaves one of these out keeps the one before it, so nothing blinks out between two updates.
            val subtitle = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() } ?: before?.subtitle
            val eta = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.takeIf { it.isNotBlank() } ?: before?.eta
            return IslandActivity.Navigation(sbn.packageName, title(sbn) ?: getString(R.string.island_navigating),
                subtitle, appIcon(sbn.packageName), sbn.key,
                maneuver = runCatching { n.getLargeIcon()?.loadDrawable(this)?.toBitmap(96, 96) }.getOrNull() ?: before?.maneuver,
                eta = eta,
                progress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0).takeIf { it > 0 && !extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) }
                    ?.let { max -> (extras.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max).coerceIn(0f, 1f) })
        }
        ongoing.firstOrNull { it.notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) }?.let { sbn ->
            val n = sbn.notification
            return IslandActivity.Timer(sbn.packageName, title(sbn) ?: appLabel(sbn.packageName), appIcon(sbn.packageName),
                n.`when`, n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN), sbn.key, actions = islandActions(n))
        }
        // Fold Duo: a paused timer or stopwatch in the Clock app still belongs on the island, with its time as text.
        ongoing.firstOrNull { it.packageName in CLOCK_APPS && !it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }?.let { sbn ->
            return pausedTimer(sbn)
        }
        return null
    }

    private fun currentTimer(): IslandActivity.Timer? {
        val all = runCatching { activeNotifications }.getOrNull().orEmpty().filter { it.isOngoing && it.packageName != packageName }
        val sbn = all.filter {
            it.notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && !CallControls.isCall(it.notification) && !playing(it)
        }.maxByOrNull { it.postTime }
            // Fold Duo: Samsung's Clock draws its timer in its own layout, without Android's chronometer flag.
            ?: return all.filter { it.packageName in CLOCK_APPS && !playing(it) }.maxByOrNull { it.postTime }?.let { pausedTimer(it) }
        val n = sbn.notification
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appLabel(sbn.packageName)
        return IslandActivity.Timer(sbn.packageName, title, appIcon(sbn.packageName),
            n.`when`, n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN), sbn.key, actions = islandActions(n))
    }

    /**
     * Fold Duo: a Clock app's timer or stopwatch without Android's chronometer flag. Samsung's Clock draws its time in a
     * layout of its own, so the time is read from that layout (its ticking chronometer, or the time it shows); its buttons
     * tell running (Pause) from paused (Resume).
     */
    private fun pausedTimer(sbn: StatusBarNotification): IslandActivity.Timer {
        val n = sbn.notification
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() } ?: appLabel(sbn.packageName)
        val actions = islandActions(n)
        val kinds = actions.map { timerActionKind(it.label) }
        val layout = runCatching { clockLayout(sbn) }.getOrNull()
        // The time as the layout draws it, large; else a title that is only a time ("24:58").
        val shownTime = layout?.text ?: n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.takeIf { timerClock(it) == it }
        // Its name ("Pomodoro / 15:51" gives Pomodoro), else the title.
        val label = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.replace(Regex("""\d{1,2}:\d{2}(?::\d{2})?"""), "")
            ?.trim(' ', '/', '·', '-', '•')?.takeIf { it.isNotBlank() } ?: title
        val running = when {
            TimerActionKind.PAUSE in kinds -> true
            TimerActionKind.RESUME in kinds -> false
            else -> layout?.chronometer != null
        }
        if (running) {
            val now = System.currentTimeMillis()
            layout?.chronometer?.let { (base, down) -> return IslandActivity.Timer(sbn.packageName, label, appIcon(sbn.packageName), base, down, sbn.key, actions = actions) }
            val stopwatch = TimerActionKind.LAP in kinds
            clockMillis(shownTime)?.let { ms ->
                return IslandActivity.Timer(sbn.packageName, label, appIcon(sbn.packageName), if (stopwatch) now - ms else now + ms, !stopwatch, sbn.key, actions = actions)
            }
            if (n.`when` > now + 1000) return IslandActivity.Timer(sbn.packageName, label, appIcon(sbn.packageName), n.`when`, true, sbn.key, actions = actions)
        }
        return IslandActivity.Timer(sbn.packageName, label, appIcon(sbn.packageName), n.`when`, false, sbn.key,
            actions = actions, paused = true, text = shownTime ?: label)
    }

    /** What a notification's own layout shows: a ticking chronometer (as a wall-clock base, counting down) or a time as text. */
    private class ClockLayout(val chronometer: Pair<Long, Boolean>?, val text: String?)

    /** The last layout read, kept for a moment: inflating a notification's own views is costly and it is read every pass. */
    private var clockLayoutCache: Triple<String, Long, ClockLayout?>? = null

    private fun clockLayout(sbn: StatusBarNotification): ClockLayout? {
        val now = android.os.SystemClock.uptimeMillis()
        clockLayoutCache?.let { (key, at, layout) -> if (key == sbn.key && now - at < CLOCK_LAYOUT_CACHE_MS) return layout }
        val layout = readClockLayout(sbn)
        clockLayoutCache = Triple(sbn.key, now, layout)
        return layout
    }

    private fun readClockLayout(sbn: StatusBarNotification): ClockLayout? {
        val n = sbn.notification
        @Suppress("DEPRECATION")
        val views = listOfNotNull(n.contentView, n.bigContentView, n.headsUpContentView).ifEmpty { return null }
        val context = runCatching { createPackageContext(sbn.packageName, Context.CONTEXT_RESTRICTED) }.getOrDefault(this)
        var chronometer: Pair<Long, Boolean>? = null
        var text: String? = null
        var textSize = 0f
        for (rv in views) {
            val root = runCatching { rv.apply(context, android.widget.FrameLayout(context)) }.getOrNull() ?: continue
            fun walk(v: android.view.View) {
                when (v) {
                    is android.widget.Chronometer -> if (chronometer == null) chronometer =
                        (System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - v.base)) to v.isCountDown
                    // The largest time shown is the timer's; a smaller one beside it is when it rings.
                    is android.widget.TextView -> if (v.visibility == android.view.View.VISIBLE && v.textSize > textSize)
                        timerClock(v.text?.toString())?.let { text = it; textSize = v.textSize }
                    is android.view.ViewGroup -> for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(root)
            if (chronometer != null) break
        }
        return ClockLayout(chronometer, text)
    }

    /** Fold Duo: a notification's buttons, for the island to offer (a timer's pause, resume, cancel…). */
    private fun islandActions(n: Notification): List<IslandButton> = n.actions.orEmpty().mapNotNull { a ->
        val label = a.title?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        IslandButton(label, a.actionIntent ?: return@mapNotNull null)
    }.take(3)

    /**
     * A paused session that nobody comes back to: some players (Spotify among them) keep their session alive long
     * after the app is gone, and the island was left showing a track whose buttons did nothing. Playing music is
     * always shown; a pause is held for a while, then let go. Reported on r/GalaxyFold, 18 Sep 2026.
     */
    private fun stillWorthShowing(controller: MediaController): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val since = pausedSince.getOrPut(controller.packageName) { now }
        return now - since < PAUSED_KEEP_MS
    }

    private fun currentMedia(controllers: List<MediaController>): IslandActivity.Media? {
        // A session that has gone away takes its pause clock with it, so a player that comes back paused gets its
        // fifteen minutes again instead of being judged on a pause from an hour ago — and the map can't grow forever.
        pausedSince.keys.retainAll(controllers.map { it.packageName }.toSet())
        // Anything playing is not forgotten, so its pause clock starts again from zero next time it stops.
        controllers.filter { playbackIsLive(it.playbackState?.state) }
            .forEach { pausedSince.remove(it.packageName) }
        val order = controllers.filter { playbackIsLive(it.playbackState?.state) } +
            controllers.filter { it.playbackState?.state == PlaybackState.STATE_PAUSED && stillWorthShowing(it) }
        // One session without a title used to hide a perfectly good one behind it, so each is tried in turn.
        for (active in order) {
            val meta = active.metadata ?: continue
            val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE) ?: continue
            val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            val actions = active.playbackState?.actions ?: 0L
            val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
            val positionMs = (active.playbackState?.position ?: 0L).coerceAtLeast(0L)
            return IslandActivity.Media(active.packageName, title, artist,
                appIcon(active.packageName), playbackIsLive(active.playbackState?.state), active.sessionToken,
                art = albumArt(active.packageName, title, artist, meta),
                canSkipPrevious = mediaSkipOffered(actions, PlaybackState.ACTION_SKIP_TO_PREVIOUS),
                canSkipNext = mediaSkipOffered(actions, PlaybackState.ACTION_SKIP_TO_NEXT),
                durationMs = durationMs,
                positionMs = positionMs)
                .also { it.controller = active }
        }
        return null
    }

    /** Cached per track so each playback update reuses one small bitmap (stable equality, no re-scaling). */
    private fun albumArt(pkg: String, title: String, artist: String?, meta: MediaMetadata): Bitmap? {
        val key = "$pkg|$title|$artist"
        artCache.get(key)?.let { return it }
        val source = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) ?: return null
        val scaled = runCatching {
            val max = 256
            if (source.width <= max && source.height <= max) source
            else Bitmap.createScaledBitmap(source, max, (max * source.height / source.width.coerceAtLeast(1)).coerceAtLeast(1), true)
        }.getOrNull() ?: return null
        artCache.put(key, scaled)
        return scaled
    }

    private fun currentProgress(): IslandActivity.Progress? {
        val sbn = runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.isOngoing && it.packageName != packageName && hasProgress(it.notification) }
            .maxByOrNull { it.postTime } ?: return null
        val extras = sbn.notification.extras
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appLabel(sbn.packageName)
        return IslandActivity.Progress(sbn.packageName, title, extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            appIcon(sbn.packageName), if (!indeterminate && max > 0) (progress.toFloat() / max).coerceIn(0f, 1f) else null, sbn.key)
    }

    private fun hasProgress(n: Notification): Boolean {
        val extras = n.extras
        return extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 ||
            extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) ||
            extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("ProgressStyle") == true
    }

    private fun watch(controllers: List<MediaController>) {
        val tokens = controllers.map { it.sessionToken }.toSet()
        // The worker thread changes this map and the main thread clears it when access goes, so both hold the same lock.
        synchronized(controllerCallbacks) {
            if (destroyed) return
            controllerCallbacks.keys.filter { it !in tokens }.forEach { token ->
                controllerCallbacks.remove(token)?.let { (controller, callback) -> controller.unregisterCallback(callback) }
            }
            controllers.filter { it.sessionToken !in controllerCallbacks }.forEach { controller ->
                val callback = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
                    override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
                }
                controller.registerCallback(callback, workerHandler)
                controllerCallbacks[controller.sessionToken] = controller to callback
            }
        }
    }

    private fun clearControllerCallbacks() = synchronized(controllerCallbacks) {
        controllerCallbacks.values.forEach { (controller, callback) -> controller.unregisterCallback(callback) }
        controllerCallbacks.clear()
    }

    private fun appIcon(pkg: String): Bitmap? = iconCache.get(pkg) ?: loadIcon(pkg)?.also { iconCache.put(pkg, it) }
    private fun loadIcon(pkg: String): Bitmap? = run {
        runCatching { packageManager.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull()
    }

    private fun appLabel(pkg: String): String = labelCache.get(pkg) ?: runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg).also { labelCache.put(pkg, it) }

    companion object {
        /** An unchanged notification re-posted within this time stays in Notification Center without popping up again. */
        private const val REPEAT_QUIET_MS = 30 * 60_000L
        private val messageChannelsMutable = MutableStateFlow<Map<String, MessageChannel>>(emptyMap())
        /** Messaging channels seen since Folio started (kept in memory only). */
        val messageChannels: StateFlow<Map<String, MessageChannel>> = messageChannelsMutable.asStateFlow()
        internal val notificationsMutable = MutableStateFlow<List<NotificationItem>>(emptyList())
        val notifications: StateFlow<List<NotificationItem>> = PrivateRecording.redact(ScreenshotMode.hide(notificationsMutable.asStateFlow(), emptyList())) { list, swapped ->
            list.map { redactNotification(it, swapped[it.packageName], PrivateRecording.notificationWord, PrivateRecording.neutral(it.packageName, swapped)) }
        }

        fun dismiss(key: String) { runCatching { instance?.cancelNotification(key) } }
        private fun find(key: String) = runCatching { instance?.activeNotifications?.firstOrNull { it.key == key } }.getOrNull()
        /** Answer, decline, hang up, mute or speaker through the call notification's own buttons. */
        internal fun callAction(context: Context, key: String, kind: CallControls.Kind): Boolean {
            val intent = find(key)?.notification?.let { CallControls.intent(it, kind) } ?: return false
            // Answering usually opens the in-call screen, so allow it to start from here.
            return sendAllowingLaunch(context, intent)
        }
        /** Quick reply through the app's own reply action; false if the notification or action is gone. */
        fun reply(context: Context, key: String, text: String): Boolean =
            find(key)?.notification?.let(Messaging::replyAction)?.let { Messaging.sendReply(context, it, text) } == true
        fun markRead(key: String): Boolean = find(key)?.notification?.let(Messaging::markReadAction)?.let(Messaging::send) == true
        /** Opens a notification by key (its own tap action, or the app). */
        fun openKey(context: Context, key: String, packageName: String) {
            if (!sendAllowingLaunch(context, find(key)?.notification?.contentIntent))
                context.packageManager.getLaunchIntentForPackage(packageName)
                    ?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
        fun dismissAll() { runCatching { instance?.cancelAllNotifications() } }
        /** Hides a notification for a while; Android brings it back afterwards. */
        fun snooze(key: String, millis: Long) { runCatching { instance?.snoozeNotification(key, millis) } }
        fun openNotification(context: Context, item: NotificationItem) {
            val sent = sendAllowingLaunch(context, item.contentIntent)
            if (!sent) context.packageManager.getLaunchIntentForPackage(item.packageName)
                ?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
        internal val mutable = MutableStateFlow<IslandActivity?>(null)
        /** Folio Dev's Island tester can put a made-up activity in front of the real one; in a public build it never does. */
        val activity: StateFlow<IslandActivity?> = PrivateRecording.redact(ScreenshotMode.hide(IslandTester.overlay(mutable.asStateFlow(), IslandTester.scope), null)) { current, swapped ->
            current?.let { redactActivity(it, swapped[it.packageName], PrivateRecording.neutral(it.packageName, swapped)) }
        }
        internal val mediaMutable = MutableStateFlow<IslandActivity.Media?>(null)
        /** The playing track whatever else the island is showing: for the Music widget, which is not the island. */
        // Private While Recording hides the playing track on Home too, not only in the island.
        val media: StateFlow<IslandActivity.Media?> = PrivateRecording.redact(ScreenshotMode.hide(mediaMutable.asStateFlow(), null)) { current, swapped ->
            current?.let { redactActivity(it, swapped[it.packageName], PrivateRecording.neutral(it.packageName, swapped)) as? IslandActivity.Media }
        }
        /** Fold Duo: the screen recording as the island can act on it — how long it has run, and its Stop and Pause buttons. */
        internal val recorderMutable = MutableStateFlow<IslandActivity.Timer?>(null)
        val recorder: StateFlow<IslandActivity.Timer?> = recorderMutable.asStateFlow()

        internal val timerMutable = MutableStateFlow<IslandActivity.Timer?>(null)
        /** The running timer whatever else the island is showing: for StandBy 2's timer row beside Now Playing. */
        val timer: StateFlow<IslandActivity.Timer?> = PrivateRecording.redact(ScreenshotMode.hide(timerMutable.asStateFlow(), null)) { current, swapped ->
            current?.let { redactActivity(it, swapped[it.packageName], PrivateRecording.neutral(it.packageName, swapped)) as? IslandActivity.Timer }
        }
        val connected = MutableStateFlow(false)
        /** Don't keep other apps' content (the island, the Music widget's track, notifications) once access is gone or the service ends. */
        internal fun clearPublished() {
            mutable.value = null
            recorderMutable.value = null
            mediaMutable.value = null
            timerMutable.value = null
            notificationsMutable.value = emptyList()
        }
        private const val PUBLISH_COALESCE_MS = 120L

        /** The shortest time between two full passes, however fast an app updates its notification. */
        private const val PUBLISH_MIN_GAP_MS = 400L

        /**
         * How long a Clock app's inflated layout is kept. A running timer's chronometer counts on its own from the moment it
         * started, so the island does not need it read again; a paused one's time does not move either.
         */
        private const val CLOCK_LAYOUT_CACHE_MS = 2_000L
        private val iconCache = android.util.LruCache<String, Bitmap>(64)
        private val artCache = android.util.LruCache<String, Bitmap>(8)
        /** When each app's playback was first seen paused, so a forgotten session doesn't sit in the island forever. */
        private val pausedSince = mutableMapOf<String, Long>()
        /** How long a paused track stays in the island: long enough to come back to, short enough not to be clutter. */
        private const val PAUSED_KEEP_MS = 15 * 60 * 1000L

        /**
         * Playback that is running, not stopped: buffering and connecting count, because a track that pauses to load
         * would otherwise drop out of the island and reappear a second later, once on every skip.
         */
        internal fun playbackIsLive(state: Int?) = state == PlaybackState.STATE_PLAYING ||
            state == PlaybackState.STATE_BUFFERING || state == PlaybackState.STATE_CONNECTING
        private val QUIET_CATEGORIES = setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SERVICE, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_STATUS, "stopwatch", "location_sharing", "workout")
        private val OVERFLOW_TITLE = Regex("^\\d+ more notifications?$", RegexOption.IGNORE_CASE)
        private val labelCache = android.util.LruCache<String, String>(128)

        /** Sends another app's PendingIntent so it may open even though Folio's window isn't in front (Android 14+ rule). */
        internal fun sendAllowingLaunch(context: Context, intent: android.app.PendingIntent?): Boolean = intent != null && runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                val options = android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
                intent.send(context, 0, null, null, null, null, options)
            } else intent.send()
            true
        }.getOrDefault(false)
        private var instance: IslandListenerService? = null

        fun component(context: Context) = ComponentName(context, IslandListenerService::class.java)

        fun hasAccess(context: Context): Boolean =
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?.contains(component(context).flattenToString()) == true

        fun accessSettingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Opens whatever the island is showing (the notification's own tap action, or the media app). */
        fun open(context: Context, activity: IslandActivity) {
            val service = instance
            val key = when (activity) {
                is IslandActivity.Progress -> activity.key
                is IslandActivity.Call -> activity.key
                is IslandActivity.Timer -> activity.key
                is IslandActivity.Navigation -> activity.key
                is IslandActivity.Media -> null
            }
            val pending = key?.let { k ->
                runCatching { service?.activeNotifications?.firstOrNull { it.key == k }?.notification?.contentIntent }.getOrNull()
            } ?: (activity as? IslandActivity.Media)?.controller?.sessionActivity
            val sent = sendAllowingLaunch(context, pending)
            if (!sent) context.packageManager.getLaunchIntentForPackage(activity.packageName)
                ?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }
}

/** Fold Duo: maps, transit and ride apps whose ongoing notification is a trip, even when not marked as navigation. */
private val TRIP_APPS = setOf(
    "com.google.android.apps.maps", "com.waze", "com.thetransitapp.droid", "com.citymapper.app.release", "com.tranzmate",
    "com.here.app.maps", "app.organicmaps", "net.osmand", "net.osmand.plus", "com.sygic.aura", "com.mapbox.navigation",
    "com.ubercab", "com.ubercab.eats", "me.lyft.android", "com.dd.doordash", "com.skipthedishes.android", "com.instacart.client",
)

/** Android 16's flag for a Live Update (Notification.FLAG_PROMOTED_ONGOING), read by value so older SDKs build. */
private const val FLAG_PROMOTED_ONGOING = 0x00040000

/** Fold Duo: the distance or time to show on the slim island, "300 m" or "4 min" out of "300 m · Turn left". */
internal fun tripShort(text: String?): String? = text?.let { TRIP_SHORT.find(it)?.value?.replace(Regex("\\s+"), " ") }

private val TRIP_SHORT = Regex("""\d+(?:[.,]\d+)?\s?(?:km|mi|ft|m|min|h)\b""", RegexOption.IGNORE_CASE)

/** Fold Duo: a button from an activity's notification: its label and what it does. */
data class IslandButton(val label: String, val intent: android.app.PendingIntent)

/** Fold Duo: Clock apps, whose ongoing notification is a timer or stopwatch even while paused (not counting). */
/** Fold Duo: the screen recorder's notification (Samsung's, Android's own in System UI). */
private fun screenRecorder(sbn: StatusBarNotification): Boolean {
    val p = sbn.packageName
    if (p in SCREEN_RECORDERS || SCREEN_RECORDER_PACKAGE_WORDS.any { it in p }) return true
    // Whatever the app, a notification that says it is recording is not a trip. Said in the languages Fold Duo ships.
    val words = listOfNotNull(sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE),
        sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT),
        sbn.notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)).joinToString(" ").lowercase()
    return SCREEN_RECORDER_WORDS.any { it in words }
}
private val SCREEN_RECORDERS = setOf("com.samsung.android.app.smartcapture", "com.sec.android.app.screenrecorder",
    "com.samsung.android.screenrecorder", "com.samsung.android.game.gametools", "com.samsung.android.game.gamehome")
private val SCREEN_RECORDER_PACKAGE_WORDS = listOf("screenrecord", "screenrecorder", "smartcapture", "screencast")
private val SCREEN_RECORDER_WORDS = listOf("screen record", "recording screen", "screen capture", "enregistrement d", "enregistrement de l",
    "grabación de pantalla", "bildschirmaufnahme", "registrazione schermo", "gravação de ecrã", "gravação de tela")

private val CLOCK_APPS = setOf("com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock")

/** Fold Duo: the clock time in a paused timer's text ("04:32" out of "Paused · 04:32"), for the slim island. */
/** "24:58" or "1:02:03" as milliseconds. */
internal fun clockMillis(clock: String?): Long? = clock?.split(":")?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size in 2..3 }
    ?.fold(0L) { acc, part -> acc * 60 + part }?.times(1000)

internal fun timerClock(text: String?): String? = text?.let { Regex("""\d{1,2}:\d{2}(?::\d{2})?""").find(it)?.value }
