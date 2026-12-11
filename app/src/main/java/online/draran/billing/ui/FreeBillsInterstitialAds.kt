package online.draran.billing.ui

import android.app.Activity
import android.os.SystemClock
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdPreloader
import com.google.android.libraries.ads.mobile.sdk.common.PreloadConfiguration

/**
 * Interstitials are considered only after a successful business task is saved.
 * A frequency cap keeps full-screen ads at natural breaks, not during taps or navigation.
 */
object FreeBillsInterstitialAds {
    private const val PRODUCTION_UNIT = "ca-app-pub-2409245129826558/1464025715"
    private const val TEST_UNIT = "ca-app-pub-3940256099942544/1033173712"
    private const val SAVE_INTERVAL = 4
    private const val MIN_INTERVAL_MS = 180_000L

    @Volatile private var ready = false
    private var successfulTasks = 0
    private var lastShownAt = 0L

    // Debug uses Google's test inventory; release uses the account's production interstitial unit.
    private fun adUnitId(debug: Boolean) = if (debug) TEST_UNIT else PRODUCTION_UNIT

    @Synchronized
    fun stop() {
        // Always destroy both unit IDs, even if the local ready flag is stale.
        runCatching { InterstitialAdPreloader.destroy(PRODUCTION_UNIT) }
        runCatching { InterstitialAdPreloader.destroy(TEST_UNIT) }
        if (ready) {
            // The Next Gen SDK preloader continues loading until explicitly destroyed.
            ready = false
        }
    }

    @Synchronized
    fun start(debug: Boolean) {
        if (
            !FreeBillsConsentManager.canRequestAds.value ||
            !FreeBillsSubscriptionManager.entitlementLoaded.value ||
            FreeBillsSubscriptionManager.isPremium.value
        ) return
        val unit = adUnitId(debug)
        InterstitialAdPreloader.start(unit, PreloadConfiguration(AdRequest.Builder(unit).build()))
        ready = true
    }

    @Synchronized
    fun showAfterSuccessfulTask(activity: Activity, debug: Boolean) {
        if (
            !FreeBillsConsentManager.canRequestAds.value ||
            !FreeBillsSubscriptionManager.entitlementLoaded.value ||
            FreeBillsSubscriptionManager.isPremium.value
        ) return
        if (activity.isFinishing || activity.isDestroyed) return
        successfulTasks += 1
        val now = SystemClock.elapsedRealtime()
        if (successfulTasks % SAVE_INTERVAL != 0 || (lastShownAt > 0L && now - lastShownAt < MIN_INTERVAL_MS) || !ready) return
        val ad = InterstitialAdPreloader.pollAd(adUnitId(debug)) ?: return
        lastShownAt = now
        ad.show(activity)
    }
}
