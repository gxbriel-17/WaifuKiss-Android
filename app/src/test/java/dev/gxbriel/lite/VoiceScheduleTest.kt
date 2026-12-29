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
}
