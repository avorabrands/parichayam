package com.parichayam.cafe.data.repo

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.remote.Backend
import com.parichayam.cafe.data.remote.toAddress
import com.parichayam.cafe.data.remote.toCoupon
import com.parichayam.cafe.data.remote.toMap
import com.parichayam.cafe.data.remote.toOrder
import com.parichayam.cafe.data.remote.toPlacedOrder
import com.parichayam.cafe.data.remote.toQuote
import com.parichayam.cafe.data.remote.toReservation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/** Everything the checkout sends. Prices are never sent: the server reads them from the menu. */
data class CheckoutRequest(
    val lines: List<CartLine>,
    val type: OrderType,
    val couponCode: String,
    val instructions: String,
    val customerName: String,
    val phone: String,
    val address: Address?,
    val pickupTime: String?,
    val paymentMethod: PaymentMethod,
    /** Same key for retries of one checkout, so a double tap can't create two orders. */
    val idempotencyKey: String,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "items" to lines.map { mapOf("id" to it.itemId, "qty" to it.qty, "note" to it.note) },
        "orderType" to type.name,
        "couponCode" to couponCode.ifBlank { null },
        "instructions" to instructions,
        "customerName" to customerName,
        "phone" to phone,
        "address" to address?.toMap(),
        "pickupTime" to pickupTime,
        "paymentMethod" to paymentMethod.name,
        "idempotencyKey" to idempotencyKey,
    )
}

class OrderRepository {
    suspend fun quote(lines: List<CartLine>, type: OrderType, coupon: String, address: Address?): Quote =
        Backend.call("quoteOrder", mapOf(
            "items" to lines.map { mapOf("id" to it.itemId, "qty" to it.qty) },
            "orderType" to type.name,
            "couponCode" to coupon.ifBlank { null },
            "address" to address?.toMap(),
        )).toQuote()

    suspend fun place(request: CheckoutRequest): PlacedOrder = Backend.call("placeOrder", request.toMap()).toPlacedOrder()

    /** Server checks the Razorpay signature; the app never marks an order paid on its own. */
    suspend fun verifyPayment(orderId: String, razorpayOrderId: String, paymentId: String, signature: String) {
        Backend.call("verifyPayment", mapOf(
            "orderId" to orderId, "razorpayOrderId" to razorpayOrderId,
            "razorpayPaymentId" to paymentId, "razorpaySignature" to signature,
        ))
    }

    suspend fun reportPaymentFailure(orderId: String, reason: String) {
        runCatching { Backend.call("reportPaymentFailure", mapOf("orderId" to orderId, "reason" to reason.take(200))) }
    }

    suspend fun retryPayment(orderId: String): OnlinePayment? =
        Backend.call("retryPayment", mapOf("orderId" to orderId)).toPlacedOrder().payment

    suspend fun cancel(orderId: String, reason: String) {
        Backend.call("cancelOrder", mapOf("orderId" to orderId, "reason" to reason))
    }

    fun myOrders(uid: String): Flow<List<Order>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("orders").whereEqualTo("userId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                trySend(s?.documents?.mapNotNull { it.toOrder() }?.filter { it.status != OrderStatus.AWAITING_PAYMENT || it.paymentStatus == PaymentStatus.FAILED } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    fun order(orderId: String): Flow<Order?> = if (!Backend.ready) flowOf(null) else callbackFlow {
        val reg = Backend.db.collection("orders").document(orderId).addSnapshotListener { s, e ->
            if (e != null) { close(e); return@addSnapshotListener }
            trySend(s?.toOrder())
        }
        awaitClose { reg.remove() }
    }

    suspend fun rate(order: Order, rating: Int, comment: String) {
        Backend.db.collection("reviews").document(order.id).set(mapOf(
            "orderId" to order.id, "userId" to order.userId, "rating" to rating.coerceIn(1, 5),
            "comment" to comment.trim().take(500), "items" to order.lines.map { it.itemId },
            "createdAt" to FieldValue.serverTimestamp(),
        )).await()
    }
}

class UserRepository {
    private fun addresses(uid: String) = Backend.db.collection("users").document(uid).collection("addresses")

    fun addressesFlow(uid: String): Flow<List<Address>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = addresses(uid).addSnapshotListener { s, e ->
            if (e != null) { close(e); return@addSnapshotListener }
            trySend(s?.documents?.mapNotNull { d -> d.data?.toAddress(d.id) } ?: emptyList())
        }
        awaitClose { reg.remove() }
    }

    suspend fun saveAddress(uid: String, address: Address): String {
        val ref = if (address.id.isBlank()) addresses(uid).document() else addresses(uid).document(address.id)
        ref.set(address.toMap()).await()
        return ref.id
    }

    suspend fun deleteAddress(uid: String, id: String) { addresses(uid).document(id).delete().await() }

    fun notifications(uid: String): Flow<List<AppNotification>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("users").document(uid).collection("notifications")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                trySend(s?.documents?.map {
                    AppNotification(it.id, it.getString("title").orEmpty(), it.getString("body").orEmpty(), it.getString("orderId"),
                        it.getTimestamp("createdAt")?.toDate()?.time ?: 0L, it.getBoolean("read") == true)
                } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    suspend fun markNotificationsRead(uid: String, ids: List<String>) {
        if (ids.isEmpty()) return
        val batch = Backend.db.batch()
        val col = Backend.db.collection("users").document(uid).collection("notifications")
        ids.take(400).forEach { batch.update(col.document(it), "read", true) }
        batch.commit().await()
    }

    fun publicCoupons(): Flow<List<Coupon>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("coupons").whereEqualTo("public", true).whereEqualTo("active", true)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                val now = System.currentTimeMillis()
                trySend(s?.documents?.mapNotNull { it.toCoupon() }
                    ?.filter { it.expiresAt == null || it.expiresAt > now } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }
}

class BookingRepository {
    suspend fun create(uid: String, type: BookingType, date: String, time: String, guests: Int, name: String, phone: String, notes: String) {
        Backend.db.collection("reservations").add(mapOf(
            "userId" to uid, "type" to type.name, "date" to date, "time" to time, "guests" to guests,
            "name" to name.trim(), "phone" to phone, "notes" to notes.trim().take(500),
            "status" to BookingStatus.PENDING.name, "adminNote" to "", "createdAt" to FieldValue.serverTimestamp(),
        )).await()
    }

    fun mine(uid: String): Flow<List<Reservation>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("reservations").whereEqualTo("userId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(30)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                trySend(s?.documents?.mapNotNull { it.toReservation() } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    suspend fun cancel(id: String) {
        Backend.db.collection("reservations").document(id).update("status", BookingStatus.CANCELLED.name).await()
    }
}
