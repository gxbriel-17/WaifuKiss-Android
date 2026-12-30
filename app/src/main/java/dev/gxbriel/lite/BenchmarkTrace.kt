package dev.gxbriel.lite

/** Inline benchmark-only sections. Release callers are inlined with profiling disabled. */
internal inline fun <T> benchmarkTraceSection(name: String, block: () -> T): T {
    if (!BuildConfig.BENCHMARK_TRACE) return block()
    android.os.Trace.beginSection(name)
    try {
        return block()
    } finally {
        android.os.Trace.endSection()
    }
}
