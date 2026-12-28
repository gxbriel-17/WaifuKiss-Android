package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewCoordinatorTest {
    private class FakeReviewProvider : ReviewProvider {
        var launches = 0
        override fun launchReview(
            beforeRequest: () -> Boolean,
            onLaunched: () -> Unit,
            onFinished: () -> Unit,
            onUnavailable: (String) -> Unit,
            onError: (String) -> Unit
        ) {
            if (!beforeRequest()) { onUnavailable("save_failed"); return }
            launches++
            onLaunched()
            onFinished()
        }
    }

    @Test
    fun firstAttemptRequiresAllThreeThresholdsAndSafeWindow() {
        val provider = FakeReviewProvider()
        val coordinator = ReviewCoordinator(provider) { 1_000_000L }
        val base = ReviewState(activeForegroundMs = ReviewCoordinator.FIRST_MIN_ACTIVE_MS)

        assertFalse(coordinator.isEligible(base, completedHeroines = 4, unlockedStages = 15, isSafeWindow = true))
        assertFalse(coordinator.isEligible(base, completedHeroines = 5, unlockedStages = 14, isSafeWindow = true))
        assertFalse(coordinator.isEligible(
            ReviewState(activeForegroundMs = ReviewCoordinator.FIRST_MIN_ACTIVE_MS - 1),
            completedHeroines = 5, unlockedStages = 15, isSafeWindow = true
        ))
        assertFalse(coordinator.isEligible(base, completedHeroines = 5, unlockedStages = 15, isSafeWindow = false))
        assertTrue(coordinator.isEligible(base, completedHeroines = 5, unlockedStages = 15, isSafeWindow = true))
    }

    @Test
    fun enforcesCooldownsAndMaxThreeAttempts() {
        var clock = 10_000_000L
        val provider = FakeReviewProvider()
        val coordinator = ReviewCoordinator(provider) { clock }
        var state = ReviewState(activeForegroundMs = ReviewCoordinator.FIRST_MIN_ACTIVE_MS)

        assertTrue(coordinator.maybeRequestReview(state, 5, 15, true) { state = it; true })
        assertEquals(1, state.attempts)

        // Too soon for 2nd attempt
        clock += ReviewCoordinator.SECOND_COOLDOWN_MS - 1
        assertFalse(coordinator.isEligible(state, 15, 30, true))

        // 14 days passed, +10 heroines
        clock += 1
        assertTrue(coordinator.maybeRequestReview(state, 15, 30, true) { state = it; true })
        assertEquals(2, state.attempts)

        // 30 days passed for 3rd attempt
        clock += ReviewCoordinator.THIRD_COOLDOWN_MS
        assertTrue(coordinator.maybeRequestReview(state, 16, 32, true) { state = it; true })
        assertEquals(3, state.attempts)

        // Max 3 attempts reached
        clock += ReviewCoordinator.THIRD_COOLDOWN_MS * 2
        assertFalse(coordinator.isEligible(state, 30, 60, true))
        assertEquals(3, provider.launches)
    }

    @Test
    fun alreadyRatedStopsAllRequests() {
        val provider = FakeReviewProvider()
        val coordinator = ReviewCoordinator(provider) { 10_000_000L }
        val state = ReviewState(activeForegroundMs = ReviewCoordinator.FIRST_MIN_ACTIVE_MS, alreadyRated = true)
        assertFalse(coordinator.maybeRequestReview(state, 10, 20, true) { true })
        assertEquals(0, provider.launches)
    }

    @Test
    fun failedPersistenceDoesNotLaunch() {
        val provider = FakeReviewProvider()
        val coordinator = ReviewCoordinator(provider) { 10_000_000L }
        val state = ReviewState(activeForegroundMs = ReviewCoordinator.FIRST_MIN_ACTIVE_MS)
        assertTrue(coordinator.maybeRequestReview(state, 5, 15, true) { false })
        assertEquals(0, provider.launches)
    }
}
