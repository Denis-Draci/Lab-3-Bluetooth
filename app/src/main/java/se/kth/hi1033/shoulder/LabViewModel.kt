package se.kth.hi1033.shoulder

import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LabState(
    val source: Source=Source.PHONE,
    val link: Link=Link.Idle,
    val devices: List<Peripheral> = emptyList(),
    val recording: Boolean=false,
    val recordedSource: Source?=null,
    val points: List<Point> = emptyList(),
    val message: String?=null,
    val error: String?=null
)

class LabViewModel(private val app:Application): AndroidViewModel(app) {
    // Q7, Q9, Q10, Q17: one observable snapshot. Survives configuration changes, not process death.
    private val current=MutableStateFlow(LabState())
    val ui=current.asStateFlow()
    private val points=mutableListOf<Point>()
    private var filter=ElevationFilter()
    private var pushedAt=-1.0
    private val handler=Handler(Looper.getMainLooper())
    private var finish:Runnable?=null
    private var noSamples:Runnable?=null

    private val phone=PhoneSensors(app) { frame -> accept(Source.PHONE,listOf(frame)) }
    // Q19, Q20, Q24: the ViewModel owns both sources; only typed Frames cross this boundary.
    private val ble=Movesense(app,{ link ->
        current.update { it.copy(link=link,error=if(link is Link.Failed) link.message else null) }
        if(link is Link.Failed && current.value.recording && current.value.source==Source.BLE) stop()
    },{ device ->
        current.update { value -> value.copy(devices=(value.devices+device).distinctBy { it.address }) }
    },{ batch -> accept(Source.BLE,batch) })

    fun select(source:Source) {
        if(current.value.recording || current.value.source==source) return
        if(source==Source.PHONE) ble.disconnect()
        current.update { it.copy(source=source,error=null) }
    }
    fun scan() {
        if(current.value.recording) return
        current.update { it.copy(devices=emptyList(),error=null,message=null) }
        ble.scan()
    }
    fun connect(device:Peripheral) {
        if(current.value.recording) return
        current.update { it.copy(devices=emptyList(),error=null,message=null) }
        ble.connect(device)
    }
    fun permissionDenied() { current.update { it.copy(error="Bluetooth permission denied. Phone sensors still work.") } }
    // Q8, Q23: W-01 / W-02. A new measurement clears the previous result.
    fun start() {
        val s=current.value
        if(s.recording || (s.source==Source.BLE && s.link !is Link.Ready)) return
        if(s.source==Source.PHONE && !phone.start()) {
            current.update { it.copy(error="This device needs both an accelerometer and a gyroscope.") }
            return
        }
        points.clear(); filter=ElevationFilter(); pushedAt=-1.0
        current.update { it.copy(recording=true,recordedSource=s.source,points=emptyList(),error=null,message="Hold your arm still at your side to set 0°.") }
        noSamples=Runnable {
            if(points.isEmpty()) {
                current.update { it.copy(error="No stable zero position detected. Hold your arm still and try again.") }
                stop()
            }
        }.also { handler.postDelayed(it,6_000) }
    }

    // Q5, Q9, Q12: serialize sensor frames and ignore frames from the inactive source.
    private fun accept(source:Source,batch:List<Frame>) {
        val s=current.value
        if(!s.recording || s.source!=source) return
        for(f in batch) {
            val p=filter.update(f) ?: continue
            if (points.isEmpty()) {
                noSamples?.let(handler::removeCallbacks)
                finish=Runnable { stop() }.also { handler.postDelayed(it,30_000) }
            }
            points+=p
        }
        val end=points.lastOrNull() ?: return
        if(end.seconds-pushedAt>=0.1) {
            pushedAt=end.seconds
            current.update { it.copy(points=points.toList(),message=null) }
        }
        if(end.seconds>=30) stop()
    }
    fun stop() {
        if(!current.value.recording) return
        phone.stop()
        finish?.let(handler::removeCallbacks); finish=null
        noSamples?.let(handler::removeCallbacks); noSamples=null
        current.update { it.copy(recording=false,points=points.toList(),message=
            if(points.isNotEmpty()) "Recording saved in this session. Export it to keep a copy." else null) }
    }
    // Q6: recording is in memory; CSV is saved only when requested, via Android's file picker.
    fun export(uri:Uri) {
        val snapshot=current.value.points
        if(snapshot.isEmpty()) return
        viewModelScope.launch {
            val ok=withContext(Dispatchers.IO) {
                runCatching {
                    val stream=app.contentResolver.openOutputStream(uri) ?: error("No output stream")
                    stream.bufferedWriter().use { it.write(csv(snapshot)) }
                }.isSuccess
            }
            current.update { if(ok) it.copy(message="CSV exported.",error=null) else it.copy(error="Could not write that CSV. Try another location.") }
        }
    }
    override fun onCleared() {
        phone.stop(); ble.close(); handler.removeCallbacksAndMessages(null)
    }
}
