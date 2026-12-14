package com.parichayam.cafe.notifications

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parichayam.cafe.MainActivity

/**
 * Full-screen "New order" alert. Shown over the lock screen when an order arrives (the ringing itself is the
 * notification's repeating alarm sound, so closing this screen any way other than the buttons keeps it ringing).
 */
class OrderAlarmActivity : ComponentActivity() {
    companion object { const val EXTRA_OPEN_NOW = "openNow" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (intent.getBooleanExtra(EXTRA_OPEN_NOW, false)) { openOrder(); return }
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_NOW, false)) openOrder() else render()
    }

    private fun render() {
        val title = intent.getStringExtra("title").orEmpty()
        val body = intent.getStringExtra("body").orEmpty()
        val subtext = intent.getStringExtra("subtext")
        val lines = intent.getStringArrayListExtra("lines").orEmpty()
        setContent { AlarmScreen(title, body, subtext, lines, onOpen = ::openOrder, onStop = ::stopAlarm) }
    }

    private fun orderId() = intent.getStringExtra(NotificationChannels.EXTRA_ORDER_ID)

    private fun stopAlarm() {
        stopOrderAlarm(this, orderId())
        finish()
    }

    private fun openOrder() {
        stopOrderAlarm(this, orderId())
        // Ask to unlock first if needed, then open the order in the admin screens.
        val km = getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && km.isKeyguardLocked) km.requestDismissKeyguard(this, null)
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            orderId()?.let { putExtra(NotificationChannels.EXTRA_ORDER_ID, it) }
            putExtra(NotificationChannels.EXTRA_TARGET, "admin")
        })
        finish()
    }
}

@Composable
private fun AlarmScreen(title: String, body: String, subtext: String?, lines: List<String>, onOpen: () -> Unit, onStop: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f, targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "scale",
    )
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0F3D2A)).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(120.dp).scale(pulse).background(Color(0xFFE65100), CircleShape), contentAlignment = Alignment.Center) {
            Text("🔔", fontSize = 56.sp)
        }
        Spacer(Modifier.height(28.dp))
        Text("NEW ORDER", color = Color(0xFFF0D58C), fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Spacer(Modifier.height(8.dp))
        Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, color = Color(0xFFD7E3DC), fontSize = 17.sp, textAlign = TextAlign.Center)
        if (!subtext.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(subtext, color = Color(0xFFF0D58C), fontSize = 15.sp, textAlign = TextAlign.Center)
        }
        if (lines.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().background(Color(0x22FFFFFF), RoundedCornerShape(14.dp)).padding(16.dp)) {
                lines.take(6).forEach { Text(it, color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        }
        Spacer(Modifier.height(36.dp))
        Button(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().height(60.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE65100), contentColor = Color.White),
        ) { Text("View order", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onStop,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        ) { Text("Stop alarm", fontSize = 17.sp) }
    }
}
