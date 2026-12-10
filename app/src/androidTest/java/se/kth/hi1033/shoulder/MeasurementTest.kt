package se.kth.hi1033.shoulder

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class MeasurementTest {
    private val down=Vec(0.0,9.81,0.0)
    private val still=Vec(0.0,0.0,0.0)

    // Q28: a synchronized quarter-turn should finish at about 90 degrees.
    @Test fun stationaryStartThenQuarterTurn() {
        val filter=ElevationFilter()
        assertEquals(0.0,filter.update(Frame(0.0,down,still))!!.fused,0.001)
        var last: Point?=null
        for(i in 1..100) {
            val t=i/100.0
            val a=t*PI/2
            last=filter.update(Frame(t,Vec(9.81*sin(a),9.81*cos(a),0.0),Vec(0.0,0.0,PI/2)))
        }
        assertEquals(90.0,last!!.fused,0.01)
        assertTrue(last!!.ewma in 68.0..80.0)
        repeat(100) {
            last=filter.update(Frame(1.01+it/100.0,Vec(9.81,0.0,0.0),still))
        }
        assertEquals(90.0,last!!.ewma,0.1)
    }

    @Test fun movingStartAndDuplicateTimesAreRejected() {
        val filter=ElevationFilter()
        assertNull(filter.update(Frame(0.0,down,Vec(0.0,0.0,1.0))))
        assertNotNull(filter.update(Frame(1.0,down,still)))
        assertNull(filter.update(Frame(1.0,down,still)))
    }

    // Q2, Q4: intentionally distinct acceleration and gyro vectors expose bad offsets.
    @Test fun imu6UnitsAndTruncation() {
        val b=ByteBuffer.allocate(52).order(ByteOrder.LITTLE_ENDIAN).putInt(2500)
        floatArrayOf(1f,2f,3f,4f,5f,6f,90f,0f,0f,0f,180f,0f).forEach { b.putFloat(it) }
        val frames=ImuPacket.decode(b.array())
        assertEquals(2,frames.size)
        assertEquals(2.5,frames.first().t,1e-8)
        assertEquals(2.5+1.0/26,frames.last().t,1e-8)
        assertEquals(Vec(4.0,5.0,6.0),frames.last().acc)
        assertEquals(PI,frames.last().gyro.y,1e-8)
        assertTrue(ImuPacket.decode(b.array().copyOf(49)).isEmpty())
    }

    @Test fun csvHasTimeAndBothAngles() {
        assertEquals("elapsed_s,acc_ewma_deg,complementary_deg\n0.250000,42.5000,44.0000\n",
            csv(listOf(Point(0.25,42.5,44.0))))
    }
}

