package com.parichayam.cafe.payment

import android.app.Activity
import com.parichayam.cafe.data.model.OnlinePayment
import com.parichayam.cafe.data.model.RestaurantInfo
import com.razorpay.Checkout
import com.razorpay.PaymentData
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject

sealed interface PaymentOutcome {
    data class Success(val paymentId: String, val razorpayOrderId: String, val signature: String) : PaymentOutcome
    data class Failure(val code: Int, val message: String) : PaymentOutcome
}

/**
 * Opens Razorpay Checkout (UPI, Google Pay, PhonePe, cards, net banking) and waits for the result
 * that MainActivity forwards. A Success here is NOT proof of payment: the server verifies the signature.
 */
object PaymentManager {
    private var pending: CompletableDeferred<PaymentOutcome>? = null

    suspend fun pay(activity: Activity, payment: OnlinePayment, orderNumber: String, phone: String, email: String?): PaymentOutcome {
        pending?.cancel()
        val deferred = CompletableDeferred<PaymentOutcome>()
        pending = deferred
        try {
            val checkout = Checkout().apply { setKeyID(payment.keyId) }
            val options = JSONObject().apply {
                put("name", RestaurantInfo.NAME)
                put("description", "Order $orderNumber")
                put("order_id", payment.razorpayOrderId)
                put("currency", "INR")
                put("amount", payment.amountPaise)
                put("theme", JSONObject().put("color", "#0F3D2A"))
                put("prefill", JSONObject().apply {
                    put("contact", "+91$phone")
                    if (!email.isNullOrBlank()) put("email", email)
                })
                put("retry", JSONObject().put("enabled", true).put("max_count", 2))
            }
            checkout.open(activity, options)
        } catch (e: Exception) {
            deferred.complete(PaymentOutcome.Failure(-1, e.message ?: "Couldn't open the payment screen"))
        }
        return deferred.await()
    }

    fun onSuccess(paymentId: String?, data: PaymentData?) {
        pending?.complete(
            PaymentOutcome.Success(paymentId ?: data?.paymentId.orEmpty(), data?.orderId.orEmpty(), data?.signature.orEmpty())
        )
        pending = null
    }

    fun onError(code: Int, description: String?) {
        val message = when (code) {
            Checkout.PAYMENT_CANCELED -> "Payment cancelled"
            Checkout.NETWORK_ERROR -> "Network error during payment"
            else -> parseDescription(description)
        }
        pending?.complete(PaymentOutcome.Failure(code, message))
        pending = null
    }

    private fun parseDescription(raw: String?): String = runCatching {
        JSONObject(raw ?: "").getJSONObject("error").getString("description")
    }.getOrNull() ?: "Payment failed"
}
