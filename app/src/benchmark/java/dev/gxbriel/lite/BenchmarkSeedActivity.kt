package dev.gxbriel.lite

import android.app.Activity
import android.os.Bundle

// The benchmark application ID is isolated from the installed game.
class BenchmarkSeedActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(BuildConfig.BENCHMARK_TRACE && packageName.endsWith(".benchmark"))
        check(getSharedPreferences("progress_v1", MODE_PRIVATE).edit()
            .clear().putInt("reika_done", 1).putInt("satomi_done", 3).commit())
        finish()
    }
}
