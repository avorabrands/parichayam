package com.parichayam.cafe.data.repo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.parichayam.cafe.data.model.SavedLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** Finds the phone's current location and names it ("Angallu", "Madanapalle"...) with the on-device geocoder. */
object LocationLookup {
    val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasPermission(context: Context) = PERMISSIONS.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Null when permission is missing, GPS is off or nothing comes back within 15 s. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): SavedLocation? {
        if (!hasPermission(context)) return null
        val loc = withTimeoutOrNull(15_000) {
            runCatching {
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
            }.getOrNull()
        } ?: return null
        val place = withContext(Dispatchers.IO) {
            runCatching {
                @Suppress("DEPRECATION")
                Geocoder(context, Locale("en", "IN")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
            }.getOrNull()
        }
        val title = place?.subLocality ?: place?.locality ?: place?.subAdminArea ?: "Current location"
        val detail = place?.getAddressLine(0)?.removeSuffix(", India")
            ?: listOfNotNull(place?.locality, place?.adminArea).joinToString(", ").ifBlank { "Near you" }
        return SavedLocation(title, detail, loc.latitude, loc.longitude)
    }
}
