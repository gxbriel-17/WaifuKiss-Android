package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionEventTrackerTest {
    @Test
    fun callbackAndProcessRestorationDoNotEmitSameTransitionEventTwice() {
        val persisted = mutableSetOf<String>()
        val first = TransitionEventTracker { persisted.add(it) }
        first.track("t-1", "interstitial_shown", "reika")
        first.track("t-1", "interstitial_shown", "reika")
        assertEquals(setOf("t-1:interstitial_shown"), persisted)

        val afterRestart = TransitionEventTracker(persisted) { persisted.add(it) }
        afterRestart.track("t-1", "interstitial_shown", "reika")
        afterRestart.track("t-1", "interstitial_dismissed", "reika")
        assertEquals(setOf("t-1:interstitial_shown", "t-1:interstitial_dismissed"), persisted)
    }
}
