package com.mccal.folio

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle

/**
 * Fold Duo: Open Beside. Android only splits the screen around an ordinary app window, never around Home, so Home opens
 * this plain stand-in first. It opens the second app with FLAG_ACTIVITY_LAUNCH_ADJACENT, which on a large screen splits
 * the screen between the two, then opens the first app in its own half and goes away, leaving the two apps side by side.
 */
class SplitLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val first = intent.getParcelableExtra(EXTRA_FIRST, ComponentName::class.java)
        val second = intent.getParcelableExtra(EXTRA_SECOND, ComponentName::class.java)
        if (first == null || second == null || savedInstanceState != null) { finishAndRemoveTask(); return }
        val opened = runCatching {
            startActivity(launch(second).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
        }.isSuccess
        window.decorView.postDelayed({
            // Started from this half, the first app takes this half's place.
            runCatching { startActivity(launch(first)) }
            finishAndRemoveTask()
        }, if (opened) SPLIT_SETTLE_MS else 0L)
    }

    private fun launch(component: ComponentName) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        const val EXTRA_FIRST = "foldduo.split.first"
        const val EXTRA_SECOND = "foldduo.split.second"
        /** How long the split takes to form before the first app is opened into it. */
        private const val SPLIT_SETTLE_MS = 450L
    }
}
