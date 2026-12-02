package uk.co.conexis.lab

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Initial owner-side diagnostic app. It deliberately performs BLE discovery and
 * GATT service enumeration only; it does not read or write GATT characteristics.
 */
class MainActivity : Activity() {
    private lateinit var statusView: TextView
    private lateinit var devicePanel: LinearLayout
    private lateinit var detailsView: TextView
    private lateinit var logView: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val foundDevices = linkedMapOf<String, ScanResult>()
    private val reportLines = mutableListOf<String>()
    private val activityLines = mutableListOf<String>()

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var scanner: BluetoothLeScanner? = null
    private var isScanning = false
    private var connectedGatt: BluetoothGatt? = null
    private var selectedDeviceLabel: String = ""

    private val stopScanRunnable = Runnable {
        stopScan("Scan completed (15-second window).")
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            runOnUiThread {
                val address = result.device.address ?: return@runOnUiThread
                foundDevices[address] = result
                renderDevices()
            }
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            runOnUiThread {
                results.forEach { result ->
                    val address = result.device.address ?: return@forEach
                    foundDevices[address] = result
                }
                renderDevices()
            }
        }

        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                isScanning = false
                setStatus("BLE scan failed (code $errorCode). Check Bluetooth and permissions.")
                addLog("BLE scan failed with code $errorCode")
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                addLog("GATT connection callback status=$status")
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    addLog("Connected to $selectedDeviceLabel; requesting service discovery")
                    runOnUiThread { setStatus("Connected. Discovering GATT services…") }
                    try {
                        gatt.discoverServices()
                    } catch (security: SecurityException) {
                        addLog("Permission error during service discovery: ${security.message}")
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    addLog("Disconnected from $selectedDeviceLabel (status=$status)")
                    runOnUiThread {
                        setStatus("Disconnected. No lock settings were changed.")
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                addLog("Service discovery failed with status=$status")
                return
            }
            val snapshot = buildString {
                appendLine("Connected device: $selectedDeviceLabel")
                appendLine("GATT services discovered: ${gatt.services.size}")
                appendLine()
                gatt.services.forEachIndexed { serviceIndex, service ->
                    appendLine("Service ${serviceIndex + 1}: ${service.uuid}")
                    appendLine("  Type: ${if (service.type == android.bluetooth.BluetoothGattService.SERVICE_TYPE_PRIMARY) "primary" else "secondary"}")
                    service.characteristics.forEach { characteristic ->
                        appendLine("  Characteristic: ${characteristic.uuid}")
                        appendLine("    Properties: ${propertyNames(characteristic.properties)}")
                        appendLine("    Descriptors: ${characteristic.descriptors.size}")
                    }
                    appendLine()
                }
                appendLine("Safety: this build only enumerates UUIDs and properties; it does not read or write characteristics.")
            }
            synchronized(reportLines) {
                reportLines.add("GATT inventory for $selectedDeviceLabel")
                reportLines.add(snapshot)
            }
            addLog("GATT service discovery completed (${gatt.services.size} services)")
            runOnUiThread {
                detailsView.text = snapshot
                setStatus("Connected. GATT inventory captured; no characteristic data was read.")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = manager.adapter
        buildLayout()
        addLog("Conexis Lab started; diagnostic-only mode")
        addLog("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), device ${Build.MODEL}")

        if (bluetoothAdapter == null) {
            setStatus("This device does not expose a Bluetooth adapter.")
        } else {
            // Do not query adapter state before Android 12 Nearby devices permission is granted.
            setStatus("Ready. Tap Scan and grant Nearby devices permission when prompted.")
        }
    }

    private fun buildLayout() {
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(Color.rgb(246, 248, 251))
        }

        content.addView(text("CONEXIS LAB", 22f, Color.rgb(16, 36, 61), true))
        content.addView(text("BLE discovery and GATT inspection", 14f, Color.DKGRAY, false).apply {
            setPadding(0, dp(4), 0, dp(14))
        })

        statusView = text("Initialising…", 15f, Color.rgb(16, 36, 61), true).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.rgb(226, 235, 246))
        }
        content.addView(statusView, matchWidth())

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(12))
        }
        controls.addView(button("Scan", Color.rgb(36, 87, 167)) { ensurePermissionsThenScan() }, weightedWidth())
        controls.addView(button("Disconnect", Color.rgb(75, 85, 99)) { disconnectGatt() }, weightedWidth().apply {
            leftMargin = dp(8)
        })
        content.addView(controls)

        content.addView(sectionTitle("Nearby BLE devices"))
        devicePanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(devicePanel, matchWidth())
        devicePanel.addView(text("No scan results yet.", 14f, Color.DKGRAY, false))

        content.addView(sectionTitle("GATT inventory"))
        detailsView = text("Connect to a discovered device to list its service and characteristic UUIDs.", 13f, Color.rgb(35, 45, 58), false).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        content.addView(detailsView, matchWidth())

        val share = button("Share diagnostic report", Color.rgb(16, 36, 61)) { shareReport() }
        val shareParams = matchWidth().apply { topMargin = dp(12) }
        content.addView(share, shareParams)

        content.addView(sectionTitle("Activity log"))
        logView = text("", 12f, Color.rgb(35, 45, 58), false).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        content.addView(logView, matchWidth())

        content.addView(text(
            "Safety note: this first build does not unlock the door, enrol tags, delete keys, " +
                "read characteristic values, or write to the lock. Keep your existing access method available.",
            12f,
            Color.rgb(120, 65, 20),
            false
        ).apply { setPadding(0, dp(16), 0, 0) })

        scroll.addView(content)
        scroll.setOnApplyWindowInsetsListener { view: View, insets: WindowInsets ->
            val topInset: Int
            val bottomInset: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val systemBars = insets.getInsets(WindowInsets.Type.systemBars())
                topInset = systemBars.top
                bottomInset = systemBars.bottom
            } else {
                @Suppress("DEPRECATION")
                val legacyTop = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                val legacyBottom = insets.systemWindowInsetBottom
                topInset = legacyTop
                bottomInset = legacyBottom
            }
            view.setPadding(0, topInset, 0, bottomInset)
            insets
        }
        setContentView(scroll)
        scroll.requestApplyInsets()
    }

    private fun ensurePermissionsThenScan() {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), REQUEST_PERMISSIONS)
        } else {
            beginScan()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSIONS) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                beginScan()
            } else {
                setStatus("Nearby-device permission was not granted. Scanning is unavailable.")
                addLog("User denied one or more required Bluetooth permissions")
            }
        }
    }

    private fun beginScan() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            setStatus("No Bluetooth adapter is available on this phone.")
            return
        }
        try {
            if (!adapter.isEnabled) {
                setStatus("Bluetooth is off. Enable it in Android settings, then scan again.")
                return
            }
            scanner = adapter.bluetoothLeScanner
            val activeScanner = scanner
            if (activeScanner == null) {
                setStatus("Android did not provide a BLE scanner. Check Bluetooth state.")
                return
            }
            foundDevices.clear()
            renderDevices()
            activeScanner.startScan(scanCallback)
            isScanning = true
            setStatus("Scanning for BLE devices for 15 seconds…")
            addLog("BLE scan started")
            handler.removeCallbacks(stopScanRunnable)
            handler.postDelayed(stopScanRunnable, SCAN_WINDOW_MS)
        } catch (security: SecurityException) {
            setStatus("Bluetooth permission error: ${security.message}")
            addLog("Scan permission error: ${security.message}")
        } catch (exception: Exception) {
            setStatus("Could not start BLE scan: ${exception.message}")
            addLog("Scan start error: ${exception.javaClass.simpleName}: ${exception.message}")
        }
    }

    private fun stopScan(message: String) {
        handler.removeCallbacks(stopScanRunnable)
        if (isScanning) {
            try {
                scanner?.stopScan(scanCallback)
            } catch (security: SecurityException) {
                addLog("Could not stop BLE scan cleanly: ${security.message}")
            } catch (exception: Exception) {
                addLog("Scan stop error: ${exception.message}")
            }
            isScanning = false
            addLog(message)
        }
        if (foundDevices.isEmpty()) {
            setStatus("No BLE advertisements found. Try closer to the lock with Bluetooth enabled.")
        } else {
            setStatus("Found ${foundDevices.size} BLE device(s). Select the lock to inspect it.")
        }
    }

    private fun renderDevices() {
        devicePanel.removeAllViews()
        if (foundDevices.isEmpty()) {
            devicePanel.addView(text("No devices found yet.", 14f, Color.DKGRAY, false))
            return
        }
        foundDevices.values
            .sortedWith(compareByDescending<ScanResult> { it.rssi }.thenBy { safeName(it.device) })
            .forEach { result ->
                val device = result.device
                val address = device.address ?: "Unknown address"
                val label = safeName(device)
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    setBackgroundColor(Color.WHITE)
                }
                card.addView(text(label, 15f, Color.rgb(16, 36, 61), true))
                card.addView(text("$address   •   RSSI ${result.rssi} dBm", 12f, Color.DKGRAY, false))
                val connect = button("Connect and inspect services", Color.rgb(36, 87, 167)) {
                    connectTo(device, label)
                }
                val buttonParams = matchWidth().apply { topMargin = dp(8) }
                card.addView(connect, buttonParams)
                val cardParams = matchWidth().apply { bottomMargin = dp(8) }
                devicePanel.addView(card, cardParams)
            }
    }

    private fun connectTo(device: BluetoothDevice, label: String) {
        stopScan("Scan stopped before GATT connection")
        disconnectGatt(logDisconnect = false)
        selectedDeviceLabel = "$label (${device.address})"
        setStatus("Connecting to $selectedDeviceLabel…")
        addLog("Connecting to $selectedDeviceLabel")
        try {
            connectedGatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            if (connectedGatt == null) {
                setStatus("Android could not create a GATT connection.")
                addLog("connectGatt returned null")
            }
        } catch (security: SecurityException) {
            setStatus("Bluetooth permission error while connecting: ${security.message}")
            addLog("GATT connect permission error: ${security.message}")
        } catch (exception: Exception) {
            setStatus("Connection failed: ${exception.message}")
            addLog("GATT connect error: ${exception.javaClass.simpleName}: ${exception.message}")
        }
    }

    private fun disconnectGatt(logDisconnect: Boolean = true) {
        val gatt = connectedGatt ?: return
        try {
            gatt.disconnect()
            gatt.close()
        } catch (security: SecurityException) {
            addLog("Disconnect permission error: ${security.message}")
        } catch (exception: Exception) {
            addLog("Disconnect error: ${exception.message}")
        }
        connectedGatt = null
        if (logDisconnect) {
            addLog("GATT disconnect requested")
            setStatus("Disconnected.")
        }
    }

    private fun propertyNames(properties: Int): String {
        val names = mutableListOf<String>()
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_READ != 0) names += "READ"
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE != 0) names += "WRITE"
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) names += "WRITE_NO_RESPONSE"
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) names += "NOTIFY"
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) names += "INDICATE"
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_BROADCAST != 0) names += "BROADCAST"
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE != 0) names += "SIGNED_WRITE"
        if (properties and android.bluetooth.BluetoothGattCharacteristic.PROPERTY_EXTENDED_PROPS != 0) names += "EXTENDED_PROPS"
        return names.ifEmpty { listOf("none reported") }.joinToString(", ")
    }

    private fun safeName(device: BluetoothDevice): String = try {
        device.name?.takeIf { it.isNotBlank() } ?: "Unnamed BLE device"
    } catch (_: SecurityException) {
        "Name unavailable (permission)"
    }

    private fun shareReport() {
        val report = buildString {
            appendLine("Conexis Lab diagnostic report")
            appendLine("Captured: ${timestamp()}")
            appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("App version: 0.1.0")
            appendLine()
            appendLine("Discovered devices:")
            foundDevices.values.forEach { result ->
                appendLine("- ${safeName(result.device)} | ${result.device.address} | RSSI ${result.rssi} dBm")
            }
            appendLine()
            synchronized(reportLines) { reportLines.forEach { appendLine(it) } }
            appendLine()
            appendLine("Activity log:")
            synchronized(activityLines) { activityLines.forEach { appendLine(it) } }
            appendLine()
            appendLine("This report contains BLE device addresses and GATT UUID metadata. It contains no GATT characteristic values or credentials.")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Conexis Lab diagnostic report")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        startActivity(Intent.createChooser(intent, "Share diagnostic report"))
    }

    private fun addLog(message: String) {
        val line = "[${timestamp()}] $message"
        synchronized(activityLines) {
            activityLines.add(line)
            while (activityLines.size > 160) activityLines.removeAt(0)
        }
        runOnUiThread {
            if (::logView.isInitialized) {
                logView.text = synchronized(activityLines) { activityLines.joinToString("\n") }
            }
        }
    }

    private fun setStatus(message: String) {
        runOnUiThread {
            if (::statusView.isInitialized) statusView.text = message
        }
    }

    private fun text(value: String, sizeSp: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun sectionTitle(value: String): TextView = text(value, 16f, Color.rgb(16, 36, 61), true).apply {
        setPadding(0, dp(16), 0, dp(8))
    }

    private fun button(value: String, background: Int, action: () -> Unit): Button = Button(this).apply {
        text = value
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundColor(background)
        setOnClickListener { action() }
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun weightedWidth() = LinearLayout.LayoutParams(0, dp(48), 1f)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun timestamp(): String = SimpleDateFormat("HH:mm:ss", Locale.UK).format(Date())

    override fun onDestroy() {
        handler.removeCallbacks(stopScanRunnable)
        if (isScanning) {
            try { scanner?.stopScan(scanCallback) } catch (_: Exception) { }
            isScanning = false
        }
        disconnectGatt(logDisconnect = false)
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_PERMISSIONS = 701
        private const val SCAN_WINDOW_MS = 15_000L
    }
}
