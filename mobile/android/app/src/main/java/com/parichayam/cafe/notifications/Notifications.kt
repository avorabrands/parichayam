package com.parichayam.cafe.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.parichayam.cafe.MainActivity
import com.parichayam.cafe.ParichayamApp
import com.parichayam.cafe.R

object NotificationChannels {
    const val ORDERS = "orders"
    const val BOOKINGS = "bookings"
    const val STAFF_NEW_ORDERS = "staff_new_orders"
    const val DELIVERY_SHARING = "delivery_sharing"
    const val DELIVERY_JOBS = "delivery_jobs"
    const val EXTRA_ORDER_ID = "orderId"
    const val EXTRA_TARGET = "target"
    private const val BRAND_GREEN = 0xFF0F3D2A.toInt()

    fun create(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ORDERS, "Order updates", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Status of your food orders"
        })
        nm.createNotificationChannel(NotificationChannel(BOOKINGS, "Booking updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Table and party bookings: requests and replies"
        })
        nm.createNotificationChannel(NotificationChannel(STAFF_NEW_ORDERS, "New orders (restaurant)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts restaurant staff the moment a new order is placed"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build(),
            )
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(DELIVERY_JOBS, "Delivery jobs (delivery partners)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "New deliveries available or assigned to you"
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(DELIVERY_SHARING, "Delivery location sharing (restaurant)", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shown while this phone shares its location for an order out for delivery"
        })
    }

    /** Brand mark used as the large icon: white leaf on a Parichayam-green circle. */
    private fun brandIcon(context: Context): Bitmap? = runCatching {
        val px = (64 * context.resources.displayMetrics.density).toInt()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawCircle(px / 2f, px / 2f, px / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BRAND_GREEN })
        val leaf = ContextCompat.getDrawable(context, R.drawable.ic_leaf)!!.mutate()
        leaf.setTint(0xFFF0D58C.toInt())
        val inset = (px * 0.26f).toInt()
        leaf.setBounds(inset, inset, px - inset, px - inset)
        leaf.draw(canvas)
        bmp
    }.getOrNull()

    fun show(
        context: Context, channel: String, title: String, body: String, orderId: String?, target: String?,
        subtext: String? = null, lines: List<String> = emptyList(), action: String? = null,
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val staff = channel == STAFF_NEW_ORDERS || channel == DELIVERY_JOBS || target?.startsWith("admin") == true || target == "delivery"
        // One notification per order (status updates replace the previous one); staff alerts are kept separate.
        val tag = (if (staff) "staff:" else "user:") + (orderId ?: target ?: title)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            orderId?.let { putExtra(EXTRA_ORDER_ID, it) }
            target?.let { putExtra(EXTRA_TARGET, it) }
        }
        val pi = PendingIntent.getActivity(context, tag.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val style: NotificationCompat.Style = if (lines.isNotEmpty()) {
            NotificationCompat.InboxStyle().setBigContentTitle(title).also { st ->
                st.addLine(body)
                lines.forEach { st.addLine(it) }
                subtext?.let { st.setSummaryText(it) }
            }
        } else NotificationCompat.BigTextStyle().setBigContentTitle(title).bigText(body)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_leaf)
            .setColor(BRAND_GREEN)
            .setLargeIcon(brandIcon(context))
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(subtext)
            .setStyle(style)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(if (staff) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_stat_leaf).setColor(BRAND_GREEN)
                    .setContentTitle(if (staff) "New activity at Parichayam" else "Update on your Parichayam order").build(),
            )
            .setGroup(channel)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .apply { if (!action.isNullOrBlank()) addAction(0, action, pi) }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(tag, 1, n) }
    }
}

/** Receives FCM data messages sent by Cloud Functions on order/booking changes. */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (application as? ParichayamApp)?.container?.auth?.registerPushToken()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        val title = d["title"] ?: message.notification?.title ?: return
        val body = d["body"] ?: message.notification?.body.orEmpty()
        val channel = d["channel"] ?: NotificationChannels.ORDERS
        val lines = d["lines"]?.let { raw ->
            runCatching { org.json.JSONArray(raw).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
        } ?: emptyList()
        NotificationChannels.show(this, channel, title, body, d["orderId"], d["target"], d["subtext"], lines, d["action"])
    }
}
