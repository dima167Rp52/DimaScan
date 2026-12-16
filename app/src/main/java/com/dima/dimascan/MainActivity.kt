package com.dima.dimascan

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlin.math.max
import kotlin.math.min

private val Bg = Color(0xFF050B08)
private val Panel = Color(0xFF0B1710)
private val Green = Color(0xFF39FF82)
private val Muted = Color(0xFF83A991)

data class NearbyDevice(val key: String, val name: String, val rssi: Int)

class MainActivity : ComponentActivity() {
    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private val handler = Handler(Looper.getMainLooper())
    private var stopTask: Runnable? = null
    private val devices = mutableStateListOf<NearbyDevice>()
    private var classicReceiverRegistered = false

    private val classicReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothDevice.ACTION_FOUND) return
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
            val address = try { device.address } catch (_: SecurityException) { return }
            val name = try { device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth-устройство" }
                catch (_: SecurityException) { "Bluetooth-устройство" }
            val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
            runOnUiThread { upsertDevice(NearbyDevice(address, name, rssi)) }
        }
    }

    private fun upsertDevice(item: NearbyDevice) {
        val index = devices.indexOfFirst { it.key == item.key }
        if (index >= 0) devices[index] = item else devices.add(item)
    }
    private var scanning by mutableStateOf(false)
    private var status by mutableStateOf("ГОТОВ К СКАНИРОВАНИЮ")

    private fun hasScanPermissions(): Boolean {
        val required = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return required.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun startScan() {
        if (!hasScanPermissions()) {
            status = "НУЖНО РАЗРЕШЕНИЕ BLUETOOTH"
            return
        }
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = manager.adapter
        if (adapter == null || !adapter.isEnabled) {
            status = "ВКЛЮЧИ BLUETOOTH"
            return
        }
        try {
            scanner = adapter.bluetoothLeScanner
            if (scanner == null) {
                status = "BLE-СКАНЕР НЕДОСТУПЕН"
                return
            }
            devices.clear()
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val addressKey = result.device.address ?: return
                    val label = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() } ?: "Неизвестное устройство"
                    val item = NearbyDevice(addressKey, label, result.rssi)
                    runOnUiThread { upsertDevice(item) }
                }
                override fun onScanFailed(errorCode: Int) {
                    scanning = false
                    status = "ОШИБКА СКАНИРОВАНИЯ: $errorCode"
                }
            }
            scanCallback = callback
            val settings = android.bluetooth.le.ScanSettings.Builder()
                .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0L)
                .build()
            scanner?.startScan(null, settings, callback)
            try {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                adapter.startDiscovery()
            } catch (_: SecurityException) {
                // BLE scanning can still work when classic discovery is unavailable.
            }
            scanning = true
            status = "ПОИСК BLE + BLUETOOTH..."
            stopTask?.let(handler::removeCallbacks)
            val task = Runnable { stopScan() }
            stopTask = task
            handler.postDelayed(task, 15_000L)
        } catch (_: SecurityException) {
            status = "НЕТ РАЗРЕШЕНИЯ BLUETOOTH"
        } catch (_: Exception) {
            status = "НЕ УДАЛОСЬ ЗАПУСТИТЬ ПОИСК"
        }
    }

    private fun stopScan() {
        try {
            scanCallback?.let { scanner?.stopScan(it) }
            val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            if (adapter?.isDiscovering == true) adapter.cancelDiscovery()
        } catch (_: SecurityException) {
            // Permission may have been revoked while scanning.
        } catch (_: Exception) {
            // Scanner may already be stopped.
        }
        scanCallback = null
        scanning = false
        status = "ПОИСК ЗАВЕРШЁН"
    }

    override fun onDestroy() {
        stopTask?.let(handler::removeCallbacks)
        stopScan()
        if (classicReceiverRegistered) {
            try { unregisterReceiver(classicReceiver) } catch (_: IllegalArgumentException) { }
            classicReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(classicReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(classicReceiver, filter)
        }
        classicReceiverRegistered = true
        setContent {
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { result ->
                if (result.values.all { it }) startScan()
                else status = "РАЗРЕШЕНИЕ НЕ ПРЕДОСТАВЛЕНО"
            }
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Bg,
                    surface = Panel,
                    primary = Green,
                    onPrimary = Bg,
                    onBackground = Color(0xFFE2F5E8),
                    onSurface = Color(0xFFE2F5E8)
                )
            ) {
                RadarScreen(
                    devices = devices,
                    scanning = scanning,
                    status = status,
                    onScan = {
                        if (scanning) stopScan()
                        else if (hasScanPermissions()) startScan()
                        else {
                            val permissions = if (Build.VERSION.SDK_INT >= 31) {
                                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                            } else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                            permissionLauncher.launch(permissions)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun RadarScreen(
    devices: List<NearbyDevice>,
    scanning: Boolean,
    status: String,
    onScan: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Bg).padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("DIMASCAN", color = Green, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text("WIRELESS DEVICE SCANNER", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Box(Modifier.size(10.dp).background(if (scanning) Green else Muted, CircleShape))
            Spacer(Modifier.width(7.dp))
            Text(if (scanning) "LIVE" else "STANDBY", color = if (scanning) Green else Muted, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier.fillMaxWidth().weight(0.95f).background(Panel, RoundedCornerShape(22.dp)).padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            RadarCanvas(devices = devices, scanning = scanning, modifier = Modifier.fillMaxSize())
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(status, color = Green, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("НАЙДЕНО: ${devices.size}", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ОБНАРУЖЕННЫЕ УСТРОЙСТВА", color = Green, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${devices.size}", color = Muted, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.weight(0.8f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (devices.isEmpty()) {
                item {
                    Text(
                        "Пока ничего не найдено. Нажми «НАЧАТЬ ПОИСК». Видны только устройства, передающие обнаруживаемый BLE-сигнал.",
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)
                    )
                }
            }
            items(devices.sortedByDescending { it.rssi }, key = { it.key }) { device ->
                DeviceRow(device)
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onScan,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (scanning) Color(0xFF24452F) else Green, contentColor = if (scanning) Green else Bg),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(if (scanning) "ОСТАНОВИТЬ ПОИСК" else "НАЧАТЬ ПОИСК", fontWeight = FontWeight.Black)
        }
        Text(
            "DimaScan показывает Bluetooth LE-сигналы, а не точное положение людей. Точки радара условные.",
            color = Muted,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun DeviceRow(device: NearbyDevice) {
    val strength = ((device.rssi + 100) * 2).coerceIn(0, 100)
    Row(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(9.dp).background(Green, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, color = Color(0xFFE2F5E8), fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("Bluetooth LE • сигнал ${device.rssi} dBm", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Text("${strength}%", color = Green, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RadarCanvas(devices: List<NearbyDevice>, scanning: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val diameter = min(size.width, size.height - 24.dp.toPx())
        val radius = diameter / 2f * 0.88f
        val center = Offset(size.width / 2f, (size.height - 24.dp.toPx()) / 2f)
        for (fraction in listOf(0.25f, 0.5f, 0.75f, 1f)) {
            drawCircle(Green.copy(alpha = 0.42f), radius * fraction, center, style = Stroke(width = 1.dp.toPx()))
        }
        drawLine(Green.copy(alpha = 0.35f), Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), 1.dp.toPx())
        drawLine(Green.copy(alpha = 0.35f), Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), 1.dp.toPx())
        if (scanning) {
            drawArc(
                color = Green.copy(alpha = 0.12f),
                startAngle = -90f,
                sweepAngle = 75f,
                useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2)
            )
            drawLine(Green, center, Offset(center.x, center.y - radius), 2.dp.toPx())
        }
        devices.take(24).forEachIndexed { index, _ ->
            val angle = (index * 137.5f - 90f) * (Math.PI / 180.0)
            val distance = radius * (0.25f + (index % 4) * 0.17f)
            val point = Offset(center.x + kotlin.math.cos(angle).toFloat() * distance, center.y + kotlin.math.sin(angle).toFloat() * distance)
            drawCircle(Green.copy(alpha = 0.18f), 10.dp.toPx(), point)
            drawCircle(Green, 4.dp.toPx(), point)
        }
        drawCircle(Green, 4.dp.toPx(), center)
    }
}
