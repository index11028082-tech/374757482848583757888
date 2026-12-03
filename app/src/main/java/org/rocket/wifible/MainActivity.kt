package org.rocket.wifible

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Bundle
import android.os.ParcelUuid
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.io.File
import java.util.Random
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private val TAG = "ROCKET"
    private lateinit var output: TextView
    private var advertiser: BluetoothLeAdvertiser? = null
    @Volatile private var spam = false
    private var spamThread: Thread? = null
    private var currentCallback: AdvertiseCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        output = TextView(this)

        val btnWifi = Button(this).apply {
            text = "Wi-Fi (root)"
            setOnClickListener { dumpWifi() }
        }
        val btnStart = Button(this).apply {
            text = "Старт BLE"
            setOnClickListener { startBleSpam() }
        }
        val btnStop = Button(this).apply {
            text = "Стоп BLE"
            setOnClickListener { stopBleSpam() }
        }
        
        listOf(btnWifi, btnStart, btnStop, output).forEach { root.addView(it) }
        setContentView(root)

        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        advertiser = bm.adapter?.takeIf { it.isEnabled }?.bluetoothLeAdvertiser

        ActivityCompat.requestPermissions(this, arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        ), 1)
    }

    private fun dumpWifi() {
        val paths = listOf(
            "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml",
            "/data/misc/wifi/WifiConfigStore.xml"
        )
        val sb = StringBuilder()
        for (p in paths) {
            val f = File(p)
            if (f.exists() && f.canRead()) {
                sb.append("=== $p ===\n")
                val txt = f.readText()
                val ssidRegex = Regex("<string name=\"SSID\">\"?([^\"<]+)\"?</string>")
                val pskRegex = Regex("<string name=\"PreSharedKey\">\"?([^\"<]+)\"?</string>")
                val ssids = ssidRegex.findAll(txt).map { it.groupValues[1] }.toList()
                val psks = pskRegex.findAll(txt).map { it.groupValues[1] }.toList()
                for (i in ssids.indices) {
                    sb.append(ssids[i]).append(" -> ")
                       .append(psks.getOrNull(i) ?: "(нет)").append("\n")
                }
            } else {
                sb.append("$p — нет доступа (root)\n")
            }
        }
        output.text = sb.toString()
    }

    private fun startBleSpam() {
        if (advertiser == null) { output.text = "BLE нет"; return }
        if (spam) return

        spam = true
        output.text = "BLE запущен..."

        spamThread = Thread {
            val rnd = Random()
            while (spam) {
                try {
                    val payload = ByteArray(16).also { rnd.nextBytes(it) }
                    val data = AdvertiseData.Builder()
                        .addServiceUuid(ParcelUuid(UUID.nameUUIDFromBytes(payload)))
                        .build()

                    val settings = AdvertiseSettings.Builder()
                        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                        .setConnectable(false)


.build()

                    // ВАЖНО: используем локальную переменную для коллбэка
                    val callback = object : AdvertiseCallback() {
                        override fun onStartFailure(errorCode: Int) {
                            Log.e(TAG, "Error: $errorCode")
                        }
                    }
                    currentCallback = callback
                    
                    if (advertiser != null) {
                        advertiser!!.startAdvertising(settings, data, callback)
                    }
                    
                    Thread.sleep(50)
                    
                    if (advertiser != null) {
                        advertiser!!.stopAdvertising(callback)
                    }
                    
                } catch (e: Exception) {
                    Log.e(TAG, "Error", e)
                }
            }
        }.start()
    }

    private fun stopBleSpam() {
        spam = false
        currentCallback?.let {
            if (advertiser != null) {
                advertiser!!.stopAdvertising(it)
            }
            currentCallback = null
        }
        output.text = "BLE остановлен."
    }

    override fun onDestroy() {
        super.onDestroy()
        spam = false
    }
}
