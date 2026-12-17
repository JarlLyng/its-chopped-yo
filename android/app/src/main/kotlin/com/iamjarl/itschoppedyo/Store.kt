package com.iamjarl.itschoppedyo

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * The one purchase in the app: Pro, a one-time in-app product that is never consumed (the owner,
 * 2026-12-04: free download, Pro paid for once, no subscription), through Google Play Billing. The
 * same product ID and the same states as Store.swift on iOS. Google Play keeps the purchase in the
 * user's Google account; the app sends nothing anywhere about it and has no server, so it trusts
 * what Google Play's own app on the phone answers.
 *
 * Release builds always ask Google Play, those for Play internal testing too, so a tester buys Pro
 * as a license tester like anyone else and never gets it for free. Debug builds open Pro without a
 * purchase (AppModel.proUnlocked), since an emulator usually has no Google account to buy with.
 */
class Store(context: Context, private val scope: CoroutineScope) : PurchasesUpdatedListener {
    companion object {
        /** The product's ID in Play Console, the same as on the App Store. Permanent once made there. */
        const val PRO_ID = "com.iamjarl.itschoppedyo.pro"
        private const val OWNED_KEY = "ownsPro"
        private const val UNREACHABLE = "Couldn't reach Google Play. Check the connection and try again."
    }

    /** What the Pro sheet's bottom line says. */
    sealed interface Status {
        data object Idle : Status
        data object Loading : Status
        data object Buying : Status
        data object Restoring : Status
        /** A payment that is not through yet (cash at a shop, for one): Pro opens when it is. */
        data object Pending : Status
        data class Failed(val message: String) : Status
    }

    private val prefs = context.getSharedPreferences("store", Context.MODE_PRIVATE)

    /**
     * Whether this Google account owns Pro. Starts from the last answer, so Pro is open at once on a
     * phone that bought it, and Google Play settles it just after launch and each time the app
     * comes back to the front.
     */
    var ownsPro by mutableStateOf(prefs.getBoolean(OWNED_KEY, false))
        private set
    /** The price as Google Play shows it, such as "$4.99" or "39,00 kr.", once it has answered. */
    var price by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf<Status>(Status.Idle)
        private set
    /** Whether the product came back, so the buy key can be used. */
    var hasProduct by mutableStateOf(false)
        private set

    private var product: ProductDetails? = null
    private val connecting = Mutex()
    private val loading = Mutex()
    /**
     * Counts every purchase Google Play has told us about, so a slow look at the owned purchases
     * that started before a purchase cannot overwrite what that purchase said. Read and changed on
     * the main thread only.
     */
    private var changes = 0

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    init {
        scope.launch {
            refresh()
            loadProduct()
        }
    }

    private fun setOwns(owns: Boolean) {
        ownsPro = owns
        prefs.edit().putBoolean(OWNED_KEY, owns).apply()
    }

    /** Connects to Google Play's billing service, once; false when it cannot be reached. */
    private suspend fun connect(): Boolean = connecting.withLock {
        if (client.isReady) return@withLock true
        withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (cont.isActive) cont.resume(result.responseCode == BillingResponseCode.OK)
                    }

                    // The client reconnects by itself (enableAutoServiceReconnection).
                    override fun onBillingServiceDisconnected() {}
                })
            }
        } ?: false
    }

    /**
     * Asks Google Play for the product and its price. Called at launch and again each time the Pro
     * sheet opens, so a phone that was offline at launch gets the price once it is back online.
     * Calls that overlap wait for the same answer.
     */
    suspend fun loadProduct() {
        if (product != null) return
        loading.withLock {
            if (product != null) return
            if (status == Status.Idle || status is Status.Failed) status = Status.Loading
            val answer = fetchProduct()
            if (status == Status.Loading) status = answer
        }
    }

    private suspend fun fetchProduct(): Status {
        if (!connect()) return Status.Failed(UNREACHABLE)
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRO_ID).setProductType(ProductType.INAPP).build(),
            ),
        ).build()
        val result = client.queryProductDetails(params)
        if (result.billingResult.responseCode != BillingResponseCode.OK) return Status.Failed(UNREACHABLE)
        val details = result.productDetailsList?.firstOrNull { it.productId == PRO_ID }
            ?: return Status.Failed("Pro isn't available right now. Try again later.")
        product = details
        price = offer(details)?.formattedPrice
        hasProduct = true
        return Status.Idle
    }

    /** The one way to buy Pro: its first one-time offer. */
    private fun offer(details: ProductDetails): ProductDetails.OneTimePurchaseOfferDetails? =
        details.oneTimePurchaseOfferDetailsList?.firstOrNull() ?: details.oneTimePurchaseOfferDetails

    /** Buys Pro. Google Play shows its own sheet over the activity; the answer comes to onPurchasesUpdated. */
    fun buy(activity: Activity) {
        scope.launch {
            if (product == null) loadProduct()
            val details = product ?: return@launch
            if (!connect()) {
                status = Status.Failed(UNREACHABLE)
                return@launch
            }
            status = Status.Buying
            val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
            offer(details)?.offerToken?.takeIf { it.isNotEmpty() }?.let { item.setOfferToken(it) }
            val result = client.launchBillingFlow(
                activity,
                BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item.build())).build(),
            )
            when (result.responseCode) {
                BillingResponseCode.OK -> Unit
                BillingResponseCode.USER_CANCELED -> status = Status.Idle
                BillingResponseCode.ITEM_ALREADY_OWNED -> alreadyOwned()
                else -> status = Status.Failed("The purchase didn't go through. Try again.")
            }
        }
    }

    /** Google Play's answer to a purchase: this app's own, or one that finished while it was open. */
    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        scope.launch {
            when (result.responseCode) {
                BillingResponseCode.OK -> {
                    changes += 1
                    take(purchases.orEmpty())
                }
                BillingResponseCode.USER_CANCELED -> if (status == Status.Buying) status = Status.Idle
                BillingResponseCode.ITEM_ALREADY_OWNED -> alreadyOwned()
                else -> if (status == Status.Buying) status = Status.Failed("The purchase didn't go through. Try again.")
            }
        }
    }

    private suspend fun alreadyOwned() {
        val answered = refresh()
        status = when {
            !answered -> Status.Failed(UNREACHABLE)
            ownsPro -> Status.Idle
            else -> Status.Failed("The purchase didn't go through. Try again.")
        }
    }

    /** Restore purchase: asks Google Play which products this Google account owns. */
    fun restore() {
        scope.launch {
            status = Status.Restoring
            val answered = refresh()
            status = when {
                !answered -> Status.Failed(UNREACHABLE)
                ownsPro -> Status.Idle
                else -> Status.Failed("No Pro purchase found for this Google account.")
            }
        }
    }

    /** Asks again in the background, when the app comes back to the front. */
    fun refreshNow() {
        scope.launch { refresh() }
    }

    /**
     * Asks Google Play which products this account owns now: a refunded purchase is gone from the
     * answer. False when Google Play did not answer, and then nothing changes.
     */
    private suspend fun refresh(): Boolean {
        val start = changes
        if (!connect()) return false
        val result = client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build(),
        )
        if (result.billingResult.responseCode != BillingResponseCode.OK) return false
        // Something newer arrived while this looked: that answer stands, and this one is dropped.
        if (changes != start) return true
        take(result.purchasesList)
        return true
    }

    /** Opens or closes Pro from Google Play's purchases, and acknowledges a new one. */
    private suspend fun take(purchases: List<Purchase>) {
        val answer = ProOwnership.read(
            purchases.map {
                ProOwnership.Seen(
                    products = it.products,
                    purchased = it.purchaseState == Purchase.PurchaseState.PURCHASED,
                    pending = it.purchaseState == Purchase.PurchaseState.PENDING,
                    acknowledged = it.isAcknowledged,
                    token = it.purchaseToken,
                )
            },
            PRO_ID,
        )
        setOwns(answer.owns)
        when {
            answer.owns -> if (status == Status.Buying || status == Status.Pending) status = Status.Idle
            answer.pending -> if (status == Status.Buying || status == Status.Idle) status = Status.Pending
            status == Status.Pending -> status = Status.Idle
        }
        // Google Play refunds a purchase that is not acknowledged within three days. One that fails
        // here is still unacknowledged at the next look, and is tried again then.
        for (token in answer.toAcknowledge) {
            client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build())
        }
    }

    fun close() {
        client.endConnection()
    }
}

/** What Google Play's purchases mean for Pro, apart from the billing library so it can be tested. */
object ProOwnership {
    /** One purchase as Google Play reports it. */
    data class Seen(
        val products: List<String>,
        val purchased: Boolean,
        val pending: Boolean,
        val acknowledged: Boolean,
        val token: String,
    )

    data class Answer(val owns: Boolean, val pending: Boolean, val toAcknowledge: List<String>)

    /**
     * Pro is owned when a purchase that includes it is purchased; a pending one opens nothing yet.
     * Purchased ones that are not acknowledged must be.
     */
    fun read(purchases: List<Seen>, productId: String): Answer {
        val pro = purchases.filter { productId in it.products }
        val bought = pro.filter { it.purchased }
        return Answer(
            owns = bought.isNotEmpty(),
            pending = pro.any { it.pending },
            toAcknowledge = bought.filter { !it.acknowledged }.map { it.token },
        )
    }
}
