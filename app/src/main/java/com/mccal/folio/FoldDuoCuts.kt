package com.mccal.folio

/**
 * Fold Duo: parts of Folio that are switched off for good on this fork. Settings for them may still be saved, but nothing
 * draws them.
 */
internal object FoldDuoCuts {
    /** No Dynamic Island anywhere: not at the camera, not under the Side Bar status, not over other apps. */
    const val ISLAND = false

    /** Control Center is always Android's own Quick Settings. */
    const val FOLIO_CONTROL_CENTER = false

    /** No Notification Center of Fold Duo's either: a swipe down opens Android's own notifications. */
    const val FOLIO_NOTIFICATIONS = false

    /** Settings pages that are only about the island. */
    private val islandPages = setOf(CustomizationPage.ISLAND, CustomizationPage.ISLAND_APPS, CustomizationPage.ISLAND_ADVANCED)

    /** The Market's and the Tweak Library's pages. */
    private val marketPages = setOf(CustomizationPage.MARKET, CustomizationPage.TWEAKS, CustomizationPage.TWEAK_LIBRARY, CustomizationPage.LIBRARY_TWEAK, CustomizationPage.TWEAK)

    /** Rows elsewhere that only set up the island or Fold Duo's Control Center. */
    private val removedRows = setOf(
        R.string.dynamic_island, R.string.live_activities_under_the_status_bar, R.string.island_always_at_camera,
        R.string.control_center, R.string.control_center_side, R.string.control_center_size, R.string.control_center_look,
        R.string.cc_media_page, R.string.cc_connectivity_page, R.string.cc_open_on, R.string.cc_slider_ticks, R.string.cc_close_after,
        R.string.cc_wifi_name, R.string.cc_reset, R.string.pull_target_title,
    )

    /** Rows about the hinge and the cover screen, which a slab phone doesn't have. */
    private val slabRemovedRows = setOf(R.string.cover_iphone_layout, R.string.fold_animation, R.string.your_fold_timing,
        R.string.stay_awake_on_the_cover_screen)

    /** Whether Settings search should leave out the row [title] on [page]: it sets up something Fold Duo removed. */
    fun removedSetting(title: Int, page: CustomizationPage): Boolean =
        (!ISLAND && (page in islandPages || title in removedRows)) || (!FOLIO_CONTROL_CENTER && title in removedRows) ||
            // Fold Duo's Notification Center is gone, and its page of settings with it.
            (!FOLIO_NOTIFICATIONS && (page == CustomizationPage.NOTIFICATIONS || title == R.string.notification_center)) ||
            // The Lock Cover is gone (Fold Duo), and so is its page.
            page == CustomizationPage.LOCK || title == R.string.lock_cover ||
            // No Market or Tweaks pages either; the Duo fold animation stays (FOLD_TWEAK).
            (!FOLDDUO_SCREENSHOT_MODE && (page == CustomizationPage.SCREENSHOT_SWAP || title == R.string.screenshot_mode || title == R.string.screenshot_swap_apps)) ||
            (!FOLDDUO_DISCOVER && title == R.string.google_discover) ||
            // Fold Duo Slab: nothing to fold.
            (FOLDDUO_SLAB && title in slabRemovedRows) ||
            (!FOLDDUO_MARKET && (page in marketPages || title == R.string.market || title == R.string.tweaks || title == R.string.tweak_library))

    /** Whether a request for [panel] may draw Fold Duo's own panel, or must go to Android's. */
    fun ownsPanel(panel: ShadePanel): Boolean = if (panel == ShadePanel.QUICK_SETTINGS) FOLIO_CONTROL_CENTER else FOLIO_NOTIFICATIONS
}

/** Fold Duo: no Discover (compass) button beside the Search pill; the page to the left of Home is a swipe away, as on iOS. */
internal const val FOLDDUO_DISCOVER_BUTTON = false

/** Fold Duo: moving an app onto another one swaps the two; nothing else on the page shifts. */
internal const val SWAP_ON_MOVE = true

/** Fold Duo: weather and other measures in metric (°C), even with a US English phone. */
internal const val FOLDDUO_METRIC = true

/** Fold Duo: the App Library is Android's app drawer: every app in one A to Z grid of icons, no category tiles. */
internal const val FOLDDUO_APP_DRAWER = true

/** Fold Duo: a swipe up on a Home page opens Claude. */
internal const val FOLDDUO_SWIPE_UP_CLAUDE = false

/** Fold Duo: an upright island on the right edge, by the side key, while a live activity runs (SideKeyIsland). */
internal const val FOLDDUO_SIDE_ISLAND = true

/** Fold Duo: no Market or Tweak Library. Only the Duo fold animation (Duet) is kept, always installed. */
internal const val FOLDDUO_MARKET = false

/** Fold Duo: no Google Discover feed; the left page is the Today View. */
internal const val FOLDDUO_DISCOVER = false

/** Fold Duo: where the news card's header goes now that Discover is gone. */
internal const val FOLDDUO_NEWS_URL = "https://news.google.com/"

/** Fold Duo: no Simple Mode. */
internal const val FOLDDUO_SIMPLE = false

/** Fold Duo: no Screenshot Mode. */
internal const val FOLDDUO_SCREENSHOT_MODE = false

/** Fold Duo: the app drawer shows its apps grouped by category, each under its name. */
internal const val FOLDDUO_DRAWER_CATEGORIES = true

/** Fold Duo: the Today View is the news alone: no app suggestions, no widgets. */
internal const val FOLDDUO_TODAY_NEWS_ONLY = true

/** Fold Duo: room above the Today View's news card (padding, search, date), in dp, so the card fills the rest of the screen. */
internal const val TODAY_NEWS_TOP_DP = 170

/** Fold Duo: the Side Bar's status shows the charge of each connected Bluetooth device under the phone's own. */
internal const val FOLDDUO_RAIL_BT_BATTERY = true

/** Fold Duo: at most this many Bluetooth devices on the Side Bar, so the dock keeps its room. */
internal const val RAIL_BT_MAX = 2

/** Fold Duo: Settings › General › Software Update checks Fold Duo's GitHub releases and installs this build's APK (Fold or Slab). */
internal const val FOLDDUO_UPDATES = true

/** Fold Duo: Home zooms in as the phone unlocks onto it, like iPhone. */
internal const val FOLDDUO_UNLOCK_ZOOM = true

/** Fold Duo: Spotlight ends with "Ask Claude", sending what you typed to Claude. */
internal const val FOLDDUO_ASK_CLAUDE = true

/** Fold Duo: Dark and Tinted icons drawn the iOS 18 way (IconAppearance) instead of Folio's color filter. */
internal const val FOLDDUO_IOS_ICONS = true

/** Fold Duo: "Open Beside" in an app's menu: the next app tapped opens with it in split screen. */
internal const val FOLDDUO_OPEN_BESIDE = true

/** Fold Duo: the Weather wallpaper, a third choice beside Android's wallpaper and Fold Duo's background. */
internal const val FOLDDUO_WEATHER_WALLPAPER = true

/** Fold Duo: the app drawer ticks as each category reaches the top while you scroll. */
internal const val FOLDDUO_DRAWER_HAPTICS = true

/** Fold Duo: Require Fingerprint in an app's menu: the app asks for it before opening from Home. */
internal const val FOLDDUO_APP_LOCK = true

/** Fold Duo: Photo Shuffle, a background that moves through photos you pick. */
internal const val FOLDDUO_PHOTO_SHUFFLE = true

/** Fold Duo: the side island shows a second activity at once, as a small circle under the first (like iPhone's split island). */
internal const val FOLDDUO_ISLAND_SECOND = true

/** Fold Duo: an index of category icons down the app drawer's right edge. */
internal const val FOLDDUO_DRAWER_INDEX = true

/** Fold Duo: the Side Bar's status shows the weather under the time. */
internal const val FOLDDUO_RAIL_WEATHER = true

/** Fold Duo: with Tinted icons, Home's widgets and folders take the tint too, as on iOS 18. */
internal const val FOLDDUO_TINTED_WIDGETS = true

/** Fold Duo: app pairs: two apps as one icon on Home that opens both side by side. */
internal const val FOLDDUO_APP_PAIRS = true

/** Fold Duo: the Tinted color swatches offer the wallpaper's main colors as well. */
internal const val FOLDDUO_WALLPAPER_SWATCHES = true

/** Fold Duo: the app drawer starts with Recently Added, like iOS's App Library. */
internal const val FOLDDUO_DRAWER_RECENT = true

/** Fold Duo: Night Home: a Focus set to dim the wallpaper or go dark (Sleep, by default) dims Home's background and darkens its icons. */
internal const val FOLDDUO_NIGHT_HOME = true

/** Fold Duo: how dark Night Home makes the background. */
internal const val NIGHT_HOME_DIM = .5f


/** Fold Duo: StandBy's screens, swiped sideways like iPhone's: widgets, a live activity, the clock, study and music. */
internal const val FOLDDUO_STANDBY_PAGES = true

/** Fold Duo: Customize (Home's long-press menu) also sets icon size, Automatic dark icons and the wallpaper, as iOS 18's does. */
internal const val FOLDDUO_CUSTOMIZE_PLUS = true

/** Fold Duo: back from an app, a card in its color shrinks into the icon it was opened from (iPhone's put-away). */
internal const val FOLDDUO_RETURN_TO_ICON = true

/** Fold Duo: the Shortcuts widget (flashlight, Work Focus, a Pomodoro timer, app pairs and more). */
internal const val FOLDDUO_SHORTCUTS_WIDGET = true

/** Fold Duo: the island answers as iPhone's does: a tap opens the app, a long press opens its controls (the second circle too). */
internal const val FOLDDUO_ISLAND_IOS_GESTURES = true
