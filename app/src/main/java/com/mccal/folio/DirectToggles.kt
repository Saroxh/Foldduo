package com.mccal.folio

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * Fold Duo: Control Center tiles that switch Bluetooth, Wi-Fi, mobile data, Airplane Mode, Location, Low Power Mode and dark
 * mode right away, the way iOS does, instead of opening Settings.
 *
 * Android stopped letting ordinary apps turn radios on and off (Wi-Fi since Android 10, Bluetooth since 13), so the switch runs
 * as a shell command through Shizuku (no root: started once with Wireless debugging), or through root where it was granted.
 * Without either, the tile falls back to the system panel it always opened.
 */
internal object DirectToggles {
    const val SHIZUKU_REQUEST = 4207
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    enum class Switch(private val on: String, private val off: String) {
        BLUETOOTH("cmd bluetooth_manager enable || svc bluetooth enable", "cmd bluetooth_manager disable || svc bluetooth disable"),
        WIFI("svc wifi enable", "svc wifi disable"),
        MOBILE_DATA("svc data enable", "svc data disable"),
        AIRPLANE("cmd connectivity airplane-mode enable", "cmd connectivity airplane-mode disable"),
        LOCATION("cmd location set-location-enabled true", "cmd location set-location-enabled false"),
        LOW_POWER("cmd power set-mode 1", "cmd power set-mode 0"),
        DARK_MODE("cmd uimode night yes", "cmd uimode night no");

        fun command(turnOn: Boolean) = if (turnOn) on else off
    }

    /** Shizuku is installed on the phone (running or not). */
    fun shizukuInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true }.getOrDefault(false)

    private fun shizukuRunning(): Boolean = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)

    private fun shizukuGranted(): Boolean =
        shizukuRunning() && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    private fun root(context: Context): String? = runCatching { RootHingeStore.suPath(context) }.getOrNull()

    /** Whether a tap can switch things itself right now. */
    fun ready(context: Context): Boolean = shizukuGranted() || root(context) != null

    /**
     * Asks Shizuku for its permission when it is running but not granted yet. True when the question was put to the person,
     * so the tile does nothing else this time; the next tap switches.
     */
    fun askIfPossible(): Boolean = runCatching {
        if (shizukuRunning() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED && !Shizuku.shouldShowRequestPermissionRationale()) {
            Shizuku.requestPermission(SHIZUKU_REQUEST); true
        } else false
    }.getOrDefault(false)

    /**
     * Switches [switch] to [turnOn] off the main thread, then calls [done] on the main thread with whether it worked.
     * False straight away when there is no way to do it (the caller then opens the system panel).
     */
    fun set(context: Context, switch: Switch, turnOn: Boolean, done: (Boolean) -> Unit = {}): Boolean {
        val su = root(context)
        val viaShizuku = shizukuGranted()
        if (!viaShizuku && su == null) return false
        val command = switch.command(turnOn)
        Thread({
            val ok = runCatching { if (viaShizuku) shizukuShell(command) else rootShell(su!!, command) }.getOrDefault(false)
            Handler(Looper.getMainLooper()).post { done(ok) }
        }, "fold-duo-toggle").start()
        return true
    }

    /** Runs [command] with `sh -c` as the shell user through Shizuku. newProcess is hidden in newer Shizuku APIs, so it is reached by name. */
    private fun shizukuShell(command: String): Boolean {
        val method = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        method.isAccessible = true
        val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        return finish(process)
    }

    private fun rootShell(su: String, command: String): Boolean = finish(Runtime.getRuntime().exec(arrayOf(su, "-c", command)))

    private fun finish(process: Process): Boolean {
        val exited = process.waitFor(6, TimeUnit.SECONDS)
        if (!exited) { process.destroy(); return false }
        return process.exitValue() == 0
    }
}
