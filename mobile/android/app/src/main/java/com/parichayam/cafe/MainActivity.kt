package com.parichayam.cafe

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.parichayam.cafe.payment.PaymentManager
import com.parichayam.cafe.ui.navigation.AppRoot
import com.parichayam.cafe.ui.theme.ParichayamTheme
import com.parichayam.cafe.ui.theme.AppTheme
import com.parichayam.cafe.ui.theme.ThemeController
import com.parichayam.cafe.ui.theme.LocalThemeController
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity(), PaymentResultWithDataListener {

    private val pendingIntent = MutableStateFlow<Intent?>(null)
    private val updateManager by lazy { AppUpdateManagerFactory.create(this) }
    private val updateListener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) updateManager.completeUpdate()
    }
    private val updateLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        // Status/navigation icon colours follow the app theme (set in ParichayamTheme), not the phone's dark mode.
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) intent?.takeIf { it.hasExtra("orderId") || it.hasExtra("target") }?.let { pendingIntent.value = it }
        val container = (application as ParichayamApp).container
        // Read the saved theme once before drawing so a Green user never sees a white flash.
        val savedTheme = runCatching { kotlinx.coroutines.runBlocking { container.prefs.theme.first() } }.getOrDefault("WHITE")
        setContent {
            val name by container.prefs.theme.collectAsState(initial = savedTheme)
            val theme = AppTheme.entries.firstOrNull { it.name == name } ?: AppTheme.WHITE
            val controller = ThemeController(theme) { t -> container.appScope.launch { container.prefs.setTheme(t.name) } }
            CompositionLocalProvider(LocalThemeController provides controller) {
                ParichayamTheme(theme) { AppRoot(container, pendingIntent) }
            }
        }
        checkForUpdate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("orderId") || intent.hasExtra("target")) pendingIntent.value = intent
    }

    /** Flexible in-app update from Google Play; silently ignored for sideloaded/debug builds. */
    private fun checkForUpdate() {
        updateManager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
                updateManager.registerListener(updateListener)
                runCatching { updateManager.startUpdateFlowForResult(info, updateLauncher, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()) }
            }
        }
    }

    override fun onDestroy() {
        runCatching { updateManager.unregisterListener(updateListener) }
        super.onDestroy()
    }

    // Razorpay delivers the checkout result to the hosting Activity. The result is only a hint:
    // the order is marked paid by the server after signature verification.
    override fun onPaymentSuccess(paymentId: String?, data: PaymentData?) = PaymentManager.onSuccess(paymentId, data)
    override fun onPaymentError(code: Int, description: String?, data: PaymentData?) = PaymentManager.onError(code, description)
}
