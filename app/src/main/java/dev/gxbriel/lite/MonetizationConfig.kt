package dev.gxbriel.lite

import android.content.Context
import com.yandex.mobile.ads.common.YandexAds
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig

enum class BoostType(val analyticsKey: String, val adUnitKey: String) {
    TAP_POWER("tap_power", "rewarded_tap_power"),
    TENDERNESS_WAVE("tenderness_wave", "rewarded_tenderness_wave")
}

data class AdUnitIds(
    val mainBanner: String = "R-M-20503458-1",
    val rewardedTapPower: String = "R-M-20503458-2",
    val rewardedTendernessWave: String = "R-M-20503458-3",
    val interstitialCharacterUnlock: String = "R-M-20503458-5"
) {
    fun resolveRewarded(type: BoostType, isDebug: Boolean): String {
        val prod = when (type) {
            BoostType.TAP_POWER -> rewardedTapPower
            BoostType.TENDERNESS_WAVE -> rewardedTendernessWave
        }
        return if (isDebug) DEMO_REWARDED else prod
    }

    fun resolveInterstitial(isDebug: Boolean): String {
        return if (isDebug) DEMO_INTERSTITIAL else interstitialCharacterUnlock
    }

    fun resolveBanner(isDebug: Boolean): String {
        return if (isDebug) DEMO_BANNER else mainBanner
    }

    fun validateReleaseIds() {
        val allIds = listOf(
            mainBanner,
            rewardedTapPower,
            rewardedTendernessWave,
            interstitialCharacterUnlock
        )
        require(allIds.all { it.isNotBlank() }) {
            "Yandex production ad units must be non-blank in release builds"
        }
        require(allIds.none { it.startsWith("demo-", ignoreCase = true) }) {
            "Yandex demo ad units must not be used in release builds"
        }
    }

    companion object {
        const val DEMO_BANNER = "demo-banner-yandex"
        const val DEMO_REWARDED = "demo-rewarded-yandex"
        const val DEMO_INTERSTITIAL = "demo-interstitial-yandex"
    }
}

data class MonetizationConfig(
    val yandexAppId: String = "20503458",
    val baseTapPower: Int = 1,
    val boostBudgetHp: Int = 300,
    val tapPowerMultiplier: Int = 3,
    val tapPowerMaxTaps: Int = 150,
    val tendernessWaveHpPerSec: Int = 5,
    val tendernessWaveDurationSec: Int = 120,
    val freeCharacterCount: Int = 3,
    /** Filled from the first freeCharacterCount catalog entries and persisted as IDs. */
    val freeCharacterIds: Set<String> = emptySet(),
    val characterIndexById: Map<String, Int> = emptyMap(),
    val interstitialCooldownSeconds: Int = 180,
    val newGameGracePeriodSeconds: Int = 180,
    val postRewardedInterstitialCooldownSeconds: Int = 120,
    val adsEnabled: Boolean = !BuildConfig.BENCHMARK_TRACE,
    val isDebugBuild: Boolean = BuildConfig.DEBUG || BuildConfig.USE_YANDEX_DEMO_ADS,
    val adUnits: AdUnitIds = AdUnitIds(),
    val appMetricaApiKey: String = BuildConfig.APPMETRICA_API_KEY
)

object BannerLayoutConfig {
    const val FIXED_HEIGHT_DP = 50
    const val SAFE_GAME_CONTENT_GAP_DP = 12
}

object MonetizationAnalytics {
    fun track(event: String, params: Map<String, Any> = emptyMap()) {
        SdkBridge.track(event, params)
        val alias = when (event) {
            "rewarded_requested", "character_unlock_ad_requested" -> "ad_request"
            "rewarded_shown", "interstitial_shown" -> "ad_shown"
            "rewarded_load_failed", "interstitial_show_failed" -> "ad_failed"
            "reward_granted" -> "ad_rewarded"
            else -> null
        }
        if (alias != null) SdkBridge.track(alias, params)
    }

    fun rewardedRequested(type: BoostType) = track("rewarded_requested", mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded"))
    fun rewardedLoadRequested(type: BoostType) = rewardedEvent("rewarded_load_requested", type)
    fun rewardedEvent(event: String, type: BoostType) = track(event, mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded"))
    fun rewardedShowFailed(type: BoostType, reason: String) = track("rewarded_show_failed", mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded", "reason" to reason))
    fun rewardedLoaded(type: BoostType) = track("rewarded_loaded", mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded"))
    fun rewardedLoadFailed(type: BoostType, reason: String) = track("rewarded_load_failed", mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded", "reason" to reason))
    fun rewardedShown(type: BoostType) = track("rewarded_shown", mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded"))
    fun rewardedCompleted(type: BoostType) = track("rewarded_completed", mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded"))
    fun rewardedDismissed(type: BoostType) = track("rewarded_dismissed", mapOf("boost_type" to type.analyticsKey, "ad_format" to "rewarded"))
    fun rewardGranted(type: BoostType) = track("reward_granted", mapOf("boost_type" to type.analyticsKey))
    fun rewardDuplicatePrevented(type: BoostType) = track("reward_duplicate_prevented", mapOf("boost_type" to type.analyticsKey))
    fun boostActivated(type: BoostType) = track("boost_activated", mapOf("boost_type" to type.analyticsKey))
    fun boostCompleted(type: BoostType) = track("boost_completed", mapOf("boost_type" to type.analyticsKey))
    fun overdriveActivated() = track("overdrive_activated")
    fun overdriveCompleted() = track("overdrive_completed")
    fun characterCompleted(characterIndex: Int) = track("character_completed", mapOf("character_index" to characterIndex))
    private fun transitionParams(characterId: String, transitionId: String) = mapOf("character_id" to characterId, "transition_id" to transitionId)
    fun characterUnlockRequested(characterId: String, transitionId: String) = track("character_unlock_requested", transitionParams(characterId, transitionId))
    fun characterUnlockCompleted(characterId: String, transitionId: String) = track("character_unlock_completed", transitionParams(characterId, transitionId))
    fun interstitialRequested(characterId: String, transitionId: String) = track("character_unlock_ad_requested", transitionParams(characterId, transitionId) + ("ad_format" to "interstitial"))
    fun interstitialShown(characterId: String, transitionId: String) = track("interstitial_shown", transitionParams(characterId, transitionId) + ("ad_format" to "interstitial"))
    fun interstitialDismissed(characterId: String, transitionId: String) = track("interstitial_dismissed", transitionParams(characterId, transitionId) + ("ad_format" to "interstitial"))
    fun interstitialSkippedCooldown(characterId: String, transitionId: String) = track("interstitial_skipped_cooldown", transitionParams(characterId, transitionId) + ("reason" to "cooldown"))
    fun interstitialSkippedOffline(characterId: String, transitionId: String) = track("interstitial_skipped_offline", transitionParams(characterId, transitionId) + ("reason" to "offline"))
    fun interstitialSkippedFreeCharacters(characterId: String, transitionId: String) = track("interstitial_skipped_free_characters", transitionParams(characterId, transitionId) + ("reason" to "free_character"))
    fun interstitialSkippedNoFill(characterId: String, transitionId: String) = track("interstitial_skipped_no_fill", transitionParams(characterId, transitionId) + ("reason" to "no_fill"))
    fun interstitialShowFailed(characterId: String, transitionId: String, reason: String) = track("interstitial_show_failed", transitionParams(characterId, transitionId) + ("ad_format" to "interstitial") + ("reason" to reason))
    fun characterUnlockBlockedOffline(characterIndex: Int) = track("character_unlock_blocked_offline", mapOf("character_index" to characterIndex, "reason" to "offline"))
    fun saveIntegrityFailed(reason: String) = track("save_integrity_failed", mapOf("reason" to reason))

    private fun reviewParams(reason: String, attempt: Int, milestone: Int): Map<String, Any> =
        mapOf("reason" to reason, "attempt" to attempt, "milestone" to milestone)

    fun reviewEligible(reason: String, attempt: Int, milestone: Int) =
        track("review_eligible", reviewParams(reason, attempt, milestone))

    fun reviewRequest(reason: String, attempt: Int, milestone: Int) =
        track("review_request", reviewParams(reason, attempt, milestone))

    fun reviewLaunch(reason: String, attempt: Int, milestone: Int) =
        track("review_launch", reviewParams(reason, attempt, milestone))

    fun reviewFlowFinished(reason: String, attempt: Int, milestone: Int) =
        track("review_flow_finished", reviewParams(reason, attempt, milestone))

    fun reviewUnavailable(reason: String, attempt: Int, milestone: Int) =
        track("review_unavailable", reviewParams(reason, attempt, milestone))

    fun reviewError(reason: String, attempt: Int, milestone: Int) =
        track("review_error", reviewParams(reason, attempt, milestone))
}

object SdkBridge {
    private var initialized = false
    private var analyticsEnabled = false

    fun init(
        context: Context,
        config: MonetizationConfig = MonetizationConfig(),
        onAdsInitialized: () -> Unit = {}
    ) {
        if (initialized) {
            onAdsInitialized()
            return
        }
        initialized = true
        val appContext = context.applicationContext
        if (config.appMetricaApiKey.isNotBlank()) {
            val metricaConfig = AppMetricaConfig.newConfigBuilder(config.appMetricaApiKey).build()
            AppMetrica.activate(appContext, metricaConfig)
            analyticsEnabled = true
        }
        if (config.adsEnabled) YandexAds.initialize(appContext) { onAdsInitialized() }
    }

    fun track(event: String, params: Map<String, Any> = emptyMap()) {
        if (!analyticsEnabled) return
        if (params.isEmpty()) {
            AppMetrica.reportEvent(event)
        } else {
            AppMetrica.reportEvent(event, params)
        }
    }
}
