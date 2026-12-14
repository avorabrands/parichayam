package com.parichayam.cafe.notifications

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.parichayam.cafe.R

/**
 * Rings the new-order alarm (looping alarm sound at alarm volume + repeating vibration) until every new order is
 * opened or stopped, handled on another phone, or 10 minutes pass. Phones like vivo cut a notification's own
 * "repeat" sound after a few seconds, so the sound is played here instead.
 */
class AlarmSoundService : Service() {
    companion object {
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val ACTION_STOP_ALL = "stop_all"
        private const val FG_ID = 4242
        private const val MAX_RING_MS = 10 * 60_000L

        fun start(context: Context, orderId: String?) = send(context, ACTION_START, orderId)
        fun stop(context: Context, orderId: String?) = send(context, ACTION_STOP, orderId)
        fun stopAll(context: Context) = send(context, ACTION_STOP_ALL, null)

        private fun send(context: Context, action: String, orderId: String?) {
            val i = Intent(context, AlarmSoundService::class.java).setAction(action).putExtra(NotificationChannels.EXTRA_ORDER_ID, orderId ?: "order")
            if (action == ACTION_START) runCatching { ContextCompat.startForegroundService(context, i) }
            else if (running) runCatching { context.startService(i) }
        }

        @Volatile private var running = false
    }

    private val ringing = linkedSetOf<String>()
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { stopEverything() }
    // Some phones (vivo) end a looping alarm after a few seconds: check every 2 s and restart it.
    private val keepRinging = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && runCatching { !p.isPlaying }.getOrDefault(true)) {
                runCatching { p.release() }; player = null; startRinging()
            }
            handler.postDelayed(this, 2_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(NotificationChannels.EXTRA_ORDER_ID) ?: "order"
        when (intent?.action) {
            ACTION_START -> {
                running = true
                goForeground()
                ringing += id
                startRinging()
                handler.removeCallbacks(keepRinging); handler.postDelayed(keepRinging, 2_000)
                handler.removeCallbacks(giveUp); handler.postDelayed(giveUp, MAX_RING_MS)
            }
            ACTION_STOP -> { ringing -= id; if (ringing.isEmpty()) stopEverything() else goForeground() }
            else -> stopEverything()
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val stopAll = PendingIntent.getBroadcast(
            this, 4242, Intent(this, StopAlarmReceiver::class.java).putExtra(StopAlarmReceiver.EXTRA_ALL, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = ringing.size.coerceAtLeast(1)
        val notification = NotificationCompat.Builder(this, NotificationChannels.ALARM_RINGING)
            .setSmallIcon(R.drawable.ic_stat_leaf)
            .setColor(0xFFE65100.toInt())
            .setContentTitle(if (n == 1) "New order alarm ringing" else "$n new orders: alarm ringing")
            .setContentText("Open the order or tap Stop alarm")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .addAction(0, "Stop alarm", stopAll)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
    }

    private fun startRinging() {
        if (player == null) {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            player = runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    setDataSource(this@AlarmSoundService, uri)
                    isLooping = true
                    setOnCompletionListener { mp -> runCatching { mp.seekTo(0); mp.start() } }
                    prepare()
                    start()
                }
            }.getOrNull()
        }
        if (vibrator == null) {
            vibrator = (if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java))
            runCatching {
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 900, 600), 0),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                )
            }
        }
    }

    private fun stopEverything() {
        handler.removeCallbacks(giveUp); handler.removeCallbacks(keepRinging)
        runCatching { player?.stop() }; runCatching { player?.release() }; player = null
        runCatching { vibrator?.cancel() }; vibrator = null
        ringing.clear()
        running = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(android.app.NotificationManager::class.java).cancel(FG_ID)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(giveUp); handler.removeCallbacks(keepRinging)
        runCatching { player?.release() }; player = null
        runCatching { vibrator?.cancel() }
        running = false
        getSystemService(android.app.NotificationManager::class.java).cancel(FG_ID)
        super.onDestroy()
    }
}
