package dev.gxbriel.lite

import java.util.concurrent.atomic.AtomicBoolean

data class ReviewState(
    val attempts: Int = 0,
    val lastAttemptTimestampMs: Long = 0L,
    val lastAttemptCompletedHeroines: Int = 0,
    val activeForegroundMs: Long = 0L,
    val alreadyRated: Boolean = false
)

interface ReviewProvider {
    fun canLaunchReview(): String?
    fun launchReview(
        beforeRequest: () -> Boolean,
        onRequest: () -> Unit,
        onLaunched: () -> Unit,
        onFinished: () -> Unit,
        onUnavailable: (String) -> Unit,
        onError: (String) -> Unit,
        onAlreadyRated: () -> Unit
    )
}

class ReviewCoordinator(
    private val provider: ReviewProvider,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val MAX_ATTEMPTS = 3
        const val FIRST_MIN_HEROINES = 5
        const val FIRST_MIN_STAGES = 15
        const val FIRST_MIN_ACTIVE_MS = 10L * 60L * 1000L
        const val SECOND_COOLDOWN_MS = 14L * 24L * 60L * 60L * 1000L
        const val SECOND_ADDITIONAL_HEROINES = 10
        const val THIRD_COOLDOWN_MS = 30L * 24L * 60L * 60L * 1000L
        const val MIN_SDK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }

    fun isEligible(state: ReviewState, completedHeroines: Int, unlockedStages: Int, isSafeWindow: Boolean): Boolean {
        if (!isSafeWindow || state.alreadyRated || state.attempts >= MAX_ATTEMPTS) return false
        val now = nowMs()
        if (state.lastAttemptTimestampMs > 0L && now - state.lastAttemptTimestampMs < MIN_SDK_INTERVAL_MS) return false
        return when (state.attempts) {
            0 -> completedHeroines >= FIRST_MIN_HEROINES && unlockedStages >= FIRST_MIN_STAGES &&
                state.activeForegroundMs >= FIRST_MIN_ACTIVE_MS
            1 -> now - state.lastAttemptTimestampMs >= SECOND_COOLDOWN_MS &&
                completedHeroines - state.lastAttemptCompletedHeroines >= SECOND_ADDITIONAL_HEROINES
            2 -> now - state.lastAttemptTimestampMs >= THIRD_COOLDOWN_MS
            else -> false
        }
    }

    fun maybeRequestReview(
        state: ReviewState,
        completedHeroines: Int,
        unlockedStages: Int,
        isSafeWindow: Boolean,
        onStateUpdated: (ReviewState) -> Boolean,
        onFlowFinished: () -> Unit = {}
    ): Boolean {
        if (!isEligible(state, completedHeroines, unlockedStages, isSafeWindow)) return false
        val attempt = state.attempts + 1
        MonetizationAnalytics.reviewEligible("story_completed", attempt, completedHeroines)
        val failure = runCatching { provider.canLaunchReview() }.getOrElse { "preflight_error" }
        if (failure != null) {
            MonetizationAnalytics.reviewUnavailable(failure, state.attempts, completedHeroines)
            return false
        }
        val updated = state.copy(attempts = attempt, lastAttemptTimestampMs = nowMs(),
            lastAttemptCompletedHeroines = completedHeroines)
        val done = AtomicBoolean(false)
        fun finish(action: () -> Unit) {
            if (done.compareAndSet(false, true)) {
                try { action() } finally { onFlowFinished() }
            }
        }
        try {
            provider.launchReview(
                beforeRequest = {
                    !done.get() && runCatching { onStateUpdated(updated) }.getOrDefault(false)
                },
                onRequest = { if (!done.get()) MonetizationAnalytics.reviewRequest("story_completed", attempt, completedHeroines) },
                onLaunched = { if (!done.get()) MonetizationAnalytics.reviewLaunch("story_completed", attempt, completedHeroines) },
                onFinished = { finish { MonetizationAnalytics.reviewFlowFinished("completed", attempt, completedHeroines) } },
                onUnavailable = { reason -> finish { MonetizationAnalytics.reviewUnavailable(reason, attempt, completedHeroines) } },
                onError = { reason -> finish { MonetizationAnalytics.reviewError(reason, attempt, completedHeroines) } },
                onAlreadyRated = {
                    finish { runCatching { onStateUpdated(updated.copy(alreadyRated = true)) } }
                }
            )
        } catch (error: Exception) {
            finish { MonetizationAnalytics.reviewError(error.javaClass.simpleName, attempt, completedHeroines) }
        }
        return true
    }
}
