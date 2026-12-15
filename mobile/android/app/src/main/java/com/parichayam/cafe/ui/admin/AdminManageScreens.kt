@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.parichayam.cafe.ui.admin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.screens.statusColor
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.*
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun AdminMenuScreen(vm: AdminViewModel, onBack: () -> Unit, onEdit: (String?) -> Unit) {
    val items by vm.menu.collectAsState()
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    var q by remember { mutableStateOf("") }
    AdminErrorSnackbar(vm, host)
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Menu", onBack) }, snackbarHost = { SnackbarHost(host) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { onEdit(null) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add dish") }) }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { OutlinedTextField(q, { q = it }, placeholder = { Text("Search menu") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item { Text("${items.count { !it.available }} of ${items.size} items marked unavailable", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(items.filter { q.isBlank() || it.name.contains(q, true) }, key = { it.id }) { item ->
                Card(onClick = { onEdit(item.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        FoodImage(item.image, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)), grey = !item.available)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) { VegMark(item.veg, 14.dp); Spacer(Modifier.width(6.dp)); Text(item.name, style = MaterialTheme.typography.titleSmall) }
                            Text("${rupees(item.price)} · ${item.groupLabel}", style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Switch(checked = item.available, enabled = busy != item.id, onCheckedChange = { v -> scope.launch { vm.setAvailable(item.id, v) } })
                            Text(if (item.available) "Available" else "Sold out", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminItemEditScreen(vm: AdminViewModel, id: String?, onBack: () -> Unit) {
    val existing = vm.menu.collectAsState().value.firstOrNull { it.id == id }
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    AdminErrorSnackbar(vm, host)
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var price by remember { mutableStateOf(existing?.price?.toString().orEmpty()) }
    var group by remember { mutableStateOf(FoodGroup.from(existing?.group) ?: FoodGroup.NV_BIRYANI) }
    var veg by remember { mutableStateOf(existing?.veg ?: group.veg) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var offer by remember { mutableStateOf(existing?.offer.orEmpty()) }
    var popular by remember { mutableStateOf(existing?.popular ?: false) }
    var chef by remember { mutableStateOf(existing?.chefFavourite ?: false) }
    var available by remember { mutableStateOf(existing?.available ?: true) }
    var sortOrder by remember { mutableStateOf((existing?.sortOrder ?: 100).toString()) }
    var imageUrl by remember { mutableStateOf(existing?.imageUrl) }
    var confirmDelete by remember { mutableStateOf(false) }
    val newId = remember(name) { name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(60) }
    val itemId = existing?.id ?: newId
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && itemId.isNotBlank()) scope.launch { vm.uploadPhoto(itemId, uri)?.let { imageUrl = it } }
    }
    val priceInt = price.toIntOrNull()
    val valid = name.trim().length >= 3 && priceInt != null && priceInt in 1..10000 && itemId.isNotBlank()

    Scaffold(containerColor = Canvas, topBar = { BackTopBar(if (existing == null) "Add dish" else "Edit dish", onBack, actions = {
        if (existing != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete dish") }
    }) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val preview = imageUrl ?: existing?.image
            Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(18.dp))) {
                if (preview != null) FoodImage(preview, null, Modifier.matchParentSize())
                else Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.matchParentSize()) {}
                FilledTonalButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = itemId.isNotBlank() && busy != "photo", modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                    if (busy == "photo") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Image, null)
                    Spacer(Modifier.width(6.dp)); Text(if (preview == null) "Upload photo" else "Change photo")
                }
            }
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Dish name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { if (existing == null) Text("ID: ${newId.ifBlank { "—" }}") })
            OutlinedTextField(price, { price = it.filter(Char::isDigit).take(5) }, label = { Text("Price (₹)") }, singleLine = true, prefix = { Text("₹ ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Text("Category", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoodGroup.entries.forEach { g -> FilterChip(group == g, { group = g; veg = g.veg }, label = { Text(g.label) }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { VegMark(veg); Spacer(Modifier.width(8.dp)); Text("Vegetarian", Modifier.weight(1f)); Switch(veg, { veg = it }) }
            OutlinedTextField(description, { description = it.take(300) }, label = { Text("Description (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(offer, { offer = it.take(100) }, label = { Text("Complimentary / offer text (optional)") }, placeholder = { Text("e.g. Free 250ml Coke + Water Bottle") }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Popular label", Modifier.weight(1f)); Switch(popular, { popular = it }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Chef's favourite (home screen)", Modifier.weight(1f)); Switch(chef, { chef = it }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Available to order", Modifier.weight(1f)); Switch(available, { available = it }) }
            OutlinedTextField(sortOrder, { sortOrder = it.filter(Char::isDigit).take(4) }, label = { Text("Display order (lower shows first)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            PrimaryButton("Save dish", enabled = valid, loading = busy == itemId, onClick = {
                scope.launch {
                    val ok = vm.saveItem(MenuItem(itemId, name.trim(), priceInt!!, veg, group.code, description.trim(), offer.trim(), popular, chef, available, imageUrl, sortOrder.toIntOrNull() ?: 100), existing == null)
                    if (ok) onBack()
                }
            })
        }
    }
    if (confirmDelete && existing != null) AlertDialog(
        onDismissRequest = { confirmDelete = false }, title = { Text("Delete ${existing.name}?") },
        text = { Text("It will disappear from the app. To hide it for a day, switch off 'Available' instead.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; scope.launch { if (vm.deleteItem(existing.id)) onBack() } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
fun AdminDeliveryScreen(vm: AdminViewModel, onBack: () -> Unit) {
    val current by vm.delivery.collectAsState()
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    AdminErrorSnackbar(vm, host)
    var s by remember(current) { mutableStateOf(current) }
    var maxR by remember(current) { mutableStateOf(trimNum(current.maxRadiusKm)) }
    var freeR by remember(current) { mutableStateOf(trimNum(current.freeRadiusKm)) }
    var charge by remember(current) { mutableStateOf(current.chargeBeyondFree.toString()) }
    var minOrder by remember(current) { mutableStateOf(current.minOrderValue.toString()) }
    var prep by remember(current) { mutableStateOf(current.prepMinutes.toString()) }
    var del by remember(current) { mutableStateOf(current.deliveryMinutes.toString()) }
    var lat by remember(current) { mutableStateOf(current.restaurantLat.toString()) }
    var lng by remember(current) { mutableStateOf(current.restaurantLng.toString()) }
    var open by remember(current) { mutableStateOf(current.openTime) }
    var close by remember(current) { mutableStateOf(current.closeTime) }

    @Composable fun Toggle(label: String, sub: String, v: Boolean, on: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(label, style = MaterialTheme.typography.titleSmall); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Switch(v, on)
        }
    }
    @Composable fun Num(label: String, v: String, set: (String) -> Unit, suffix: String = "", decimal: Boolean = false) =
        OutlinedTextField(v, { set(it.filter { c -> c.isDigit() || (decimal && (c == '.' || c == '-')) }.take(12)) }, label = { Text(label) }, suffix = { Text(suffix) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number), modifier = Modifier.fillMaxWidth())

    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Delivery & ordering", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Toggle("Delivery", "Accept home / hostel delivery orders", s.deliveryEnabled) { s = s.copy(deliveryEnabled = it) }
            Toggle("Takeaway", "Accept pickup orders", s.takeawayEnabled) { s = s.copy(takeawayEnabled = it) }
            Toggle("Online payment", "UPI, cards, net banking via Razorpay", s.onlinePaymentEnabled) { s = s.copy(onlinePaymentEnabled = it) }
            Toggle("Cash on delivery / pickup", "Pay when receiving the food", s.codEnabled) { s = s.copy(codEnabled = it) }
            HorizontalDivider()
            Num("Delivery radius", maxR, { maxR = it }, "km", decimal = true)
            Num("Free delivery within", freeR, { freeR = it }, "km", decimal = true)
            Num("Delivery charge beyond free radius", charge, { charge = it }, "₹")
            Num("Minimum order value", minOrder, { minOrder = it }, "₹")
            Num("Preparation time", prep, { prep = it }, "min")
            Num("Delivery travel time", del, { del = it }, "min")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(open, { open = it.take(5) }, label = { Text("Opens (HH:mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(close, { close = it.take(5) }, label = { Text("Closes (HH:mm)") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("Restaurant location (used to measure delivery distance)", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { Num("Latitude", lat, { lat = it }, decimal = true) }
                Box(Modifier.weight(1f)) { Num("Longitude", lng, { lng = it }, decimal = true) }
            }
            val timeOk = Regex("^([01]\\d|2[0-3]):[0-5]\\d$").let { it.matches(open) && it.matches(close) }
            val parsed = runCatching {
                s.copy(maxRadiusKm = maxR.toDouble(), freeRadiusKm = freeR.toDouble(), chargeBeyondFree = charge.toInt(), minOrderValue = minOrder.toInt(),
                    prepMinutes = prep.toInt(), deliveryMinutes = del.toInt(), restaurantLat = lat.toDouble(), restaurantLng = lng.toDouble(), openTime = open, closeTime = close)
            }.getOrNull()?.takeIf { timeOk && it.maxRadiusKm in 0.0..50.0 && it.freeRadiusKm >= 0 && it.restaurantLat in -90.0..90.0 && it.restaurantLng in -180.0..180.0 }
            if (parsed == null) Text("Check the values above.", color = MaterialTheme.colorScheme.error)
            PrimaryButton("Save settings", enabled = parsed != null, loading = busy == "delivery", onClick = {
                scope.launch { if (vm.saveDelivery(parsed!!)) host.showSnackbar("Saved. Customers see the change right away.") }
            })
        }
    }
}

private fun trimNum(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

@Composable
fun AdminCouponsScreen(vm: AdminViewModel, onBack: () -> Unit) {
    val list by vm.coupons.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<Coupon?>(null) }
    var creating by remember { mutableStateOf(false) }
    AdminErrorSnackbar(vm, host)
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Coupons", onBack) }, snackbarHost = { SnackbarHost(host) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New coupon") }) }) { pad ->
        if (list.isEmpty()) EmptyState(Icons.Outlined.LocalOffer, "No coupons", "Create percentage or flat discounts with a minimum order and expiry.", Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.code }) { c ->
                Card(onClick = { editing = c }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.code, style = MaterialTheme.typography.titleMedium)
                            Text((if (c.type == CouponType.PERCENT) "${c.value}%" else rupees(c.value)) + " off · min ${rupees(c.minOrder)}" +
                                (c.expiresAt?.let { " · till ${formatDate(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
                            Text(if (c.public) "Shown to customers" else "Hidden (code only)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(c.active, { v -> scope.launch { vm.saveCoupon(c.copy(active = v)) } })
                    }
                }
            }
        }
    }
    if (creating || editing != null) CouponDialog(editing, onDismiss = { creating = false; editing = null },
        onDelete = { code -> scope.launch { vm.deleteCoupon(code) }; editing = null },
        onSave = { cp -> scope.launch { if (vm.saveCoupon(cp)) { creating = false; editing = null } } })
}

@Composable
private fun CouponDialog(existing: Coupon?, onDismiss: () -> Unit, onDelete: (String) -> Unit, onSave: (Coupon) -> Unit) {
    var code by remember { mutableStateOf(existing?.code.orEmpty()) }
    var type by remember { mutableStateOf(existing?.type ?: CouponType.PERCENT) }
    var value by remember { mutableStateOf(existing?.value?.toString().orEmpty()) }
    var minOrder by remember { mutableStateOf(existing?.minOrder?.toString() ?: "0") }
    var maxDisc by remember { mutableStateOf(existing?.maxDiscount?.toString() ?: "0") }
    var days by remember { mutableStateOf(if (existing?.expiresAt == null) "" else (((existing.expiresAt - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0)).toString()) }
    var public by remember { mutableStateOf(existing?.public ?: true) }
    var desc by remember { mutableStateOf(existing?.description.orEmpty()) }
    val v = value.toIntOrNull()
    val valid = code.length in 3..20 && v != null && v > 0 && (type == CouponType.FLAT || v <= 100)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New coupon" else "Edit ${existing.code}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(code, { code = it.uppercase().filter(Char::isLetterOrDigit).take(20) }, label = { Text("Code") }, enabled = existing == null, singleLine = true)
                Row { CouponType.entries.forEach { t -> FilterChip(type == t, { type = t }, label = { Text(if (t == CouponType.PERCENT) "Percent" else "Flat ₹") }); Spacer(Modifier.width(8.dp)) } }
                OutlinedTextField(value, { value = it.filter(Char::isDigit).take(5) }, label = { Text(if (type == CouponType.PERCENT) "Discount %" else "Discount ₹") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(minOrder, { minOrder = it.filter(Char::isDigit).take(5) }, label = { Text("Minimum order ₹") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                if (type == CouponType.PERCENT) OutlinedTextField(maxDisc, { maxDisc = it.filter(Char::isDigit).take(5) }, label = { Text("Max discount ₹ (0 = no cap)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(days, { days = it.filter(Char::isDigit).take(3) }, label = { Text("Valid for days (empty = no expiry)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(desc, { desc = it.take(100) }, label = { Text("Short description") })
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Show in app's coupon list", Modifier.weight(1f)); Switch(public, { public = it }) }
                if (existing != null) TextButton(onClick = { onDelete(existing.code) }) { Text("Delete coupon", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = {
            val exp = days.toIntOrNull()?.let { d -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, d); set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }.timeInMillis }
            onSave(Coupon(code, type, v!!, minOrder.toIntOrNull() ?: 0, maxDisc.toIntOrNull() ?: 0, exp, existing?.active ?: true, public, desc.trim()))
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AdminBookingsScreen(vm: AdminViewModel, onBack: () -> Unit) {
    val list by vm.reservations.collectAsState()
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    val context = LocalContext.current
    var responding by remember { mutableStateOf<Pair<Reservation, BookingStatus>?>(null) }
    var showAll by remember { mutableStateOf(false) }
    AdminErrorSnackbar(vm, host)
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Bookings & catering", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        val shown = list?.filter { showAll || it.status == BookingStatus.PENDING || it.status == BookingStatus.CONFIRMED }
        Column(Modifier.padding(pad)) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!showAll, { showAll = false }, label = { Text("Open") }); FilterChip(showAll, { showAll = true }, label = { Text("All") })
            }
            when {
                shown == null -> LoadingBox()
                shown.isEmpty() -> EmptyState(Icons.Outlined.EventSeat, "No booking requests", "Table, party hall and catering requests appear here.")
                else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shown, key = { it.id }) { r ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.type.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    Pill(r.status.label, when (r.status) { BookingStatus.CONFIRMED -> VegGreen; BookingStatus.PENDING -> GoldDark; else -> MaterialTheme.colorScheme.error })
                                }
                                Text("${r.date} · ${prettyTime(r.time)} · ${r.guests} guests", style = MaterialTheme.typography.bodyLarge)
                                Text("${r.name} · +91 ${r.phone}", style = MaterialTheme.typography.bodyMedium)
                                if (r.notes.isNotBlank()) Text("“${r.notes}”", style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    TextButton(onClick = { context.dial(r.phone) }) { Text("Call") }
                                    Spacer(Modifier.weight(1f))
                                    if (r.status == BookingStatus.PENDING) {
                                        OutlinedButton(onClick = { responding = r to BookingStatus.REJECTED }, enabled = busy != r.id) { Text("Decline") }
                                        Button(onClick = { responding = r to BookingStatus.CONFIRMED }, enabled = busy != r.id) { Text("Confirm") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    responding?.let { (r, s) ->
        var note by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { responding = null },
            title = { Text(if (s == BookingStatus.CONFIRMED) "Confirm booking" else "Decline booking") },
            text = { OutlinedTextField(note, { note = it.take(200) }, label = { Text("Message to customer (optional)") }, minLines = 2) },
            confirmButton = { TextButton(onClick = { responding = null; scope.launch { vm.setReservation(r, s, note.trim()) } }) { Text(if (s == BookingStatus.CONFIRMED) "Confirm" else "Decline") } },
            dismissButton = { TextButton(onClick = { responding = null }) { Text("Back") } })
    }
}

@Composable
fun AdminCustomersScreen(vm: AdminViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val list by vm.customers.collectAsState()
    var q by remember { mutableStateOf("") }
    val host = remember { SnackbarHostState() }
    AdminErrorSnackbar(vm, host)
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Customers", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(q, { q = it }, placeholder = { Text("Search name or phone") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp))
            val shown = list?.filter { q.isBlank() || it.name.contains(q, true) || it.phone.contains(q) }
            when {
                shown == null -> LoadingBox()
                shown.isEmpty() -> EmptyState(Icons.Outlined.People, "No customers found", "Customers appear after their first login.")
                else -> LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp)) {
                    items(shown, key = { it.uid }) { c ->
                        ListItem(headlineContent = { Text(c.name.ifBlank { "(no name)" }) }, supportingContent = { Column {
                                if (c.phone.isNotBlank()) Text(c.phone)
                                if (c.createdAt > 0) Text("Joined ${formatDateTime(c.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } },
                            leadingContent = { com.parichayam.cafe.ui.screens.ProfileAvatar(c.asProfile(), 44.dp) }, modifier = Modifier.clickableNoRipple { onOpen(c.uid) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun AdminCustomerScreen(vm: AdminViewModel, uid: String, onBack: () -> Unit, onOpenOrder: (String) -> Unit) {
    val c = vm.customers.collectAsState().value?.firstOrNull { it.uid == uid }
    val orders by remember(uid) { vm.customerOrders(uid) }.collectAsState(initial = null)
    val context = LocalContext.current
    Scaffold(containerColor = Canvas, topBar = { BackTopBar(c?.name?.ifBlank { null } ?: "Customer", onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            com.parichayam.cafe.ui.screens.ProfileAvatar(c?.asProfile(), 72.dp)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(c?.name?.ifBlank { null } ?: "(no name)", style = MaterialTheme.typography.titleLarge)
                                if ((c?.createdAt ?: 0L) > 0) Text("Joined ${formatDateTime(c!!.createdAt)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(c?.phone.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        if (!c?.email.isNullOrBlank()) Text(c!!.email)
                        val o = orders ?: emptyList()
                        Text("${o.size} orders · ${rupees(o.filter { it.countsAsRevenue() }.sumOf { it.total })} spent", style = MaterialTheme.typography.bodyMedium)
                        c?.phone?.takeIf { it.isNotBlank() }?.let { p -> TextButton(onClick = { context.dial(p) }, contentPadding = PaddingValues(0.dp)) { Text("Call customer") } }
                    }
                }
            }
            when {
                orders == null -> item { LoadingBox() }
                else -> items(orders!!, key = { it.id }) { o ->
                    Card(onClick = { onOpenOrder(o.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("#${o.number} · ${rupees(o.total)}", style = MaterialTheme.typography.titleSmall)
                                Text(formatDateTime(o.createdAt) + " · " + o.summary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                            Pill(o.status.label(o.type), statusColor(o.status))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminReportsScreen(vm: AdminViewModel, onBack: () -> Unit) {
    val report by vm.report.collectAsState()
    val busy by vm.busy.collectAsState()
    val host = remember { SnackbarHostState() }
    AdminErrorSnackbar(vm, host)
    val ranges = listOf("Today", "Last 7 days", "This month", "Last 30 days")
    var range by remember { mutableStateOf(ranges[0]) }
    LaunchedEffect(range) {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val from = when (range) {
            "Today" -> cal.timeInMillis
            "Last 7 days" -> cal.apply { add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis
            "This month" -> cal.apply { set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
            else -> cal.apply { add(Calendar.DAY_OF_YEAR, -29) }.timeInMillis
        }
        vm.loadReport(from, now)
    }
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Reports", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ranges.forEach { r -> FilterChip(range == r, { range = r }, label = { Text(r) }) } }
            val r = report
            if (r == null) { if (busy == "report") LoadingBox() else Text("No data.", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
            Card(colors = CardDefaults.cardColors(containerColor = HeroGreen)) {
                Column(Modifier.padding(18.dp)) {
                    Text(rupees(r.revenue), style = MaterialTheme.typography.headlineMedium, color = GoldLight)
                    Text("Revenue · ${r.orders} orders · avg ${rupees(r.averageOrder)}", color = androidx.compose.ui.graphics.Color.White)
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Payments", style = MaterialTheme.typography.titleMedium)
                    BillRow("Online (Razorpay)", rupees(r.onlineRevenue)); BillRow("Cash / pay on delivery", rupees(r.codRevenue))
                    BillRow("Delivery orders", "${r.deliveryOrders}"); BillRow("Takeaway orders", "${r.takeawayOrders}")
                    BillRow("Cancelled orders", "${r.cancelled}")
                }
            }
            if (r.daily.size > 1) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Daily sales", style = MaterialTheme.typography.titleMedium)
                    val max = r.daily.maxOf { it.second }.coerceAtLeast(1)
                    r.daily.forEach { (day, v) ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                            Text(day, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(64.dp))
                            LinearProgressIndicator(progress = { v / max.toFloat() }, modifier = Modifier.weight(1f).height(10.dp), color = Gold, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                            Text(rupees(v), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp).width(72.dp))
                        }
                    }
                }
            }
            if (r.bestSellers.isNotEmpty()) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Best-selling items", style = MaterialTheme.typography.titleMedium)
                    r.bestSellers.forEachIndexed { i, (n, q) -> BillRow("${i + 1}. $n", "$q sold") }
                }
            }
            if (r.cancelReasons.isNotEmpty()) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Cancellation reasons", style = MaterialTheme.typography.titleMedium)
                    r.cancelReasons.forEach { (n, q) -> BillRow(n, "$q") }
                }
            }
        }
    }
}
