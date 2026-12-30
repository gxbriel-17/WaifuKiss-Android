package dev.gxbriel.lite

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Serial audio work with at most one pending tap. */
internal class AudioCommandQueue {
    private val executor = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(1),
        { runnable -> Thread(runnable, "SoundEffects").apply { isDaemon = true } }
    )
    private val lock = Any()
    @Volatile private var closed = false

    fun submit(expire: Boolean = true, command: () -> Unit) { synchronized(lock) {
        if (!closed) {
            val submitted = System.nanoTime()
            executor.queue.clear()
            executor.execute {
                if (!closed && (!expire || System.nanoTime() - submitted <= 100_000_000L)) command()
            }
        }
    } }

    fun close(release: () -> Unit) { synchronized(lock) {
        if (!closed) {
            closed = true
            executor.queue.clear()
            executor.execute(release)
            executor.shutdown()
        }
    } }
}
