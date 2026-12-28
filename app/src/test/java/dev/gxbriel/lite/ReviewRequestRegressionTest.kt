package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewRequestRegressionTest {
    private class FakeReviewProvider : ReviewProvider {
        var online = true
        var resumed = true
        var safe = true
        var sdkRequests = 0
        var deferred = false
        lateinit var finish: () -> Unit
        lateinit var fail: (String) -> Unit
        lateinit var unavailable: (String) -> Unit
        lateinit var start: () -> Unit

        override fun launchReview(
            beforeRequest: () -> Boolean,
            onLaunched: () -> Unit,
            onFinished: () -> Unit,
            onUnavailable: (String) -> Unit,
            onError: (String) -> Unit
        ) {
            finish = onFinished
            fail = onError
            unavailable = onUnavailable
            start = {
                if (!online || !resumed || !safe) onUnavailable("unavailable")
                else if (!beforeRequest()) onUnavailable("save_failed")
                else {
                    sdkRequests++
                    if (!deferred) {
                        onLaunched()
                        onFinished()
                    }
                }
            }
            if (!deferred) start()
        }
    }

    private val initial = ReviewState(activeForegroundMs = ReviewCoordinator.FIRST_MIN_ACTIVE_MS)

    @Test fun unavailableNeverSpendsAttempt() {
        for (reason in listOf("offline", "paused", "modal", "navigation")) {
            val provider = FakeReviewProvider().apply {
                online = reason != "offline"
                resumed = reason != "paused"
                safe = reason != "modal" && reason != "navigation"
            }
            var writes = 0
            var finishes = 0
            ReviewCoordinator(provider).maybeRequestReview(initial, 5, 15, true,
                onFlowFinished = { finishes++ }) { writes++; true }
            assertEquals(reason, 0, writes)
            assertEquals(reason, 0, provider.sdkRequests)
            assertEquals(reason, 1, finishes)
        }
    }

    @Test fun failedSavePreventsSdkAndReleasesFlow() {
        val provider = FakeReviewProvider()
        var finishes = 0
        ReviewCoordinator(provider).maybeRequestReview(initial, 5, 15, true,
            onFlowFinished = { finishes++ }) { false }
        assertEquals(0, provider.sdkRequests)
        assertEquals(1, finishes)
    }

    @Test fun sdkFailureKeepsAttemptAndDuplicateCallbacksFinishOnce() {
        val provider = FakeReviewProvider().apply { deferred = true }
        var saved = initial
        var writes = 0
        var finishes = 0
        ReviewCoordinator(provider) { 1234L }.maybeRequestReview(initial, 5, 15, true,
            onFlowFinished = { finishes++ }) { saved = it; writes++; true }
        provider.start()
        provider.fail("sdk_error")
        provider.finish()
        provider.unavailable("already_rated")
        assertEquals(1, writes)
        assertEquals(1, saved.attempts)
        assertEquals(1234L, saved.lastAttemptTimestampMs)
        assertEquals(5, saved.lastAttemptCompletedHeroines)
        assertEquals(1, provider.sdkRequests)
        assertEquals(1, finishes)
        assertFalse(saved.alreadyRated)
    }

    @Test fun alreadyRatedPersistsTerminalStateAndRestoredStateBlocksRequests() {
        val provider = FakeReviewProvider().apply { deferred = true }
        var saved = initial
        var finishes = 0
        val coordinator = ReviewCoordinator(provider) { 1234L }
        coordinator.maybeRequestReview(initial, 5, 15, true,
            onFlowFinished = { finishes++ }) { saved = it; true }
        provider.start()
        provider.unavailable("already_rated")
        assertTrue(saved.alreadyRated)
        assertEquals(initial.activeForegroundMs, saved.activeForegroundMs)
        assertEquals(1, finishes)
        assertFalse(coordinator.maybeRequestReview(saved, 5, 15, true) { true })
        assertFalse(coordinator.maybeRequestReview(saved.copy(alreadyRated = false), 5, 15, true) { true })
    }

    @Test fun successfulRequestPersistsBeforeSdkAndCompletes() {
        val provider = FakeReviewProvider()
        var saved = initial
        var finishes = 0
        assertTrue(ReviewCoordinator(provider).maybeRequestReview(initial, 5, 15, true,
            onFlowFinished = { finishes++ }) {
            assertEquals(0, provider.sdkRequests)
            saved = it
            true
        })
        assertEquals(1, saved.attempts)
        assertEquals(1, provider.sdkRequests)
        assertEquals(1, finishes)
    }
}
