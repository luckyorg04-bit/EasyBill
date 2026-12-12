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
    private const val PRIMARY_PRODUCTION_UNIT = "ca-app-pub-2409245129826558/1464025715"
    private const val SECONDARY_PRODUCTION_UNIT = "ca-app-pub-2409245129826558/5061324093"
    private const val TEST_UNIT = "ca-app-pub-3940256099942544/1033173712"
    private const val SAVE_INTERVAL = 4
    private const val MIN_INTERVAL_MS = 180_000L

    @Volatile private var ready = false
    private var successfulTasks = 0
    private var lastShownAt = 0L

    private fun adUnitIds(debug: Boolean): List<String> =
        if (debug) listOf(TEST_UNIT)
        else listOf(PRIMARY_PRODUCTION_UNIT, SECONDARY_PRODUCTION_UNIT)

    @Synchronized
    fun stop() {
        // Destroy every configured production/test preloader.
        runCatching { InterstitialAdPreloader.destroy(PRIMARY_PRODUCTION_UNIT) }
        runCatching { InterstitialAdPreloader.destroy(SECONDARY_PRODUCTION_UNIT) }
        runCatching { InterstitialAdPreloader.destroy(TEST_UNIT) }
        ready = false
    }

    @Synchronized
    fun start(debug: Boolean) {
        if (
            !FreeBillsConsentManager.canRequestAds.value ||
            !FreeBillsSubscriptionManager.entitlementLoaded.value ||
            FreeBillsSubscriptionManager.isPremium.value
        ) return

        adUnitIds(debug).forEach { unit ->
            InterstitialAdPreloader.start(
                unit,
                PreloadConfiguration(AdRequest.Builder(unit).build()),
            )
        }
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
        if (
            successfulTasks % SAVE_INTERVAL != 0 ||
            (lastShownAt > 0L && now - lastShownAt < MIN_INTERVAL_MS) ||
            !ready
        ) return

        // Alternate the primary/secondary inventory by eligible impression and fall back
        // to the other configured unit if the preferred preloaded ad is not available.
        val units = adUnitIds(debug)
        val preferredIndex = ((successfulTasks / SAVE_INTERVAL) - 1) % units.size
        val preferred = units[preferredIndex]
        val fallback = units.firstOrNull { it != preferred }
        val ad = InterstitialAdPreloader.pollAd(preferred)
            ?: fallback?.let { InterstitialAdPreloader.pollAd(it) }
            ?: return

        lastShownAt = now
        ad.show(activity)
    }
}
