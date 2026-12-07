package site.shoyabsiddique.wristplanner.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.SectionTitle
import site.shoyabsiddique.wristplanner.watch.Watch
import site.shoyabsiddique.wristplanner.watch.WatchService

private val BluetoothPermissions =
    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

private fun Context.granted(permissions: Array<String>) =
    permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/**
 * Watches already linked to the phone, then anything found by scanning. A watch that is
 * connected to the phone does not advertise, so scanning alone would miss it.
 */
@SuppressLint("MissingPermission")
@Composable
private fun rememberDevices(allowed: Boolean, round: Int): Map<String, String> {
    val context = LocalContext.current
    val found = remember { mutableStateMapOf<String, String>() }
    DisposableEffect(allowed, round) {
        val manager = context.getSystemService(BluetoothManager::class.java)
        val adapter = manager.adapter
        if (!allowed || adapter?.isEnabled != true) return@DisposableEffect onDispose {}
        (manager.getConnectedDevices(BluetoothProfile.GATT) + adapter.bondedDevices).forEach { device ->
            device.name?.let { found[device.address] = it }
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: return
                found[result.device.address] = name
            }
        }
        val scanner = adapter.bluetoothLeScanner
        scanner?.startScan(callback)
        onDispose { if (adapter.isEnabled) scanner?.stopScan(callback) }
    }
    return found
}

@Composable
fun FirstLaunchScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val revision by Store.revision.collectAsState()
    val connected by Watch.client.connected.collectAsState()
    var round by remember { mutableIntStateOf(0) }
    var sent by rememberSaveable { mutableStateOf(false) }
    // Bumped when returning from a system dialog or settings page, to re-check permissions.
    var checked by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checked++
        onPauseOrDispose {}
    }
    val colors = MaterialTheme.colorScheme

    val bluetooth = remember(checked) { context.granted(BluetoothPermissions) }
    val notifications = remember(checked) {
        context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }
    val background = remember(checked) {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        checked++
        WatchService.start(context)
    }
    val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        checked++
        round++
    }
    val bluetoothOn = remember(checked) {
        context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
    }
    val devices = rememberDevices(bluetooth && bluetoothOn, round)
    val chosen = remember(revision) { Store.address }

    Surface(color = colors.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Watch, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                Text("Wrist Planner", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
            Text("Set up your watch", style = MaterialTheme.typography.displayMedium)
            Text(
                "Pair your smartwatch so reminders and health data stay backed up on your phone.",
                color = colors.onSurfaceVariant,
            )

            SectionTitle("1. Permissions", Modifier.padding(top = 8.dp))
            AppCard(shape = MaterialTheme.shapes.large) {
                Permission("Bluetooth", "Find and talk to your watch.", bluetooth) { ask.launch(BluetoothPermissions) }
                Permission("Notifications", "Show reminders on your phone.", notifications) {
                    if (Build.VERSION.SDK_INT >= 33) ask.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
                Permission("Run in background", "Stay connected when the app is closed.", background) {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
            }

            SectionTitle("2. Pick your watch", Modifier.padding(top = 8.dp))
            when {
                !bluetooth -> Text("Allow Bluetooth first.", color = colors.onSurfaceVariant)
                !bluetoothOn -> FilledTonalButton(onClick = {
                    turnOn.launch(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE))
                }) { Text("Turn Bluetooth on") }
                devices.isEmpty() -> Text("Searching… keep the watch close.", color = colors.onSurfaceVariant)
            }
            devices.entries.sortedWith(compareBy({ it.key != chosen }, { it.value })).forEach { (address, name) ->
                val selected = chosen == address
                Surface(
                    onClick = {
                        Store.watchName = name
                        Store.address = address
                        WatchService.start(context)
                    },
                    shape = MaterialTheme.shapes.large,
                    color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Watch, contentDescription = null)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            val note = if (!selected) address else if (connected) "Connected" else "Connecting…"
                            Text(note, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        Icon(
                            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = if (selected) "Selected" else "Not selected",
                            tint = colors.primary,
                        )
                    }
                }
            }

            SectionTitle("3. Test connection", Modifier.padding(top = 8.dp))
            AppCard {
                OutlinedButton(
                    onClick = { Watch.sendTest(); sent = true },
                    enabled = connected,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Send test message") }
                Spacer(Modifier.height(12.dp))
                Text(if (sent) "Did you see it on your watch?" else "Send a message, then confirm you saw it.")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onFinish, enabled = sent, modifier = Modifier.weight(1f)) { Text("Yes") }
                    OutlinedButton(onClick = { sent = false }, enabled = sent, modifier = Modifier.weight(1f)) { Text("No") }
                }
            }
            TextButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Skip for now") }
        }
    }
}

@Composable
private fun Permission(title: String, reason: String, allowed: Boolean, onAllow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (allowed) Icon(Icons.Rounded.CheckCircle, contentDescription = "Allowed", tint = MaterialTheme.colorScheme.primary)
        else FilledTonalButton(onClick = onAllow) { Text("Allow") }
    }
}
