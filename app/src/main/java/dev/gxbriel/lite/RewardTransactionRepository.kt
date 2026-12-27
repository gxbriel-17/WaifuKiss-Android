package dev.gxbriel.lite

import java.util.UUID

enum class RewardAttemptStatus {
    CREATED,
    AD_SHOWING,
    REWARD_CONFIRMED,
    APPLIED,
    DISMISSED_WITHOUT_REWARD
}

data class RewardAttempt(
    val attemptId: String,
    val boostType: BoostType,
    var status: RewardAttemptStatus = RewardAttemptStatus.CREATED,
    var rewardConfirmed: Boolean = false,
    var rewardApplied: Boolean = false
)

class RewardTransactionRepository(
    initialAppliedIds: Set<String> = emptySet(),
    private val onPersistAppliedId: (String) -> Unit = {}
) {
    private val appliedAttemptIds = LinkedHashSet(initialAppliedIds)
    private val activeAttempts = HashMap<String, RewardAttempt>()

    @Synchronized
    fun createAttempt(boostType: BoostType): RewardAttempt {
        val attempt = RewardAttempt(
            attemptId = UUID.randomUUID().toString(),
            boostType = boostType
        )
        activeAttempts[attempt.attemptId] = attempt
        return attempt
    }

    @Synchronized
    fun markShowing(attemptId: String) {
        activeAttempts[attemptId]?.let {
            if (it.status == RewardAttemptStatus.CREATED) {
                it.status = RewardAttemptStatus.AD_SHOWING
            }
        }
    }

    @Synchronized
    fun confirmReward(attemptId: String): RewardAttempt? {
        val attempt = activeAttempts[attemptId] ?: return null
        // The SDK must have reported that the ad actually started before its reward callback is trusted.
        if (attempt.status != RewardAttemptStatus.AD_SHOWING) return null
        if (attempt.rewardApplied || appliedAttemptIds.contains(attemptId)) {
            MonetizationAnalytics.rewardDuplicatePrevented(attempt.boostType)
            return null
        }
        attempt.rewardConfirmed = true
        attempt.status = RewardAttemptStatus.REWARD_CONFIRMED
        return attempt
    }

    @Synchronized
    fun markApplied(attemptId: String): Boolean {
        val attempt = activeAttempts[attemptId] ?: return false
        if (!attempt.rewardConfirmed || attempt.rewardApplied || appliedAttemptIds.contains(attemptId)) {
            return false
        }
        attempt.rewardApplied = true
        attempt.status = RewardAttemptStatus.APPLIED
        appliedAttemptIds.add(attemptId)
        if (appliedAttemptIds.size > 100) {
            val iterator = appliedAttemptIds.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        onPersistAppliedId(attemptId)
        return true
    }

    @Synchronized
    fun markDismissed(attemptId: String) {
        activeAttempts[attemptId]?.let {
            if (!it.rewardConfirmed && !it.rewardApplied) {
                it.status = RewardAttemptStatus.DISMISSED_WITHOUT_REWARD
            }
        }
    }

    @Synchronized
    fun isApplied(attemptId: String): Boolean = appliedAttemptIds.contains(attemptId)

    @Synchronized
    fun snapshotAppliedIds(): Set<String> = appliedAttemptIds.toSet()
}
