package com.dima.dimascan

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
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
import kotlinx.coroutines.delay
import kotlin.math.min

private val Bg = Color(0xFF050B08)
private val Panel = Color(0xFF0B1710)
private val Green = Color(0xFF39FF82)
private val Muted = Color(0xFF83A991)
private val Warning = Color(0xFFFFC857)

data class NearbyDevice(
    val key: String,
    val name: String,
    val rssi: Int,
    val source: String,
    val deviceType: String,
    val firstSeen: Long,
    val lastSeen: Long,
    val seenCount: Int
)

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
            try {
                val address = device.address ?: return
                val name = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth-устройство"
                val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                val type = describeDevice(device)
                runOnUiThread {
                    upsertDevice(NearbyDevice(address, name, rssi, "CLASSIC", type, 0L, 0L, 0))
                }
            } catch (_: SecurityException) {
                status = "НЕТ РАЗРЕШЕНИЯ BLUETOOTH"
            }
        }
    }

    private fun describeDevice(device: BluetoothDevice): String {
        return try {
            val connection = when (device.type) {
                BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
                BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Классический Bluetooth"
                BluetoothDevice.DEVICE_TYPE_DUAL -> "BLE + Classic"
                else -> "Тип неизвестен"
            }
            val major = device.bluetoothClass?.majorDeviceClass
            val kind = when (major) {
                BluetoothClass.Device.Major.PHONE -> "Телефон"
                BluetoothClass.Device.Major.COMPUTER -> "Компьютер"
                BluetoothClass.Device.Major.AUDIO_VIDEO -> "Аудио/видео"
                BluetoothClass.Device.Major.PERIPHERAL -> "Периферия"
                BluetoothClass.Device.Major.IMAGING -> "Устройство обработки изображений"
                else -> null
            }
            if (kind == null) connection else "$kind • $connection"
        } catch (_: SecurityException) {
            "Bluetooth-устройство"
        }
    }

    private fun upsertDevice(incoming: NearbyDevice) {
        val now = System.currentTimeMillis()
        val index = devices.indexOfFirst { it.key == incoming.key }
        if (index >= 0) {
            val old = devices[index]
            val source = when {
                old.source == incoming.source -> old.source
                old.source.contains(incoming.source) -> old.source
                else -> "BLE + CLASSIC"
            }
            devices[index] = old.copy(
                name = if (incoming.name == "Bluetooth-устройство" || incoming.name == "Неизвестное устройство") old.name else incoming.name,
                rssi = incoming.rssi,
                source = source,
                deviceType = if (incoming.deviceType == "Тип неизвестен") old.deviceType else incoming.deviceType,
                lastSeen = now,
                seenCount = old.seenCount + 1
            )
        } else {
            devices.add(incoming.copy(firstSeen = now, lastSeen = now, seenCount = 1))
        }
    }

    private var scanning by mutableStateOf(false)
    private var status by mutableStateOf("ГОТОВ К СКАНИРОВАНИЮ")

    private fun hasScanPermissions(): Boolean {
        val required = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return required.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun startScan() {
        if (!hasScanPermissions()) {
            status = "НУЖНО РАЗРЕШЕНИЕ BLUETOOTH"
            return
        }
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null || !adapter.isEnabled) {
            status = "ВКЛЮЧИ BLUETOOTH"
            return
        }
        try {
            scanner = adapter.bluetoothLeScanner
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    try {
                        val address = result.device.address ?: return
                        val label = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
                            ?: "Неизвестное устройство"
                        runOnUiThread {
                            upsertDevice(
                                NearbyDevice(address, label, result.rssi, "BLE", "Bluetooth LE", 0L, 0L, 0)
                            )
                        }
                    } catch (_: SecurityException) {
                        status = "НЕТ РАЗРЕШЕНИЯ BLUETOOTH"
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    scanning = false
                    status = "ОШИБКА BLE-СКАНИРОВАНИЯ: $errorCode"
                }
            }
            scanCallback = callback
            val settings = android.bluetooth.le.ScanSettings.Builder()
                .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0L)
                .build()
            scanner?.startScan(null, settings, callback)

            if (adapter.isDiscovering) adapter.cancelDiscovery()
            val classicStarted = adapter.startDiscovery()
            scanning = true
            status = if (classicStarted) "ПОИСК BLE + CLASSIC..." else "ПОИСК BLE..."
            stopTask?.let(handler::removeCallbacks)
            val task = Runnable { stopScan() }
            stopTask = task
            handler.postDelayed(task, 20_000L)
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
            // Bluetooth permission may have been revoked.
        } catch (_: Exception) {
            // The scan may already have stopped.
        }
        scanCallback = null
        scanning = false
        status = "ПОИСК ЗАВЕРШЁН • ИСТОРИЯ СОХРАНЕНА"
    }

    override fun onDestroy() {
        stopTask?.let(handler::removeCallbacks)
        stopScan()
        if (classicReceiverRegistered) {
            try {
                unregisterReceiver(classicReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            }
            classicReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(classicReceiver, filter, Context.RECEIVER_EXPORTED)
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
                        if (scanning) {
                            stopTask?.let(handler::removeCallbacks)
                            stopScan()
                        } else if (hasScanPermissions()) {
                            startScan()
                        } else {
                            val permissions = if (Build.VERSION.SDK_INT >= 31) {
                                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                            } else {
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                            }
                            permissionLauncher.launch(permissions)
                        }
                    },
                    onClear = { devices.clear() }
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
    onScan: () -> Unit,
    onClear: () -> Unit
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            now = System.currentTimeMillis()
        }
    }
    val nearbyCount = devices.count { now - it.lastSeen < 20_000L }

    Column(
        modifier = Modifier.fillMaxSize().background(Bg).padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("DIMASCAN", color = Green, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text("LIVE DEVICE MONITOR", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Box(Modifier.size(10.dp).background(if (scanning) Green else Muted, CircleShape))
            Spacer(Modifier.width(7.dp))
            Text(if (scanning) "LIVE" else "STANDBY", color = if (scanning) Green else Muted, style = MaterialTheme.typography.labelSmall)
        }

        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier.fillMaxWidth().weight(0.85f)
                .background(Panel, RoundedCornerShape(22.dp)).padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            RadarCanvas(devices = devices, scanning = scanning, now = now, modifier = Modifier.fillMaxSize())
            Column(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(status, color = Green, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("РЯДОМ: $nearbyCount  •  ВСЕГО В ИСТОРИИ: ${devices.size}", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ОБНАРУЖЕННЫЕ УСТРОЙСТВА", color = Green, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text("Сигнал • последнее появление • повторы", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = onClear, enabled = devices.isNotEmpty()) {
                Text("ОЧИСТИТЬ", color = Muted)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (devices.isEmpty()) {
                item {
                    Text(
                        "Пока нет записей. Нажми «НАЧАТЬ ПОИСК». Устройства должны передавать обнаруживаемый Bluetooth-сигнал.",
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)
                    )
                }
            }
            items(devices.sortedByDescending { it.lastSeen }, key = { it.key }) { device ->
                DeviceRow(device, now)
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onScan,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (scanning) Color(0xFF24452F) else Green,
                contentColor = if (scanning) Green else Bg
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(if (scanning) "ОСТАНОВИТЬ ПОИСК" else "НАЧАТЬ ПОИСК", fontWeight = FontWeight.Black)
        }
        Text(
            "Радар условный: он не показывает точное направление или расстояние. История хранится только пока приложение открыто.",
            color = Muted,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 7.dp)
        )
    }
}

@Composable
private fun DeviceRow(device: NearbyDevice, now: Long) {
    val age = (now - device.lastSeen).coerceAtLeast(0L)
    val isNearby = age < 20_000L
    val strength = ((device.rssi + 100) * 2).coerceIn(0, 100)
    val lastSeenText = when {
        age < 2_000L -> "только что"
        age < 60_000L -> "${age / 1_000} сек. назад"
        age < 3_600_000L -> "${age / 60_000} мин. назад"
        else -> "${age / 3_600_000} ч. назад"
    }

    Row(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(9.dp).background(if (isNearby) Green else Muted, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, color = Color(0xFFE2F5E8), fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(device.deviceType, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(
                "${device.source}  •  ${device.rssi} dBm  •  ${lastSeenText}",
                color = Muted,
                style = MaterialTheme.typography.labelSmall
            )
            Text("Обнаружено раз: ${device.seenCount}", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${strength}%", color = Green, fontWeight = FontWeight.Bold)
            Text(if (isNearby) "РЯДОМ" else "НЕ ВИДНО", color = if (isNearby) Green else Warning, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun RadarCanvas(
    devices: List<NearbyDevice>,
    scanning: Boolean,
    now: Long,
    modifier: Modifier = Modifier
) {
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
            val sweepAngle = ((now / 20L) % 360L).toFloat()
            val sweepRadians = sweepAngle * (Math.PI / 180.0)
            val beamEnd = Offset(
                center.x + kotlin.math.cos(sweepRadians).toFloat() * radius,
                center.y + kotlin.math.sin(sweepRadians).toFloat() * radius
            )
            drawArc(
                color = Green.copy(alpha = 0.12f),
                startAngle = sweepAngle - 38f,
                sweepAngle = 76f,
                useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2)
            )
            drawLine(Green, center, beamEnd, 2.dp.toPx())
        }
        devices.take(24).forEachIndexed { index, device ->
            val angle = (index * 137.5f - 90f) * (Math.PI / 180.0)
            val distance = radius * (0.25f + (index % 4) * 0.17f)
            val point = Offset(
                center.x + kotlin.math.cos(angle).toFloat() * distance,
                center.y + kotlin.math.sin(angle).toFloat() * distance
            )
            val visible = now - device.lastSeen < 20_000L
            val dotColor = if (visible) Green else Muted
            drawCircle(dotColor.copy(alpha = 0.18f), 10.dp.toPx(), point)
            drawCircle(dotColor, 4.dp.toPx(), point)
        }
        drawCircle(Green, 4.dp.toPx(), center)
    }
}
