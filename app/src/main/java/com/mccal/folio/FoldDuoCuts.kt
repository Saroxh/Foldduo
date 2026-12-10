package com.mccal.folio

/**
 * Fold Duo: parts of Folio that are switched off for good on this fork. Settings for them may still be saved, but nothing
 * draws them.
 */
internal object FoldDuoCuts {
    /** No Dynamic Island anywhere: not at the camera, not under the Side Bar status, not over other apps. */
    const val ISLAND = false

    /** Control Center is always Android's own Quick Settings; Fold Duo's Notification Center stays. */
    const val FOLIO_CONTROL_CENTER = false

    /** Whether a request for [panel] may draw Fold Duo's own panel, or must go to Android's. */
    fun ownsPanel(panel: ShadePanel): Boolean = panel != ShadePanel.QUICK_SETTINGS || FOLIO_CONTROL_CENTER
}

/** Fold Duo: no Discover (compass) button beside the Search pill; the page to the left of Home is a swipe away, as on iOS. */
internal const val FOLDDUO_DISCOVER_BUTTON = false

/** Fold Duo: moving an app onto another one swaps the two; nothing else on the page shifts. */
internal const val SWAP_ON_MOVE = true
