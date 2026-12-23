package io.github.jalam1001.vlp.sensor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import java.util.UUID

/**
 * Bluetooth Low Energy link to the optional ESP32 + AS7341 sensor
 * (firmware/vlp-as7341). The firmware offers the Nordic UART Service: it
 * notifies newline-terminated JSON packets (vlp-sensor/1) on TX and takes
 * text commands (SET, DARK, START, STOP) on RX. Packets are reassembled
 * across notifications and handed on one line at a time.
 *
 * Physical testing is pending until the hardware arrives; on a device
 * without Bluetooth LE (and on the CI emulators) [available] is false.
 * Permissions (BLUETOOTH_SCAN, BLUETOOTH_CONNECT) are requested by the
 * caller before [connect].
 */
@SuppressLint("MissingPermission")
class BleSensor(private val ctx: Context, private val onLine: (String) -> Unit, private val onStatus: (String) -> Unit) {
    private val manager = ctx.getSystemService(BluetoothManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private val buf = StringBuilder()
    private var scanning = false

    val available: Boolean get() = manager?.adapter != null && ctx.packageManager.hasSystemFeature("android.hardware.bluetooth_le")
    val connected: Boolean get() = rx != null

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            stopScan()
            status("Found ${result.device.name ?: result.device.address}; connecting…")
            gatt = result.device.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        }
        override fun onScanFailed(errorCode: Int) { scanning = false; status("Bluetooth scan failed (code $errorCode).") }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) { g.requestMtu(247); status("Connected; reading services…") }
            else if (newState == BluetoothProfile.STATE_DISCONNECTED) { rx = null; status("Bluetooth disconnected."); g.close() }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, st: Int) { g.discoverServices() }
        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) {
            val s = g.getService(SERVICE) ?: return status("The device has no sensor service.")
            val tx = s.getCharacteristic(TX); rx = s.getCharacteristic(RX)
            if (tx == null || rx == null) return status("The sensor service is incomplete.")
            g.setCharacteristicNotification(tx, true)
            tx.getDescriptor(CCCD)?.let { g.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
            status("Connected over Bluetooth.")
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid != TX) return
            synchronized(buf) {
                buf.append(String(value, Charsets.UTF_8))
                var i = buf.indexOf("\n")
                while (i >= 0) {
                    val line = buf.substring(0, i); buf.delete(0, i + 1)
                    main.post { onLine(line) }
                    i = buf.indexOf("\n")
                }
                if (buf.length > 4096) buf.clear()
            }
        }
    }

    fun connect() {
        val sc = manager?.adapter?.bluetoothLeScanner ?: return status("Bluetooth is off or not available.")
        if (scanning) return
        scanning = true
        status("Looking for the sensor…")
        sc.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCb)
        main.postDelayed({ if (scanning) { stopScan(); status("No sensor found. Check that it is powered and advertising.") } }, 15_000)
    }

    private fun stopScan() { if (scanning) { scanning = false; runCatching { manager?.adapter?.bluetoothLeScanner?.stopScan(scanCb) } } }

    fun send(cmd: String) {
        val g = gatt ?: return; val c = rx ?: return
        g.writeCharacteristic(c, (cmd + "\n").toByteArray(), BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
    }

    fun close() { stopScan(); runCatching { gatt?.disconnect(); gatt?.close() }; gatt = null; rx = null }

    private fun status(s: String) { main.post { onStatus(s) } }

    companion object {
        val SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        val RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
        val TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
