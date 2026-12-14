package com.parichayam.cafe.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Result of one "Use my current location" tap. */
sealed interface LocateResult {
    data class Found(val lat: Double, val lng: Double) : LocateResult
    /** [needsSettings]: the person must fix it in the app's Settings page (permission blocked). */
    data class Failed(val message: String, val needsSettings: Boolean = false) : LocateResult
}

class CurrentLocationRequester internal constructor(private val start: () -> Unit, private val busyState: () -> Boolean) {
    val busy: Boolean get() = busyState()
    /** Asks for location permission if needed, then to turn on GPS if it is off, then reads the position. */
    fun request() = start()
}

private val PERMS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

fun Context.hasLocationPermission() = PERMS.any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

/**
 * The full "Use my current location" flow:
 * 1. Android's location permission prompt (or a Settings hint once it was blocked with "Don't allow" twice),
 * 2. Google's "Turn on device location" prompt when GPS is off,
 * 3. a fresh high-accuracy fix (falls back to the last known one).
 */
@SuppressLint("MissingPermission")
@Composable
fun rememberCurrentLocation(onResult: (LocateResult) -> Unit): CurrentLocationRequester {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onResult)
    var busy by remember { mutableStateOf(false) }

    fun read() = scope.launch {
        busy = true
        val client = LocationServices.getFusedLocationProviderClient(context)
        val loc = runCatching {
            withTimeoutOrNull(15_000) { client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await() }
                ?: client.lastLocation.await()
        }.getOrNull()
        busy = false
        callback(if (loc != null) LocateResult.Found(loc.latitude, loc.longitude)
            else LocateResult.Failed("Couldn't get your location. Go outside or near a window and try again, or place the pin on the map."))
    }

    val gpsPrompt = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) read()
        else { busy = false; callback(LocateResult.Failed("Location is turned off. Turn it on to use your current location, or place the pin on the map.")) }
    }

    fun checkGpsThenRead() = scope.launch {
        busy = true
        val req = LocationSettingsRequest.Builder()
            .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000).build())
            .setAlwaysShow(true).build()
        try {
            LocationServices.getSettingsClient(context).checkLocationSettings(req).await()
            read()
        } catch (e: ResolvableApiException) {
            runCatching { gpsPrompt.launch(IntentSenderRequest.Builder(e.resolution).build()) }.onFailure { read() }
        } catch (e: Exception) {
            read()
        }
    }

    val permissionPrompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) checkGpsThenRead()
        else {
            busy = false
            val activity = context.findActivity()
            // After two "Don't allow" taps Android stops showing the prompt; only Settings can fix it then.
            val blocked = activity != null && PERMS.none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
            callback(
                if (blocked) LocateResult.Failed("Location permission is blocked for this app. Open Settings › Permissions › Location and choose \"Allow only while using the app\".", needsSettings = true)
                else LocateResult.Failed("Location permission was not allowed. Tap \"Use my current location\" again and choose Allow, or place the pin on the map.")
            )
        }
    }

    return remember {
        CurrentLocationRequester(
            start = { if (context.hasLocationPermission()) checkGpsThenRead() else permissionPrompt.launch(PERMS) },
            busyState = { busy },
        )
    }
}

/** This app's page in Android Settings (permissions, notifications, ...). */
fun Context.openAppSettings() {
    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The app's notification settings page (falls back to the app page on old phones). */
fun Context.openNotificationSettings() {
    val i = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { openAppSettings() }
}

/** True when this app may show notifications (permission on Android 13+ and not switched off in Settings). */
fun Context.notificationsAllowed(): Boolean =
    NotificationManagerCompat.from(this).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
