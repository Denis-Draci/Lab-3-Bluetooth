package se.kth.hi1033.shoulder

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID
import kotlin.math.abs

class PhoneSensors(context: Context, private val emit: (Frame) -> Unit): SensorEventListener {
    private val manager=context.getSystemService(SensorManager::class.java)
    private val acc=manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro=manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private var latestGyro: Pair<Long,Vec>?=null
    fun start(): Boolean {
        stop()
        if (acc==null || gyro==null) return false
        if (!manager.registerListener(this,gyro,20_000) ||
            !manager.registerListener(this,acc,20_000)) { stop(); return false }
        return true
    }
    fun stop() { manager.unregisterListener(this); latestGyro=null }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onSensorChanged(e: SensorEvent) {
        val v=Vec(e.values[0].toDouble(),e.values[1].toDouble(),e.values[2].toDouble())
        if(e.sensor.type==Sensor.TYPE_GYROSCOPE) latestGyro=e.timestamp to v
        else latestGyro?.let { (ts,g) ->
            if(abs(e.timestamp-ts) <= 100_000_000L) emit(Frame(e.timestamp/1e9,v,g))
        }
    }
}

data class Peripheral(val address: String, val name: String)
sealed interface Link {
    data object Idle: Link
    data object Searching: Link
    data object Connecting: Link
    data object WaitingForImu: Link
    data class Ready(val name: String): Link
    data class Failed(val message: String): Link
}

@SuppressLint("MissingPermission")
class Movesense(
    private val context: Context,
    private val state: (Link) -> Unit,
    private val discovered: (Peripheral) -> Unit,
    private val frames: (List<Frame>) -> Unit
) {
    companion object {
        private fun id(part: String) = UUID.fromString("3480"+part+"-7185-4d5d-b431-630e7050e8f0")
        private val SERVICE=id("2252")
        private val TX=id("0001")
        private val RX=id("0002")
        private val CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val REF=17
        private const val PATH="/Meas/IMU6/26"
    }
    private val ui=Handler(Looper.getMainLooper())
    private val adapter get()=context.getSystemService(BluetoothManager::class.java)?.adapter
    private var scan: ScanCallback?=null
    private var scanner: BluetoothLeScanner?=null
    private var gatt: BluetoothGatt?=null
    private var name=""
    private var ready=false
    private var maxValue=20
    private var pending: ByteArray?=null
    private var timer: Runnable?=null
    private var invalid=0

    private fun timeout(ms: Long, action: () -> Unit) {
        timer?.let(ui::removeCallbacks)
        timer=Runnable(action).also { ui.postDelayed(it,ms) }
    }
    private fun clearTimer() { timer?.let(ui::removeCallbacks); timer=null }

    // Q5, Q11: permission -> BLE scan -> selected device -> GATT -> IMU notifications.
    fun scan() {
        close()
        try {
            val a=adapter
            if (a?.isEnabled!=true) { fail("Turn Bluetooth on and try again."); return }
            val s=a.bluetoothLeScanner ?: run { fail("BLE scanning is unavailable."); return }
            scanner=s
            var found=false
            val cb=object: ScanCallback() {
                override fun onScanResult(type:Int,result:ScanResult) {
                    ui.post {
                        if(scan!==this) return@post
                        val label=result.scanRecord?.deviceName ?: result.device.name
                        val offersGsp=result.scanRecord?.serviceUuids?.any { it.uuid==SERVICE }==true
                        if(label?.contains("Movesense",ignoreCase=true)==true || offersGsp) {
                            found=true
                            discovered(Peripheral(result.device.address,label ?: "Movesense"))
                        }
                    }
                }
                override fun onScanFailed(error:Int) { ui.post { if(scan===this) fail("Scan failed (Bluetooth error "+error+").") } }
            }
            scan=cb
            state(Link.Searching)
            s.startScan(null,ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),cb)
            timeout(10_000) {
                stopScan()
                if(found) state(Link.Idle) else fail("No Movesense found. Wake the sensor and try again.")
            }
        } catch (_:SecurityException) { fail("Nearby devices permission is needed.") }
    }

    // Q8, Q12, Q16: close the previous GATT; drop late callbacks by identity.
    fun connect(device: Peripheral) {
        close()
        try {
            val a=adapter
            if(a?.isEnabled!=true) { fail("Bluetooth is off."); return }
            name=device.name
            state(Link.Connecting)
            gatt=a.getRemoteDevice(device.address).connectGatt(context,false,callback,BluetoothDevice.TRANSPORT_LE)
            if(gatt==null) { fail("Android could not start the connection."); return }
            // Q13: no successful stream before this deadline is a visible timeout.
            timeout(15_000) { fail("Movesense timed out. Check that it is awake and not connected to another app.") }
        } catch (_:SecurityException) { fail("Nearby devices permission is needed.") }
    }

    private fun active(g:BluetoothGatt, action:()->Unit) {
        ui.post { if(gatt===g) try { action() } catch (_:SecurityException) { fail("Bluetooth permission was removed.") } }
    }

    // Q1: a GATT write sends a Movesense resource request; the data returns asynchronously.
    @Suppress("DEPRECATION")
    private fun subscribe(g: BluetoothGatt) {
        val characteristic=g.getService(SERVICE)?.getCharacteristic(TX)
            ?: run { fail("The Movesense command characteristic is missing."); return }
        val bytes=byteArrayOf(1,REF.toByte())+PATH.toByteArray(Charsets.UTF_8)+byteArrayOf(0)
        state(Link.WaitingForImu)
        val accepted=if(Build.VERSION.SDK_INT>=33)
            g.writeCharacteristic(characteristic,bytes,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)==BluetoothStatusCodes.SUCCESS
        else {
            characteristic.writeType=BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            characteristic.value=bytes
            g.writeCharacteristic(characteristic)
        }
        if(!accepted) fail("Android could not send the IMU subscription.")
    }

    private val callback=object:BluetoothGattCallback() {
        override fun onConnectionStateChange(g:BluetoothGatt,status:Int,newState:Int) {
            active(g) {
                // Q14, Q15: Android transport failure or disconnect, not a sensor API status.
                when {
                    status!=BluetoothGatt.GATT_SUCCESS -> fail("Bluetooth connection error ("+status+").")
                    newState==BluetoothProfile.STATE_DISCONNECTED -> fail("Movesense disconnected. Reconnect to continue.")
                    newState==BluetoothProfile.STATE_CONNECTED ->
                        if (!g.requestMtu(247) && !g.discoverServices()) fail("Could not discover sensor services.")
                }
            }
        }
        override fun onMtuChanged(g:BluetoothGatt,mtu:Int,status:Int) {
            active(g) {
                if(status==BluetoothGatt.GATT_SUCCESS) maxValue=(mtu-3).coerceAtLeast(20)
                if(!g.discoverServices()) fail("Could not discover sensor services.")
            }
        }
        @Suppress("DEPRECATION")
        override fun onServicesDiscovered(g:BluetoothGatt,status:Int) {
            active(g) {
                if(status!=BluetoothGatt.GATT_SUCCESS) { fail("Bluetooth service discovery failed ("+status+")."); return@active }
                val rx=g.getService(SERVICE)?.getCharacteristic(RX)
                val d=rx?.getDescriptor(CCCD)
                if(rx==null || d==null) { fail("This sensor does not expose Movesense GSP notifications."); return@active }
                if(!g.setCharacteristicNotification(rx,true)) { fail("Could not enable IMU updates."); return@active }
                val ok=if(Build.VERSION.SDK_INT>=33)
                    g.writeDescriptor(d,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)==BluetoothStatusCodes.SUCCESS
                else { d.value=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(d) }
                if(!ok) fail("Could not enable IMU updates on the sensor.")
            }
        }
        override fun onDescriptorWrite(g:BluetoothGatt,d:BluetoothGattDescriptor,status:Int) {
            active(g) { if(status==BluetoothGatt.GATT_SUCCESS) subscribe(g) else fail("Sensor notification setup failed ("+status+").") }
        }
        override fun onCharacteristicWrite(g:BluetoothGatt,c:BluetoothGattCharacteristic,status:Int) {
            active(g) { if(status!=BluetoothGatt.GATT_SUCCESS) fail("Bluetooth write failed ("+status+").") }
        }
        override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray) {
            if(c.uuid==RX) active(g) { notification(value) }
        }
        @Deprecated("Needed for Android 12 and earlier")
        override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION") val bytes=c.value?.copyOf() ?: return
            if(c.uuid==RX) active(g) { notification(bytes) }
        }
    }

    // Q4, Q14, Q18: distinguish malformed/split data from an explicit sensor API rejection.
    private fun notification(bytes:ByteArray) {
        if(bytes.size<2 || (bytes[1].toInt() and 255)!=REF) return
        val body=bytes.copyOfRange(2,bytes.size)
        when(bytes[0].toInt() and 255) {
            1 -> {
                if(body.size<2) { badFrame(); return }
                val status=(body[0].toInt() and 255) or ((body[1].toInt() and 255) shl 8)
                if(status !in 200..299) fail("Movesense rejected IMU6 ("+status+"). Check the sensor firmware.")
            }
            2 -> {
                val previous=pending
                pending=null
                if(previous!=null) consume(previous)
                if(gatt==null) return
                if(bytes.size>=maxValue || (body.size-4)%24!=0) pending=body else consume(body)
            }
            3 -> {
                val first=pending
                pending=null
                if(first==null) badFrame() else consume(first+body)
            }
        }
    }

    private fun badFrame() {
        invalid++
        if(invalid>=4) fail("Movesense sent incomplete or unsupported IMU data.")
    }
    private fun consume(body:ByteArray) {
        val result=ImuPacket.decode(body)
        if(result.isEmpty()) { badFrame(); return }
        invalid=0
        if(!ready) { ready=true; state(Link.Ready(name)) }
        timeout(5_000) { fail("Movesense stopped sending IMU data.") }
        frames(result)
    }

    private fun stopScan() {
        val cb=scan
        scan=null
        if(cb!=null) runCatching { scanner?.stopScan(cb) }
        scanner=null
    }
    private fun fail(message:String) { close(); state(Link.Failed(message)) }
    fun disconnect() { close(); state(Link.Idle) }
    fun close() {
        clearTimer()
        stopScan()
        val g=gatt
        gatt=null
        if(g!=null) { runCatching { g.disconnect() }; runCatching { g.close() } }
        ready=false; pending=null; invalid=0; maxValue=20
    }
}
