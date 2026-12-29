package dev.gxbriel.lite

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateMapOf
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.interstitial.InterstitialAd
import com.yandex.mobile.ads.interstitial.InterstitialAdEventListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoadListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoader
import com.yandex.mobile.ads.rewarded.Reward
import com.yandex.mobile.ads.rewarded.RewardedAd
import com.yandex.mobile.ads.rewarded.RewardedAdEventListener
import com.yandex.mobile.ads.rewarded.RewardedAdLoadListener
import com.yandex.mobile.ads.rewarded.RewardedAdLoader
import java.lang.ref.WeakReference
import java.util.EnumMap

class YandexAdManager(
    context: Context,
    private val config: MonetizationConfig,
    private val onFullscreenStateChanged: (Boolean) -> Unit = {},
    private val onInterstitialStateChanged: (AdSlotState) -> Unit = {}
) : AdProvider {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activityRef: WeakReference<Activity>? = null

    private val rewardedLoader = RewardedAdLoader(appContext)
    private val interstitialLoader = InterstitialAdLoader(appContext)

    private val rewardedAds = EnumMap<BoostType, RewardedAd>(BoostType::class.java)
    private val rewardedLoading = mutableSetOf<BoostType>()
    private val rewardedAttempts = mutableMapOf<BoostType, String>()
    private val rewardedEarnedAttempts = mutableSetOf<String>()
    private val rewardedStates = mutableStateMapOf<BoostType, AdSlotState>().apply {
        BoostType.entries.forEach { put(it, AdSlotState.AVAILABLE) }
    }
    private val rewardedRetryCount = mutableMapOf<BoostType, Int>()

    private var interstitialAd: InterstitialAd? = null
    private var interstitialLoading = false
    private var interstitialRetryCount = 0
    private var interstitialState = AdSlotState.AVAILABLE
    private var destroyed = false

    init {
        if (!config.isDebugBuild) config.adUnits.validateReleaseIds()
    }

    fun attachActivity(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    fun detachActivity(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
        }
    }

    override fun getRewardedState(type: BoostType): AdSlotState =
        rewardedStates[type] ?: AdSlotState.AVAILABLE

    override fun preloadRewarded(type: BoostType) {
        if (destroyed || !isOnMainThread()) return
        if (!config.adsEnabled) {
            rewardedStates[type] = AdSlotState.UNAVAILABLE
            return
        }
        val unitId = config.adUnits.resolveRewarded(type, config.isDebugBuild)
        if (unitId.isBlank()) {
            rewardedStates[type] = AdSlotState.UNAVAILABLE
            return
        }
        val current = rewardedStates[type]
        if (type in rewardedLoading || current == AdSlotState.LOADING || current == AdSlotState.READY || current == AdSlotState.SHOWING) {
            return
        }
        rewardedLoading += type
        rewardedStates[type] = AdSlotState.LOADING
        MonetizationAnalytics.rewardedLoadRequested(type)

        rewardedLoader.loadAd(AdRequest.Builder(unitId).build(), object : RewardedAdLoadListener {
            override fun onAdLoaded(ad: RewardedAd) {
                rewardedAds[type] = ad
                rewardedLoading.remove(type)
                rewardedRetryCount[type] = 0
                rewardedStates[type] = AdSlotState.READY
                MonetizationAnalytics.rewardedLoaded(type)
            }

            override fun onAdFailedToLoad(error: AdRequestError) {
                rewardedAds.remove(type)
                rewardedLoading.remove(type)
                rewardedStates[type] = AdSlotState.UNAVAILABLE
                MonetizationAnalytics.rewardedLoadFailed(type, error.description)
                scheduleRewardedRetry(type)
            }
        })
    }

    private fun scheduleRewardedRetry(type: BoostType) {
        val attempt = (rewardedRetryCount[type] ?: 0) + 1
        if (attempt > MAX_RETRY_ATTEMPTS) return
        rewardedRetryCount[type] = attempt
        val delayMs = (1L shl attempt.coerceAtMost(4)) * 2000L
        mainHandler.postDelayed({ preloadRewarded(type) }, delayMs)
    }

    override fun showRewarded(
        type: BoostType,
        attemptId: String,
        onShown: () -> Unit,
        onRewarded: (attemptId: String) -> Unit,
        onDismissed: (attemptId: String) -> Unit,
        onFailedToShow: (attemptId: String, reason: String) -> Unit
    ) {
        val activity = activityRef?.get()
        val ad = rewardedAds[type]
        if (activity == null || activity.isFinishing || ad == null) {
            rewardedStates[type] = AdSlotState.UNAVAILABLE
            onFailedToShow(attemptId, if (ad == null) "not_ready" else "no_activity")
            preloadRewarded(type)
            return
        }

        rewardedAds.remove(type)
        rewardedEarnedAttempts.remove(attemptId)
        rewardedAttempts[type] = attemptId
        rewardedStates[type] = AdSlotState.SHOWING
        onFullscreenStateChanged(true)

        ad.setAdEventListener(object : RewardedAdEventListener {
            override fun onAdShown() {
                if (rewardedAttempts[type] == attemptId) onShown()
            }

            override fun onAdFailedToShow(adError: AdError) {
                if (rewardedAttempts.remove(type) != attemptId) return
                rewardedEarnedAttempts.remove(attemptId)
                ad.setAdEventListener(null)
                rewardedStates[type] = AdSlotState.UNAVAILABLE
                onFullscreenStateChanged(false)
                onFailedToShow(attemptId, adError.description)
                preloadRewarded(type)
            }

            override fun onAdDismissed() {
                if (rewardedAttempts.remove(type) != attemptId) return
                rewardedEarnedAttempts.remove(attemptId)
                ad.setAdEventListener(null)
                rewardedStates[type] = AdSlotState.AVAILABLE
                onFullscreenStateChanged(false)
                onDismissed(attemptId)
                preloadRewarded(type)
            }

            override fun onAdClicked() {}
            override fun onAdImpression(impressionData: ImpressionData?) {}

            override fun onRewarded(reward: Reward) {
                if (rewardedAttempts[type] == attemptId && rewardedEarnedAttempts.add(attemptId)) {
                    onRewarded(attemptId)
                }
            }
        })
        ad.show(activity)
    }

    override fun preloadInterstitial() {
        if (destroyed || !isOnMainThread()) return
        if (!config.adsEnabled) {
            interstitialState = AdSlotState.UNAVAILABLE
            onInterstitialStateChanged(interstitialState)
            return
        }
        if (interstitialLoading || interstitialAd != null) return
        val unitId = config.adUnits.resolveInterstitial(config.isDebugBuild)
        if (unitId.isBlank()) {
            interstitialState = AdSlotState.UNAVAILABLE
            onInterstitialStateChanged(interstitialState)
            return
        }
        interstitialLoading = true
        interstitialState = AdSlotState.LOADING
        onInterstitialStateChanged(interstitialState)
        interstitialLoader.loadAd(AdRequest.Builder(unitId).build(), object : InterstitialAdLoadListener {
            override fun onAdLoaded(ad: InterstitialAd) {
                interstitialLoading = false
                interstitialRetryCount = 0
                interstitialAd = ad
                interstitialState = AdSlotState.READY
                onInterstitialStateChanged(interstitialState)
            }

            override fun onAdFailedToLoad(error: AdRequestError) {
                interstitialLoading = false
                interstitialAd = null
                interstitialState = AdSlotState.UNAVAILABLE
                onInterstitialStateChanged(interstitialState)
                val attempt = ++interstitialRetryCount
                if (attempt <= MAX_RETRY_ATTEMPTS) {
                    val delayMs = (1L shl attempt.coerceAtMost(4)) * 2000L
                    mainHandler.postDelayed({ preloadInterstitial() }, delayMs)
                }
            }
        })
    }

    override fun isInterstitialReady(): Boolean = interstitialAd != null

    fun getInterstitialState(): AdSlotState = interstitialState

    override fun showInterstitial(
        characterIndex: Int,
        onShown: () -> Unit,
        onDismissed: () -> Unit,
        onFailedToShow: (reason: String) -> Unit
    ) {
        val activity = activityRef?.get()
        val ad = interstitialAd
        interstitialAd = null
        if (activity == null || activity.isFinishing || ad == null) {
            interstitialState = AdSlotState.UNAVAILABLE
            onInterstitialStateChanged(interstitialState)
            onFailedToShow(if (ad == null) "not_ready" else "no_activity")
            preloadInterstitial()
            return
        }

        interstitialState = AdSlotState.SHOWING
        onInterstitialStateChanged(interstitialState)
        onFullscreenStateChanged(true)
        ad.setAdEventListener(object : InterstitialAdEventListener {
            override fun onAdShown() {
                onShown()
            }

            override fun onAdFailedToShow(adError: AdError) {
                ad.setAdEventListener(null)
                onFullscreenStateChanged(false)
                interstitialState = AdSlotState.UNAVAILABLE
                onInterstitialStateChanged(interstitialState)
                onFailedToShow(adError.description)
                preloadInterstitial()
            }

            override fun onAdDismissed() {
                ad.setAdEventListener(null)
                onFullscreenStateChanged(false)
                interstitialState = AdSlotState.AVAILABLE
                onInterstitialStateChanged(interstitialState)
                onDismissed()
                preloadInterstitial()
            }

            override fun onAdClicked() {}
            override fun onAdImpression(impressionData: ImpressionData?) {}
        })
        ad.show(activity)
    }

    fun destroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        rewardedAds.values.forEach { it.setAdEventListener(null) }
        rewardedAds.clear()
        rewardedLoading.clear()
        rewardedAttempts.clear()
        rewardedEarnedAttempts.clear()
        interstitialAd?.setAdEventListener(null)
        interstitialAd = null
        interstitialState = AdSlotState.UNAVAILABLE
        onInterstitialStateChanged(interstitialState)
    }

    private fun isOnMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    companion object {
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}
