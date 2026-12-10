package se.kth.hi1033.shoulder

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.*

data class Vec(val x: Double, val y: Double, val z: Double) {
    fun dot(b: Vec) = x*b.x + y*b.y + z*b.z
    fun cross(b: Vec) = Vec(y*b.z-z*b.y, z*b.x-x*b.z, x*b.y-y*b.x)
    fun norm() = sqrt(dot(this))
    operator fun times(k: Double) = Vec(x*k,y*k,z*k)
    operator fun plus(b: Vec) = Vec(x+b.x,y+b.y,z+b.z)
    fun unit() = this * (1.0/norm())
    fun valid() = x.isFinite() && y.isFinite() && z.isFinite()
}
data class Frame(val t: Double, val acc: Vec, val gyro: Vec)
data class Point(val seconds: Double, val ewma: Double, val fused: Double)
enum class Source(val label: String) { PHONE("Phone"), BLE("Movesense") }

// Q2, Q3, Q4: Decode only timestamp, XYZ acceleration and XYZ angular velocity.
// Zero-length, incomplete and non-finite batches do not enter the filters.
object ImuPacket {
    const val RATE = 26
    private const val STEP = 1.0/RATE
    fun decode(bytes: ByteArray): List<Frame> {
        if (bytes.size < 28 || (bytes.size-4)%24 != 0) return emptyList()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val stamp = (b.int.toLong() and 0xffffffffL)/1000.0
        val n = (bytes.size-4)/24
        fun vec() = Vec(b.float.toDouble(), b.float.toDouble(), b.float.toDouble())
        val acc = List(n) { vec() }
        val gyro = List(n) { vec() }
        if (acc.any { !it.valid() } || gyro.any { !it.valid() }) return emptyList()
        return List(n) { i -> Frame(stamp+i*STEP,acc[i],gyro[i]*(PI/180.0)) }
    }
}

// Q21, Q25, Q28: Pure filter logic, independent of Android UI and Bluetooth.
// The first static gravity vector is the zero reference. Phone AND Movesense
// acceleration include gravity; TYPE_LINEAR_ACCELERATION would remove that reference.
class ElevationFilter {
    private var reference: Vec? = null
    private var estimate: Vec? = null
    private var smooth = 0.0
    private var first = 0.0
    private var last = 0.0

    private fun angle(a: Vec,b: Vec) = acos(a.dot(b).coerceIn(-1.0,1.0))*180/PI
    fun update(f: Frame): Point? {
        val n = f.acc.norm()
        if (!f.t.isFinite() || !f.acc.valid() || !f.gyro.valid() || n < 0.5 || !n.isFinite()) return null
        val measured = f.acc.unit()
        val ref = reference
        if (ref == null) {
            if (n !in 7.0..12.5 || f.gyro.norm() > 0.5) return null
            reference=measured; estimate=measured; first=f.t; last=f.t
            return Point(0.0,0.0,0.0)
        }
        val dt = f.t-last
        if (dt <= 0.0) return null
        last=f.t
        // EWMA: weight is time based, so it behaves similarly at different sample rates.
        val a = 1-exp(-dt/0.18)
        smooth += a*(angle(ref,measured)-smooth)
        // Gravity coordinates rotate opposite to the device angular velocity.
        // Rodrigues' formula integrates the 3-axis gyroscope without choosing a fixed axis.
        val v=estimate ?: measured
        val rate=f.gyro.norm()
        val predicted=if(dt>0.25) measured else if(rate<1e-8) v else {
            val axis=f.gyro*(1/rate)
            val turn = -rate*dt
            v*cos(turn) + axis.cross(v)*sin(turn) + axis*(axis.dot(v)*(1-cos(turn)))
        }
        val weight=if(n in 7.0..12.5) 1-exp(-dt/0.75) else 0.0
        val blended=predicted*(1-weight)+measured*weight
        val corrected=if(blended.norm()>1e-6) blended.unit() else measured
        estimate=corrected
        return Point(f.t-first,smooth,angle(ref,corrected))
    }
}

// Q6: The CSV is built from recorded points, not from separately cached BLE packets.
fun csv(points: List<Point>) = buildString {
    appendLine("elapsed_s,acc_ewma_deg,complementary_deg")
    points.forEach { appendLine(String.format(Locale.US,"%.6f,%.4f,%.4f",it.seconds,it.ewma,it.fused)) }
}
