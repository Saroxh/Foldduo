package com.mccal.folio

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Fold Duo: car mode. When the phone connects to a car's Bluetooth (a car audio or hands-free device), Home shows a plain
 * page of big buttons (maps, music, phone, messages) that is easy to reach at a glance. Closing it keeps it closed until the
 * car disconnects. Needs the Nearby devices permission (the Batteries widget asks for it).
 */
internal object CarMode {
    /** Whether [device] is a car: Android files car stereos and hands-free kits under these classes. */
    fun isCar(device: BluetoothDevice): Boolean = runCatching {
        val cls = device.bluetoothClass ?: return@runCatching false
        cls.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || cls.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
    }.getOrDefault(false)

    /** The name of the car connected now, or null. */
    fun connectedCar(context: Context): String? = runCatching {
        if (!BluetoothBatteries.permitted(context)) return@runCatching null
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return@runCatching null
        adapter.bondedDevices.orEmpty().firstOrNull { device ->
            isCar(device) && runCatching { device.javaClass.getMethod("isConnected").invoke(device) as? Boolean }.getOrNull() == true
        }?.let { runCatching { it.alias ?: it.name }.getOrNull() ?: "Car" } // english-only: Android always names a bonded device
    }.getOrNull()

    /** The apps the car page offers, in order, from what is installed: maps, the music app (the one playing first), phone, messages. */
    fun apps(context: Context, apps: List<AppEntry>, playing: String?): List<AppEntry> {
        val personal = apps.filter { !it.isWork && !it.isShortcut && !it.isPair }
        fun first(vararg packages: String?) = packages.filterNotNull().firstNotNullOfOrNull { p -> personal.firstOrNull { it.packageName == p } }
        val dialer = runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val sms = runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        return listOfNotNull(
            first("com.google.android.apps.maps", "com.waze", "com.thetransitapp.droid"),
            first(playing, "com.spotify.music", "com.google.android.apps.youtube.music", "com.sec.android.app.music", "com.amazon.mp3"),
            first(dialer, "com.samsung.android.dialer", "com.google.android.dialer"),
            first(sms, "com.samsung.android.messaging", "com.google.android.apps.messaging"),
        ).distinctBy { it.id }
    }
}

/** The car connected now (its name), followed as cars connect and disconnect; null when none. */
@Composable
internal fun rememberConnectedCar(): String? {
    val context = LocalContext.current
    var car by remember { mutableStateOf(CarMode.connectedCar(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val device = runCatching { androidx.core.content.IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) }.getOrNull()
                when (i.action) {
                    // The connection can come a moment before the device's class is known: read the list again.
                    BluetoothDevice.ACTION_ACL_CONNECTED -> car = CarMode.connectedCar(context) ?: device?.takeIf(CarMode::isCar)?.let { runCatching { it.alias ?: it.name }.getOrNull() } ?: car
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> if (device == null || CarMode.isCar(device)) car = CarMode.connectedCar(context)
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }, ContextCompat.RECEIVER_EXPORTED) // the Bluetooth service is its own process
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return car
}

/**
 * Fold Duo: the car page over Home: the time, the car's name, and up to four big buttons. A tap opens the app; the close
 * button puts Home back until the car disconnects and connects again.
 */
@Composable
internal fun CarModePage(apps: List<AppEntry>, onLaunch: (AppEntry) -> Unit) {
    val context = LocalContext.current
    val car = rememberConnectedCar()
    var closedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(car) { if (car == null) closedFor = null }
    val playing by IslandListenerService.media.collectAsStateWithLifecycle()
    val buttons = remember(apps, playing?.packageName) { CarMode.apps(context, apps, playing?.packageName) }
    val tick by rememberMinuteTick()
    val time = remember(tick) { LocalTime.now().format(DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm")) }
    AnimatedVisibility(car != null && closedFor != car && buttons.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF101418), Color(0xFF05070A))))
            // Nothing reaches Home underneath while the car page shows.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .testTag("car-mode")) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(time, color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.DirectionsCar, null, tint = Color.White.copy(alpha = .6f), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(car.orEmpty(), color = Color.White.copy(alpha = .6f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = .12f))
                        .clickable(onClickLabel = stringResource(R.string.car_mode_close)) { closedFor = car }.testTag("car-mode-close"),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.car_mode_close), tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
                // Two by two: big targets, like CarPlay's.
                buttons.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        row.forEach { app ->
                            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = .08f))
                                .clickable(onClickLabel = app.label) { onLaunch(app) }.padding(16.dp).testTag("car-app-${app.packageName}"),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Image(app.icon.asImageBitmap(), null, Modifier.size(96.dp))
                                Spacer(Modifier.height(12.dp))
                                Text(app.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
