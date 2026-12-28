package dev.gxbriel.lite

/** Foreground-only timing. Calls are made on the game/UI thread. */
internal class GameplayAnalytics(
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val emit: (String, Map<String, Any>) -> Unit = MonetizationAnalytics::track
) {
    private var screen: String? = null
    private var screenSince = 0L
    private var playing = false
    private var playSince = 0L
    private var taps = 0
    private var peakCombo = 1f
    private var activeMs = 0L
    private var stage: Pair<String, Int>? = null

    fun screen(name: String?) {
        if (name == screen) return
        val time = now()
        screen?.let { emit("screen_duration", mapOf("screen" to it, "duration_ms" to (time - screenSince).coerceAtLeast(0))) }
        screen = name
        screenSince = time
        name?.let { emit("screen_view", mapOf("screen" to it)) }
    }

    fun playing(value: Boolean) {
        if (playing == value) return
        val time = now()
        if (playing) {
            activeMs += (time - playSince).coerceAtLeast(0)
            playing = false
            flush()
        }
        playing = value
        if (value) playSince = time
    }

    fun startStage(id: String, index: Int) {
        val next = id to index
        if (stage == next) return
        stage = next
        emit("stage_started", mapOf("character_id" to id, "stage" to index + 1))
    }

    fun tap(combo: Float) {
        taps++
        peakCombo = maxOf(peakCombo, combo)
    }

    fun completeStage(id: String, index: Int) {
        flush()
        emit("stage_completed", mapOf("character_id" to id, "stage" to index + 1))
        stage = null
    }

    private fun flush() {
        val duration = activeMs + if (playing) (now() - playSince).coerceAtLeast(0) else 0L
        if (duration > 0 || taps > 0) {
            val params = mapOf("taps" to taps, "active_ms" to duration,
                "tps" to if (duration > 0) taps * 1000.0 / duration else 0.0, "peak_combo" to peakCombo.toDouble())
            emit("gameplay_summary", params)
        }
        taps = 0
        peakCombo = 1f
        activeMs = 0
        if (playing) playSince = now()
    }
}
