package online.draran.billing.ui

import android.util.Log
import online.draran.billing.BuildConfig
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize
import com.google.android.libraries.ads.mobile.sdk.banner.AdView
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "FreeBillsBanner"
private const val LIVE_BANNER_UNIT = "ca-app-pub-2409245129826558/6291946028"
private const val TEST_BANNER_UNIT = "ca-app-pub-3940256099942544/9214589741"

@Composable
fun FreeBillsBannerAd(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val adsInitialized by AdsSdkState.initialized.collectAsState()
    val consentAllowed by FreeBillsConsentManager.canRequestAds.collectAsState()
    val premium by FreeBillsSubscriptionManager.isPremium.collectAsState()
    val entitlementLoaded by FreeBillsSubscriptionManager.entitlementLoaded.collectAsState()

    if (preview || !consentAllowed || !entitlementLoaded || premium || !adsInitialized) return

    val adView = remember(context) { AdView(context) }
    val unitId = if (BuildConfig.DEBUG) TEST_BANNER_UNIT else LIVE_BANNER_UNIT

    LaunchedEffect(adView, unitId) {
        val density = context.resources.displayMetrics.density
        val widthDp = (context.resources.displayMetrics.widthPixels / density).toInt().coerceAtLeast(320)
        val adSize = AdSize.getLargeAnchoredAdaptiveBannerAdSize(context, widthDp)

        while (isActive) {
            val loaded = suspendCancellableCoroutine { continuation ->
                adView.loadAd(
                    BannerAdRequest.Builder(unitId, adSize).build(),
                    object : AdLoadCallback<BannerAd> {
                        override fun onAdLoaded(ad: BannerAd) {
                            Log.d(TAG, "Banner loaded")
                            if (continuation.isActive) continuation.resume(true)
                        }

                        override fun onAdFailedToLoad(adError: LoadAdError) {
                            Log.w(TAG, "Banner load failed: $adError")
                            if (continuation.isActive) continuation.resume(false)
                        }
                    },
                )
            }
            if (loaded) break
            delay(30_000L)
        }
    }

    AndroidView(
        modifier = modifier.fillMaxWidth().wrapContentSize(),
        factory = { adView },
    )

    DisposableEffect(adView) {
        onDispose { adView.destroy() }
    }
}
