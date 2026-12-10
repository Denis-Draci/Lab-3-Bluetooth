package se.kth.hi1033.shoulder

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import java.util.Locale
import kotlin.math.max

private val Teal=Color(0xFF007A6C)
private val Blue=Color(0xFF3C56A4)
private val Paper=Color(0xFFF0F7F6)

class MainActivity: ComponentActivity() {
    private lateinit var model:LabViewModel
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        model=ViewModelProvider(this)[LabViewModel::class.java]
        setContent {
            MaterialTheme(colorScheme=lightColorScheme(primary=Teal,secondary=Blue,background=Paper)) {
                val s by model.ui.collectAsState()
                val permissions=if(Build.VERSION.SDK_INT>=31)
                    arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT)
                    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    if(permissions.all { checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED }) model.scan()
                    else model.permissionDenied()
                }
                // Q22: the View launches the Android file picker; the ViewModel writes the selected URI.
                val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
                    if(it!=null) model.export(it)
                }
                Dashboard(s,model,onScan={
                    if(permissions.all { checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED }) model.scan()
                    else ask.launch(permissions)
                },onExport={ save.launch("shoulder-"+System.currentTimeMillis()+".csv") })
            }
        }
    }
    // Q10: Stop background recording but retain the ViewModel snapshot.
    override fun onStop() {
        super.onStop()
        if(!isChangingConfigurations && ::model.isInitialized) model.stop()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dashboard(s:LabState,model:LabViewModel,onScan:()->Unit,onExport:()->Unit) {
    // Q9, Q17, Q19: Compose observes LabState and renders it; no BLE calls here.
    Surface(color=MaterialTheme.colorScheme.background,modifier=Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("HI1033   /   LAB B.3",style=MaterialTheme.typography.labelLarge,color=Teal)
            Text("Shoulder elevation",style=MaterialTheme.typography.headlineMedium)
            Text("Start with your arm still at your side. Lift to shoulder height, then lower it again.")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("1. Choose a sensor",style=MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Source.entries.forEach { source ->
                            FilterChip(selected=s.source==source,onClick={model.select(source)},
                                enabled=!s.recording,label={Text(source.label)})
                        }
                    }
                    if(s.source==Source.BLE) {
                        val busy=s.link==Link.Searching || s.link==Link.Connecting || s.link==Link.WaitingForImu
                        val label=when(val link=s.link) {
                            Link.Searching -> "Searching for nearby Movesense sensors"
                            Link.Connecting -> "Connecting to sensor"
                            Link.WaitingForImu -> "Waiting for accelerometer and gyroscope data"
                            is Link.Ready -> "Connected: "+link.name
                            else -> "Choose a Movesense sensor to connect."
                        }
                        Text(label)
                        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        OutlinedButton(onClick=onScan,enabled=!busy && !s.recording) { Text("Scan for Movesense") }
                        s.devices.forEach { d ->
                            OutlinedButton(onClick={model.connect(d)},modifier=Modifier.fillMaxWidth()) {
                                Text(d.name+"  "+d.address.takeLast(5))
                            }
                        }
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("2. Record a movement",style=MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        if(s.recording) Button(onClick=model::stop) { Text("Stop recording") }
                        else Button(onClick=model::start,enabled=s.source==Source.PHONE || s.link is Link.Ready) { Text("Start recording") }
                        OutlinedButton(onClick=onExport,enabled=s.points.isNotEmpty() && !s.recording) { Text("Export CSV") }
                    }
                    s.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                    s.message?.let { Text(it,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color.White)) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("3. Compare the estimates",style=MaterialTheme.typography.titleMedium)
                    val latest=s.points.lastOrNull()
                    if(latest==null) Text("The live plot appears once the first sample is recorded.")
                    else {
                        Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                            Text(String.format(Locale.US,"EWMA  %.1f°",latest.ewma),color=Teal)
                            Text(String.format(Locale.US,"Fusion  %.1f°",latest.fused),color=Blue)
                        }
                        Plot(s.points)
                        Text(String.format(Locale.US,"%s   •   0–%.1f s   •   %d samples",s.recordedSource?.label ?: s.source.label,latest.seconds,s.points.size),
                            style=MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Plot(points:List<Point>) {
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val top=max(90.0, points.maxOf { max(it.ewma,it.fused) })
        val end=max(points.last().seconds,1.0)
        for(i in 0..4) {
            val y=i*size.height/4f
            drawLine(Color(0xFFDCE9E8),Offset(0f,y),Offset(size.width,y),1.dp.toPx())
        }
        fun pos(p:Point,angle:Double)=Offset((p.seconds/end*size.width).toFloat(),
            (size.height*(1-angle/top)).toFloat().coerceIn(0f,size.height))
        for(i in 1 until points.size) {
            val a=points[i-1]; val b=points[i]
            drawLine(Teal,pos(a,a.ewma),pos(b,b.ewma),2.dp.toPx())
            drawLine(Blue,pos(a,a.fused),pos(b,b.fused),2.dp.toPx())
        }
    }
}
