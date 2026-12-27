package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Test

class ComboEngineTest {
    @Test
    fun reachesFiveTiersAtThreeFourFiveSixAndSevenPlusTapsPerSecond() {
        val config = ComboConfig(minTapIntervalNs = 1L)

        assertEquals(1.0f, multiplierAfterTaps(config, count = 4, intervalNs = 300_000_000L), 0.01f)
        assertEquals(1.1f, multiplierAfterTaps(config, count = 5, intervalNs = 250_000_000L), 0.01f)
        assertEquals(1.2f, multiplierAfterTaps(config, count = 6, intervalNs = 200_000_000L), 0.01f)
        assertEquals(1.3f, multiplierAfterTaps(config, count = 8, intervalNs = 150_000_000L), 0.01f)
        assertEquals(1.4f, multiplierAfterTaps(config, count = 9, intervalNs = 150_000_000L), 0.01f)
        assertEquals(1.5f, multiplierAfterTaps(config, count = 11, intervalNs = 100_000_000L), 0.01f)
    }

    @Test
    fun comboHoldsFourHundredMsThenFadesFromMaxToZeroByThirtyFiveHundredMs() {
        val engine = ComboEngine(ComboConfig(minTapIntervalNs = 1L))
        var t = 1_000_000_000L
        repeat(11) {
            t += 100_000_000L
            engine.registerTap(t)
        }

        assertEquals(1.5f, engine.currentMultiplier(t + 400_000_000L), 0.01f)
        assertEquals(1f, engine.energyFraction(t + 400_000_000L), 0.001f)
        assertEquals(0.5f, engine.energyFraction(t + 710_000_000L), 0.01f)
        assertEquals(1.4f, engine.currentMultiplier(t + 1_020_000_000L), 0.01f)
        assertEquals(1.3f, engine.currentMultiplier(t + 1_640_000_000L), 0.01f)
        assertEquals(1.2f, engine.currentMultiplier(t + 2_260_000_000L), 0.01f)
        assertEquals(1.1f, engine.currentMultiplier(t + 2_880_000_000L), 0.01f)
        assertEquals(1.0f, engine.currentMultiplier(t + 3_500_000_000L), 0.01f)
        assertEquals(0f, engine.energyFraction(t + 3_500_000_000L), 0.001f)
    }

    @Test
    fun supportedSlowerCadenceRefillsAndHoldsLowerTierWithHysteresis() {
        val engine = ComboEngine(ComboConfig(minTapIntervalNs = 1L))
        var t = 1_000_000_000L
        repeat(11) {
            t += 100_000_000L
            engine.registerTap(t)
        }
        // Let the 7+ TPS streak decay to the x1.4 tier, then maintain a 5.5+ TPS rhythm (inside 0.5 TPS hysteresis).
        t += 1_020_000_000L
        assertEquals(1.4f, engine.currentMultiplier(t), 0.01f)
        repeat(9) {
            t += 166_666_667L
            engine.registerTap(t)
        }
        assertEquals(1.4f, engine.currentMultiplier(t), 0.01f)
        assertEquals(1f, engine.energyFraction(t), 0.001f)
    }

    @Test
    fun rollingWindowIncludesExactBoundaryAndExcludesOlderTaps() {
        val engine = ComboEngine(ComboConfig(minTapIntervalNs = 1L))
        val t0 = 1_000_000_000L
        // 4 taps at t0..t0+3ns, then a 5th tap at t0 + 1_500_000_000L (exact 1500ms boundary):
        // all 5 taps are within [0..1_500_000_000L] -> 5 / 1.5 = 3.33 TPS -> x1.1
        engine.registerTap(t0)
        engine.registerTap(t0 + 1L)
        engine.registerTap(t0 + 2L)
        engine.registerTap(t0 + 3L)
        assertEquals(1.1f, engine.registerTap(t0 + 1_500_000_000L), 0.01f)

        // Fresh engine: 4 taps at t0..t0+3ns, then 5th tap at t0 + 1_500_000_001L (1ns past boundary):
        // only 1 tap in window -> 0.67 TPS -> x1.0
        val engine2 = ComboEngine(ComboConfig(minTapIntervalNs = 1L))
        engine2.registerTap(t0)
        engine2.registerTap(t0 + 1L)
        engine2.registerTap(t0 + 2L)
        engine2.registerTap(t0 + 3L)
        assertEquals(1.0f, engine2.registerTap(t0 + 1_500_000_001L), 0.01f)
    }

    @Test
    fun hysteresisHoldsTierAtHalfTpsBelowThreshold() {
        val engine = ComboEngine(ComboConfig(minTapIntervalNs = 1L))
        var t = 1_000_000_000L
        // 11 taps in 1.1s -> 7.33 TPS -> x1.5
        repeat(11) {
            t += 100_000_000L
            engine.registerTap(t)
        }
        assertEquals(1.5f, engine.currentMultiplier(t), 0.01f)

        // Advance so 10 taps remain in 1500ms window (6.67 TPS >= 6.5 TPS hold threshold) and tap once:
        // should refill grace+drain and hold x1.5
        t += 500_000_000L
        assertEquals(1.5f, engine.registerTap(t), 0.01f)
        assertEquals(1f, engine.energyFraction(t), 0.001f)
    }

    @Test
    fun programmaticQueriesAndResetDoNotRegisterTaps() {
        val engine = ComboEngine(ComboConfig(minTapIntervalNs = 1L))
        var t = 1_000_000_000L
        // Querying multiplier/energy without registerTap() never activates combo
        repeat(20) {
            t += 50_000_000L
            assertEquals(1.0f, engine.currentMultiplier(t), 0.01f)
            assertEquals(0f, engine.energyFraction(t), 0.001f)
        }

        // Physical taps activate combo, and reset() clears it completely
        repeat(5) {
            t += 200_000_000L
            engine.registerTap(t)
        }
        assertEquals(1.1f, engine.currentMultiplier(t), 0.01f)
        engine.reset()
        assertEquals(1.0f, engine.currentMultiplier(t), 0.01f)
        assertEquals(0f, engine.energyFraction(t), 0.001f)
    }

    private fun multiplierAfterTaps(config: ComboConfig, count: Int, intervalNs: Long): Float {
        val engine = ComboEngine(config)
        var t = 1_000_000_000L
        repeat(count) {
            t += intervalNs
            engine.registerTap(t)
        }
        return engine.currentMultiplier(t)
    }
}
