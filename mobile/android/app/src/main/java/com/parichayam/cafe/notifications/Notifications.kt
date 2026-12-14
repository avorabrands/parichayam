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
    /** Alarm-style channel for new orders: alarm sound at alarm volume, repeating until someone responds. */
    const val STAFF_ORDER_ALARM = "new_order_alarm"
    /** Small "alarm ringing" notice kept while the alarm sound plays. */
    const val ALARM_RINGING = "alarm_ringing"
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
        // The old one-ring channel; a channel's sound can't be changed once created, so it's replaced.
        nm.deleteNotificationChannel(STAFF_NEW_ORDERS)
        nm.deleteNotificationChannel("staff_order_alarm")
        // Silent: AlarmSoundService plays the looping alarm sound and vibration itself.
        nm.createNotificationChannel(NotificationChannel(STAFF_ORDER_ALARM, "New order alarm (restaurant)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Pops up new orders; the alarm rings until the order is opened or the alarm is stopped"
            setSound(null, null)
            enableVibration(false)
            enableLights(true)
            lightColor = 0xFFFF6A00.toInt()
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(ALARM_RINGING, "Alarm ringing (restaurant)", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shown while the new-order alarm is ringing, with a button to stop it"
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
        if (channel == STAFF_NEW_ORDERS || channel == STAFF_ORDER_ALARM) {
            showOrderAlarm(context, title, body, orderId, subtext, lines); return
        }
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

fun alarmTag(orderId: String?) = "alarm:" + (orderId ?: "order")

/** New order: rings (repeating alarm sound + vibration) until opened or stopped, and opens a full-screen alert on a locked phone. */
private fun showOrderAlarm(context: Context, title: String, body: String, orderId: String?, subtext: String?, lines: List<String>) {
    val tag = alarmTag(orderId)
    fun alarmIntent(open: Boolean) = Intent(context, OrderAlarmActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra("title", title); putExtra("body", body); putExtra("subtext", subtext)
        putStringArrayListExtra("lines", ArrayList(lines))
        orderId?.let { putExtra(NotificationChannels.EXTRA_ORDER_ID, it) }
        if (open) putExtra(OrderAlarmActivity.EXTRA_OPEN_NOW, true)
    }
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val fullScreen = PendingIntent.getActivity(context, tag.hashCode(), alarmIntent(false), flags)
    val openNow = PendingIntent.getActivity(context, tag.hashCode() + 1, alarmIntent(true), flags)
    val stop = PendingIntent.getBroadcast(
        context, tag.hashCode() + 2,
        Intent(context, StopAlarmReceiver::class.java).putExtra(NotificationChannels.EXTRA_ORDER_ID, orderId), flags,
    )
    val style = NotificationCompat.InboxStyle().setBigContentTitle(title).also { st ->
        st.addLine(body); lines.forEach { st.addLine(it) }; subtext?.let { st.setSummaryText(it) }
    }
    val n = NotificationCompat.Builder(context, NotificationChannels.STAFF_ORDER_ALARM)
        .setSmallIcon(R.drawable.ic_stat_leaf)
        .setColor(0xFFE65100.toInt())
        .setContentTitle("🔔 $title")
        .setContentText(body)
        .setSubText(subtext)
        .setStyle(style)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setFullScreenIntent(fullScreen, true)
        .setContentIntent(openNow)
        .addAction(0, "View order", openNow)
        .addAction(0, "Stop alarm", stop)
        .setAutoCancel(true)
        .build()
    runCatching { NotificationManagerCompat.from(context).notify(tag, 1, n) }
    AlarmSoundService.start(context, orderId)
}

/** Stops one order's alarm and removes its pop-up. */
fun stopOrderAlarm(context: Context, orderId: String?) {
    NotificationManagerCompat.from(context).cancel(alarmTag(orderId), 1)
    AlarmSoundService.stop(context, orderId)
}

/** "Stop alarm" buttons. (Not on swipe: vivo reports the pop-up sliding away as a dismissal.) */
class StopAlarmReceiver : android.content.BroadcastReceiver() {
    companion object { const val EXTRA_ALL = "all" }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_ALL, false)) {
            val nm = context.getSystemService(android.app.NotificationManager::class.java)
            nm.activeNotifications.filter { it.tag?.startsWith("alarm:") == true }.forEach { nm.cancel(it.tag, it.id) }
            AlarmSoundService.stopAll(context)
        } else stopOrderAlarm(context, intent.getStringExtra(NotificationChannels.EXTRA_ORDER_ID))
    }
}

/** Receives FCM data messages sent by Cloud Functions on order/booking changes. */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (application as? ParichayamApp)?.container?.auth?.registerPushToken()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        // The order was accepted/handled on another phone: stop this phone's alarm.
        if (d["type"] == "stop_alarm") { stopOrderAlarm(this, d["orderId"]); return }
        val title = d["title"] ?: message.notification?.title ?: return
        val body = d["body"] ?: message.notification?.body.orEmpty()
        val channel = d["channel"] ?: NotificationChannels.ORDERS
        val lines = d["lines"]?.let { raw ->
            runCatching { org.json.JSONArray(raw).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
        } ?: emptyList()
        NotificationChannels.show(this, channel, title, body, d["orderId"], d["target"], d["subtext"], lines, d["action"])
    }
}
