package online.draran.billing.ui

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Google Play subscription state. Product IDs must be created with these exact IDs in Play Console.
 * The app only treats a PURCHASED Play Billing record as premium; pending purchases never remove ads.
 */
object FreeBillsSubscriptionManager {
    const val MONTHLY_ID = "freebills_monthly_69"
    const val QUARTERLY_ID = "freebills_quarterly_199"
    const val YEARLY_ID = "freebills_yearly_599"

    data class Plan(val productId: String, val title: String, val fallbackPrice: String, val duration: String)

    val plans = listOf(
        Plan(MONTHLY_ID, "Monthly", "₹69", "1 month"),
        Plan(QUARTERLY_ID, "Quarterly", "₹199", "3 months"),
        Plan(YEARLY_ID, "Yearly", "₹599", "12 months"),
    )

    private val _isPremium = MutableStateFlow(false)
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()

    private val _entitlementLoaded = MutableStateFlow(false)
    val entitlementLoaded: StateFlow<Boolean> = _entitlementLoaded.asStateFlow()

    private val _products = MutableStateFlow<List<ProductDetails>>(emptyList())
    val products: StateFlow<List<ProductDetails>> = _products.asStateFlow()

    private val _message = MutableStateFlow("Connecting to Google Play…")
    val message: StateFlow<String> = _message.asStateFlow()

    @Volatile private var billingClient: BillingClient? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var entitlementRetryCount = 0
    private val retryDelaysMs = longArrayOf(1_500L, 3_000L, 6_000L, 10_000L)

    fun initialize(context: Context) {
        if (billingClient != null) return
        val client = BillingClient.newBuilder(context.applicationContext)
            .enableAutoServiceReconnection()
            .setListener { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    if (purchases.isNullOrEmpty()) refresh() else processPurchases(purchases)
                } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
                    _message.value = result.debugMessage.ifBlank { "Purchase could not be completed." }
                }
            }
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
            )
            .build()
        billingClient = client
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _message.value = "Choose a plan to remove ads."
                    refresh()
                } else {
                    _message.value = "Google Play Billing is unavailable. Please try again."
                    scheduleEntitlementRetry()
                }
            }

            override fun onBillingServiceDisconnected() {
                _message.value = "Google Play disconnected. Reconnecting…"
                scheduleEntitlementRetry()
            }
        })
    }

    fun refresh() {
        val client = billingClient ?: return
        if (!client.isReady) return
        val products = plans.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it.productId)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(products).build()
        client.queryProductDetailsAsync(params) { result, detailsResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val details = detailsResult.productDetailsList
                _products.value = details
                _message.value = if (details.isEmpty()) {
                    "Subscription products are not available in Google Play yet."
                } else {
                    "Select a plan. All plans include the same ad-free features."
                }
            } else {
                _message.value = result.debugMessage
            }
        }
        val query = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        client.queryPurchasesAsync(query) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                entitlementRetryCount = 0
                processPurchases(purchases)
                _entitlementLoaded.value = true
            } else {
                _message.value = result.debugMessage.ifBlank { "Could not verify subscription status. Retrying…" }
                scheduleEntitlementRetry()
            }
        }
    }

    private fun scheduleEntitlementRetry() {
        if (_entitlementLoaded.value || entitlementRetryCount >= retryDelaysMs.size) return
        val delayMs = retryDelaysMs[entitlementRetryCount++]
        mainHandler.postDelayed({
            val client = billingClient ?: return@postDelayed
            if (client.isReady) {
                refresh()
            } else {
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) refresh()
                        else scheduleEntitlementRetry()
                    }
                    override fun onBillingServiceDisconnected() {
                        scheduleEntitlementRetry()
                    }
                })
            }
        }, delayMs)
    }

    fun purchase(activity: Activity, productId: String) {
        val client = billingClient
        if (client == null || !client.isReady) {
            _message.value = "Google Play is still connecting. Try again in a moment."
            initialize(activity)
            return
        }
        val details = _products.value.firstOrNull { it.productId == productId }
        if (details == null) {
            _message.value = "This plan is not available yet. Check its Play Console product setup."
            refresh()
            return
        }
        val offer = details.subscriptionOfferDetails?.firstOrNull()
        if (offer == null) {
            _message.value = "No subscription offer is configured for this plan in Google Play."
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(offer.offerToken)
            .build()
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK &&
            result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED
        ) {
            _message.value = result.debugMessage
        }
    }

    private fun processPurchases(purchases: List<Purchase>) {
        val owned = purchases.filter {
            it.purchaseState == Purchase.PurchaseState.PURCHASED &&
                it.products.any { product -> plans.any { plan -> plan.productId == product } }
        }
        _isPremium.value = owned.isNotEmpty()
        if (owned.isNotEmpty()) {
            // Stop the preloader immediately when a paid entitlement is detected.
            FreeBillsInterstitialAds.stop()
            _message.value = "Premium active. Ads are disabled."
        } else {
            _message.value = "No active ad-free subscription."
        }

        owned.filterNot { it.isAcknowledged }.forEach { purchase ->
            acknowledgePurchase(purchase)
        }
    }

    private fun acknowledgePurchase(purchase: Purchase, attempt: Int = 0) {
        val client = billingClient
        if (client == null || !client.isReady) {
            if (attempt < retryDelaysMs.size) {
                mainHandler.postDelayed(
                    { acknowledgePurchase(purchase, attempt + 1) },
                    retryDelaysMs[attempt],
                )
            } else {
                _message.value = "Purchase received; Google Play acknowledgement is still pending."
            }
            return
        }
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        client.acknowledgePurchase(params) { result ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                _isPremium.value = true
                _message.value = "Subscription active. Ads are disabled."
            } else if (attempt < retryDelaysMs.size) {
                mainHandler.postDelayed(
                    { acknowledgePurchase(purchase, attempt + 1) },
                    retryDelaysMs[attempt],
                )
            } else {
                _message.value = "Purchase received; Google Play acknowledgement is pending. Please reopen the app later."
            }
        }
    }

}
