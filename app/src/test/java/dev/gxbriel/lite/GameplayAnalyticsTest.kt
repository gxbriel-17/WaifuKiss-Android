package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Test

class GameplayAnalyticsTest {
    @Test fun foregroundTimingAndTapsAreAggregated() {
        var time = 0L
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        val analytics = GameplayAnalytics({ time }) { name, params -> events += name to params }
        analytics.screen("game")
        analytics.playing(true)
        repeat(10) { analytics.tap(1.2f) }
        time = 1000
        analytics.playing(false)
        analytics.screen(null)
        time = 9000
        analytics.screen("game")
        analytics.playing(true)
        time = 10000
        analytics.completeStage("a", 0)
        val summaries = events.filter { it.first == "gameplay_summary" }
        assertEquals(2, summaries.size)
        assertEquals(10, summaries[0].second["taps"])
        assertEquals(1000L, summaries[0].second["active_ms"])
        assertEquals(1000L, summaries[1].second["active_ms"])
        assertEquals(1, events.count { it.first == "stage_completed" })
    }
}
