package dev.gxbriel.lite

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal class OrderedSaveQueue(private val executor: ExecutorService = Executors.newSingleThreadExecutor()) {
    fun enqueue(snapshot: String, write: (String) -> Boolean): java.util.concurrent.Future<Boolean> =
        executor.submit<Boolean> { write(snapshot) }

    fun confirm(snapshot: String, write: (String) -> Boolean): Boolean =
        executor.submit<Boolean> { write(snapshot) }.get()

    fun close() { executor.shutdown() }
}
