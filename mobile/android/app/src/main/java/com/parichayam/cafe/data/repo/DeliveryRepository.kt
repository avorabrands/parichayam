package com.parichayam.cafe.data.repo

import com.google.firebase.firestore.Query
import com.parichayam.cafe.data.model.Order
import com.parichayam.cafe.data.model.OrderStatus
import com.parichayam.cafe.data.remote.Backend
import com.parichayam.cafe.data.remote.toOrder
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import java.util.Calendar

/** A person the admin has added as a delivery partner. */
data class DeliveryPartner(val uid: String, val name: String, val phone: String, val since: Long)

/** Orders as seen by a delivery partner. Firestore rules only return what they are allowed to see. */
class DeliveryRepository {
    private val orders get() = Backend.db.collection("orders")

    private fun listen(q: Query): Flow<List<Order>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = q.addSnapshotListener { s, e ->
            if (e != null) { close(e); return@addSnapshotListener }
            trySend(s?.documents?.mapNotNull { it.toOrder() }?.sortedBy { it.createdAt } ?: emptyList())
        }
        awaitClose { reg.remove() }
    }

    fun mine(uid: String) = listen(orders.whereEqualTo("riderUid", uid)
        .whereIn("status", listOf(OrderStatus.CONFIRMED.name, OrderStatus.PREPARING.name, OrderStatus.OUT_FOR_DELIVERY.name)))

    fun available() = listen(orders.whereEqualTo("type", "DELIVERY").whereEqualTo("riderUid", null)
        .whereIn("status", listOf(OrderStatus.CONFIRMED.name, OrderStatus.PREPARING.name)))

    fun deliveredToday(uid: String): Flow<List<Order>> {
        val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.time
        return listen(orders.whereEqualTo("riderUid", uid).whereEqualTo("status", OrderStatus.COMPLETED.name)
            .whereGreaterThanOrEqualTo("completedAt", start).orderBy("completedAt", Query.Direction.DESCENDING))
    }

    fun order(id: String) = OrderRepository().order(id)

    suspend fun action(orderId: String, action: String) { Backend.call("riderAction", mapOf("orderId" to orderId, "action" to action)) }
}
