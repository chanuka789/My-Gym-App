package com.spotter.coach.health

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Live heart rate over Bluetooth. It uses the standard Heart Rate service, so it works with chest straps, arm bands and every watch
 * that can share its heart rate ("heart rate broadcast").
 */
@SuppressLint("MissingPermission")
class Pulse(private val context: Context, private val scope: CoroutineScope, private val onBeat: suspend (Int) -> Unit = {}) {
    enum class Phase { Off, NoAccess, BluetoothOff, Searching, Connecting, Live, Lost }
    data class State(val phase: Phase = Phase.Off, val name: String = "", val bpm: Int = 0, val at: Long = 0, val skin: Boolean = true, val line: List<Int> = emptyList())
    data class Sensor(val address: String, val name: String, val signal: Int)
    val state = MutableStateFlow(State()); val found = MutableStateFlow<List<Sensor>>(emptyList())

    private val manager by lazy { context.getSystemService(BluetoothManager::class.java) }; private val adapter get() = manager?.adapter
    private var gatt: BluetoothGatt? = null; private var scanning = false; private var search: Job? = null; private var watch: Job? = null
    val allowed get() = PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    private fun ready(): Boolean { if (!allowed) { state.value = State(Phase.NoAccess); return false }; if (adapter?.isEnabled != true) { state.value = State(Phase.BluetoothOff); return false }; return true }

    private val results = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) { val s = Sensor(r.device.address, r.device.name ?: r.scanRecord?.deviceName ?: "Heart rate sensor", r.rssi); found.update { l -> (l.filter { it.address != s.address } + s).sortedByDescending { it.signal } } }
        override fun onScanFailed(code: Int) { scanning = false; state.update { it.copy(phase = Phase.Off) } }
    }
    /** Looks for sensors near the phone for 20 seconds. */
    fun search() {
        if (!ready() || scanning) return; found.value = emptyList(); scanning = true; if (gatt == null) state.value = State(Phase.Searching)
        runCatching { adapter?.bluetoothLeScanner?.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), results) }.onFailure { scanning = false }
        search?.cancel(); search = scope.launch { delay(20_000); stopSearch() }
    }
    fun stopSearch() { if (!scanning) return; scanning = false; runCatching { adapter?.bluetoothLeScanner?.stopScan(results) }; if (state.value.phase == Phase.Searching) state.value = State() }

    fun connect(address: String, name: String) {
        if (!ready()) return; stopSearch(); close(); state.value = State(Phase.Connecting, name)
        // "autoConnect" waits until the sensor is switched on or comes near, without using much energy.
        gatt = runCatching { adapter?.getRemoteDevice(address)?.connectGatt(context, true, events(name), BluetoothDevice.TRANSPORT_LE) }.getOrNull(); if (gatt == null) state.value = State(Phase.Lost, name)
        watch?.cancel(); watch = scope.launch { while (true) { delay(3000); val s = state.value; if (s.phase == Phase.Live && System.currentTimeMillis() - s.at > 9000) state.value = s.copy(phase = Phase.Lost) } }
    }
    fun close() { watch?.cancel(); gatt?.let { runCatching { it.disconnect(); it.close() } }; gatt = null; if (state.value.phase != Phase.Off) state.value = State() }

    private fun events(name: String) = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, now: Int) { if (now == BluetoothProfile.STATE_CONNECTED) g.discoverServices() else if (now == BluetoothProfile.STATE_DISCONNECTED) state.update { it.copy(phase = if (it.bpm > 0) Phase.Lost else Phase.Connecting) } }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val c = g.getService(SERVICE)?.getCharacteristic(MEASURE) ?: run { state.value = State(Phase.Lost, name); return }; g.setCharacteristicNotification(c, true)
            c.getDescriptor(CONFIG)?.let { g.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { read(value)?.let { (bpm, skin) -> beat(name, bpm, skin) } }
    }
    private fun beat(name: String, bpm: Int, skin: Boolean) { val t = System.currentTimeMillis(); state.update { State(Phase.Live, name, bpm, t, skin, (it.line + bpm).takeLast(90)) }; scope.launch { runCatching { onBeat(bpm) } } }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        val SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb"); val MEASURE: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb"); val CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        /** Heart Rate Measurement: beats per minute, and whether the sensor touches the skin. Null when the value makes no sense. */
        fun read(v: ByteArray): Pair<Int, Boolean>? {
            if (v.size < 2) return null; val f = v[0].toInt(); val wide = f and 1 == 1; if (wide && v.size < 3) return null
            val bpm = if (wide) (v[1].toInt() and 255) or ((v[2].toInt() and 255) shl 8) else v[1].toInt() and 255; val skin = f and 4 == 0 || f and 2 != 0; return if (bpm in 25..240) bpm to skin else null
        }
    }
}
