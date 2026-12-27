package dev.gxbriel.lite

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderedSaveQueueTest {
    @Test fun failureDoesNotPreventFinalSaveAndCloseDrains() {
        val queue = OrderedSaveQueue()
        val writes = mutableListOf<String>()
        val failed = queue.enqueue("failed") { writes.add(it); false }
        val final = queue.enqueue("final") { writes.add(it); true }
        queue.close()
        assertFalse(failed.get(2, TimeUnit.SECONDS))
        assertTrue(final.get(2, TimeUnit.SECONDS))
        assertEquals(listOf("failed", "final"), writes)
    }

    @Test fun exceptionDoesNotStopFollowingWrite() {
        val queue = OrderedSaveQueue()
        try {
            val failed = queue.enqueue("failed") { error("disk failure") }
            val final = queue.enqueue("final") { true }
            assertTrue(runCatching { failed.get(2, TimeUnit.SECONDS) }.isFailure)
            assertTrue(final.get(2, TimeUnit.SECONDS))
        } finally { queue.close() }
    }
}
