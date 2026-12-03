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
import android.widget.EditText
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
    private lateinit var inputName: EditText
    private lateinit var inputMessage: EditText
    
    private var advertiser: BluetoothLeAdvertiser? = null
    @Volatile private var spam = false
    private var spamThread: Thread? = null
    private var currentCallback: AdvertiseCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        output = TextView(this)
        
        inputName = EditText(this).apply {
            hint = "Имя устройства (до 10 символов)"
            setText("ROCKET")
        }
        inputMessage = EditText(this).apply {
            hint = "Текст сообщения (до 20 символов)"
            setText("Hello BLE")
        }

        val btnWifi = Button(this).apply {
            text = "Показать сохранённые Wi-Fi (root)"
            setOnClickListener { dumpWifi() }
        }
        val btnStart = Button(this).apply {
            text = "Старт BLE-спам"
            setOnClickListener { 
                startBleSpam(inputName.text.toString(), inputMessage.text.toString()) 
            }
        }
        val btnStop = Button(this).apply {
            text = "Стоп BLE-спам"
            setOnClickListener { stopBleSpam() }
        }
        
        listOf(inputName, inputMessage, btnWifi, btnStart, btnStop, output).forEach { root.addView(it) }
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

    // ---------- Wi-Fi ----------
    private fun dumpWifi() {
        val paths = listOf(
            "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml",
            "/data/misc/wifi/WifiConfigStore.xml",
            "/data/misc/wifi/wpa_supplicant.conf"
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
                       .append(psks.getOrNull(i) ?: "(нет/скрыт)").append("\n")
                }
            } else {
                sb.append("$p — нет доступа (нужен root)\n")
            }
        }
        output.text = sb.toString()
    }

    // ---------- BLE-спам ----------
    private fun startBleSpam(customName: String, customMessage: String) {


if (advertiser == null) { output.text = "BLE недоступен"; return }
        if (spam) return

        spam = true
        output.text = "BLE-спам запущен...\nИмя: $customName\nТекст: $customMessage"

        spamThread = Thread {
            val rnd = Random()
            // Переводим сообщение в байты, ограничивая длину (лимит BLE)
            val msgBytes = customMessage.toByteArray(Charsets.UTF_8)
            val safeBytes = if (msgBytes.size > 20) msgBytes.copyOf(20) else msgBytes

            while (spam) {
                try {
                    val safeName = customName.take(10)

                    val data = AdvertiseData.Builder()
                        .setIncludeDeviceName(true)
                        .addManufacturerData(0xFFFF, safeBytes) // Передаем текст
                        .build()

                    val settings = AdvertiseSettings.Builder()
                        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                        .setConnectable(true)
                        .setTimeout(0)
                        .build()

                    // Меняем имя адаптера (для отображения в сканере)
                    val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                    if (adapter != null && adapter.isEnabled) {
                        try {
                            adapter.name = safeName
                        } catch (e: SecurityException) {
                            Log.e(TAG, "Нет прав на смену имени")
                        }
                    }

                    val callback = object : AdvertiseCallback() {
                        override fun onStartFailure(errorCode: Int) {
                            Log.e(TAG, "Ошибка рекламы: $errorCode")
                        }
                    }
                    currentCallback = callback
                    
                    advertiser?.startAdvertising(settings, data, callback)
                    
                    // Пауза с проверкой флага (быстрый выход при нажатии Стоп)
                    var waited = 0
                    while (spam && waited < 100) {
                        Thread.sleep(10)
                        waited += 10
                    }
                    
                    advertiser?.stopAdvertising(callback)
                    
                } catch (e: Exception) {
                    Log.e(TAG, "BLE error", e)
                }
            }
        }.start()
    }

    private fun stopBleSpam() {
        spam = false
        
        currentCallback?.let {
            try {
                advertiser?.stopAdvertising(it)
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при остановке: $e")
            }
            currentCallback = null
        }
        
        spamThread?.let { thread ->
            Thread {
                try {
                    thread.join(1000)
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
        spam = false
        currentCallback?.let { advertiser?.stopAdvertising(it) }
    }
}
