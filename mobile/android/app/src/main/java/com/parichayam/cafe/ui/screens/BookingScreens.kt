@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.parichayam.cafe.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventSeat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.repo.SessionUser
import com.parichayam.cafe.ui.BookingViewModel
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.TimeZone

@Composable
fun BookingScreen(vm: BookingViewModel, user: SessionUser?, profile: UserProfile?, onBack: () -> Unit, onLogin: () -> Unit, onMyBookings: () -> Unit) {
    var type by remember { mutableStateOf(BookingType.TABLE) }
    var dateMs by remember { mutableStateOf<Long?>(null) }
    var time by remember { mutableStateOf("19:30") }
    var guests by remember { mutableIntStateOf(4) }
    var name by remember(profile) { mutableStateOf(profile?.name.orEmpty()) }
    var phone by remember(user) { mutableStateOf(user?.phone?.let { normalizeIndianMobile(it) }.orEmpty()) }
    var notes by remember { mutableStateOf("") }
    var showDate by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val times = (11..22).flatMap { h -> listOf("%02d:00".format(h), "%02d:30".format(h)) } + "23:00"

    Scaffold(topBar = { BackTopBar("Book a table or party", onBack, actions = { if (user != null) TextButton(onClick = onMyBookings) { Text("My bookings") } }) }) { pad ->
        if (done) {
            EmptyState(Icons.Outlined.EventSeat, "Request sent", "We'll confirm your booking shortly. You'll get a notification and can see the status in My bookings.",
                Modifier.padding(pad), action = "View my bookings", onAction = onMyBookings)
            return@Scaffold
        }
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FoodImage("file:///android_asset/brand/spread.png", "Garden dining", Modifier.fillMaxWidth().height(160.dp).clipRounded())
            Text("Enjoy breezy garden dining with family, friends and college groups.", style = MaterialTheme.typography.bodyLarge)
            InfoBanner("✦ ${RestaurantInfo.PARTY_HALL}\n✦ ${RestaurantInfo.CATERING}")

            Text("What would you like to book?", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BookingType.entries.forEach { t ->
                    FilterChip(type == t, { type = t; guests = guests.coerceAtMost(t.maxGuests) }, label = { Text(t.label) }, modifier = Modifier.height(42.dp))
                }
            }
            OutlinedButton(onClick = { showDate = true }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Icon(Icons.Outlined.CalendarMonth, null); Spacer(Modifier.width(8.dp))
                Text(dateMs?.let { formatDate(it) } ?: "Choose date")
            }
            Text("Time", style = MaterialTheme.typography.titleSmall)
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(times) { t -> FilterChip(time == t, { time = t }, label = { Text(prettyTime(t)) }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Guests", style = MaterialTheme.typography.titleSmall)
                    if (type != BookingType.CATERING) Text("Up to ${type.maxGuests}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                QuantityStepper(guests, { guests = it.coerceIn(1, type.maxGuests) })
            }
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text("Mobile") }, prefix = { Text("+91 ") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it.take(500) }, label = { Text(if (type == BookingType.CATERING) "Venue, menu ideas, other details" else "Special requests (optional)") },
                modifier = Modifier.fillMaxWidth(), minLines = 3)
            error?.let { ErrorBanner(it) }
            if (user == null) PrimaryButton("Log in to send request", onClick = onLogin)
            else PrimaryButton("Send booking request", loading = sending,
                enabled = dateMs != null && name.trim().length >= 2 && normalizeIndianMobile(phone) != null,
                onClick = {
                    val iso = SimpleDateFormat("yyyy-MM-dd", INDIA).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(java.util.Date(dateMs!!))
                    scope.launch {
                        sending = true
                        error = vm.submit(type, iso, time, guests, name, normalizeIndianMobile(phone)!!, notes)
                        sending = false
                        if (error == null) done = true
                    }
                })
        }
    }
    if (showDate) {
        val today = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            val local = Calendar.getInstance()
            clear(); set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val state = rememberDatePickerState(initialSelectedDateMillis = dateMs ?: today, selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today && utcTimeMillis <= today + 180L * 86_400_000
        })
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = { TextButton(onClick = { dateMs = state.selectedDateMillis; showDate = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

private fun Modifier.clipRounded() = this.then(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)))

@Composable
fun MyBookingsScreen(vm: BookingViewModel, onBack: () -> Unit, onNew: () -> Unit) {
    val list by vm.mine.collectAsState()
    var cancelling by remember { mutableStateOf<Reservation?>(null) }
    Scaffold(topBar = { BackTopBar("My bookings", onBack) }) { pad ->
        if (list.isEmpty()) EmptyState(Icons.Outlined.EventSeat, "No bookings yet", "Reserve a table, the party hall or catering.", Modifier.padding(pad), action = "Book now", onAction = onNew)
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { r ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.type.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Pill(r.status.label, when (r.status) { BookingStatus.CONFIRMED -> VegGreen; BookingStatus.PENDING -> GoldDark; else -> MaterialTheme.colorScheme.error })
                        }
                        Text("${r.date} · ${prettyTime(r.time)} · ${r.guests} guests", style = MaterialTheme.typography.bodyMedium)
                        if (r.adminNote.isNotBlank()) Text("Restaurant: ${r.adminNote}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.status == BookingStatus.PENDING || r.status == BookingStatus.CONFIRMED)
                            TextButton(onClick = { cancelling = r }, contentPadding = PaddingValues(0.dp)) { Text("Cancel booking", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    cancelling?.let { r ->
        AlertDialog(onDismissRequest = { cancelling = null }, title = { Text("Cancel this booking?") }, text = { Text("${r.type.label} on ${r.date}") },
            confirmButton = { TextButton(onClick = { vm.cancel(r.id); cancelling = null }) { Text("Cancel booking") } },
            dismissButton = { TextButton(onClick = { cancelling = null }) { Text("Keep") } })
    }
}
