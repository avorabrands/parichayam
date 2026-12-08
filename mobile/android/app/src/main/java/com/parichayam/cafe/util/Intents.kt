package com.parichayam.cafe.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.parichayam.cafe.data.model.RestaurantInfo

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

private fun Context.launch(intent: Intent, fallback: String) {
    try { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (e: Exception) { Toast.makeText(this, fallback, Toast.LENGTH_LONG).show() }
}

/** Opens the dialer (no CALL_PHONE permission needed). */
fun Context.dial(phone: String) = launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")), "Call $phone")

fun Context.whatsapp(text: String = "Hi Parichayam, I need help with my order") =
    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${RestaurantInfo.WHATSAPP}?text=" + Uri.encode(text))), "WhatsApp ${RestaurantInfo.PHONE_1}")

fun Context.openMaps(lat: Double = RestaurantInfo.LAT, lng: Double = RestaurantInfo.LNG, label: String = "Parichayam Cafe & Restaurant") =
    launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(" + Uri.encode(label) + ")")), "Couldn't open maps")

fun Context.navigateTo(lat: Double, lng: Double) =
    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")), "Couldn't open maps")

fun Context.openUrl(url: String) = launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)), url)
