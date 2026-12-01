package com.yourstudio.shared.ads

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.yourstudio.shared.preferences.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns consent, SDK start-up and full-screen formats. Nothing loads until the UMP
 * consent flow says ads may be requested, and nothing shows for premium / ad-free users.
 */
@Singleton
class AdsManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: AdsConfig,
    private val preferences: UserPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val started = AtomicBoolean(false)
    private val consentInfo: ConsentInformation by lazy { UserMessagingPlatform.getConsentInformation(context) }

    private val _canRequestAds = MutableStateFlow(false)

    /**
     * True once MobileAds.initialize() has finished on its background thread. Ad views are
     * WebViews: creating one on the main thread while the SDK is still loading WebView makes
     * the main thread wait on WebView's start-up lock and can freeze the app (ANR).
     */
    private val _sdkReady = MutableStateFlow(false)

    /** True when ads may load: configured, consent obtained/not required, SDK ready, user not ad-free. */
    val adsAllowed: StateFlow<Boolean> = combine(_canRequestAds, _sdkReady, preferences.preferences) { consent, ready, prefs ->
        config.enabled && consent && ready && !prefs.adsDisabled()
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private val _rewardedReady = MutableStateFlow(false)
    val rewardedReady: StateFlow<Boolean> = _rewardedReady.asStateFlow()

    val isPrivacyOptionsRequired: Boolean
        get() = consentInfo.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var transitions = 0
    private var lastInterstitialAt = 0L

    /** Call from the main activity's onCreate. Shows the consent form when one is required (EEA/UK). */
    fun gatherConsent(activity: Activity) {
        if (!config.enabled) return
        consentInfo.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ -> onConsentResolved() }
        }, { _ -> onConsentResolved() })
        // Consent from a previous session lets ads start without waiting for the network.
        if (consentInfo.canRequestAds()) onConsentResolved()
    }

    fun showPrivacyOptions(activity: Activity, onDone: () -> Unit = {}) =
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { onDone() }

    private fun onConsentResolved() {
        if (!consentInfo.canRequestAds()) return
        _canRequestAds.value = true
        if (started.compareAndSet(false, true)) {
            MobileAds.setRequestConfiguration(
                RequestConfiguration.Builder()
                    // General-audience apps: not child-directed, but keep ad content family-safe.
                    .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_FALSE)
                    .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG)
                    .build(),
            )
            scope.launch(Dispatchers.IO) {
                MobileAds.initialize(context) {
                    scope.launch { _sdkReady.value = true; preloadInterstitial(); preloadRewarded() }
                }
            }
        }
    }

    fun request(): AdRequest = AdRequest.Builder().build()

    /**
     * Record a natural transition (closing a tool, finishing a flow). Shows an
     * interstitial only every N transitions and never more than once per interval.
     * Never call this while the user is typing or mid-calculation.
     */
    fun onNaturalTransition(activity: Activity) {
        if (!adsAllowed.value) return
        transitions++
        val now = System.currentTimeMillis()
        val ad = interstitial
        if (ad == null || transitions < config.interstitialEveryNTransitions || now - lastInterstitialAt < config.interstitialMinIntervalMillis) return
        transitions = 0
        lastInterstitialAt = now
        interstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = preloadInterstitial()
            override fun onAdFailedToShowFullScreenContent(error: AdError) = preloadInterstitial()
        }
        ad.show(activity)
    }

    /** Shows a rewarded ad the user explicitly chose to watch. Grants ad-free time on reward. */
    fun showRewarded(activity: Activity, onResult: (rewarded: Boolean) -> Unit) {
        val ad = rewarded ?: return onResult(false)
        rewarded = null
        _rewardedReady.value = false
        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { onResult(earned); preloadRewarded() }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { onResult(false); preloadRewarded() }
        }
        ad.show(activity) {
            earned = true
            scope.launch { preferences.grantAdFreeUntil(System.currentTimeMillis() + config.rewardedAdFreeHours * 3_600_000L) }
        }
    }

    val rewardedAdFreeHours get() = config.rewardedAdFreeHours

    private fun preloadInterstitial() {
        val id = config.interstitialUnitId ?: return
        if (!_canRequestAds.value || !_sdkReady.value) return
        InterstitialAd.load(context, id, request(), object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad }
            override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null }
        })
    }

    private fun preloadRewarded() {
        val id = config.rewardedUnitId ?: return
        if (!_canRequestAds.value || !_sdkReady.value) return
        RewardedAd.load(context, id, request(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) { rewarded = ad; _rewardedReady.value = true }
            override fun onAdFailedToLoad(error: LoadAdError) { rewarded = null; _rewardedReady.value = false }
        })
    }

    val nativeUnitId get() = config.nativeUnitId
    val bannerUnitId get() = config.bannerUnitId
}
