package online.draran.billing.ui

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

@Composable
fun FreeBillsBannerAd(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val adsInitialized by AdsSdkState.initialized.collectAsState()
    val canRequestAds by FreeBillsConsentManager.canRequestAds.collectAsState()
    val isPremium by FreeBillsSubscriptionManager.isPremium.collectAsState()
    val entitlementLoaded by FreeBillsSubscriptionManager.entitlementLoaded.collectAsState()
    // Keep the existing consent and verified-premium gates unchanged.
    if (!canRequestAds || !entitlementLoaded || isPremium) return
    val adView = remember(context) { AdView(context) }
    val adUnitIds = if (BuildConfig.DEBUG) {
        listOf("ca-app-pub-3940256099942544/9214589741")
    } else {
        listOf(
            "ca-app-pub-2409245129826558/9007987164",
            "ca-app-pub-2409245129826558/2449804321",
        )
    }

    LaunchedEffect(adView, adUnitIds, adsInitialized, canRequestAds, entitlementLoaded, isPremium) {
        if (!isPreview && canRequestAds && adsInitialized) {
            val density = context.resources.displayMetrics.density
            val widthDp = (context.resources.displayMetrics.widthPixels / density).toInt()
            val size = AdSize.getLargeAnchoredAdaptiveBannerAdSize(context, widthDp)

            fun loadNextUnit(index: Int) {
                if (index >= adUnitIds.size) return
                val unitId = adUnitIds[index]
                adView.loadAd(
                    BannerAdRequest.Builder(unitId, size).build(),
                    object : AdLoadCallback<BannerAd> {
                        override fun onAdLoaded(ad: BannerAd) = Unit
                        override fun onAdFailedToLoad(adError: LoadAdError) {
                            // Try the second configured banner unit if the primary does not fill.
                            loadNextUnit(index + 1)
                        }
                    },
                )
            }
            loadNextUnit(0)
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
