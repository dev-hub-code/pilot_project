package com.sealease.app.payments

import android.app.Activity
import com.razorpay.Checkout
import com.razorpay.PaymentData
import com.sealease.app.data.CheckoutInstructions
import com.sealease.app.data.VerifyCheckoutRequest
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import org.json.JSONObject

/** How the gateway's checkout ended. */
sealed interface CheckoutOutcome {
    /** The investor paid: the gateway's signed result, still to be checked by the backend. */
    data class Paid(val paymentId: String, val result: VerifyCheckoutRequest) : CheckoutOutcome

    data class Failed(val paymentId: String, val message: String, val cancelled: Boolean) : CheckoutOutcome
}

/**
 * Razorpay's checkout (UPI, net banking or card), the same as the website's. The SDK reports to the activity that
 * opened it (MainActivity), which hands the outcome here; the order screen collects it and sends a successful one to
 * the backend, which checks the signature with the gateway before it confirms the order. If the app is closed before
 * then, the gateway's webhook confirms the order anyway.
 */
object GatewayCheckout {

    /** Buffered, so an outcome that arrives while the order screen is being recreated is not lost. */
    private val outcomes = Channel<CheckoutOutcome>(Channel.BUFFERED)

    /** The backend's payment the open checkout is for: the SDK's callbacks do not carry it. */
    @Volatile
    private var openFor: String? = null

    val results: Flow<CheckoutOutcome> = outcomes.receiveAsFlow()

    fun preload(activity: Activity) = Checkout.preload(activity.applicationContext)

    fun open(activity: Activity, paymentId: String, checkout: CheckoutInstructions) {
        val options = JSONObject()
            .put("name", checkout.merchantName)
            .put("description", checkout.description)
            .put("order_id", checkout.orderId)
            .put("amount", checkout.amountPaise)
            .put("currency", checkout.currency)
            .put("prefill", JSONObject().apply {
                checkout.prefillName?.let { put("name", it) }
                checkout.prefillEmail?.let { put("email", it) }
            })
            // As on the website: no wallets, EMI or pay-later for an investment.
            .put("method", JSONObject().put("upi", true).put("netbanking", true).put("card", true)
                .put("wallet", false).put("emi", false).put("paylater", false))
        openFor = paymentId
        Checkout().apply { setKeyID(checkout.keyId) }.open(activity, options)
    }

    fun onSuccess(data: PaymentData?) {
        val paymentId = openFor ?: return
        openFor = null
        val orderId = data?.orderId
        val gatewayPaymentId = data?.paymentId
        val signature = data?.signature
        outcomes.trySend(
            if (orderId != null && gatewayPaymentId != null && signature != null) {
                CheckoutOutcome.Paid(paymentId, VerifyCheckoutRequest(orderId, gatewayPaymentId, signature))
            } else {
                CheckoutOutcome.Failed(paymentId, "We could not read the payment's result. If money left your account, " +
                    "your order is confirmed automatically within a few minutes.", cancelled = false)
            },
        )
    }

    fun onError(code: Int, response: String?) {
        val paymentId = openFor ?: return
        openFor = null
        val cancelled = code == Checkout.PAYMENT_CANCELED
        val message = when {
            cancelled -> "Payment cancelled. You can try again."
            code == Checkout.NETWORK_ERROR -> "The payment could not reach the bank. Check your connection and try again."
            else -> describe(response) ?: "The payment did not go through. You can try again."
        }
        outcomes.trySend(CheckoutOutcome.Failed(paymentId, message, cancelled))
    }

    /** The gateway's own description of a failure: {"error": {"description": "…"}}. */
    private fun describe(response: String?): String? = runCatching {
        JSONObject(response.orEmpty()).getJSONObject("error").optString("description").takeIf { it.isNotBlank() }
    }.getOrNull()
}
