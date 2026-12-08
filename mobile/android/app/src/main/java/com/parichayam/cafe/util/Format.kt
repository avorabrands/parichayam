package com.parichayam.cafe.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

val INDIA: Locale = Locale.Builder().setLanguage("en").setRegion("IN").build()

/** ₹ with Indian digit grouping (1,25,000), independent of the device's number-format data. */
fun rupees(value: Int): String {
    val digits = kotlin.math.abs(value.toLong()).toString()
    val grouped = if (digits.length <= 3) digits else {
        val head = digits.dropLast(3)
        head.reversed().chunked(2).joinToString(",").reversed() + "," + digits.takeLast(3)
    }
    return (if (value < 0) "-₹" else "₹") + grouped
}

fun formatDateTime(ms: Long): String = SimpleDateFormat("d MMM yyyy, h:mm a", INDIA).format(Date(ms))
fun formatTime(ms: Long): String = SimpleDateFormat("h:mm a", INDIA).format(Date(ms))
fun formatDate(ms: Long): String = SimpleDateFormat("EEE, d MMM yyyy", INDIA).format(Date(ms))

/** "19:30" -> "7:30 PM" */
fun prettyTime(hhmm: String): String {
    val parts = hhmm.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return hhmm
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
}

object Geo {
    /** Great-circle distance in kilometres. */
    fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}

/** Indian mobile number: 10 digits starting 6-9 (with optional +91 / 0 prefix). */
fun normalizeIndianMobile(input: String): String? {
    val digits = input.filter { it.isDigit() }
    val ten = when {
        digits.length == 10 -> digits
        digits.length == 12 && digits.startsWith("91") -> digits.substring(2)
        digits.length == 11 && digits.startsWith("0") -> digits.substring(1)
        else -> return null
    }
    return if (ten.first() in '6'..'9') ten else null
}
