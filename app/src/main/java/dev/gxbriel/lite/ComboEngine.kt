package dev.gxbriel.lite

data class ComboConfig(
    val windowNs: Long = 1_500_000_000L,
    val graceNs: Long = 400_000_000L,
    val drainNs: Long = 620_000_000L,
    val tierHysteresisTapsPerSec: Float = 0.5f,
    val minTapIntervalNs: Long = 35_000_000L,
    val tier1TapsPerSec: Float = 3.0f,
    val tier2TapsPerSec: Float = 4.0f,
    val tier3TapsPerSec: Float = 5.0f,
    val tier4TapsPerSec: Float = 6.0f,
    val tier5TapsPerSec: Float = 7.0f
)

/**
 * Zero-allocation ring-buffer combo engine using monotonic nanoTime.
 */
class ComboEngine(private val config: ComboConfig = ComboConfig()) {
    private val ring = LongArray(32)
    private var head = 0
    private var count = 0
    private var lastTapNs = 0L
    private var activeTier = 0
    private var nextTierDecayNs = 0L

    fun registerTap(nowNs: Long = System.nanoTime()): Float {
        if (lastTapNs != 0L && nowNs - lastTapNs < config.minTapIntervalNs) {
            return currentMultiplier(nowNs)
        }
        updateDecay(nowNs)
        lastTapNs = nowNs
        ring[head] = nowNs
        head = (head + 1) % ring.size
        if (count < ring.size) count++

        val tps = tapsPerSecond(nowNs)
        val measuredTier = tierForRate(tps)
        if (measuredTier > activeTier) {
            activeTier = measuredTier
            nextTierDecayNs = nowNs + config.graceNs + config.drainNs
        } else if (activeTier > 0 && tps >= holdThreshold(activeTier)) {
            // A steady rhythm inside the hysteresis band refills the current tier.
            nextTierDecayNs = nowNs + config.graceNs + config.drainNs
        }
        return currentMultiplier(nowNs)
    }

    fun currentMultiplier(nowNs: Long = System.nanoTime()): Float {
        updateDecay(nowNs)
        return multiplierForTier(activeTier)
    }

    /** Holds for the grace interval, then drains one multiplier tier per drain interval. */
    fun energyFraction(nowNs: Long = System.nanoTime()): Float {
        updateDecay(nowNs)
        if (activeTier == 0 || nextTierDecayNs == 0L || config.drainNs <= 0L) return 0f
        val drainStartedAtNs = nextTierDecayNs - config.drainNs
        val elapsedInDrain = nowNs - drainStartedAtNs
        return if (elapsedInDrain <= 0L) 1f
        else (1f - elapsedInDrain.toFloat() / config.drainNs.toFloat()).coerceIn(0f, 1f)
    }

    fun reset() {
        head = 0
        count = 0
        lastTapNs = 0L
        activeTier = 0
        nextTierDecayNs = 0L
    }

    private fun updateDecay(nowNs: Long) {
        if (activeTier == 0 || nextTierDecayNs == 0L || config.drainNs <= 0L) return
        while (activeTier > 0 && nowNs >= nextTierDecayNs) {
            activeTier--
            nextTierDecayNs += config.drainNs
            if (activeTier > 0 && tapsPerSecond(nowNs) >= holdThreshold(activeTier)) {
                // The slower rhythm supports the new tier, so refill it and stop stepping down.
                nextTierDecayNs = nowNs + config.graceNs + config.drainNs
                break
            }
        }
        if (activeTier == 0) nextTierDecayNs = 0L
    }

    private fun tapsPerSecond(nowNs: Long): Float {
        if (count == 0 || config.windowNs <= 0L) return 0f
        var recent = 0
        for (i in 0 until count) {
            val ageNs = nowNs - ring[i]
            if (ageNs in 0..config.windowNs) recent++
        }
        return recent / (config.windowNs / 1_000_000_000f)
    }

    private fun tierForRate(tps: Float): Int = when {
        tps >= config.tier5TapsPerSec -> 5
        tps >= config.tier4TapsPerSec -> 4
        tps >= config.tier3TapsPerSec -> 3
        tps >= config.tier2TapsPerSec -> 2
        tps >= config.tier1TapsPerSec -> 1
        else -> 0
    }

    private fun holdThreshold(tier: Int): Float = when (tier) {
        5 -> config.tier5TapsPerSec - config.tierHysteresisTapsPerSec
        4 -> config.tier4TapsPerSec - config.tierHysteresisTapsPerSec
        3 -> config.tier3TapsPerSec - config.tierHysteresisTapsPerSec
        2 -> config.tier2TapsPerSec - config.tierHysteresisTapsPerSec
        1 -> config.tier1TapsPerSec - config.tierHysteresisTapsPerSec
        else -> Float.POSITIVE_INFINITY
    }

    private fun multiplierForTier(tier: Int): Float = when (tier) {
        5 -> 1.5f
        4 -> 1.4f
        3 -> 1.3f
        2 -> 1.2f
        1 -> 1.1f
        else -> 1.0f
    }
}
