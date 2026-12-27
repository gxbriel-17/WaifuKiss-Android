package dev.gxbriel.lite

import org.junit.Assert.*
import org.junit.Test

class PerformanceSaveTest {
    @Test fun ordinaryAndBlockedTapsDoNotNotify() {
        val changes = mutableListOf<BoostStateSnapshot>()
        val manager = BoostManager(clock = MonotonicClock { 0L }, onStateChanged = { changes.add(it) })
        assertEquals(1000, manager.processTap(true).totalMilliHp)
        assertEquals(0, manager.processTap(false).totalMilliHp)
        assertTrue(changes.isEmpty())
    }

    @Test fun lastBoostTapNotifiesOnce() {
        val changes = mutableListOf<BoostStateSnapshot>()
        val manager = BoostManager(clock = MonotonicClock { 0L },
            initialState = BoostStateSnapshot(tapPowerTapsLeft = 1, tapPowerBudgetLeftHp = 2),
            onStateChanged = { changes.add(it) })
        assertEquals(3, manager.processTap(true).totalHp)
        assertFalse(manager.state.isTapPowerActive)
        manager.processTap(true)
        assertEquals(1, changes.size)
    }

    @Test fun confirmedSaveWaitsForOlderSnapshots() {
        val queue = OrderedSaveQueue()
        val writes = mutableListOf<String>()
        try {
            queue.enqueue("old") { writes.add(it) }
            queue.enqueue("middle") { writes.add(it) }
            assertTrue(queue.confirm("final") { writes.add(it) })
            assertEquals(listOf("old", "middle", "final"), writes)
        } finally { queue.close() }
    }
}
