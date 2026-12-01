package com.yourstudio.shared.ads

/**
 * Ad unit IDs for one app. Debug builds always use Google's published test IDs
 * (https://developers.google.com/admob/android/test-ads). Release builds read real IDs
 * from Gradle properties; when an ID is missing, that format is simply not shown.
 */
data class AdsConfig(
    val enabled: Boolean,
    val bannerUnitId: String?,
    val interstitialUnitId: String?,
    val rewardedUnitId: String?,
    val nativeUnitId: String?,
    /** Minimum gap between two interstitials. */
    val interstitialMinIntervalMillis: Long = 4 * 60_000L,
    /** Natural transitions (e.g. leaving a tool) needed before an interstitial may show. */
    val interstitialEveryNTransitions: Int = 4,
    /** Hours of ad-free use granted by one rewarded ad. */
    val rewardedAdFreeHours: Int = 24,
) {
    companion object {
        const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
        val Test = AdsConfig(
            enabled = true,
            bannerUnitId = "ca-app-pub-3940256099942544/9214589741", // adaptive banner
            interstitialUnitId = "ca-app-pub-3940256099942544/1033173712",
            rewardedUnitId = "ca-app-pub-3940256099942544/5224354917",
            nativeUnitId = "ca-app-pub-3940256099942544/2247696110",
        )
        val Disabled = AdsConfig(false, null, null, null, null)

        /** Builds from BuildConfig strings; blank means "not configured". */
        fun fromBuildConfig(banner: String, interstitial: String, rewarded: String, native: String): AdsConfig {
            val ids = listOf(banner, interstitial, rewarded, native).map { it.takeIf(String::isNotBlank) }
            return if (ids.all { it == null }) Disabled else AdsConfig(true, ids[0], ids[1], ids[2], ids[3])
        }
    }
}
