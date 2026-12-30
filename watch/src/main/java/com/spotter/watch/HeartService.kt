package com.spotter.watch

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.*
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelUuid
import android.os.PowerManager
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

/** What the screen shows. */
object Heart { @Volatile var on = false; @Volatile var bpm = 0; @Volatile var at = 0L; @Volatile var phones = 0; @Volatile var problem = ""; @Volatile var listener: (() -> Unit)? = null; fun changed() { listener?.invoke() } }

/** Reads the heart sensor and offers the value with the standard Bluetooth Heart Rate service, like a chest strap. */
@SuppressLint("MissingPermission")
class HeartService : Service(), SensorEventListener {
    private var server: BluetoothGattServer? = null; private var lock: PowerManager.WakeLock? = null; private val phones = CopyOnWriteArraySet<BluetoothDevice>(); private var measure: BluetoothGattCharacteristic? = null
    private val sensors by lazy { getSystemService(SensorManager::class.java) }; private val bluetooth by lazy { getSystemService(BluetoothManager::class.java) }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) { stopSelf(); return START_NOT_STICKY }; if (Heart.on) return START_STICKY
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("heart", "Live heart rate", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "heart").setSmallIcon(R.drawable.ic_stat).setContentTitle("Sharing heart rate").setContentText("Spotter on your phone can read it").setOngoing(true).setContentIntent(open).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(1, n)
        Heart.on = true; Heart.problem = ""; lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "spotter:heart").apply { acquire(4 * 3600_000L) }
        val s = sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE); if (s == null) Heart.problem = "No heart sensor" else sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL); share(); Heart.changed(); return START_STICKY
    }

    private fun share() {
        val a = bluetooth?.adapter; if (a?.isEnabled != true) { Heart.problem = "Turn on Bluetooth"; return }
        val m = BluetoothGattCharacteristic(MEASURE, BluetoothGattCharacteristic.PROPERTY_NOTIFY, 0).apply { addDescriptor(BluetoothGattDescriptor(CONFIG, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE)) }; measure = m
        val place = BluetoothGattCharacteristic(PLACE, BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ); val service = BluetoothGattService(HEART, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply { addCharacteristic(m); addCharacteristic(place) }
        server = bluetooth.openGattServer(this, object : BluetoothGattServerCallback() {
            override fun onConnectionStateChange(d: BluetoothDevice, status: Int, state: Int) { if (state == BluetoothProfile.STATE_DISCONNECTED) { phones -= d; Heart.phones = phones.size; Heart.changed() } }
            override fun onDescriptorWriteRequest(d: BluetoothDevice, id: Int, x: BluetoothGattDescriptor, prepared: Boolean, reply: Boolean, offset: Int, v: ByteArray) { if (v.isNotEmpty() && v[0].toInt() == 1) phones += d else phones -= d; Heart.phones = phones.size; Heart.changed(); if (reply) server?.sendResponse(d, id, BluetoothGatt.GATT_SUCCESS, 0, null); send() }
            override fun onDescriptorReadRequest(d: BluetoothDevice, id: Int, offset: Int, x: BluetoothGattDescriptor) { server?.sendResponse(d, id, BluetoothGatt.GATT_SUCCESS, 0, byteArrayOf(if (d in phones) 1 else 0, 0)) }
            override fun onCharacteristicReadRequest(d: BluetoothDevice, id: Int, offset: Int, c: BluetoothGattCharacteristic) { server?.sendResponse(d, id, BluetoothGatt.GATT_SUCCESS, 0, byteArrayOf(2)) } // 2 = worn on the wrist
        })?.apply { addService(service) }
        val ad = a.bluetoothLeAdvertiser; if (ad == null) { Heart.problem = "This watch cannot share by Bluetooth"; return }
        ad.startAdvertising(AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).setConnectable(true).setTimeout(0).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).build(), AdvertiseData.Builder().addServiceUuid(ParcelUuid(HEART)).build(), AdvertiseData.Builder().setIncludeDeviceName(true).build(), callback)
    }
    private val callback = object : AdvertiseCallback() { override fun onStartFailure(code: Int) { if (code != ADVERTISE_FAILED_ALREADY_STARTED) { Heart.problem = "Bluetooth sharing failed ($code)"; Heart.changed() } } }

    override fun onSensorChanged(e: SensorEvent) { val b = e.values[0].toInt(); if (b !in 25..240 || e.accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT) return; Heart.bpm = b; Heart.at = System.currentTimeMillis(); send(); Heart.changed() }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    @Suppress("DEPRECATION")
    private fun send() { val c = measure ?: return; if (Heart.bpm == 0) return; val v = byteArrayOf(6, Heart.bpm.toByte()); for (d in phones) runCatching { if (Build.VERSION.SDK_INT >= 33) server?.notifyCharacteristicChanged(d, c, false, v) else { c.value = v; server?.notifyCharacteristicChanged(d, c, false) } } }

    override fun onDestroy() { sensors.unregisterListener(this); runCatching { bluetooth?.adapter?.bluetoothLeAdvertiser?.stopAdvertising(callback) }; runCatching { server?.close() }; server = null; lock?.takeIf { it.isHeld }?.release(); Heart.on = false; Heart.bpm = 0; Heart.phones = 0; Heart.changed(); super.onDestroy() }

    companion object {
        const val STOP = "stop"; val HEART: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb"); val MEASURE: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb"); val PLACE: UUID = UUID.fromString("00002a38-0000-1000-8000-00805f9b34fb"); val CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val NEEDED = buildList { add(Manifest.permission.BODY_SENSORS); if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_ADVERTISE); add(Manifest.permission.BLUETOOTH_CONNECT) }; if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }.toTypedArray()
        fun allowed(c: Context) = NEEDED.filter { it != "android.permission.POST_NOTIFICATIONS" }.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
}
