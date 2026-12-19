package com.parichayam.cafe.data.repo

import android.net.Uri
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.StorageMetadata
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.remote.Backend
import com.parichayam.cafe.data.remote.toCoupon
import com.parichayam.cafe.data.remote.toFirestore
import com.parichayam.cafe.data.remote.toMap
import com.parichayam.cafe.data.remote.toOrder
import com.parichayam.cafe.data.remote.toReservation
import com.parichayam.cafe.data.remote.toSalesReport
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import java.util.Calendar
import java.util.Date

data class Customer(val uid: String, val name: String, val phone: String, val email: String, val createdAt: Long, val photoUrl: String = "") {
    fun asProfile() = com.parichayam.cafe.data.model.UserProfile(uid, name, phone, email, null, createdAt, photoUrl)
}

/**
 * Staff/admin operations. Firestore security rules and Cloud Functions enforce the role check;
 * these calls fail for ordinary customers even if someone reaches the screens.
 */
data class Review(
    val orderId: String, val rating: Int, val comment: String, val createdAt: Long,
    val customerName: String, val orderNumber: String?,
)

class AdminRepository {
    fun partners(): Flow<List<DeliveryPartner>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("users").whereEqualTo("role", "delivery").addSnapshotListener { s, e ->
            if (e != null) { close(e); return@addSnapshotListener }
            trySend(s?.documents?.map {
                DeliveryPartner(it.id, it.getString("name").orEmpty(), it.getString("phone10") ?: it.getString("phone").orEmpty().removePrefix("+91"),
                    it.getTimestamp("partnerSince")?.toDate()?.time ?: 0L)
            }?.sortedBy { it.name.lowercase() } ?: emptyList())
        }
        awaitClose { reg.remove() }
    }

    /** Everyone with the admin role (same shape as a partner: uid, name, phone, since). */
    fun admins(): Flow<List<DeliveryPartner>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("users").whereEqualTo("role", "admin").addSnapshotListener { s, e ->
            if (e != null) { close(e); return@addSnapshotListener }
            trySend(s?.documents?.map {
                DeliveryPartner(it.id, it.getString("name").orEmpty(), it.getString("phone10") ?: it.getString("phone").orEmpty().removePrefix("+91"),
                    it.getTimestamp("adminSince")?.toDate()?.time ?: 0L)
            }?.sortedBy { it.name.lowercase() } ?: emptyList())
        }
        awaitClose { reg.remove() }
    }
    suspend fun addAdmin(name: String, phone: String) { Backend.call("manageAdmin", mapOf("action" to "add", "name" to name, "phone" to phone)) }
    suspend fun removeAdmin(uid: String) { Backend.call("manageAdmin", mapOf("action" to "remove", "uid" to uid)) }

    suspend fun addPartner(name: String, phone: String) { Backend.call("manageDeliveryPartner", mapOf("action" to "add", "name" to name, "phone" to phone)) }
    suspend fun removePartner(uid: String) { Backend.call("manageDeliveryPartner", mapOf("action" to "remove", "uid" to uid)) }
    suspend fun assignRider(orderId: String, riderUid: String?) { Backend.call("assignRider", mapOf("orderId" to orderId, "riderUid" to (riderUid ?: ""))) }

    fun reviews(): Flow<List<Review>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("reviews").orderBy("createdAt", Query.Direction.DESCENDING).limit(200)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                trySend(s?.documents?.map {
                    Review(
                        orderId = it.id, rating = (it.getLong("rating") ?: 0L).toInt(), comment = it.getString("comment").orEmpty(),
                        createdAt = it.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                        customerName = it.getString("customerName").orEmpty(),
                        orderNumber = it.get("orderNumber")?.toString(),
                    )
                } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }


    /** Orders since the start of the current month (enough for the dashboard and queue). */
    fun recentOrders(): Flow<List<Order>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val since = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
            add(Calendar.DAY_OF_MONTH, -1)
        }.time
        val reg = Backend.db.collection("orders").whereGreaterThanOrEqualTo("createdAt", Timestamp(since))
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(1000)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                trySend(s?.documents?.mapNotNull { it.toOrder() } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    fun customerOrders(uid: String): Flow<List<Order>> = OrderRepository().myOrders(uid)

    suspend fun setStatus(orderId: String, status: OrderStatus, note: String = "") {
        Backend.call("updateOrderStatus", mapOf("orderId" to orderId, "status" to status.name, "note" to note))
    }

    /** Cancels and, for paid online orders, starts a Razorpay refund on the server. */
    suspend fun cancel(orderId: String, reason: String, refund: Boolean) {
        Backend.call("staffCancelOrder", mapOf("orderId" to orderId, "reason" to reason, "refund" to refund))
    }

    suspend fun saveMenuItem(item: MenuItem, isNew: Boolean) {
        val col = Backend.db.collection("menu_items")
        val data = item.toFirestore() + ("updatedAt" to FieldValue.serverTimestamp())
        if (isNew) {
            val ref = col.document(item.id)
            if (ref.get().await().exists()) error("An item with this ID already exists.")
            ref.set(data).await()
        } else col.document(item.id).set(data, SetOptions.merge()).await()
    }

    suspend fun setAvailable(id: String, available: Boolean) {
        Backend.db.collection("menu_items").document(id).update(mapOf("available" to available, "updatedAt" to FieldValue.serverTimestamp())).await()
    }

    suspend fun deleteMenuItem(id: String) { Backend.db.collection("menu_items").document(id).delete().await() }

    suspend fun uploadPhoto(itemId: String, uri: Uri): String {
        val ref = Backend.storage.reference.child("menu/$itemId-${System.currentTimeMillis()}.jpg")
        ref.putFile(uri, StorageMetadata.Builder().setContentType("image/jpeg").build()).await()
        return ref.downloadUrl.await().toString()
    }

    /** Home-screen offer banners for the app and website (app_settings/home). An empty list brings back the built-in ones. */
    suspend fun saveBanners(list: List<com.parichayam.cafe.data.model.Banner>) {
        Backend.db.collection("app_settings").document("home").set(mapOf(
            "banners" to list.map { mapOf("title" to it.title, "subtitle" to it.subtitle, "image" to it.image, "action" to it.action) },
            "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
    }

    suspend fun saveDelivery(settings: DeliverySettings) {
        Backend.db.collection("app_settings").document("delivery").set(settings.toMap() + ("updatedAt" to FieldValue.serverTimestamp())).await()
    }

    fun coupons(): Flow<List<Coupon>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("coupons").addSnapshotListener { s, e ->
            if (e != null) { close(e); return@addSnapshotListener }
            trySend(s?.documents?.mapNotNull { it.toCoupon() }?.sortedBy { it.code } ?: emptyList())
        }
        awaitClose { reg.remove() }
    }

    suspend fun saveCoupon(c: Coupon) {
        Backend.db.collection("coupons").document(c.code).set(mapOf(
            "type" to c.type.name, "value" to c.value, "minOrder" to c.minOrder, "maxDiscount" to c.maxDiscount,
            "expiresAt" to c.expiresAt?.let { Timestamp(Date(it)) }, "active" to c.active, "public" to c.public,
            "description" to c.description, "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
    }

    suspend fun deleteCoupon(code: String) { Backend.db.collection("coupons").document(code).delete().await() }

    fun reservations(): Flow<List<Reservation>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("reservations").orderBy("createdAt", Query.Direction.DESCENDING).limit(200)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                trySend(s?.documents?.mapNotNull { it.toReservation() } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    suspend fun setReservationStatus(id: String, status: BookingStatus, note: String) {
        Backend.call("updateReservation", mapOf("id" to id, "status" to status.name, "note" to note))
    }

    fun customers(): Flow<List<Customer>> = if (!Backend.ready) flowOf(emptyList()) else callbackFlow {
        val reg = Backend.db.collection("users").orderBy("createdAt", Query.Direction.DESCENDING).limit(300)
            .addSnapshotListener { s, e ->
                if (e != null) { close(e); return@addSnapshotListener }
                trySend(s?.documents?.map {
                    Customer(it.id, it.getString("name").orEmpty(), it.getString("phone").orEmpty().ifBlank { it.getString("mobile").orEmpty() },
                        it.getString("email").orEmpty(), it.getTimestamp("createdAt")?.toDate()?.time ?: 0L, it.getString("photoUrl").orEmpty())
                } ?: emptyList())
            }
        awaitClose { reg.remove() }
    }

    suspend fun report(fromMs: Long, toMs: Long): SalesReport =
        Backend.call("getSalesReport", mapOf("from" to fromMs, "to" to toMs)).toSalesReport()
}
