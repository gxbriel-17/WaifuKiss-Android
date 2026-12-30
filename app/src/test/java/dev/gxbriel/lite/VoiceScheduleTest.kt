package dev.gxbriel.lite

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class VoiceScheduleTest {
    @Test fun thresholdsAndCooldown() {
        val schedule = VoiceSchedule(Random(42))
        var count = 0
        var starts = 0
        repeat(500) {
            count++
            if (schedule.hit(0, true, false)) {
                assertTrue(count in 35..55)
                count = 0
                starts++
            }
        }
        assertEquals(1, starts)
    }

    @Test fun disabledAndBusyDoNotQueue() {
        val schedule = VoiceSchedule(Random(1))
        repeat(100) { assertFalse(schedule.hit(0, false, false)) }
        repeat(55) { assertFalse(schedule.hit(0, true, true)) }
        schedule.reset()
        var hits = 0
        repeat(55) { if (schedule.hit(4000, true, false)) hits++ }
        assertEquals(1, hits)
    }

    @Test fun selectionAvoidsPrevious() {
        val schedule = VoiceSchedule(Random(2))
        repeat(15) { previous -> repeat(50) { assertNotEquals(previous, schedule.choose(15, previous)) } }
    }

    @Test fun categoryDistributionApproximatesTargetWeights() {
        val schedule = VoiceSchedule(Random(7))
        var ah = 0
        var oh = 0
        var mmm = 0
        var moan = 0
        val total = 10_000
        repeat(total) {
            when (schedule.category()) {
                VoiceCategory.AH -> ah++
                VoiceCategory.OH -> oh++
                VoiceCategory.MMM -> mmm++
                VoiceCategory.MOAN -> moan++
            }
        }
        assertTrue("Expected ~0.30 AH, got ${ah.toDouble() / total}", ah.toDouble() / total in 0.27..0.33)
        assertTrue("Expected ~0.2625 OH, got ${oh.toDouble() / total}", oh.toDouble() / total in 0.23..0.295)
        assertTrue("Expected ~0.1875 MMM, got ${mmm.toDouble() / total}", mmm.toDouble() / total in 0.16..0.215)
        assertTrue("Expected ~0.25 MOAN, got ${moan.toDouble() / total}", moan.toDouble() / total in 0.22..0.28)
    }

    @Test fun chooseAvoidingRecentSkipsLastThreeWhenPossible() {
        val schedule = VoiceSchedule(Random(9))
        val available = listOf(1, 2, 3, 4, 5)
        val recent = listOf(1, 2, 3)
        repeat(50) {
            val picked = schedule.chooseAvoidingRecent(available, recent)
            assertTrue("Picked $picked from recent $recent", picked !in recent)
        }
        val small = listOf(1, 2)
        val smallPicked = schedule.chooseAvoidingRecent(small, listOf(1, 2))
        assertTrue(smallPicked in small)
    }
}
