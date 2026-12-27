package dev.gxbriel.lite

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SoundEffectsTest {
    @Test
    fun boundedExecutorDropsStaleTasksAndShutsDownCleanly() {
        val executed = AtomicInteger(0)
        val executor = ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(2),
            { r -> Thread(r, "SoundEffectsTest").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardOldestPolicy()
        )
        repeat(20) {
            executor.execute {
                Thread.sleep(10)
                executed.incrementAndGet()
            }
        }
        executor.shutdown()
        assertTrue(executor.awaitTermination(2, TimeUnit.SECONDS))
        assertTrue("Expected stale tasks to be dropped, executed=${executed.get()}", executed.get() <= 3)
    }
}
