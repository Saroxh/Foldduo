package com.mccal.folio

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView

/**
 * Fold Duo: Open Beside and app pairs. Android only splits the screen around an ordinary app window, never around Home, so
 * Home opens this plain stand-in first (showing Home's own background). Once it is in front (has focus: before that Android
 * ignores the request and opens the app full screen), it opens the second app with FLAG_ACTIVITY_LAUNCH_ADJACENT, which on a
 * large screen splits the screen between the two. As soon as the split forms, it opens the first app in its own half, and
 * stays until that app has covered it: going away sooner could leave the half empty. If the first app hasn't covered it
 * shortly after, it asks once more; if no split forms at all, the gestures service splits the screen instead.
 */
class SplitLaunchActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var first: ComponentName? = null
    private var second: ComponentName? = null
    private var asked = false
    private var firstAsked = false
    private var done = false
    private var retried = false
    private val giveUp = Runnable { if (isInMultiWindowMode) openFirst() else splitWithGestures() }
    private val retry = Runnable {
        // The first app should have covered this half by now; ask again once, then leave whatever happened.
        if (!done && !retried) { retried = true; first?.let { runCatching { startActivity(launch(it), fade()) } }; handler.postDelayed(leave, LEAVE_AFTER_MS) }
    }
    private val leave = Runnable { finishQuietly() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        first = intent.getParcelableExtra(EXTRA_FIRST, ComponentName::class.java)
        second = intent.getParcelableExtra(EXTRA_SECOND, ComponentName::class.java)
        if (first == null || second == null || savedInstanceState != null) { done = true; finishAndRemoveTask(); return }
        // Home's own background, rather than a black window, for the moment this half waits.
        val view = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(STAND_IN_COLOR) }
        setContentView(view)
        val cached = LauncherBackgroundCache.bitmap?.takeUnless { it.isRecycled }
        if (cached != null) view.setImageBitmap(cached)
        else Thread {
            val metrics = resources.displayMetrics
            val picture = runCatching { displayedBackground(applicationContext, metrics.density, metrics.widthPixels, metrics.heightPixels) }.getOrNull()
            if (picture != null) view.post { view.setImageBitmap(picture) }
        }.start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || asked || done) return
        asked = true
        val target = second ?: return finishQuietly()
        val opened = runCatching { startActivity(launch(target).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT), fade()) }.isSuccess
        if (!opened) return openFirst()
        if (isInMultiWindowMode) openFirst() else handler.postDelayed(giveUp, SPLIT_WAIT_MS)
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (isInMultiWindowMode && asked && !firstAsked) { handler.removeCallbacks(giveUp); openFirst() }
    }

    /** Started from this half, the first app takes this half's place; this stand-in leaves once it is covered ([onStop]). */
    private fun openFirst() {
        if (firstAsked || done) return
        firstAsked = true
        handler.removeCallbacks(giveUp)
        first?.let { component -> runCatching { startActivity(launch(component), fade()) } }
        handler.postDelayed(retry, RETRY_AFTER_MS)
    }

    override fun onStop() {
        super.onStop()
        // Covered by the first app: the work is done.
        if (firstAsked) finishQuietly()
    }

    /**
     * The second app opened full screen instead (some One UI versions do that): Fold Duo's gestures service, when it is on,
     * splits the screen with it the way Android's own split-screen button does, and the first app opens in the other half.
     */
    private fun splitWithGestures() {
        if (done) return
        val service = SystemShadeAccessibilityService.serviceContext()
        if (service == null || !SystemShadeAccessibilityService.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)) {
            first?.let { runCatching { startActivity(launch(it), fade()) } }
            return finishQuietly()
        }
        done = true
        val target = first
        handler.postDelayed({
            target?.let { component -> runCatching { service.startActivity(launch(component).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)) } }
            finishAndRemoveTask()
        }, GESTURE_SPLIT_MS)
    }

    private fun finishQuietly() {
        if (isFinishing) return
        done = true
        handler.removeCallbacksAndMessages(null)
        finishAndRemoveTask()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun fade() = android.app.ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()

    private fun launch(component: ComponentName) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        const val EXTRA_FIRST = "foldduo.split.first"
        const val EXTRA_SECOND = "foldduo.split.second"
        /** How long to wait for a split before the gestures service tries instead. */
        private const val SPLIT_WAIT_MS = 900L
        /** After asking for the first app, how long before asking once more if it hasn't covered this half. */
        private const val RETRY_AFTER_MS = 900L
        /** After the second ask, how long before this stand-in leaves regardless. */
        private const val LEAVE_AFTER_MS = 1_200L
        /** After the gestures service splits the screen, the moment it takes before the other half can take an app. */
        private const val GESTURE_SPLIT_MS = 800L
        /** The stand-in's color until Home's background is ready: the dark of a night sky, quieter than black. */
        private const val STAND_IN_COLOR = 0xFF1C2533.toInt()
    }
}
