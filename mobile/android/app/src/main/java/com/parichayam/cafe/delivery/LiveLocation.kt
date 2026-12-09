package com.parichayam.cafe.delivery

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.parichayam.cafe.MainActivity
import com.parichayam.cafe.R
import com.parichayam.cafe.data.remote.Backend
import com.parichayam.cafe.notifications.NotificationChannels
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf

/** The delivery person's last shared position for one order. */
data class RiderLocation(val lat: Double, val lng: Double, val heading: Float, val updatedAt: Long)

/** Road route computed on the server (Google Routes API) from the partner's position to the customer. */
data class DeliveryRoute(val points: List<Pair<Double, Double>>, val distanceMeters: Int, val durationSec: Int, val computedAt: Long) {
    /** Minutes left, counting down from when the route was computed. */
    fun minutesLeft(now: Long): Int = maxOf(1, Math.ceil((durationSec - (now - computedAt) / 1000.0) / 60.0).toInt())
}

/** Decodes a Google encoded polyline into lat/lng pairs. */
fun decodePolyline(encoded: String): List<Pair<Double, Double>> {
    val out = ArrayList<Pair<Double, Double>>()
    var i = 0; var lat = 0; var lng = 0
    fun next(): Int {
        var result = 0; var shift = 0; var b: Int
        do { b = encoded[i++].code - 63; result = result or ((b and 0x1f) shl shift); shift += 5 } while (b >= 0x20 && i < encoded.length)
        return if (result and 1 != 0) (result shr 1).inv() else result shr 1
    }
    while (i < encoded.length) { lat += next(); if (i >= encoded.length) break; lng += next(); out += lat / 1e5 to lng / 1e5 }
    return out
}

object LiveLocation {
    private fun doc(orderId: String) = Backend.db.collection("riderLocations").document(orderId)

    /** Live position of the delivery person for an order (null until they start sharing). */
    fun observe(orderId: String): Flow<RiderLocation?> = if (!Backend.ready) flowOf(null) else callbackFlow {
        val reg = doc(orderId).addSnapshotListener { s, e ->
            if (e != null) { trySend(null); return@addSnapshotListener }
            val lat = s?.getDouble("lat"); val lng = s?.getDouble("lng")
            trySend(if (lat == null || lng == null) null else RiderLocation(
                lat, lng, (s.getDouble("heading") ?: 0.0).toFloat(),
                s.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis(),
            ))
        }
        awaitClose { reg.remove() }
    }

    fun route(orderId: String): Flow<DeliveryRoute?> = if (!Backend.ready) flowOf(null) else callbackFlow {
        val reg = Backend.db.collection("deliveryRoutes").document(orderId).addSnapshotListener { s, e ->
            val doc = s
            val poly = if (e == null) doc?.getString("polyline") else null
            trySend(if (doc == null) null else poly?.let {
                DeliveryRoute(runCatching { decodePolyline(it) }.getOrDefault(emptyList()), (doc.getLong("distanceMeters") ?: 0L).toInt(),
                    (doc.getLong("durationSec") ?: 0L).toInt(), doc.getTimestamp("computedAt")?.toDate()?.time ?: System.currentTimeMillis())
            }?.takeIf { it.points.size >= 2 })
        }
        awaitClose { reg.remove() }
    }

    internal fun send(orderId: String, loc: Location, onDenied: () -> Unit) {
        val uid = Backend.auth.currentUser?.uid ?: return
        doc(orderId).set(mapOf(
            "lat" to loc.latitude, "lng" to loc.longitude,
            "heading" to loc.bearing.toDouble(), "accuracy" to loc.accuracy.toDouble(),
            "riderUid" to uid, "updatedAt" to FieldValue.serverTimestamp(),
        )).addOnSuccessListener { LocationShareService.lastSent.value = System.currentTimeMillis() }
            .addOnFailureListener { e -> if ((e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) onDenied() }
    }
}

/**
 * Foreground service that shares the delivery person's location while an order is "Out for delivery".
 * It stops by itself as soon as the order is delivered or cancelled, or when they tap "Stop sharing".
 */
class LocationShareService : Service() {
    companion object {
        private const val EXTRA_ORDER_ID = "orderId"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_TARGET = "target"
        private const val ACTION_STOP = "com.parichayam.cafe.action.STOP_SHARING"
        private const val NOTIFICATION_ID = 7001

        /** Order currently being shared from this phone, if any. */
        val activeOrderId = MutableStateFlow<String?>(null)
        val lastSent = MutableStateFlow<Long?>(null)

        fun hasPermission(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** [target] is where tapping the ongoing notification goes: "delivery" for partners, "admin" for staff. */
        fun start(context: Context, orderId: String, number: String, target: String = "admin") {
            ContextCompat.startForegroundService(context, Intent(context, LocationShareService::class.java)
                .putExtra(EXTRA_ORDER_ID, orderId).putExtra(EXTRA_NUMBER, number).putExtra(EXTRA_TARGET, target))
        }

        fun stop(context: Context) { context.stopService(Intent(context, LocationShareService::class.java)) }
    }

    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var orderId: String? = null
    private var orderWatch: ListenerRegistration? = null
    private var updating = false

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val id = orderId ?: return
            result.lastLocation?.let { LiveLocation.send(id, it) { stopSelf() } }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val id = intent?.getStringExtra(EXTRA_ORDER_ID)
        if (id == null || !hasPermission(this)) { stopSelf(); return START_NOT_STICKY }
        val number = intent.getStringExtra(EXTRA_NUMBER).orEmpty()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(id, number, intent.getStringExtra(EXTRA_TARGET) ?: "admin"),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
        } catch (e: Exception) {
            stopSelf(); return START_NOT_STICKY
        }
        if (id != orderId) {
            orderWatch?.remove()
            orderId = id
            activeOrderId.value = id
            lastSent.value = null
            // Stop automatically once the order is no longer out for delivery.
            orderWatch = Backend.db.collection("orders").document(id).addSnapshotListener { s, e ->
                if (e == null && s != null && s.exists() && s.getString("status") != "OUT_FOR_DELIVERY") stopSelf()
            }
        }
        startUpdates()
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startUpdates() {
        if (updating) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(3_000L)
            .setMinUpdateDistanceMeters(8f)
            .build()
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            updating = true
        } catch (e: SecurityException) {
            stopSelf()
        }
    }

    private fun notification(orderId: String, number: String, target: String) = NotificationCompat.Builder(this, NotificationChannels.DELIVERY_SHARING)
        .setSmallIcon(R.drawable.ic_stat_leaf)
        .setColor(0xFF0F3D2A.toInt())
        .setContentTitle("Sharing live location")
        .setContentText(if (number.isNotBlank()) "The customer can follow order #$number on the map." else "The customer can follow this order on the map.")
        .setOngoing(true)
        .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(PendingIntent.getActivity(this, 1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(NotificationChannels.EXTRA_ORDER_ID, orderId).putExtra(NotificationChannels.EXTRA_TARGET, target),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .addAction(0, "Stop sharing", PendingIntent.getService(this, 2,
            Intent(this, LocationShareService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE))
        .build()

    override fun onDestroy() {
        if (updating) client.removeLocationUpdates(callback)
        updating = false
        orderWatch?.remove()
        orderWatch = null
        orderId = null
        activeOrderId.value = null
        lastSent.value = null
        super.onDestroy()
    }
}
