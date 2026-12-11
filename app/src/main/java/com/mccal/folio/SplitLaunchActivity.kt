package com.mccal.folio

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Fold Duo: Open Beside. Android only splits the screen around an ordinary app window, never around Home, so Home opens
 * this plain stand-in first. Once it is in front (has focus: before that Android ignores the request and opens the app
 * full screen), it opens the second app with FLAG_ACTIVITY_LAUNCH_ADJACENT, which on a large screen splits the screen
 * between the two. When the split has formed, it opens the first app in its own half and goes away, leaving the two apps
 * side by side. If no split forms in time, the first app simply opens.
 */
class SplitLaunchActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var first: ComponentName? = null
    private var second: ComponentName? = null
    private var asked = false
    private var done = false
    private val giveUp = Runnable { if (isInMultiWindowMode) openFirstAndLeave() else splitWithGestures() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        first = intent.getParcelableExtra(EXTRA_FIRST, ComponentName::class.java)
        second = intent.getParcelableExtra(EXTRA_SECOND, ComponentName::class.java)
        if (first == null || second == null || savedInstanceState != null) { done = true; finishAndRemoveTask(); return }
        // Home's own background, rather than a black window, for the moment this half waits: the split reads as Home making room.
        setContentView(android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            val picture = LauncherBackgroundCache.bitmap?.takeUnless { it.isRecycled }
            if (picture != null) setImageBitmap(picture) else setBackgroundColor(android.graphics.Color.BLACK)
        })
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || asked || done) return
        asked = true
        val target = second ?: return openFirstAndLeave()
        val opened = runCatching { startActivity(launch(target).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT), fade()) }.isSuccess
        if (!opened) return openFirstAndLeave()
        // Already split (Android split this window when it opened)? Then on at once; otherwise wait for the split.
        if (isInMultiWindowMode) handler.postDelayed(giveUp, SPLIT_SETTLE_MS) else handler.postDelayed(giveUp, SPLIT_WAIT_MS)
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (isInMultiWindowMode && asked && !done) { handler.removeCallbacks(giveUp); handler.postDelayed(giveUp, SPLIT_SETTLE_MS) }
    }

    /**
     * The second app opened full screen instead (some One UI versions do that): Fold Duo's gestures service, when it is on,
     * splits the screen with it the way Android's own split-screen button does, and the first app opens in the other half.
     */
    private fun splitWithGestures() {
        if (done) return
        val service = SystemShadeAccessibilityService.serviceContext()
        if (service == null || !SystemShadeAccessibilityService.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)) {
            return openFirstAndLeave()
        }
        done = true
        val target = first
        handler.postDelayed({
            target?.let { component -> runCatching { service.startActivity(launch(component).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)) } }
            finishAndRemoveTask()
        }, GESTURE_SPLIT_MS)
    }

    /** Started from this half, the first app takes this half's place. */
    private fun openFirstAndLeave() {
        if (done) return
        done = true
        handler.removeCallbacks(giveUp)
        first?.let { component -> runCatching { startActivity(launch(component), fade()) } }
        finishAndRemoveTask()
    }

    override fun onDestroy() { handler.removeCallbacks(giveUp); super.onDestroy() }

    private fun fade() = android.app.ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()

    private fun launch(component: ComponentName) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        const val EXTRA_FIRST = "foldduo.split.first"
        const val EXTRA_SECOND = "foldduo.split.second"
        /** After the split forms, a moment for it to settle before the first app goes into this half. */
        private const val SPLIT_SETTLE_MS = 120L
        /** How long to wait for a split before giving up and opening the first app alone. */
        private const val SPLIT_WAIT_MS = 900L
        /** After the gestures service splits the screen, the moment it takes before the other half can take an app. */
        private const val GESTURE_SPLIT_MS = 800L
    }
}
