package dev.gxbriel.lite

import android.os.SystemClock

class AdFrequencyController(
    private val config: MonetizationConfig = MonetizationConfig(),
    private val clock: MonotonicClock = MonotonicClock { SystemClock.elapsedRealtime() },
    initialRemainingCooldownMs: Long = 0L,
    private val onPersistCooldown: (remainingCooldownMs: Long) -> Unit = {},
    isNewGame: Boolean = false,
    initialHandledTransitionKeys: Set<String> = emptySet(),
    private val onPersistHandledTransitionKey: (String) -> Unit = {},
    initialNewGameGraceUntilEpochMs: Long = 0L,
    private val wallClockMillis: () -> Long = System::currentTimeMillis
) {
    private var lastInterstitialAdRealtimeMs: Long? = null
    private var lastRewardedAdRealtimeMs: Long? = null
    private var startupRemainingCooldownMs: Long = initialRemainingCooldownMs.coerceAtLeast(0L)
    private val newGameGraceMs: Long = if (isNewGame && initialNewGameGraceUntilEpochMs <= 0L) config.newGameGracePeriodSeconds * 1000L else 0L
    val newGameGraceUntilEpochMs: Long = initialNewGameGraceUntilEpochMs.takeIf { it > 0L }
        ?: if (isNewGame) wallClockMillis() + config.newGameGracePeriodSeconds * 1000L else 0L
    private val initRealtimeMs: Long = clock.elapsedRealtimeMillis()
    private val handledTransitionKeys = LinkedHashSet(initialHandledTransitionKeys)

    @Synchronized
    fun recordFullscreenAdShown() {
        lastInterstitialAdRealtimeMs = clock.elapsedRealtimeMillis()
        startupRemainingCooldownMs = 0L
        onPersistCooldown(config.interstitialCooldownSeconds * 1000L)
    }

    @Synchronized
    fun recordRewardedAdShown() {
        lastRewardedAdRealtimeMs = clock.elapsedRealtimeMillis()
        val postRewardedMs = config.postRewardedInterstitialCooldownSeconds * 1000L
        if (remainingCooldownMillis() < postRewardedMs) {
            onPersistCooldown(postRewardedMs)
        }
    }

    @Synchronized
    fun remainingCooldownMillis(): Long {
        val now = clock.elapsedRealtimeMillis()
        val interstitialCooldownMs = config.interstitialCooldownSeconds * 1000L
        val postRewardedCooldownMs = config.postRewardedInterstitialCooldownSeconds * 1000L

        val sinceLastInterstitial = lastInterstitialAdRealtimeMs?.let { last ->
            (interstitialCooldownMs - (now - last).coerceAtLeast(0L)).coerceAtLeast(0L)
        } ?: 0L

        val sinceLastRewarded = lastRewardedAdRealtimeMs?.let { last ->
            (postRewardedCooldownMs - (now - last).coerceAtLeast(0L)).coerceAtLeast(0L)
        } ?: 0L

        val sinceStartup = if (startupRemainingCooldownMs > 0L) {
            (startupRemainingCooldownMs - (now - initRealtimeMs).coerceAtLeast(0L)).coerceAtLeast(0L)
        } else {
            0L
        }

        val sinceNewGame = if (newGameGraceUntilEpochMs > 0L) {
            (newGameGraceUntilEpochMs - wallClockMillis()).coerceAtLeast(0L)
        } else if (newGameGraceMs > 0L) {
            (newGameGraceMs - (now - initRealtimeMs).coerceAtLeast(0L)).coerceAtLeast(0L)
        } else {
            0L
        }

        return maxOf(sinceLastInterstitial, sinceLastRewarded, sinceStartup, sinceNewGame)
    }

    @Synchronized
    fun canShowInterstitial(targetCharacterIndex: Int): Boolean {
        return canShowInterstitial(
            targetCharacterIndex = targetCharacterIndex,
            isStoryCompleted = true,
            isNextCharacterConfirmed = true,
            isNetworkAvailable = true,
            transitionKey = null
        )
    }

    @Synchronized
    fun canShowInterstitial(
        targetCharacterIndex: Int,
        isStoryCompleted: Boolean = true,
        isNextCharacterConfirmed: Boolean = true,
        isNetworkAvailable: Boolean = true,
        transitionKey: String? = null
    ): Boolean {
        // First 3 characters (indices 0, 1, 2) open without forced interstitial.
        // 4th character has index 3 (>= freeCharacterCount).
        if (targetCharacterIndex < config.freeCharacterCount) {
            return false
        }
        if (!isStoryCompleted || !isNextCharacterConfirmed || !isNetworkAvailable) {
            return false
        }
        if (transitionKey != null && handledTransitionKeys.contains(transitionKey)) {
            return false
        }
        return remainingCooldownMillis() == 0L
    }

    @Synchronized
    fun canShowInterstitial(targetCharacterId: String, transitionKey: String? = null): Boolean {
        if (targetCharacterId in config.freeCharacterIds) return false
        if (transitionKey != null && transitionKey in handledTransitionKeys) return false
        return remainingCooldownMillis() == 0L
    }

    @Synchronized
    fun markTransitionHandled(transitionKey: String) {
        if (handledTransitionKeys.add(transitionKey)) {
            onPersistHandledTransitionKey(transitionKey)
        }
    }

    @Synchronized
    fun snapshotHandledTransitionKeys(): Set<String> = handledTransitionKeys.toSet()

    @Synchronized
    fun persistCurrentCooldown() {
        onPersistCooldown(remainingCooldownMillis())
    }
}
