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
import java.util.Random
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private val TAG = "ROCKET_BLE"
    private lateinit var output: TextView
    private var advertiser: BluetoothLeAdvertiser? = null
    
    // Флаг для управления циклом
    @Volatile private var spam = false
    private var spamThread: Thread? = null
    
    // ВАЖНО: Сохраняем текущий коллбэк, чтобы правильно остановить рекламу
    private var currentCallback: AdvertiseCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        output = TextView(this)

        val btnStart = Button(this).apply {
            text = "Старт BLE-спам"
            setOnClickListener { startBleSpam() }
        }
        val btnStop = Button(this).apply {
            text = "Стоп BLE-спам"
            setOnClickListener { stopBleSpam() }
        }
        
        listOf(btnStart, btnStop, output).forEach { root.addView(it) }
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

    private fun startBleSpam() {
        if (advertiser == null) { output.text = "BLE недоступен"; return }
        if (spam) return // Уже запущен

        spam = true
        output.text = "BLE-спам запущен..."

        spamThread = Thread {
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

                    // Создаем коллбэк и сохраняем его
                    val callback = object : AdvertiseCallback() {
                        override fun onStartFailure(errorCode: Int) {
                            Log.e(TAG, "Ошибка рекламы: $errorCode")
                        }
                    }
                    currentCallback = callback
                    
                    advertiser?.startAdvertising(settings, data, callback)
                    
                    // Ждем, но проверяем флаг каждые 10 мс, чтобы быстро выйти
                    var waited = 0
                    while (spam && waited < 50) {
                        Thread.sleep(10)
                        waited += 10
                    }
                    
                    // Обязательно останавливаем с ТЕМ ЖЕ коллбэком
                    advertiser?.stopAdvertising(callback)


} catch (e: Exception) {
                    Log.e(TAG, "BLE error", e)
                }
            }
        }.start()
    }

    private fun stopBleSpam() {
        spam = false // Даем сигнал потоку завершиться
        
        // Принудительно останавливаем рекламу с сохраненным коллбэком
        currentCallback?.let {
            try {
                advertiser?.stopAdvertising(it)
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при остановке: $e")
            }
            currentCallback = null
        }
        
        // Ждем завершения потока (не блокируя UI надолго)
        spamThread?.let { thread ->
            Thread {
                try {
                    thread.join(1000) // Ждем до 1 секунды
                } catch (e: InterruptedException) {
                    Log.e(TAG, "Thread interrupted")
                }
                runOnUiThread { output.text = "BLE-спам остановлен." }
            }.start()
        } ?: run {
            output.text = "BLE-спам остановлен."
        }
        
        spamThread = null
    }

    override fun onDestroy() {
        super.onDestroy()
        // Гарантированная остановка при закрытии приложения
        spam = false
        currentCallback?.let { advertiser?.stopAdvertising(it) }
    }
}
