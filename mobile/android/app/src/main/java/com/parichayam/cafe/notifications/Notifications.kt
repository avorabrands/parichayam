package com.parichayam.cafe.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
    const val EXTRA_ORDER_ID = "orderId"
    const val EXTRA_TARGET = "target"

    fun create(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ORDERS, "Order updates", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Status of your food orders"
        })
        nm.createNotificationChannel(NotificationChannel(BOOKINGS, "Bookings", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Table and party booking replies"
        })
        nm.createNotificationChannel(NotificationChannel(STAFF_NEW_ORDERS, "New orders (staff)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts restaurant staff about new orders"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build(),
            )
            enableVibration(true)
        })
    }

    fun show(context: Context, channel: String, title: String, body: String, orderId: String?, target: String?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            orderId?.let { putExtra(EXTRA_ORDER_ID, it) }
            target?.let { putExtra(EXTRA_TARGET, it) }
        }
        val pi = PendingIntent.getActivity(context, (orderId ?: title).hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_leaf)
            .setColor(0xFF0F3D2A.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify((orderId ?: title).hashCode(), n) }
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
        NotificationChannels.show(this, channel, title, body, d["orderId"], d["target"])
    }
}
