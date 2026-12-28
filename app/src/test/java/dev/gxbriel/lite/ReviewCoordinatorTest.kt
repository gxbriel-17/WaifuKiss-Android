package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewCoordinatorTest {
    private class FakeProvider(var failure: String? = null) : ReviewProvider {
        var requests = 0
        var launches = 0
        var complete: (() -> Unit)? = null
        var fail: (() -> Unit)? = null
        var rated: (() -> Unit)? = null
        override fun canLaunchReview() = failure
        override fun launchReview(beforeRequest: () -> Boolean, onRequest: () -> Unit, onLaunched: () -> Unit,
            onFinished: () -> Unit, onUnavailable: (String) -> Unit, onError: (String) -> Unit,
            onAlreadyRated: () -> Unit) {
            if (!beforeRequest()) { onUnavailable("save_failed"); return }
            requests++
            onRequest()
            complete = { onLaunched(); launches++; onFinished() }
            fail = { onError("sdk_timeout") }
            rated = onAlreadyRated
        }
    }

    private val eligible = ReviewState(activeForegroundMs = ReviewCoordinator.FIRST_MIN_ACTIVE_MS)

    @Test fun preflightAndEligibilityDoNotConsumeAttempts() {
        val provider = FakeProvider()
        val coordinator = ReviewCoordinator(provider) { 1_000_000L }
        var writes = 0
        for (reason in listOf("offline", "activity_not_resumed", "unsafe_window")) {
            provider.failure = reason
            assertFalse(coordinator.maybeRequestReview(eligible, 5, 15, true, { writes++; true }))
        }
        provider.failure = null
        assertFalse(coordinator.maybeRequestReview(eligible, 4, 15, true, { writes++; true }))
        assertFalse(coordinator.maybeRequestReview(eligible, 5, 14, true, { writes++; true }))
        assertFalse(coordinator.maybeRequestReview(eligible, 5, 15, false, { writes++; true }))
        assertFalse(coordinator.maybeRequestReview(eligible.copy(activeForegroundMs = eligible.activeForegroundMs - 1), 5, 15, true, { writes++; true }))
        assertEquals(0, writes)
        assertEquals(0, provider.requests)
    }

    @Test fun failedSaveDoesNotRequestAndContinuesOnce() {
        val provider = FakeProvider()
        var continued = 0
        assertTrue(ReviewCoordinator(provider).maybeRequestReview(eligible, 5, 15, true, { false }, { continued++ }))
        assertEquals(0, provider.requests)
        assertEquals(1, continued)
    }

    @Test fun requestFailureAndRepeatedCallbacksContinueOnce() {
        val provider = FakeProvider()
        var state = eligible
        var continued = 0
        assertTrue(ReviewCoordinator(provider) { 1_000_000L }.maybeRequestReview(
            state, 5, 15, true, { state = it; true }, { continued++ }))
        assertEquals(1, state.attempts)
        assertEquals(1, provider.requests)
        provider.fail!!()
        provider.complete!!()
        provider.fail!!()
        assertEquals(1, continued)
        assertEquals(1, state.attempts)
    }

    @Test fun alreadyRatedAndSuccessfulFlow() {
        val provider = FakeProvider()
        val coordinator = ReviewCoordinator(provider) { 1_000_000L }
        var state = eligible
        var continued = 0
        coordinator.maybeRequestReview(state, 5, 15, true, { state = it; true }, { continued++ })
        provider.rated!!()
        provider.rated!!()
        assertTrue(state.alreadyRated)
        assertEquals(1, continued)
        assertFalse(coordinator.isEligible(state, 20, 40, true))
        val other = FakeProvider()
        ReviewCoordinator(other) { 1_000_000L }.maybeRequestReview(eligible, 5, 15, true, { true }, { continued++ })
        other.complete!!()
        assertEquals(2, continued)
    }

    @Test fun cooldownsAndMaximum() {
        var clock = 10_000_000L
        val coordinator = ReviewCoordinator(FakeProvider()) { clock }
        val first = eligible.copy(attempts = 1, lastAttemptTimestampMs = clock, lastAttemptCompletedHeroines = 5)
        clock += ReviewCoordinator.SECOND_COOLDOWN_MS - 1
        assertFalse(coordinator.isEligible(first, 15, 30, true))
        clock++
        assertFalse(coordinator.isEligible(first, 14, 30, true))
        assertTrue(coordinator.isEligible(first, 15, 30, true))
        val second = first.copy(attempts = 2, lastAttemptTimestampMs = clock)
        clock += ReviewCoordinator.THIRD_COOLDOWN_MS
        assertTrue(coordinator.isEligible(second, 15, 30, true))
        assertFalse(coordinator.isEligible(second.copy(attempts = 3), 30, 60, true))
    }
}
