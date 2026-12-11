package com.mccal.folio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

/** Fold Duo's Batteries widget, like iOS's: the phone and the Bluetooth devices connected to it, each with its charge. */
const val BATTERIES_WIDGET = -15

/**
 * Battery levels of connected Bluetooth devices (headphones, watches, speakers) as Android's Bluetooth service knows them.
 * Android keeps the level each device reports but has no public call for it, so it is read by name, the way other
 * launchers and battery widgets do. Needs the Nearby devices permission (BLUETOOTH_CONNECT).
 */
internal object BluetoothBatteries {
    enum class Kind(val icon: ImageVector) { PHONE(Icons.Rounded.Smartphone), HEADPHONES(Icons.Rounded.Headphones), WATCH(Icons.Rounded.Watch), SPEAKER(Icons.Rounded.Speaker), OTHER(Icons.Rounded.Bluetooth) }
    data class Device(val name: String, val level: Int, val kind: Kind, val charging: Boolean = false)

    /** Android's broadcast when a device reports a new level. Not in the public API, but sent by the Bluetooth service. */
    const val ACTION_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"

    fun permitted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** The connected devices that report a level, largest charge last so the phone's ring stays first. */
    @SuppressLint("MissingPermission")
    fun connected(context: Context): List<Device> = runCatching {
        if (!permitted(context)) return@runCatching emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return@runCatching emptyList()
        adapter.bondedDevices.orEmpty().mapNotNull { device ->
            if (!isConnected(device)) return@mapNotNull null
            val level = levelOf(device) ?: return@mapNotNull null
            Device(runCatching { device.alias }.getOrNull() ?: device.name ?: "Bluetooth", level, kindOf(device))
        }
    }.getOrDefault(emptyList())

    /** The level of the connected device called [name], or null when it reports none (yet). */
    fun levelFor(context: Context, name: String?): Int? =
        connected(context).let { all -> all.firstOrNull { it.name == name }?.level ?: all.singleOrNull()?.level }

    /** The phone's own battery, from Android's last battery broadcast. */
    fun phone(context: Context): Device? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return null
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        // The phone's own name from its settings ("Romain's S25"), else its model.
        val name = runCatching { android.provider.Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL
        return Device(name, level * 100 / scale, Kind.PHONE,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
    }

    private fun isConnected(device: BluetoothDevice): Boolean =
        runCatching { device.javaClass.getMethod("isConnected").invoke(device) as Boolean }.getOrDefault(false)

    private fun levelOf(device: BluetoothDevice): Int? =
        runCatching { device.javaClass.getMethod("getBatteryLevel").invoke(device) as Int }.getOrNull()?.takeIf { it in 0..100 }

    @SuppressLint("MissingPermission")
    private fun kindOf(device: BluetoothDevice): Kind = when (runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()) {
        BluetoothClass.Device.Major.WEARABLE -> Kind.WATCH
        BluetoothClass.Device.Major.AUDIO_VIDEO -> when (runCatching { device.bluetoothClass?.deviceClass }.getOrNull()) {
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER, BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO -> Kind.SPEAKER
            else -> Kind.HEADPHONES
        }
        else -> Kind.OTHER
    }
}

/** The phone and its connected devices, read again whenever a device connects, goes or reports a level, and every minute. */
@Composable
internal fun rememberBatteries(): List<BluetoothBatteries.Device> {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { tick++ } }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothBatteries.ACTION_LEVEL_CHANGED); addAction(Intent.ACTION_BATTERY_CHANGED)
        }, ContextCompat.RECEIVER_EXPORTED) // protected system broadcasts; the Bluetooth service is its own process
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }
    return remember(tick) { listOfNotNull(BluetoothBatteries.phone(context)) + BluetoothBatteries.connected(context) }
}

/** The color of a charge, as on iOS: green, then red at 20% and below. */
internal fun batteryColor(level: Int): Color = if (level <= 20) FolioColors.Red else Color(0xFF34C759)

/** One iOS battery ring: the device's icon in the middle of a track, filled to its charge. */
@Composable
internal fun BatteryRing(level: Int, icon: ImageVector, size: Dp, ink: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = this.size.minDimension * .1f
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(ink.copy(alpha = .18f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(batteryColor(level), -90f, 360f * level / 100f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Icon(icon, null, tint = ink, modifier = Modifier.size(size * .42f))
    }
}

/**
 * The Batteries widget, like iOS's. Square, it is up to four rings (the phone and three devices) with their charge under
 * each; wide, it is one row per device with its name and charge. Without the Nearby devices permission it shows the phone
 * and a tap asks for it.
 */
@Composable
internal fun BatteriesWidgetCard(live: Boolean, onEdit: () -> Unit) {
    val context = LocalContext.current
    val edit = LocalHomeEdit.current
    val ink = LocalHomeInk.current.primary
    var permitted by remember { mutableStateOf(BluetoothBatteries.permitted(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    val devices = rememberBatteries().let { if (permitted) it else it.take(1) }
    val onTap = { if (!live || edit.active) onEdit() else if (!permitted) ask.launch(Manifest.permission.BLUETOOTH_CONNECT) }
    GlassCard(onClick = onTap, contentPadding = PaddingValues(14.dp)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight * 1.4f
            if (wide) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                devices.take(4).forEach { device ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BatteryRing(device.level, device.kind.icon, 30.dp, ink)
                        Spacer(Modifier.width(10.dp))
                        Text(device.name, Modifier.weight(1f), color = ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${device.level}%", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (!permitted) Text(stringResource(R.string.batteries_allow), color = ink.copy(alpha = .7f), fontSize = 12.sp, maxLines = 2)
            } else {
                val ring = minOf(maxWidth, maxHeight) * .36f
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                    devices.take(4).chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            pair.forEach { device ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    BatteryRing(device.level, device.kind.icon, ring, ink)
                                    Text("${device.level}%", color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    if (!permitted) Text(stringResource(R.string.batteries_allow), Modifier.fillMaxWidth(), color = ink.copy(alpha = .7f), fontSize = 11.sp,
                        maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
