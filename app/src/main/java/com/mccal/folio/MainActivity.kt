package com.mccal.folio

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.lifecycle.repeatOnLifecycle
import android.app.role.RoleManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter

class MainActivity : ComponentActivity() {
    private val model: LauncherModel by viewModels()
    private lateinit var widgets: WidgetController
    internal lateinit var backups: BackupController
        private set
    internal lateinit var backgrounds: LauncherBackgroundController
        private set
    private val homeRequests = mutableIntStateOf(0)
    /** True when the Home press that made [homeRequests] count up found Folio already in front, with no overlay of its own open. */
    private val homeFromFront = mutableStateOf(false)
    /** Set when Folio stops (an app is in front) and cleared once it is back in front; a Home press while it is false is a press on Home. */
    private var stoppedSinceHome = true
    /**
     * Fold Duo: iOS-style Home motion around an app. Home pushes in a little as an app grows out of its icon, and comes back
     * from that zoom on a spring when you return, the way the iPhone's Home Screen settles behind a closing app.
     */
    private val homeZoom = androidx.compose.animation.core.Animatable(1f)
    private val homeZoomIn = mutableIntStateOf(0)
    private val homeZoomBack = mutableIntStateOf(0)
    /** Fold Duo: counts unlocks onto Home, each one zooming Home in like iPhone's unlock. */
    private val homeUnlockZoom = mutableIntStateOf(0)
    private var openedAppFromHome = false
    /** Fold Duo: the icon the last app was opened from, and the put-away into it playing now (ReturnToIconOverlay). */
    private var returnTarget: ReturnTarget? = null
    private val returnToIcon = androidx.compose.runtime.mutableStateOf<ReturnTarget?>(null)
    private var pendingReturn: ReturnTarget? = null
    private fun playReturn() { pendingReturn?.let { returnToIcon.value = it }; pendingReturn = null }
    private var resumedBefore = false
    private val searchRequests = mutableIntStateOf(0)
    /** Opened from Android Settings (Home app gear / "Additional settings in the app"). */
    private val settingsRequests = mutableIntStateOf(0)
    /** The requests Home has acted on, so one that already opened Settings doesn't open it again when Home draws anew. */
    internal val settingsRequestsSeen = RequestLatch()
    private val defaultHome = mutableStateOf(false)
    private val showFirstRun = mutableStateOf(false)
    private val showWhatsNew = mutableStateOf(false)
    private val whatsNewRequested = mutableStateOf(false)
    private val showDevBuild = mutableStateOf(false)
    /** A theme shared to Folio, waiting for Apply or Cancel. */
    private val sharedTheme = mutableStateOf<FolioTheme?>(null)
    private lateinit var setupExperience: SetupExperience
    private lateinit var status: DeviceStatusMonitor
    private lateinit var appearance: AppearanceStore
    private var appearanceLocationGeneration = 0
    private var appearancePermissionGeneration = -1
    private var appearanceLocationCancellation: CancellationSignal? = null
    private var timeReceiverRegistered = false
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { appearance.refresh(systemDark()) }
    }
    private val locationPermission = activityResultRegistry.register("duo.appearance.location", this,
        ActivityResultContracts.RequestPermission(), permissionResult@{ granted ->
        if (appearancePermissionGeneration != appearanceLocationGeneration || isDestroyed) return@permissionResult
        appearancePermissionGeneration = -1
        if (granted) requestAppearanceLocation(keepPending = true)
        else finishAppearanceLocation(getString(R.string.location_permission_wasn_t_granted_using))
    })
    private var openingDiscover = false
    private var shadeSetupDialog: android.app.AlertDialog? = null
    private var returningFromShadeSettings = false
    private var shadeSetupOwnsExternalUi = false
    private var recreatingShadeSetup = false
    // The gestures dialog asked to show while the build page or What's New was up; it shows when they close.
    private var shadeSetupWaiting = false
    // The gestures dialog is up (or waiting to be): the setup reminder card holds back until it's gone.
    private val shadeSetupUp = mutableStateOf(false)
    /**
     * Whether this phone sees Clear Badges When Opened ([FeatureGate.BADGES_WHEN_OPENED]). Read once in `onCreate`,
     * since asking the gate reads preferences and a redeemed supporter code restarts Folio anyway (CMP-9).
     */
    private var badgesGateOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // The wallpaper theme must be chosen before the window exists (switching to it starts the screen again).
        if (usesSystemWallpaper(this)) setTheme(R.style.Theme_Duo_Wallpaper)
        intent.dropUnreadableExtras() // an extra from another app that Folio cannot unpack must not crash Home
        super.onCreate(savedInstanceState)
        FolioMotion.initialize(this)
        setupExperience = SetupExperience(this)
        Installs.start(this); NewApps.load(this)
        badgesGateOpen = FeatureGate.BADGES_WHEN_OPENED.isOpen(this)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { syncStandByScreenSaver(this@MainActivity) }
        FocusScheduler.run(this)
        // Focus triggers (folding, charging, headphones): listen only while some Focus uses one.
        // Gated (FeatureGate.FOCUS_TRIGGERS): a phone the feature is shut for never registers a listener.
        if (FeatureGate.FOCUS_TRIGGERS.isOpen(this)) lifecycleScope.launch {
            model.state.map { st -> st.focusModes.any { it.triggers.any } }.distinctUntilChanged().collectLatest { listening ->
                if (listening) focusSignals(this@MainActivity).collect { model.onFocusSignals(it) }
            }
        }
        // Updates staged by the daily refresh while Folio was not running go in a little after start, once Home is up.
        if (FOLDDUO_MARKET && MarketAutoUpdate.enabled(this)) lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.delay(20_000)
            runCatching { MarketAutoUpdate.applyStaged(applicationContext, MarketSession(applicationContext, ModelLauncher(model, applicationContext))) }
        }
        // USER_PRESENT is a protected system broadcast delivered to runtime receivers.
        androidx.core.content.ContextCompat.registerReceiver(this, unlockReceiver, android.content.IntentFilter(Intent.ACTION_USER_PRESENT),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        showFirstRun.value = setupExperience.entryDecision(SetupExperience.hadLauncherState(this)) ==
            SetupEntryDecision.SHOW
        showWhatsNew.value = savedInstanceState == null && WhatsNew.shouldShow(this, firstRun = showFirstRun.value)
        // Folio Dev only: its builds keep one version name, so What's New never shows; this page is keyed to the commit.
        // Not tied to savedInstanceState: after an install the app is killed and Android restores Home from saved state, which
        // is exactly when a new build needs announcing. The commit check keeps it to once per build.
        showDevBuild.value = DevBuild.shouldShow(this)
        returningFromShadeSettings = savedInstanceState?.getBoolean(SHADE_SETTINGS_PENDING) == true
        val restoreShadeDialog = savedInstanceState?.getBoolean(SHADE_DIALOG_VISIBLE) == true
        appearance = AppearanceStore(this)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        widgets = WidgetController(this, model) { active ->
            LiveDiscover.setExternalResultPending(this, "main", "widget-setup", active)
        }.also { it.restore(savedInstanceState) }
        backups = BackupController(this, model, widgets) { active ->
            LiveDiscover.setExternalResultPending(this, "main", "layout-backup", active)
        }.also { it.restore() }
        // Which screen Home starts on, before anything reads the photo (a separate cover photo, LauncherBackgroundCache.onCover).
        LauncherBackgroundCache.showing(!resources.configuration.fitsRegularHomeLayout(), photoCoverSeparate(this))
        backgrounds = LauncherBackgroundController(this) { active ->
            LiveDiscover.setExternalResultPending(this, "main", "launcher-background", active)
        }
        status = DeviceStatusMonitor(this).also { lifecycle.addObserver(it) }
        lifecycle.addObserver(IslandEvents.Observer(this))
        PrivateRecording.load(this)
        // One notice when the private view goes on, none when it goes off (everything just returns).
        lifecycleScope.launch {
            PrivateRecording.started.collect { IslandEvents.notice(this@MainActivity, getString(R.string.recording_private_view_on), toastFallback = false) }
        }
        updateDefaultHome()
        if (savedInstanceState == null && intent.getStringExtra("duo_destination") == "search") searchRequests.intValue++
        if (savedInstanceState == null && opensSettings(intent)) {
            SoftwareUpdate.openRequested = intent.getBooleanExtra(SoftwareUpdate.EXTRA_OPEN_UPDATE, false)
            linkForSettingsRequest(intent.action, MarketAccess.isOpen(this))?.let { MarketLink.pending = it }
            settingsRequests.intValue++
        }
        if (savedInstanceState == null && takeMarketLink(intent)) settingsRequests.intValue++
        intent.removeExtra("duo_destination")
        // A recreated activity (rotation, fold, process restart) keeps the pending alert; the launch intent is used once.
        if (savedInstanceState == null) { takeSharedTheme(intent); takeSharedWallpaper(intent) }
        else sharedTheme.value = savedInstanceState.getString(PENDING_THEME)?.let(FolioTheme::fromJson)
        setContent {
            val savedState = model.state.collectAsStateWithLifecycle().value
            // Home is fully drawn once its own apps are in; at a start they come ahead of the rest.
            androidx.activity.compose.ReportDrawnWhen { savedState.homeReady }
            val safeMode = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(SafeMode.active) }
            // Battery Saver (Follow Battery Saver): drawn state only, eased in and out, never saved. Under Reduce Motion it is at once.
            val batterySaver = rememberBatterySaverOn()
            val powerStill = savedState.reduceMotion || androidx.compose.runtime.remember { reduceMotionEnabled(this@MainActivity) }
            val powerFactor by rememberPowerFactor(batterySaver && savedState.followBatterySaver, powerStill)
            val highContrast = rememberSystemHighContrast()
            // The on-off parts flip only when the fade is fully in or fully out; the glass values ease in between (PowerLook.effective).
            val powerFlags = androidx.compose.runtime.remember { booleanArrayOf(false) }
            powerFlags[0] = PowerLook.latch(powerFactor, powerFlags[0])
            val powerFlagsOn = powerFlags[0]
            val solidGlass = savedState.reduceTransparency || highContrast || PowerLook.solid(savedState, powerFlagsOn)
            val beforePower = FocusPages.effective(if (safeMode.value) SafeMode.effective(savedState) else savedState)
            // Fold Duo: folded, Home reads the cover's iPhone layout (LauncherState.forScreen).
            val screenConfig = androidx.compose.ui.platform.LocalConfiguration.current
            val homeScreen = layoutScreenFor(screenConfig.screenWidthDp.toFloat(), screenConfig.screenHeightDp.toFloat(), screenConfig.classScale)
            val state = rememberDisguised(PowerLook.effective(beforePower, powerFactor, powerFlagsOn)
                .let { if (savedState.reduceTransparency || highContrast) it.withSolidGlass() else it }.forScreen(homeScreen))
            val settingsLook = if (PowerLook.stills(savedState, powerFlagsOn)) PowerLook.forSettings(state, beforePower, powerFactor, savedState.reduceTransparency || highContrast) else null
            androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(31_000); SafeMode.markStable(this@MainActivity) }
            // A restored backup (or its Undo) rewrote the saved look: Home reads it again, so a later change in Settings
            // doesn't save the old mode and accent back over it.
            val appearanceReload = AppearanceReload.revision.intValue
            androidx.compose.runtime.LaunchedEffect(appearanceReload) { if (appearanceReload > 0) appearance.reloadFromPreferences(systemDark()) }
            // The island and Notification Center show a swapped app by its stand-in while the private view is on.
            val privateView by PrivateRecording.on.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(state.apps) { PrivateRecording.standIns.value = swappedByPackage(state.apps) }
            // Saveable: a theme or language change recreates the activity, and the answer must not be asked again.
            val safeAcknowledged = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            if (safeMode.value && !safeAcknowledged.value) AlertDialog(onDismissRequest = {}, dismissible = false,
                title = { androidx.compose.material3.Text(getString(R.string.folio_started_in_safe_mode)) },
                text = { androidx.compose.material3.Text(stringResource(R.string.folio_closed_unexpectedly_twice_so_opt)) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { SafeMode.exit(this@MainActivity); safeMode.value = false }) {
                    androidx.compose.material3.Text(getString(R.string.restart_normally)) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { safeAcknowledged.value = true }) {
                    androidx.compose.material3.Text(getString(R.string.continue_in_safe_mode)) } })
            // After a crash or a freeze, offer to report it once, on the next launch. Safe Mode already has its own
            // alert for repeated crashes, so this waits until that one is answered rather than stacking on top of it.
            val unreported = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<java.io.File?>(null) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                unreported.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Diagnostics.unaskedFailure(this@MainActivity) }
            }
            val reportScope = androidx.compose.runtime.rememberCoroutineScope()
            if (unreported.value != null && (!safeMode.value || safeAcknowledged.value)) AlertDialog(
                onDismissRequest = { unreported.value?.let { Diagnostics.markAsked(this@MainActivity, it) }; unreported.value = null },
                title = { androidx.compose.material3.Text(stringResource(R.string.folio_closed_unexpectedly)) },
                text = { androidx.compose.material3.Text(stringResource(R.string.send_a_report_to_help_fix_it)) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = {
                    val report = unreported.value
                    unreported.value = null
                    reportScope.launch {
                        if (Diagnostics.send(this@MainActivity, email = true)) report?.let { Diagnostics.markAsked(this@MainActivity, it) }
                        else IslandEvents.notice(this@MainActivity, getString(R.string.the_report_couldn_t_be_opened))
                    }
                }) { androidx.compose.material3.Text(stringResource(R.string.send_report)) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = {
                    unreported.value?.let { Diagnostics.markAsked(this@MainActivity, it) }; unreported.value = null
                }) { androidx.compose.material3.Text(stringResource(R.string.not_now)) } })
            val wantsNetworkType = state.verticalStatus && state.statusStyle.showNetworkType
            androidx.compose.runtime.LaunchedEffect(wantsNetworkType) { status.setNetworkTypeWanted(wantsNetworkType) }
            val deviceStatus = ScreenshotMode.status(status.state.collectAsStateWithLifecycle().value, ScreenshotMode.on.collectAsStateWithLifecycle().value)
            // Folio shows its own status in the rail, so hide Android's status bar on Home (it
            // stays in apps, and a swipe from the very top edge reveals it briefly).
            androidx.compose.runtime.LaunchedEffect(state.verticalStatus) {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    if (state.verticalStatus) hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                    else show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                }
            }
            val overlayOpen = topPanel.value != null || spotlightVisible.value || LauncherSheets.isOpen(this@MainActivity) ||
                // Only a Lock Cover that's actually drawn blurs Home (turning the setting off mid-way must not leave a blur).
                (lockCoverVisible.value && state.lockCover)
            MotionSpeed.current = state.motionSpeed
            // The trail for bug reports: what was open, and a heartbeat while Home is showing.
            val overlayName = listOfNotNull(topPanel.value?.name, getString(R.string.spotlight).takeIf { spotlightVisible.value },
                "sheet".takeIf { LauncherSheets.isOpen(this@MainActivity) }, getString(R.string.lock_cover).takeIf { lockCoverVisible.value && state.lockCover })
                .joinToString(" + ").ifEmpty { null }
            androidx.compose.runtime.LaunchedEffect(overlayName) { Diagnostics.event(overlayName?.let { "Open: $it" } ?: getString(R.string.nothing_open_over_home)) }
            val regular = androidx.compose.ui.platform.LocalConfiguration.current.fitsRegularHomeLayout()
            androidx.compose.runtime.LaunchedEffect(regular) { Diagnostics.event(if (regular) getString(R.string.unfolded_layout) else getString(R.string.folded_layout)) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                    while (true) { kotlinx.coroutines.delay(30_000); Diagnostics.checkpoint(this@MainActivity, visible = true) }
                }
            }
            // What the overlay spring blurs Home for: everything above except a window that fades the blur itself (the held-icon menu).
            val overlayBlurs = topPanel.value != null || spotlightVisible.value || LauncherSheets.wantsHomeBlur(this@MainActivity) ||
                (lockCoverVisible.value && state.lockCover)
            val overlayProgress by rememberSettlingProgress(if (overlayBlurs) 1f else 0f,
                MotionSpeed.spring(.86f, androidx.compose.animation.core.Spring.StiffnessMediumLow))
            // A menu row that opens a sheet (Rename, Remove App) swaps the menu's own blur for the overlay's in one composition: the
            // overlay's blur is on from that frame instead of a few frames into its spring, so Home is never sharp in between.
            val ownBlurOpen = LauncherSheets.isOpen(this@MainActivity) && !LauncherSheets.wantsHomeBlur(this@MainActivity)
            val ownBlurWasOpen = androidx.compose.runtime.remember { booleanArrayOf(false) }
            val blurFromStart = androidx.compose.runtime.remember(overlayBlurs) { overlayBlursFromStart(overlayBlurs, ownBlurWasOpen[0]) }
            androidx.compose.runtime.SideEffect { ownBlurWasOpen[0] = ownBlurOpen }
            // Something of Folio's own is over Home, or still fading off it; the clock ink sample must not look at that.
            val overlayOpenNow by androidx.compose.runtime.rememberUpdatedState(overlayOpen)
            val homeCovered by androidx.compose.runtime.remember {
                androidx.compose.runtime.derivedStateOf { overlayOpenNow || overlayProgress > .02f || LauncherPages.isOpen(this@MainActivity) }
            }
            // A back swipe that closed Spotlight or a panel keeps its preview until the close ends; the next one starts clean (MO7).
            val overlayShowing = topPanel.value != null || spotlightVisible.value
            androidx.compose.runtime.LaunchedEffect(overlayShowing) { if (overlayShowing) OverlayBack.swipe.snapTo(0f) }
            val backdropBlurPx = with(androidx.compose.ui.platform.LocalDensity.current) { (state.panelBlur * 32).dp.toPx() }
            val backdropBlur = androidx.compose.runtime.remember(backdropBlurPx) {
                androidx.compose.ui.graphics.BlurEffect(backdropBlurPx, backdropBlurPx, androidx.compose.ui.graphics.TileMode.Clamp)
            }
            // Behind Notification Center and Control Center the blur is one picture: Home is captured once when the panel opens, blurred once off
            // the main thread and faded in, instead of blurring Home's live layer on every frame of the open and the close (PNL-8). Spotlight and
            // the sheets keep the live blur. If the picture cannot be made, the live blur is used for that panel.
            val homeLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
            val smallLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
            val folderBlurLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
            val menuBlurLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
            val pictureDensity = androidx.compose.ui.platform.LocalDensity.current
            val pictureDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
            var panelSession by androidx.compose.runtime.remember { mutableStateOf(false) }
            val panelBackdropHolder = androidx.compose.runtime.remember { PanelBackdropHolder() }
            val panelBackdrop = panelBackdropHolder.image
            var panelSnapshotFailed by androidx.compose.runtime.remember { mutableStateOf(false) }
            val panelOpen = topPanel.value != null
            // A picture is on its way (the same early exits as the capture below), so the panel shows frosted glass until it arrives.
            val panelStandIn = (panelOpen || panelSession) && panelBackdrop == null && !panelSnapshotFailed && !SafeMode.active &&
                !(state.systemWallpaper && this@MainActivity.showsWallpaper) &&
                panelBackdropSnapshotWanted(backdropBlurPx, LauncherPages.isOpen(this@MainActivity), SettingsPeek.value != null, SafeMode.active)
            androidx.compose.runtime.LaunchedEffect(panelOpen) {
                if (!panelOpen) return@LaunchedEffect
                panelSession = true; panelSnapshotFailed = false
                // With Android's own wallpaper showing through, Home's layer is transparent around its icons and text: a picture of it would
                // let the sharp Home show through, so that case keeps the live blur.
                if (state.systemWallpaper && this@MainActivity.showsWallpaper) { panelSnapshotFailed = true; return@LaunchedEffect }
                // Safe Mode takes no pictures at all: the live blur stands in, as when a picture cannot be made.
                if (SafeMode.active) { panelSnapshotFailed = true; return@LaunchedEffect }
                if (!panelBackdropSnapshotWanted(backdropBlurPx, LauncherPages.isOpen(this@MainActivity), SettingsPeek.value != null, SafeMode.active)) return@LaunchedEffect
                try {
                    // Shrunk on the GPU to a quarter first, so reading the picture back costs a sixteenth of the pixels and never holds up a frame.
                    val full = homeLayer.size
                    val quarter = androidx.compose.ui.unit.IntSize((full.width / 4).coerceAtLeast(1), (full.height / 4).coerceAtLeast(1))
                    smallLayer.record(pictureDensity, pictureDirection, quarter) {
                        scale(.25f, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawLayer(homeLayer) }
                    }
                    val shot = smallLayer.toImageBitmap()
                    val side = (360 - 240 * state.panelBlur.coerceIn(0f, 1f)).toInt()
                    // The software copy the blur reads is made for it alone, so it is given back as soon as the blurred picture exists.
                    val blurred = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        PanelBackdrop.blurAndRelease(shot.asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false)) { FrostBlur.blurred(it, maxSide = side) }
                    }
                    panelBackdropHolder.put(blurred)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { panelSnapshotFailed = true }
            }
            // Gone with the panel's close, not before: the picture stays under the dim while it settles shut.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                snapshotFlow { overlayProgress <= .02f && topPanel.value == null }.collect { settled ->
                    if (settled) {
                        panelSession = false; panelBackdropHolder.drop()
                        // The reference is gone now; the bitmap is given back after two frames, when none can still be drawing it.
                        androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { }
                        panelBackdropHolder.recycleRetired()
                    }
                }
            }
            DuoTheme(appearance.state.dark) { val notificationItems = IslandListenerService.notifications.collectAsStateWithLifecycle().value
            // Progress ticks for every install session on the phone. Kept as a State that nothing here reads, so a tick
            // reaches only the icons that are installing (see LocalInstallProgress) instead of recomposing all of Home.
            val installProgress = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(emptyMap<String, Float>()) }
            // Only while Folio is on screen (STARTED), as collectAsStateWithLifecycle was: a tick the UI can't draw costs nothing.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                    Installs.active.collect { sessions -> installProgress.value = sessions.values.associate { it.packageName to it.progress } }
                }
            }
            val newApps = NewApps.packages.collectAsStateWithLifecycle().value
            // The Discover host is a not-touchable window stacked above the keyboard; Android drops every key
            // tap "due to occlusion" while it exists. Remove it whenever a keyboard can be up.
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            val imeUp = WindowInsets.isImeVisible ||
                WindowInsets.imeAnimationTarget.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            val typing = spotlightVisible.value || imeUp
            androidx.compose.runtime.DisposableEffect(typing) {
                if (typing) LiveDiscover.setExternalResultPending(this@MainActivity, "main", "keyboard", true)
                onDispose { if (typing) LiveDiscover.setExternalResultPending(this@MainActivity, "main", "keyboard", false) }
            }
            val clearedBadges = BadgeClears.cleared.collectAsStateWithLifecycle().value
            // Recent-app dots (Beta): refreshed every minute while Home is showing.
            val recentPackages by androidx.compose.runtime.produceState(emptySet<String>(), state.dockRecentDots) {
                if (!state.dockRecentDots) { value = emptySet(); return@produceState }
                lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                    while (true) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { RecentUse.packages(this@MainActivity) }
                        kotlinx.coroutines.delay(60_000)
                    }
                }
            }
            val iconsAreDark by androidx.compose.runtime.produceState<Boolean?>(null, state.apps) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    iconsMostlyDark(state.apps.filter { LiveIcons.kind(this@MainActivity, it.packageName) == null && it.shortcutId == null }.map { it.icon })
                }
            }
            val postedTallies = androidx.compose.runtime.remember(notificationItems, clearedBadges) { BadgeClears.tallies(notificationItems, clearedBadges) }
            val postedBadges = androidx.compose.runtime.remember(postedTallies) { postedTallies.mapValues { it.value.count } }
            val badgeDots = androidx.compose.runtime.remember(postedTallies) { postedTallies.filterValues { !it.exact }.keys }
            // Clear Badges When Opened: the counts already seen are hidden, and a seen count follows its app down when
            // notifications go away elsewhere. Nothing of this runs while the switch is off or the gate is shut.
            val clearsBadgesWhenOpened = clearsBadgesWhenOpened(state.badgesWhenOpened)
            val seenBadges = if (clearsBadgesWhenOpened) state.badgesSeen else emptyMap()
            val badgeCounts = androidx.compose.runtime.remember(postedBadges, seenBadges) { BadgesWhenOpened.visible(postedBadges, seenBadges) }
            if (clearsBadgesWhenOpened) androidx.compose.runtime.LaunchedEffect(postedBadges) { model.trimBadgesSeen(postedBadges) }
            androidx.compose.runtime.SideEffect { latestNotifications = notificationItems }
            val wallpaperTone = if (FOLDDUO_WEATHER_WALLPAPER && state.weatherWallpaper && !state.systemWallpaper) weatherWallpaperTone()
                else if (FOLDDUO_PHOTO_SHUFFLE && state.photoShuffle && !state.systemWallpaper) photoShuffleTone()
                else rememberWallpaperTone(state.systemWallpaper, LocalDuoPalette.current.dark)
            // Re-read on every resume so turning Remove animations on/off applies without restarting.
            val reduceMotionState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(reduceMotionEnabled(this@MainActivity)) }
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { reduceMotionState.value = reduceMotionEnabled(this@MainActivity); onPauseOrDispose { } }
            // Folio's own Reduce Motion, or Android's Remove animations: the same flag to every screen.
            val reduceMotion = reduceMotionState.value || state.reduceMotion || PowerLook.stills(savedState, powerFlagsOn)
            // While Duo Fold Live's animation is on, Folio's own fold effect and stay-awake helper step aside (DuoFoldLiveLink).
            val duoFoldLive by DuoFoldLiveLink.rememberActive()
            // Fold Duo: Night Home. A Focus with Dark Appearance on (Sleep, by default) turns Home's icons Dark while it is on.
            val nightDark = FOLDDUO_NIGHT_HOME && state.focusModes.firstOrNull { it.id == state.activeFocus }?.darkTheme == true
            val iconStyle = if (nightDark && state.iconStyle != IconStyle.CLEAR) IconStyle.DARK else state.iconStyle
            val followsWallpaper = state.iconTintFromWallpaper || state.accentFromWallpaper
            val wallpaperTint = if (followsWallpaper) wallpaperIconTint(wallpaperTone) else null
            // Fold Duo: while the wallpaper's colors are still being read (a start, a fold), its last tint stands in rather
            // than the stored swatch color, which made icons flash another color and stay that way.
            val iconTint = if (followsWallpaper) (wallpaperTint ?: model.lastIconTint())?.toLong()?.and(0xFFFFFFFFL) ?: state.iconTint else state.iconTint
            // Fold Duo: Dark and Tinted icons are drawn once as they load, iOS 18 style (IconAppearance), from this look; never
            // from a wallpaper whose colors aren't known yet.
            androidx.compose.runtime.LaunchedEffect(iconStyle, iconTint, state.iconDarkAuto, followsWallpaper && wallpaperTint == null) {
                if (followsWallpaper && wallpaperTint == null) return@LaunchedEffect
                model.applyIconAppearance(iconStyle, iconTint.toInt(), state.iconDarkAuto && !nightDark)
            }
            androidx.compose.runtime.CompositionLocalProvider(
                LocalWallpaperTone provides wallpaperTone,
                LocalGlassLook provides GlassLook(state.widgetGlass, state.glassOutline),
                // Android's wallpaper behind Home leaves Liquid Glass nothing of Folio's to bend, so Home's elements see it as off (LiquidGlass.behind).
                LocalLiquidGlass provides (LiquidGlassPeek.value ?: state.liquidGlass).behind(state.systemWallpaper && this@MainActivity.showsWallpaper)
                    .behindWeather(FOLDDUO_WEATHER_WALLPAPER && state.weatherWallpaper && !state.systemWallpaper),
                LocalSolidGlass provides solidGlass,
                LocalSettingsLook provides settingsLook,
                LocalPowerLookOn provides (settingsLook != null),
                LocalFolderLook provides FolderLook(state.folderColumns, state.folderBackground),
                LocalLabelSize provides state.labelSize,
                LocalDeviceStatus provides deviceStatus,
                LocalReduceMotion provides reduceMotion,
                LocalHomeCovered provides homeCovered,
                LocalHinge provides rememberHinge(this@MainActivity),
                // Tablets and desktop windows draw Folio proportionally larger instead of a phone-sized layout lost in a
                // big window; phones and foldables stay at exactly the system density (see uiScale).
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.platform.LocalDensity.current.let { d ->
                    val config = androidx.compose.ui.platform.LocalConfiguration.current
                    val scale = uiScale(config.screenWidthDp.toFloat(), config.screenHeightDp.toFloat(), config.classScale)
                    if (scale == 1f) d else androidx.compose.ui.unit.Density(d.density * scale, d.fontScale)
                },
                LocalTintOptions provides tintOptionsFor(state, androidx.compose.ui.platform.LocalConfiguration.current.fitsRegularHomeLayout()),
                LocalSurfaceHaptics provides (if (state.haptics) iosHaptics(androidx.compose.ui.platform.LocalHapticFeedback.current) else NoHaptics),
                androidx.compose.ui.platform.LocalHapticFeedback provides (if (state.haptics) iosHaptics(androidx.compose.ui.platform.LocalHapticFeedback.current) else NoHaptics),
                LocalAppLock provides (if (FOLDDUO_APP_LOCK) AppLockAccess(state.lockedApps) { app, locked ->
                    // Taking the lock off asks for the fingerprint too, as iOS does.
                    if (locked) model.setAppLocked(app.id, true) else unlockApp(app) { model.setAppLocked(app.id, false) }
                } else null),
                LocalAppPairing provides (if (FOLDDUO_APP_PAIRS) AppPairingAccess(start = { app -> startPairing(app) },
                    remove = { app -> model.removeAppPair(app.id) }) else null),
                LocalOpenBeside provides (if (FOLDDUO_OPEN_BESIDE) ({ app: AppEntry -> startBeside(app) }) else null),
                LocalTintedLook provides (if (FOLDDUO_TINTED_WIDGETS && iconStyle == IconStyle.TINTED && IconAppearance.bakes(IconStyle.TINTED))
                    androidx.compose.ui.graphics.Color(iconTint) else null),
                LocalFoldDuoAccent provides (if (state.accentFromWallpaper) wallpaperIconTint(wallpaperTone)?.let { androidx.compose.ui.graphics.Color(it) } else null),
                LocalIconLook provides IconLook(iconStyle, androidx.compose.ui.graphics.Color(iconTint), state.iconShape, state.iconPack, privateBadgeStyle(state.badgeStyle, privateView), state.badgeColor, state.liveIcons, state.liveIconLook, state.badgeLook, state.badgeSize),
                LocalFocusLock provides FocusPages.lock(savedState),
                LocalAppIconStyles provides state.appIconStyles,
                LocalIconsAreDark provides iconsAreDark,
                LocalRecentPackages provides recentPackages,
                LocalSwappedApps provides androidx.compose.runtime.remember(state.apps) { swappedByPackage(state.apps) },
                LocalBadgeCounts provides badgeCounts, LocalBadgeDots provides badgeDots, LocalInstallProgress provides installProgress, LocalNewApps provides newApps, LocalFolderColors provides state.folderColors) { FoldTransitionHost(!duoFoldLive && FeatureScopes.on(state.featureScopes, DUET_ID, state.foldEffect,
                    screenFor(androidx.compose.ui.platform.LocalConfiguration.current.fitsRegularHomeLayout())), state.foldIntensity, state.stayAwakeOnFold && !duoFoldLive,
                    // Reduce Motion: a plain shade, no frost, tilt, shrink or picture moving (DYN-11: motion becomes a fade).
                    state.foldSnapshot && !reduceMotion, state.haptics,
                    if (reduceMotion) com.mccal.folio.duet.DuetStyles.reducedMotion(state.duet.resolved()) else state.duet.resolved(), state.duet.plays,
                    reduceMotion = reduceMotion,
                    coverKey = listOf(state.homeSlots, state.dock, state.widgetPlacements, state.folders, state.compact)) {
                // Fold Duo: Home pushes in as an app opens and springs back when you return, like iOS.
                androidx.compose.runtime.LaunchedEffect(homeZoomIn.intValue) {
                    if (homeZoomIn.intValue == 0 || reduceMotion) return@LaunchedEffect
                    homeZoom.animateTo(HOME_ZOOM_OUT, androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    // An app that opened in a window over Home (or did not open) never stops Home: settle back here.
                    kotlinx.coroutines.delay(1_500)
                    if (this@MainActivity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) homeZoom.animateTo(1f, HOME_ZOOM_SPRING)
                }
                // Fold Duo: unlocking onto Home, the icons arrive from a little larger and settle, as on iPhone.
                androidx.compose.runtime.LaunchedEffect(homeUnlockZoom.intValue) {
                    if (homeUnlockZoom.intValue == 0 || reduceMotion || !FOLDDUO_UNLOCK_ZOOM) return@LaunchedEffect
                    homeZoom.snapTo(UNLOCK_ZOOM_FROM)
                    homeZoom.animateTo(1f, UNLOCK_ZOOM_SPRING)
                }
                androidx.compose.runtime.LaunchedEffect(homeZoomBack.intValue) {
                    if (homeZoomBack.intValue == 0) return@LaunchedEffect
                    if (reduceMotion) homeZoom.snapTo(1f) else homeZoom.animateTo(1f, HOME_ZOOM_SPRING)
                }
                // The launcher blurs behind every overlay with the same spring the overlay uses.
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()
                    .graphicsLayer {
                    // Scale only: a see-through Home would be drawn offscreen every frame, which is what made closing an app stutter.
                    val zoom = homeZoom.value
                    scaleX = zoom; scaleY = zoom
                    val p = overlayProgress
                    // Fixed radius while any overlay is showing: a constant blur is cached by the RenderThread,
                    // whereas animating the radius re-blurred the whole Home every frame (~14ms of GPU per
                    // frame). The overlay's scrim fades in over it, which hides the switch.
                    renderEffect = if ((p > .02f || blurFromStart) && backdropBlurPx >= 2f && !LauncherPages.isOpen(this@MainActivity) && SettingsPeek.value == null &&
                        (!panelSession || panelSnapshotFailed)) backdropBlur else null
                }
                    // Home is recorded into a layer of its own so a panel can take its picture; the effect above sits outside it.
                    .then(if (backdropBlurPx >= 2f) androidx.compose.ui.Modifier.drawWithContent {
                        homeLayer.record { this@drawWithContent.drawContent() }
                        // An open folder fades Home's blurred copy in over the sharp one with its own opening (FolderBlur), instead of waiting for the overlay spring.
                        val folderBlur = if (LauncherPages.isOpen(this@MainActivity) || SettingsPeek.value != null) 0f else FolderBlur.level(this@MainActivity)
                        if (folderBlur > 0f) drawFolderBlur(homeLayer, folderBlurLayer, backdropBlur, folderBlur) else drawLayer(homeLayer)
                    } else androidx.compose.ui.Modifier)) {
                HapticSurfaceHost(HapticSurface.HOME, state.hapticOff) { LauncherScreen(state, model, widgets, homeRequests.intValue, homeFromFront = homeFromFront.value,
                    onLaunch = { launchApp(it) }, onMakeDefault = ::makeDefault, onAppInfo = ::appInfo,
                    isDefaultHome = defaultHome.value, deviceStatus = deviceStatus, onStatusMode = ::setStatusMode, onWallpaperPreview = ::previewWallpaper,
                    onDiscover = ::openDiscover, searchRequests = searchRequests.intValue, settingsRequests = settingsRequests.intValue,
                    onLaunchFrom = ::launchApp, onGoogleSearch = ::openGoogleSearch,
                    appearance = appearance.state,
                    onAppearanceMode = { cancelAppearanceLocation(); appearance.setMode(it, systemDark()) },
                    onAppearanceAccent = { appearance.setAccent(it, systemDark()) },
                    onAppearanceManual = { place, lat, lon -> cancelAppearanceLocation(); appearance.setManual(place, lat, lon, systemDark()) },
                    onAppearanceDeviceLocation = ::useAppearanceLocation,
                    onAppearanceClear = { cancelAppearanceLocation(); appearance.clearLocation(systemDark()) },
                    showFirstRun = showFirstRun.value,
                    onFinishFirstRun = ::finishFirstRun,
                    onShadeSetup = ::showShadeSetup, onShowWelcome = { SetupReplay.active = true; showFirstRun.value = true }, onShowWhatsNew = { whatsNewRequested.value = true }) }
                }
                // The held-icon menu's blur: Home's blurred picture over the sharp one, on a layer of its own. The picture is recorded once
                // when the menu registers; after that only this layer's opacity follows the menu (MenuBlur), so Home is not drawn again.
                if (backdropBlurPx >= 2f) androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()
                    .graphicsLayer {
                        alpha = menuBlurAlpha(MenuBlur.active(this@MainActivity), MenuBlur.level(this@MainActivity),
                            hidden = LauncherPages.isOpen(this@MainActivity) || SettingsPeek.value != null)
                    }
                    .drawBehind {
                        if (!MenuBlur.active(this@MainActivity)) return@drawBehind
                        menuBlurLayer.renderEffect = backdropBlur
                        menuBlurLayer.record(size = homeLayer.size) { drawLayer(homeLayer) }
                        drawLayer(menuBlurLayer)
                    })
                // StandBy's ways in (Settings › Fold & Displays): half-open as before, and behind the 0.6.8 gate,
                // charging on its side and a tent on the cover.
                val standByMore = androidx.compose.runtime.remember { FeatureGate.STANDBY_CHARGING.isOpen(this@MainActivity) }
                val standBy2Open = rememberGateOpen(FeatureGate.STANDBY_2)
                val standByConfig = resolveStandByConfig(
                    state = state,
                    gateOpen = standBy2Open,
                    onCover = !androidx.compose.ui.platform.LocalConfiguration.current.fitsRegularHomeLayout(),
                )
                val standByShowing = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                val halfOpenPose = rememberHalfOpenPose(this@MainActivity)
                val hinge = androidx.compose.runtime.remember { hasHinge(this@MainActivity) }
                val standByWays = StandByWays(
                    halfOpen = state.standBy && hinge,
                    charging = standByMore && state.standByCharging,
                    tent = standByMore && state.standByTent && hinge,
                    offCharger = standByConfig.activePackage && standByConfig.offCharger,
                )
                val standBySignals = rememberStandBySignals(this@MainActivity, standByWays, deviceStatus.charging, halfOpenPose != null, batteryLevel = deviceStatus.battery)
                StandByOverlay(standByWay(standByWays, standBySignals), standByWay(standByWays, standBySignals.copy(still = true)) != null,
                    halfOpenPose, blocked = overlayOpen, status = deviceStatus, onShowing = { standByShowing.value = it }, config = standByConfig,
                    onStudyFocus = { working ->
                        // Fold Duo: Study's Work Focus, only when no other Focus is on, and taken off only if Study put it on.
                        val s = model.state.value
                        if (working && s.activeFocus == null && s.focusModes.any { it.id == "work" }) { model.setFocus("work", byHand = false); studyFocusOn = true }
                        else if (!working && studyFocusOn) { if (s.activeFocus == "work") model.setFocus(null, byHand = false); studyFocusOn = false }
                    })
                // Fold Duo: the app put away into its icon as you come back (iPhone's close).
                if (FOLDDUO_RETURN_TO_ICON) returnToIcon.value?.let { target ->
                    if (reduceMotion || standByShowing.value || overlayOpen) androidx.compose.runtime.LaunchedEffect(target) { returnToIcon.value = null }
                    else ReturnToIconOverlay(target) { returnToIcon.value = null }
                }
                // Simple Mode: nothing appears by itself over Simple Home. Held, not marked seen, so each still shows after.
                val simpleQuiet = state.simple != null
                // Nothing draws over StandBy while it's up: the headphones card, the setup reminder and the island wait.
                AudioDeviceCard("BLUETOOTH" !in state.islandEventsOff, blocked = overlayOpen || standByShowing.value || simpleQuiet || backups.onScreen)
                // One prompt at a time: the card also waits while the gestures dialog or a backup step is up, and comes back after.
                SetupReminderCard(defaultHome.value, blocked = simpleQuiet || overlayOpen || standByShowing.value || showFirstRun.value || !defaultHome.value || shadeSetupUp.value ||
                    backups.onScreen, onMakeDefault = ::makeDefault,
                    onShadeSetup = ::showShadeSetup) { SettingsLink.page = CustomizationPage.PERMISSIONS; settingsRequests.intValue++ }
                sharedTheme.value?.let { theme ->
                    AlertDialog(onDismissRequest = { sharedTheme.value = null },
                        title = { androidx.compose.material3.Text(stringResource(R.string.apply_1, theme.name)) },
                        text = { androidx.compose.material3.Text(stringResource(R.string.this_changes_icons_badges_glass_text_on)) },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = { model.applyTheme(theme); sharedTheme.value = null }) {
                            androidx.compose.material3.Text(getString(R.string.apply)) } },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { sharedTheme.value = null }) {
                            androidx.compose.material3.Text(getString(R.string.cancel)) } })
                }
                // The gestures dialog never opens on top of either sheet: it waits here and shows once both are closed.
                val startupSheet = startupSheetUp()
                androidx.compose.runtime.LaunchedEffect(startupSheet) {
                    if (!startupSheet && shadeSetupWaiting) { shadeSetupWaiting = false; showShadeSetup() }
                }
                // After What's New, not on top of it: the build page waits until that sheet has been closed. It waits the
                // same way for a backup's picker, review or restore message, which a new build often comes back to.
                if (!simpleQuiet && (showDevBuild.value || DevBuild.reopen.intValue > 0) && !showWhatsNew.value && !whatsNewRequested.value &&
                    !backups.onScreen) DevBuild.load(this@MainActivity)?.let { dev ->
                    val before = androidx.compose.runtime.remember { DevBuild.seen(this@MainActivity) }
                    DevBuildSheet(dev, before) { showDevBuild.value = false; DevBuild.reopen.intValue = 0; DevBuild.markSeen(this@MainActivity, dev) }
                }
                if (!simpleQuiet && (showWhatsNew.value || whatsNewRequested.value)) WhatsNewSheet(
                    // A beta build offers the testers' list from here; it closes this sheet and opens Settings on that page.
                    onWhatToTest = if (WhatToTest.available(SoftwareUpdate.installedVersion(this@MainActivity), packageName)) ({
                        showWhatsNew.value = false; whatsNewRequested.value = false; WhatsNew.markSeen(this@MainActivity)
                        SettingsLink.page = CustomizationPage.WHAT_TO_TEST; settingsRequests.intValue++
                    }) else null) { showWhatsNew.value = false; whatsNewRequested.value = false; WhatsNew.markSeen(this@MainActivity) }
                // With live activities in the side rail, the camera island on Home keeps only its brief events.
                // Fold Duo: the resting pill keeps the island at the camera even with live activities off, like iPhone's.
                if (FoldDuoCuts.ISLAND && (state.island || state.islandIdle) && !standByShowing.value) CutoutIsland(IslandListenerService.activity.collectAsStateWithLifecycle().value
                    ?.takeIf { state.island }
                    ?.takeUnless { it is IslandActivity.Call && "CALL" in state.islandEventsOff }
                    ?.takeUnless { state.railActivities && state.verticalStatus && !overlayOpen }, state.islandEventsOff + "BLUETOOTH", idlePill = state.islandIdle) {
                    IslandListenerService.open(this@MainActivity, it)
                }
                // Fold Duo: the island by the side key, only while a live activity runs (SideKeyIsland).
                if (FOLDDUO_SIDE_ISLAND && state.island && !standByShowing.value && !overlayOpen) SideKeyIsland(
                    IslandListenerService.activity.collectAsStateWithLifecycle().value
                        ?.takeUnless { it is IslandActivity.Call && "CALL" in state.islandEventsOff }) {
                    IslandListenerService.open(this@MainActivity, it)
                }
                // Fold Duo: no panels of its own: a swipe down opens Android's notifications and Quick Settings.
                HapticSurfaceHost(HapticSurface.SPOTLIGHT, state.hapticOff) { SpotlightOverlay(spotlightVisible.value, { OverlayBack.shown(overlayProgress, OverlayBack.swipe.value) }, state, onClose = { spotlightVisible.value = false },
                    onLaunch = { launchApp(it) },
                    // A Folio setting found in Spotlight: Settings opens on its page and scrolls to the row, as a result in Settings search does.
                    onOpenFolioSetting = { page, row -> SettingsFocus.label = row; SettingsLink.page = page; settingsRequests.intValue++ },
                    onAddToHome = { app ->
                        // Stays open, so more can be added; the row turns into "On Home" by itself.
                        model.setPinned(app.id, true)
                        IslandEvents.notice(this@MainActivity, getString(R.string.added_to_home, app.label), app.icon)
                    }) }
                // Last, so the corners sit above everything in Home's window.
                if (state.roundedCorners) RoundedScreenCorners(state.cornerRadius.dp)
            } } }
        }
        FoldRenderExperiment.attach(this)
        // Reassert the token after recreation (and after process restoration, where the
        // in-memory owner set is empty) before any external UI can uncover Discover.
        if (returningFromShadeSettings || restoreShadeDialog) ownShadeSetupExternally()
        if (restoreShadeDialog || (savedInstanceState == null && intent.getStringExtra("duo_destination") == "shade_setup")) window.decorView.post { if (!isFinishing && !isDestroyed) showShadeSetup() }
    }

    override fun onStart() {
        super.onStart(); widgets.host.startListening()
        Diagnostics.event("Widgets listening") // english-only
        // A new build can also arrive while this activity is alive in a restored task, so look again each time it starts.
        if (!showDevBuild.value && DevBuild.shouldShow(this)) showDevBuild.value = true
        if (!timeReceiverRegistered) {
            ContextCompat.registerReceiver(this, timeReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_DATE_CHANGED)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            timeReceiverRegistered = true
        }
        appearance.refresh(systemDark())
        listenForRecording()
    }

    private val recordingWatch = RecordingWatch(PrivateViewState.ACTIVITY)

    /**
     * Android 15+: is Folio's window in a screen recording or share? Registered while Folio is on screen. The overlay
     * service listens on its own for as long as it runs, so a recording of another app is still seen when this stops.
     */
    private fun listenForRecording() = recordingWatch.start(windowManager, mainExecutor)

    override fun onStop() {
        recordingWatch.stop(windowManager)
        // The app is in front now: Home waits pushed in, so it can settle back when you return (iOS).
        if (openedAppFromHome && !isChangingConfigurations) lifecycleScope.launch { homeZoom.snapTo(HOME_ZOOM_OUT) }
        stoppedSinceHome = true
        Diagnostics.panelClosed(topPanel.value, PanelClose.HOME_STOPPED)
        closeOverlays() // never come back to a blurred Home
        if (timeReceiverRegistered) { unregisterReceiver(timeReceiver); timeReceiverRegistered = false }
        widgets.host.stopListening(); Diagnostics.event("Widgets stopped listening (Home stopped)"); model.flushPending(); super.onStop() // english-only
    }
    override fun onDestroy() {
        LauncherSheets.closeAllOf(this); LauncherPages.closeAllOf(this) // an entry left by a window that never closed cannot outlive its screen
        runCatching { unregisterReceiver(unlockReceiver) }
        recreatingShadeSetup = isChangingConfigurations
        shadeSetupDialog?.dismiss()
        if (!isChangingConfigurations) releaseShadeSetupOwnership()
        cancelAppearanceLocation()
        super.onDestroy()
    }
    override fun onPause() {
        pendingReturn = null
        super.onPause()
        FolioForeground.pausedAt = android.os.SystemClock.uptimeMillis()
        FolioForeground.visible.value = false
        Diagnostics.event(getString(R.string.home_hidden))
        Diagnostics.checkpoint(this, visible = false)
    }
    /** Runs [work] now, or after Home's return animation when [returning] from an app, while Home is still in front. */
    private fun afterReturn(returning: Boolean, work: () -> Unit) {
        if (!returning) { work(); return }
        window.decorView.postDelayed({ if (!isFinishing && !isDestroyed) work() }, HOME_RETURN_SETTLE_MS)
    }

    override fun onResume() {
        super.onResume()
        // Any return after Home was covered (not its very first start) defers the upkeep below, so a close never stutters.
        val backAfterStop = stoppedSinceHome && resumedBefore
        resumedBefore = true
        stoppedSinceHome = false
        // Fold Duo: coming back from an app, Home settles first and does its upkeep (reloading apps, the update check, the
        // widget report) once the return animation is over, so the close runs smooth instead of stuttering on that work.
        val zoomBack = openedAppFromHome || homeZoom.value != 1f
        if (zoomBack) homeZoomBack.intValue++
        // Fold Duo: back from an app opened from an icon: it goes away into that icon (ReturnToIconOverlay).
        // It waits for Home's window to get focus, once Android's own close is over; before that the card would play unseen.
        pendingReturn = returnTarget.takeIf { FOLDDUO_RETURN_TO_ICON && openedAppFromHome &&
            returnTargetValid(it, window.decorView.width, window.decorView.height, android.os.SystemClock.uptimeMillis()) }
        returnTarget = null
        if (pendingReturn != null) window.decorView.postDelayed({ if (hasWindowFocus()) playReturn() }, RETURN_FOCUS_FALLBACK_MS)
        val returningFromApp = zoomBack || backAfterStop
        openedAppFromHome = false
        FolioForeground.visible.value = true
        Diagnostics.event("Home shown (${Diagnostics.screenSummary(this).substringBefore(',')})")
        afterReturn(returningFromApp) {
            SoftwareUpdate.afterUpdate(this)
            SoftwareUpdate.startCheckIfDue(this)
            widgets.refreshReport()
            Diagnostics.checkpoint(this, visible = true)
        }
        FolioActions.home = java.lang.ref.WeakReference(this)
        model.syncFocus()
        // Fold Duo: no Lock Cover after unlocking.
        unlockedAt = 0L
        if (SpotlightRequest.consume()) openSpotlight()
        FolioActions.pendingPanel?.let { FolioActions.pendingPanel = null; showPanel(it) }
        if (returningFromShadeSettings) {
            returningFromShadeSettings = false
            releaseShadeSetupOwnership()
        }
        val discover = DiscoverSession.host.get()
        if (discover != null) window.decorView.doOnPreDraw {
            it.postOnAnimation { if (DiscoverSession.host.get() === discover) DiscoverSession.dismiss() }
        }
        appearance.refresh(systemDark())
        afterReturn(returningFromApp) {
            model.refresh(); updateDefaultHome()
            window.decorView.post {
                if (!isFinishing && !isDestroyed && !LiveDiscover.viewport.isEmpty)
                    LiveDiscover.prepare(this, LiveDiscover.viewport, LiveDiscover.pageWidth)
            }
        }
    }

    /** Folio's own iOS-style panels on Home; the Android shade when that setting is off. */
    internal val topPanel = androidx.compose.runtime.mutableStateOf<ShadePanel?>(null)
    /** The notifications on screen now, for Clear Badge. */
    internal var latestNotifications: List<NotificationItem> = emptyList()
    internal val spotlightVisible = androidx.compose.runtime.mutableStateOf(false)
    /** Lock Cover: shown when the phone is unlocked straight to Home. */
    private val lockCoverVisible = androidx.compose.runtime.mutableStateOf(false)
    private var unlockedAt = 0L
    private val unlockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            // Fold Duo: the Lock Cover is gone, so an unlock shows Home as it is.
            unlockedAt = android.os.SystemClock.uptimeMillis()
            // Fold Duo: Photo Shuffle moves to its next photo on each unlock.
            model.state.value.let { s -> if (FOLDDUO_PHOTO_SHUFFLE && s.photoShuffle && !s.systemWallpaper && s.shuffleEvery == "UNLOCK") PhotoShuffle.next(this@MainActivity) }
            // Fold Duo: only when Home is what the unlock shows.
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && hasWindowFocus()) homeUnlockZoom.intValue++
        }
    }
    /** Opens Spotlight, Notification Center or Control Center (Folio's own panels when enabled). */
    internal fun showPanel(panel: ShadePanel) { if (panel == ShadePanel.SEARCH) openSpotlight() else openSystemShade(panel) }

    internal fun openSpotlight() { if (SimpleQuiet.active) return; Diagnostics.panelClosed(topPanel.value, PanelClose.SPOTLIGHT); topPanel.value = null; spotlightVisible.value = true } // no Spotlight in Simple Mode
    private fun closeOverlays() { topPanel.value = null; spotlightVisible.value = false }

    /**
     * The Home button is the way out of anything, so an overlay can never leave Home stuck behind it with no way back. Leaving
     * the Welcome this way is "Skip for now": it does not come back by itself (a font size change recreates the activity), and
     * Finish setting up still lists what is left, and Settings › Help › Show Welcome Again opens it at the page you left.
     */
    private fun closeEverything() {
        Diagnostics.panelClosed(topPanel.value, PanelClose.HOME_BUTTON)
        closeOverlays(); setupExperience.deferByHome(showFirstRun.value); showFirstRun.value = false; lockCoverVisible.value = false
    }

    internal fun openSystemShade(panel: ShadePanel) {
        // Fold Duo: Control Center is always Android's Quick Settings (FoldDuoCuts).
        if (model.state.value.folioPanels && FoldDuoCuts.ownsPanel(panel)) topPanel.value = panel else { topPanel.value = null; openAndroidShade(panel) }
    }

    internal fun openAndroidShade(panel: ShadePanel) {
        when (SystemShadeAccessibilityService.open(this, panel)) {
            ShadeOpenResult.OPENED -> Unit
            ShadeOpenResult.SERVICE_DISABLED -> showShadeSetup()
            ShadeOpenResult.SERVICE_STARTING -> IslandEvents.notice(this, getString(R.string.folio_gestures_are_starting_swipe_down_a))
            ShadeOpenResult.ACTION_REJECTED -> IslandEvents.notice(this, getString(R.string.android_couldn_t_open_the_system_panel))
        }
    }

    /** The build page or What's New is up, or about to be: the same conditions that show them in the content above. */
    private fun startupSheetUp() = showWhatsNew.value || whatsNewRequested.value ||
        ((showDevBuild.value || DevBuild.reopen.intValue > 0) && !backups.onScreen && DevBuild.load(this) != null)

    private fun showShadeSetup() {
        if (shadeSetupDialog?.isShowing == true) return
        ownShadeSetupExternally()
        // Two prompts at once read as one: after an install, a restored gestures dialog came up over the build page.
        if (startupSheetUp()) { shadeSetupWaiting = true; shadeSetupUp.value = true; return }
        shadeSetupDialog = android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.turn_on_folio_gestures))
            .setMessage(getString(R.string.shade_setup_steps, getString(R.string.shade_service_label)) +
                getString(R.string.folio_uses_it_to_open_notification_cente) +
                getString(R.string.it_can_t_read_what_s_on_your_screen))
            .setNegativeButton(getString(R.string.not_now), null)
            .setNeutralButton(getString(R.string.app_info)) { _, _ ->
                returningFromShadeSettings = true
                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
                    .onFailure { returningFromShadeSettings = false; releaseShadeSetupOwnership() }
            }
            .setPositiveButton(getString(R.string.open_settings)) { _, _ ->
                returningFromShadeSettings = true
                val opened = runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.isSuccess
                if (!opened) {
                    returningFromShadeSettings = false
                    releaseShadeSetupOwnership()
                    IslandEvents.notice(this, getString(R.string.accessibility_settings_are_unavailable))
                }
            }
            .also { dialog -> dialog.setOnDismissListener {
                shadeSetupDialog = null
                shadeSetupUp.value = false
                if (!returningFromShadeSettings && !recreatingShadeSetup) releaseShadeSetupOwnership()
            } }
            .show()
        shadeSetupUp.value = true
    }

    private fun finishFirstRun() {
        setupExperience.finish()
        showFirstRun.value = false
        SetupReplay.active = false
    }

    private fun ownShadeSetupExternally() {
        if (shadeSetupOwnsExternalUi) return
        shadeSetupOwnsExternalUi = true
        LiveDiscover.setExternalResultPending(this, "main", "shade-service-setup", true)
    }

    private fun releaseShadeSetupOwnership() {
        if (!shadeSetupOwnsExternalUi) return
        shadeSetupOwnsExternalUi = false
        LiveDiscover.setExternalResultPending(this, "main", "shade-service-setup", false)
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus) playReturn()
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) setStatusMode(sideBarStatusNow())
    }
    override fun onSaveInstanceState(outState: Bundle) {
        widgets.save(outState)
        outState.putBoolean(SHADE_DIALOG_VISIBLE, (shadeSetupDialog?.isShowing == true || shadeSetupWaiting) && !returningFromShadeSettings)
        outState.putBoolean(SHADE_SETTINGS_PENDING, returningFromShadeSettings)
        sharedTheme.value?.let { outState.putString(PENDING_THEME, it.toJson().toString()) }
        super.onSaveInstanceState(outState)
    }
    /** Android's "Home app settings" gear, or Folio's own app icon (the FolioSettingsApp alias). Until Folio is the
     * Home app, its icon opens Home instead, as a preview you can leave with Back or the Home gesture. */
    /**
     * A `folio://package/…` or `folio://source/…` link someone shared. Folio remembers what to open and asks for the
     * Market; a link it doesn't understand is ignored rather than guessed at.
     */
    private fun takeMarketLink(intent: Intent): Boolean {
        if (intent.action != Intent.ACTION_VIEW) return false
        val link = MarketLink.parse(intent.data?.toString()) ?: return false
        intent.data = null
        // A supporter's code arrives as folio://redeem, which RedeemActivity handles and Settings answers.
        if (!MarketAccess.isOpen(this)) return false
        MarketLink.pending = link
        return true
    }

    private fun opensSettings(intent: Intent) = intent.action == Intent.ACTION_APPLICATION_PREFERENCES ||
        (fromAppIcon(intent) && defaultHome.value)
    private fun fromAppIcon(intent: Intent) = intent.component?.className?.startsWith("$FOLIO_CLASSES.${AppIconChoice.ALIAS_PREFIX}") == true

    /** Any app can start Home with this extra, so it's parsed again and only ever applied after the user taps Apply. */
    private fun takeSharedTheme(intent: Intent?) {
        val raw = intent?.getStringExtra(ThemeImportActivity.EXTRA_THEME) ?: return
        intent.removeExtra(ThemeImportActivity.EXTRA_THEME)
        sharedTheme.value = raw.takeIf { it.length <= ThemeImportActivity.MAX_BYTES }?.let(FolioTheme::fromJson)
    }

    /**
     * A photo shared to Folio (WallpaperShareActivity): shown in the Wallpaper page's preview, with one Set. Any app can start
     * Home with this extra, so the link is checked again and nothing is applied until Set. Showing the preview needs Folio's own
     * background, so it switches to that and puts Android's wallpaper back if the photo is cancelled or cannot be read.
     */
    private fun takeSharedWallpaper(intent: Intent?) {
        val raw = intent?.getStringExtra(WallpaperShareActivity.EXTRA_PHOTO) ?: return
        intent.removeExtra(WallpaperShareActivity.EXTRA_PHOTO)
        val uri = raw.takeIf { it.length <= 2_048 }?.let(Uri::parse)?.takeIf { WallpaperShareActivity.acceptable(it, packageName) } ?: return
        val wasSystem = showsWallpaper
        // The saved state may still be loading on a cold start, and a change made before it lands would be lost, so the
        // setting waits for Home to be ready. The window itself is switched at once.
        fun choose(system: Boolean) {
            applyWallpaperWindow(system)
            lifecycleScope.launch { model.state.first { it.homeReady }; model.setSystemWallpaper(system) }
        }
        if (wasSystem) choose(false)
        backgrounds.stageSharedPhoto(uri, if (wasSystem) ({ choose(true) }) else null)
        // The framing screen opens over Home; only without it does the Wallpaper page's own preview need to be showing.
        if (!FeatureGate.WALLPAPER_PREVIEW.isOpen(this)) {
            SettingsLink.page = CustomizationPage.WALLPAPER
            settingsRequests.intValue++
        }
    }

    /**
     * The Edit menu's Wallpaper Photo row: the photo picker straight away, then the framing screen over Home. Like a shared photo, it
     * shows Folio's own background for the preview, and puts Android's wallpaper back if the picker or the framing is cancelled.
     */
    fun chooseWallpaperPhoto() {
        val wasSystem = showsWallpaper
        fun choose(system: Boolean) {
            applyWallpaperWindow(system)
            lifecycleScope.launch { model.state.first { it.homeReady }; model.setSystemWallpaper(system) }
        }
        if (wasSystem) choose(false)
        backgrounds.choosePhotoWith(if (wasSystem) ({ choose(true) }) else null)
    }

    override fun onNewIntent(intent: Intent) {
        intent.dropUnreadableExtras()
        super.onNewIntent(intent)

        setIntent(intent)
        takeSharedTheme(intent)
        takeSharedWallpaper(intent)
        FoldRenderExperiment.onNewIntent(this, intent)
        updateDefaultHome()
        if (intent.getStringExtra("duo_destination") == "search") searchRequests.intValue++
        // From the Notification shade shortcut when the gestures service is off: explain how to turn it on.
        if (intent.getStringExtra("duo_destination") == "shade_setup") showShadeSetup()
        // One chain: tapping Folio's icon opens Settings *or* goes Home, never both.
        if (opensSettings(intent)) {
            SoftwareUpdate.openRequested = intent.getBooleanExtra(SoftwareUpdate.EXTRA_OPEN_UPDATE, false)
            linkForSettingsRequest(intent.action, MarketAccess.isOpen(this))?.let { MarketLink.pending = it }
            settingsRequests.intValue++
        }
        else if (takeMarketLink(intent)) settingsRequests.intValue++
        else if (intent.hasCategory(Intent.CATEGORY_HOME) || fromAppIcon(intent) || intent.getStringExtra("duo_destination") == "home") {
            // Pressing the Home button on Home goes to the first page; from an app (stopped, so true here) it keeps the page you left.
            val overlayOpen = spotlightVisible.value || topPanel.value != null || showFirstRun.value || lockCoverVisible.value
            homeFromFront.value = intent.hasCategory(Intent.CATEGORY_HOME) && !stoppedSinceHome && !overlayOpen
            closeEverything(); homeRequests.intValue++
        }
        intent.removeExtra("duo_destination")
    }

    @Deprecated("Widget configuration uses the platform host request-code API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!widgets.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    /**
     * Whether Clear Badges When Opened is doing anything here: the switch on, and the gate open for this phone. Asked
     * at both entry points, so a phone the gate is shut for hides no badge and remembers no counts (REL-4a).
     */
    private fun clearsBadgesWhenOpened(switchOn: Boolean): Boolean = switchOn && badgesGateOpen

    /** The badge filed under [badge] ([BadgeKey]) now counts as seen, so it goes away until a new notification arrives. */
    private fun noteBadgeSeen(badge: String) {
        if (!clearsBadgesWhenOpened(model.state.value.badgesWhenOpened)) return
        model.noteBadgeSeen(badge, BadgeClears.counts(latestNotifications, BadgeClears.cleared.value)[badge] ?: 0)
    }

    /** Fold Duo: the app waiting for a partner after Open Beside, and until when (uptime) the next app tapped pairs with it. */
    private var besidePending: AppEntry? = null
    private var besideUntil = 0L

    /** Fold Duo: Open Beside. The next app you tap opens with [app] in split screen. */
    internal fun startBeside(app: AppEntry) {
        besidePending = app; besideUntil = android.os.SystemClock.uptimeMillis() + OPEN_BESIDE_WAIT_MS
        IslandEvents.notice(this, getString(R.string.open_beside_pick, app.label), app.icon)
    }

    /**
     * Fold Duo: [first] and [second] side by side. Android splits the screen only around an ordinary app window, so a
     * plain stand-in of Fold Duo's opens [second] beside itself, then becomes [first] ([SplitLaunchActivity]). Apps from
     * the work profile, and shortcuts, open as usual.
     */
    private fun launchBeside(first: AppEntry, second: AppEntry, firstUnlocked: Boolean = false) {
        // The first app asks for its fingerprint too when it is locked.
        if (FOLDDUO_APP_LOCK && !firstUnlocked && first.id in model.state.value.lockedApps) { unlockApp(first) { launchBeside(first, second, true) }; return }
        val own = android.os.Process.myUserHandle()
        val users = getSystemService(UserManager::class.java)
        val personal = listOf(first, second).all { users.getUserForSerialNumber(it.userSerial) == own && it.shortcutId == null }
        if (!personal) { launchUnlocked(second, null); return }
        RecentApps.record(this, first.id); RecentApps.record(this, second.id)
        runCatching {
            // A quick fade into the stand-in, which shows Home's own background, so the split reads as one movement.
            startActivity(Intent(this, SplitLaunchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SplitLaunchActivity.EXTRA_FIRST, first.component).putExtra(SplitLaunchActivity.EXTRA_SECOND, second.component),
                android.app.ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle())
        }.onFailure { launchUnlocked(second, null) }
    }

    /** Fold Duo: asks for the fingerprint (or the phone's PIN) to open a locked app, then [onUnlocked]. */
    internal fun unlockApp(app: AppEntry, onUnlocked: () -> Unit) {
        val authenticators = android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
            android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        runCatching {
            android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(getString(R.string.open_locked_app, app.label))
                .setSubtitle(getString(R.string.locked_app_subtitle)).setAllowedAuthenticators(authenticators).build()
                .authenticate(android.os.CancellationSignal(), mainExecutor,
                    object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) { onUnlocked() }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            // A phone with no lock at all has nothing to ask for: the app opens, as with Hidden Apps.
                            if (errorCode == android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL) onUnlocked()
                        }
                    })
        }
    }

    /** Fold Duo: whether StandBy's Study screen turned the Work Focus on (and so may turn it off). */
    private var studyFocusOn = false

    /** Fold Duo: the app waiting for its partner after Create Pair, and until when the next app tapped joins it. */
    private var pairPending: AppEntry? = null
    private var pairUntil = 0L

    /** Fold Duo: Create Pair. The next app you tap makes an app pair with [app], which goes on Home. */
    internal fun startPairing(app: AppEntry) {
        pairPending = app; pairUntil = android.os.SystemClock.uptimeMillis() + OPEN_BESIDE_WAIT_MS
        besidePending = null
        IslandEvents.notice(this, getString(R.string.app_pair_pick, app.label), app.icon)
    }

    /** Fold Duo: the launcher's model and opening an app, for the Shortcuts widget. */
    internal val launcherModel: LauncherModel get() = model
    internal fun launchFromWidget(app: AppEntry) = launchApp(app)

    /** Fold Duo: open Settings at [page] (the Shortcuts widget's own page, from a tap on it in edit mode). */
    internal fun openSettingsPage(page: CustomizationPage) { SettingsLink.page = page; settingsRequests.intValue++ }

    private fun launchApp(app: AppEntry, bounds: android.graphics.Rect? = null) {
        // Fold Duo: the app tapped after Create Pair makes the pair instead of opening.
        val pairWith = pairPending?.takeIf { android.os.SystemClock.uptimeMillis() < pairUntil && it.id != app.id && !app.isPair }
        pairPending = null
        if (pairWith != null) {
            model.addAppPair(pairWith.id, app.id)
            IslandEvents.notice(this, getString(R.string.app_pair_made, pairWith.label, app.label), app.icon)
            return
        }
        // Fold Duo: an app pair opens its two apps side by side.
        if (app.isPair) {
            val (a, b) = AppPairs.parts(app.id) ?: return
            val apps = model.state.value.apps
            val first = apps.firstOrNull { it.id == a }; val second = apps.firstOrNull { it.id == b }
            if (first == null || second == null) { IslandEvents.notice(this, getString(R.string.app_is_unavailable, app.label), app.icon); return }
            if (FOLDDUO_APP_LOCK && second.id in model.state.value.lockedApps) unlockApp(second) { launchBeside(first, second) }
            else launchBeside(first, second)
            return
        }
        // Fold Duo: a locked app opens after the fingerprint (FOLDDUO_APP_LOCK).
        if (FOLDDUO_APP_LOCK && app.id in model.state.value.lockedApps) { unlockApp(app) { launchUnlocked(app, bounds) }; return }
        launchUnlocked(app, bounds)
    }

    private fun launchUnlocked(app: AppEntry, bounds: android.graphics.Rect?) {
        // Fold Duo: the app tapped after Open Beside opens beside the one chosen.
        val partner = besidePending?.takeIf { android.os.SystemClock.uptimeMillis() < besideUntil && it.id != app.id }
        besidePending = null
        if (partner != null) { launchBeside(partner, app); return }
        RecentApps.record(this, app.id)
        NewApps.opened(this, app.packageName)
        noteBadgeSeen(BadgeKey.of(app))
        try {
            val user = getSystemService(UserManager::class.java).getUserForSerialNumber(app.userSerial)
                ?: throw IllegalStateException(getString(R.string.profile_is_unavailable))
            val launcherApps = getSystemService(LauncherApps::class.java)
            val shortcut = app.shortcutId
            if (shortcut != null) launcherApps.startShortcut(app.packageName, shortcut, screenBounds(bounds), launchOptions(bounds), user)
            else launcherApps.startMainActivity(app.component, user, screenBounds(bounds), launchOptions(bounds))
            openedAppFromHome = true; homeZoomIn.intValue++
            // Fold Duo: remember the icon, so coming back puts the app away into it; not from an open folder, which closes meanwhile.
            // From an open folder, the app goes back into the folder's icon on Home, as on iPhone.
            val fromFolder = FolderBlur.level(this) > 0f
            val into = if (fromFolder) model.state.value.folders.firstOrNull { app.id in it.appIds }?.let { IconBounds.of(it.id) } else bounds
            returnTarget = into?.takeIf { FOLDDUO_RETURN_TO_ICON && !it.isEmpty && !LauncherPages.anyOpen() && !spotlightVisible.value }
                ?.let { ReturnTarget(android.graphics.Rect(it), app.icon, window.decorView.width, window.decorView.height, android.os.SystemClock.uptimeMillis()) }
        } catch (_: Exception) { IslandEvents.notice(this, getString(R.string.app_is_unavailable, app.label), app.icon); model.refresh() }
    }

    private fun screenBounds(bounds: android.graphics.Rect?): android.graphics.Rect? = bounds?.takeUnless { it.isEmpty }?.let {
        val location = IntArray(2); window.decorView.getLocationOnScreen(location)
        android.graphics.Rect(it).apply { offset(location[0], location[1]) }
    }
    private fun launchOptions(bounds: android.graphics.Rect?): Bundle? = bounds?.takeUnless { it.isEmpty }?.let {
        android.app.ActivityOptions.makeScaleUpAnimation(window.decorView, it.left, it.top, it.width(), it.height()).toBundle()
    }
    private fun openGoogleSearch(bounds: android.graphics.Rect?): Boolean = try {
        startActivity(googleSearchIntent().apply { sourceBounds = screenBounds(bounds) }, launchOptions(bounds))
        true
    } catch (_: android.content.ActivityNotFoundException) { false }
      catch (_: SecurityException) { false }

    private fun openDiscover() {
        if (!FOLDDUO_DISCOVER) return
        if (DiscoverEmbedding.supported(this)) {
            if (openingDiscover) return
            openingDiscover = true
            // A very quick reopen can arrive before the previous return's deferred cleanup.
            // Finish that session before taking a new image, so it cannot invalidate this copy.
            DiscoverSession.dismiss()
            DiscoverMotion.capture(this) {
                openingDiscover = false
                if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@capture
                DiscoverSession.apps = model.state.value.apps
                startActivity(Intent(this, DiscoverActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            }
        }
        else showDiscoverFallback()
    }

    private fun showDiscoverFallback() {
        val google = packageManager.getLaunchIntentForPackage(DiscoverClient.GOOGLE_PACKAGE)
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.discover_isn_t_available_here))
            .setMessage(getString(R.string.folio_can_t_place_the_discover_feed_besi))
            .setNegativeButton(getString(R.string.stay_on_home), null)
            .apply {
                if (google != null) setPositiveButton(getString(R.string.open_google)) { _, _ ->
                    runCatching { startActivity(google) }
                }
            }
            .show()
    }

    private fun makeDefault() {
        // Samsung may immediately cancel a role request; its Home settings is reliable.
        try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        catch (_: android.content.ActivityNotFoundException) {
            val role = getSystemService(RoleManager::class.java)
            if (role.isRoleAvailable(RoleManager.ROLE_HOME)) startActivity(role.createRequestRoleIntent(RoleManager.ROLE_HOME))
            else startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }
    }

    private fun updateDefaultHome() {
        defaultHome.value = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    }

    private fun systemDark() = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun useAppearanceLocation() {
        cancelAppearanceLocation()
        appearance.locationStatus(getString(R.string.waiting_for_approximate_device_location))
        LiveDiscover.setExternalResultPending(this, "main", "appearance-location", true)
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            requestAppearanceLocation(keepPending = true)
        else {
            appearancePermissionGeneration = appearanceLocationGeneration
            runCatching { locationPermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) }
                .onFailure { finishAppearanceLocation(getString(R.string.location_permission_couldn_t_be_requeste)) }
        }
    }

    private fun requestAppearanceLocation(keepPending: Boolean = false) {
        if (!keepPending) LiveDiscover.setExternalResultPending(this, "main", "appearance-location", true)
        val generation = ++appearanceLocationGeneration
        val manager = getSystemService(LocationManager::class.java)
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            finishAppearanceLocation(getString(R.string.location_permission_isn_t_available_usin)); return
        }
        val cached = runCatching { manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
            .maxByOrNull { it.time }?.takeIf { System.currentTimeMillis() - it.time <= 15 * 60_000 } }.getOrNull()
        if (cached != null) {
            if (generation == appearanceLocationGeneration) appearance.setDeviceLocation(cached.latitude, cached.longitude, systemDark())
            finishAppearanceLocation(null); return
        }
        val provider = runCatching { when {
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            manager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) -> LocationManager.PASSIVE_PROVIDER
            else -> null
        } }.getOrNull() ?: run { finishAppearanceLocation(getString(R.string.no_approximate_location_provider_is_avai)); return }
        val cancellation = CancellationSignal()
        appearanceLocationCancellation = cancellation
        window.decorView.postDelayed({
            if (generation == appearanceLocationGeneration && appearanceLocationCancellation === cancellation) {
                cancellation.cancel(); finishAppearanceLocation(getString(R.string.location_timed_out_using_the_system_them))
            }
        }, 10_000)
        runCatching { manager.getCurrentLocation(provider, cancellation, ContextCompat.getMainExecutor(this)) { location ->
            if (generation != appearanceLocationGeneration || isDestroyed) return@getCurrentLocation
            if (location != null) appearance.setDeviceLocation(location.latitude, location.longitude, systemDark())
            finishAppearanceLocation(if (location == null) getString(R.string.location_is_unavailable_using_the_system) else null)
        } }.onFailure { finishAppearanceLocation(getString(R.string.location_is_unavailable_using_the_system)) }
    }

    private fun cancelAppearanceLocation() {
        appearanceLocationGeneration++
        appearancePermissionGeneration = -1
        appearanceLocationCancellation?.cancel(); appearanceLocationCancellation = null
        if (::appearance.isInitialized) appearance.locationStatus(null)
        LiveDiscover.setExternalResultPending(this, "main", "appearance-location", false)
    }

    private fun finishAppearanceLocation(message: String?) {
        appearanceLocationGeneration++
        appearancePermissionGeneration = -1
        appearanceLocationCancellation = null
        appearance.locationStatus(message)
        LiveDiscover.setExternalResultPending(this, "main", "appearance-location", false)
    }

    /** The window's size in dp, to tell a fold or a resize from a change that leaves the layout alone. */
    private var lastWindowSize: Pair<Int, Int>? = null
        get() = field ?: (resources.configuration.screenWidthDp to resources.configuration.screenHeightDp).also { field = it }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        LauncherBackgroundCache.showing(!newConfig.fitsRegularHomeLayout(), photoCoverSeparate(this))
        // A panel is drawn for the screen it opened on. Folding, unfolding or being resized leaves it laid out for a
        // screen that is no longer there, and on some phones it can't be dismissed at all (reported on r/GalaxyFold
        // from a Fold8 Ultra), so a real size change closes it and Home comes back clean.
        val size = newConfig.screenWidthDp to newConfig.screenHeightDp
        val was = lastWindowSize
        lastWindowSize = size
        // Only the panel: Spotlight lays itself out for the new screen, and closing it would throw away a search
        // somebody is halfway through typing.
        if (windowChangedShape(was, size)) {
            Diagnostics.panelClosed(topPanel.value, PanelClose.WINDOW_RESIZED, "${was?.first}x${was?.second} to ${size.first}x${size.second} dp") // english-only
            topPanel.value = null
        }
        // Folding, Display size, Smallest width or split screen can bring Android's status bar back over the Side Bar
        // status; hide it again once the new layout is in place.
        window.decorView.post { setStatusMode(sideBarStatusNow()) }
    }

    /** Whether the Side Bar status shows on the screen Home is on now: off on the cover's iPhone layout (Fold Duo). */
    private fun sideBarStatusNow(): Boolean {
        val c = resources.configuration
        return model.state.value.forScreen(layoutScreenFor(c.screenWidthDp.toFloat(), c.screenHeightDp.toFloat(), c.classScale)).verticalStatus
    }

    private fun setStatusMode(vertical: Boolean) {
        LiveDiscover.host.get()?.statusMode(vertical)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (vertical) controller.hide(WindowInsetsCompat.Type.statusBars()) else controller.show(WindowInsetsCompat.Type.statusBars())
    }

    private fun previewWallpaper() {
        try {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, DuneWallpaperService::class.java)))
        } catch (_: android.content.ActivityNotFoundException) {
            IslandEvents.notice(this, getString(R.string.the_system_wallpaper_preview_is_unavaila))
        }
    }

    private fun appInfo(app: AppEntry) {
        try {
            val user = getSystemService(UserManager::class.java).getUserForSerialNumber(app.userSerial)
                ?: throw IllegalStateException(getString(R.string.profile_is_unavailable))
            getSystemService(LauncherApps::class.java).startAppDetailsActivity(app.component, user, null, null)
        } catch (_: Exception) {
            IslandEvents.notice(this, getString(R.string.app_is_unavailable, app.label), app.icon)
            model.refresh()
        }
    }

    private companion object {
        const val SHADE_DIALOG_VISIBLE = "duo.shade.dialog_visible"
        const val SHADE_SETTINGS_PENDING = "duo.shade.settings_pending"
        const val PENDING_THEME = "folio.theme.pending"
    }
}

/**
 * Turns a count of requests into events: [take] is true once for each new request. Home is drawn again after Simple
 * Mode, and a plain "the count is above zero" opened Settings again for a request it had already handled.
 */
internal class RequestLatch {
    private var handled = 0
    fun take(request: Int): Boolean = (request > handled).also { if (it) handled = request }
}

/** Whether a panel opening over Home takes the one-off picture it blurs behind itself: blur is on, nothing else is over Home, and Safe Mode is off. */
internal fun panelBackdropSnapshotWanted(blurPx: Float, pagesOpen: Boolean, settingsPeeking: Boolean, safeMode: Boolean): Boolean =
    !safeMode && blurPx >= 2f && !pagesOpen && !settingsPeeking

/** Fold Duo: how far Home pushes in behind an opening app, and the spring it settles back on (about iOS's 0.5 s, damping 0.86). */
internal const val HOME_ZOOM_OUT = 1.08f
/** How long after coming back from an app Home waits before its upkeep: the return spring is about settled by then. */
internal const val HOME_RETURN_SETTLE_MS = 550L
/** Fold Duo: how long, after Open Beside, the next app tapped pairs with the first. */
internal const val OPEN_BESIDE_WAIT_MS = 12_000L

/** Fold Duo: how much larger Home starts when the phone unlocks onto it, and the spring that settles it. */
internal const val UNLOCK_ZOOM_FROM = 1.14f
internal val UNLOCK_ZOOM_SPRING = androidx.compose.animation.core.spring<Float>(dampingRatio = .82f, stiffness = 260f)
internal val HOME_ZOOM_SPRING = androidx.compose.animation.core.spring<Float>(dampingRatio = .86f, stiffness = 520f)
