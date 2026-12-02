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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        output = TextView(this)

        val btnWifi = Button(this).apply {
            text = "Показать сохранённые Wi-Fi (root)"
            setOnClickListener { dumpWifi() }
        }
        val btnStart = Button(this).apply {
            text = "Старт BLE-спам"
            setOnClickListener { startBleSpam() }
        }
        val btnStop = Button(this).apply {
            text = "Стоп BLE-спам"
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
        // Файлы, где Android хранит пароли (требуют Root)
        val paths = listOf(
            "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml", // Android 10+
            "/data/misc/wifi/WifiConfigStore.xml",                        // Android 9-
            "/data/misc/wifi/wpa_supplicant.conf"                         // Старые версии
        )
        val sb = StringBuilder()
        for (p in paths) {
            val f = File(p)
            if (f.exists() && f.canRead()) {
                sb.append("=== Найдено в: $p ===\n")
                val txt = f.readText()
                // Грубый поиск SSID и паролей
                val ssidRegex = Regex("<string name=\"SSID\">\"?([^\"<]+)\"?</string>")
                val pskRegex = Regex("<string name=\"PreSharedKey\">\"?([^\"<]+)\"?</string>")
                val ssids = ssidRegex.findAll(txt).map { it.groupValues[1] }.toList()
                val psks = pskRegex.findAll(txt).map { it.groupValues[1] }.toList()
                for (i in ssids.indices) {
                    sb.append("Сеть: ").append(ssids[i]).append("\nПароль: ")
                       .append(psks.getOrNull(i) ?: "(скрыт/пустой)").append("\n\n")
                }
            } else {
                sb.append("$p — НЕТ ДОСТУПА (нужен Root)\n")
            }
        }
        output.text = sb.toString()
    }

    private fun startBleSpam() {
        if (advertiser == null) { output.text = "BLE Advertiser недоступен (нет BLE или выключен)"; return }
        spam = true
        Thread {
            val rnd = Random()
            while (spam) {
                try {
                    val payload = ByteArray(16).also { rnd.nextBytes(it) }
                    val data = AdvertiseData.Builder()
                        .addServiceUuid(ParcelUuid(UUID.nameUUIDFromBytes(payload)))
                        .setIncludeDeviceName(false)
                        .build()
                    val settings = AdvertiseSettings.Builder()
                        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                        .setConnectable(false)
                        .setTimeout(0)
                        .build()
                    advertiser?.startAdvertising(settings, data, object : AdvertiseCallback() {
                        override fun onStartFailure(errorCode: Int) {
                            Log.e(TAG, "Ошибка рекламы: $errorCode")
                        }
                    })
                    Thread.sleep(50) // Задержка между пакетами
                    advertiser?.stopAdvertising(null)
                } catch (e: Exception) {
                    Log.e(TAG, "BLE error", e)
                }
            }
        }.start()
        output.text = "BLE-спам запущен..."
    }

    private fun stopBleSpam() {
        spam = false
        advertiser?.stopAdvertising(null)
        output.text = "BLE-спам остановлен."
    }
}
