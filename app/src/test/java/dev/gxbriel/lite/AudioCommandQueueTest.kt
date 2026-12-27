package dev.gxbriel.lite

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCommandQueueTest {
    @Test fun closeDrainsRunningWorkAndRejectsLaterTaps() {
        val queue = AudioCommandQueue()
        val started = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val released = CountDownLatch(1)
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        queue.submit { started.countDown(); unblock.await(2, TimeUnit.SECONDS); events.add("running") }
        assertTrue(started.await(2, TimeUnit.SECONDS))
        queue.submit { events.add("stale") }
        queue.close { events.add("release"); released.countDown() }
        queue.submit { events.add("late") }
        unblock.countDown()
        assertTrue(released.await(2, TimeUnit.SECONDS))
        assertEquals(listOf("running", "release"), events.toList())
    }
}
