@file:OptIn(ExperimentalMaterial3Api::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.parichayam.cafe.ui.delivery

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.maps.model.LatLng
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.remote.friendly
import com.parichayam.cafe.delivery.LiveLocation
import com.parichayam.cafe.delivery.LocationShareService
import com.parichayam.cafe.di.AppContainer
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.screens.DeliveryMap
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class DeliveryViewModel(private val c: AppContainer) : ViewModel() {
    val user = c.auth.user
    val profile = c.auth.profile
    private fun <T> perUser(empty: T, f: (String) -> Flow<T>): StateFlow<T?> = user.flatMapLatest { u ->
        if (u == null || !u.isDelivery) flowOf(empty) else f(u.uid).catch { emit(empty) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val mine = perUser(emptyList()) { c.delivery.mine(it) }
    val available = perUser(emptyList()) { c.delivery.available() }
    val today = perUser(emptyList()) { c.delivery.deliveredToday(it) }

    private val _busy = MutableStateFlow<String?>(null)
    val busy = _busy.asStateFlow()

    fun order(id: String) = c.delivery.order(id).catch { emit(null) }

    /** Returns an error message, or null on success. */
    suspend fun act(orderId: String, action: String): String? {
        _busy.value = orderId
        return try { c.delivery.action(orderId, action); null } catch (e: Exception) { e.friendly() } finally { _busy.value = null }
    }

    fun signOut() = c.auth.signOut()
}

private fun Order.statusText() = when (status) {
    OrderStatus.CONFIRMED -> "Accepted by kitchen"
    OrderStatus.PREPARING -> "Being prepared"
    OrderStatus.OUT_FOR_DELIVERY -> "On the way"
    OrderStatus.COMPLETED -> "Delivered"
    OrderStatus.CANCELLED -> "Cancelled"
    else -> status.label(type)
}

private fun Order.kmFromRestaurant(): Double? = address?.takeIf { it.lat != null && it.lng != null }?.let {
    Geo.distanceKm(RestaurantInfo.LAT, RestaurantInfo.LNG, it.lat!!, it.lng!!)
}

@Composable
fun DeliveryDashboardScreen(vm: DeliveryViewModel, onOpen: (String) -> Unit, onSignedOut: () -> Unit) {
    val profile by vm.profile.collectAsState()
    val mine by vm.mine.collectAsState()
    val available by vm.available.collectAsState()
    val today by vm.today.collectAsState()
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    var confirmLogout by remember { mutableStateOf(false) }
    // Leave only once the sign-out has finished; leaving earlier sent the still-signed-in partner straight back here.
    var loggingOut by remember { mutableStateOf(false) }
    val user by vm.user.collectAsState()
    LaunchedEffect(loggingOut, user) { if (loggingOut && user == null) onSignedOut() }
    LightStatusBarIcons()

    Scaffold(containerColor = Canvas, snackbarHost = { SnackbarHost(host) }, contentWindowInsets = WindowInsets(0)) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Column(Modifier.fillMaxWidth().background(HeroGreen).statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 56.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Hi, ${profile?.name?.substringBefore(' ')?.ifBlank { null } ?: "there"}", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                            Text("Parichayam delivery partner", style = MaterialTheme.typography.bodyMedium, color = GoldLight)
                        }
                        IconButton(onClick = { confirmLogout = true }) { Icon(Icons.Outlined.Logout, "Log out", tint = Color.White) }
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp).offset(y = (-40).dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cash = today.orEmpty().sumOf { it.cashCollected ?: 0 }
                    Stat("Active", "${mine.orEmpty().size}", Modifier.weight(1f))
                    Stat("Delivered today", "${today.orEmpty().size}", Modifier.weight(1f))
                    Stat("Cash today", rupees(cash), Modifier.weight(1f))
                }
            }
            item { SectionTitle("Your deliveries", Modifier.offset(y = (-24).dp)) }
            when {
                mine == null -> item { LoadingBox(Modifier.height(120.dp)) }
                mine!!.isEmpty() -> item { Hint("No deliveries assigned to you. Accept one below, or the restaurant will assign one to you.", Modifier.offset(y = (-24).dp)) }
                else -> items(mine!!, key = { "m" + it.id }) { o ->
                    JobCard(o, Modifier.offset(y = (-24).dp), onClick = { onOpen(o.id) }) {
                        PrimaryButton(if (o.status == OrderStatus.OUT_FOR_DELIVERY) "Continue delivery" else "Open order", onClick = { onOpen(o.id) })
                    }
                }
            }
            item { SectionTitle("Available to accept", Modifier.offset(y = (-12).dp)) }
            when {
                available == null -> item { LoadingBox(Modifier.height(120.dp)) }
                available!!.isEmpty() -> item { Hint("Nothing waiting right now. You'll get a notification when a new delivery is ready.", Modifier.offset(y = (-12).dp)) }
                else -> items(available!!, key = { "a" + it.id }) { o ->
                    JobCard(o, Modifier.offset(y = (-12).dp), onClick = { onOpen(o.id) }) {
                        PrimaryButton("Accept delivery", loading = busy == o.id, onClick = {
                            scope.launch { host.showSnackbar(vm.act(o.id, "ACCEPT") ?: "Order #${o.number} is yours. Pick it up from the counter when it's ready.") }
                        })
                    }
                }
            }
            if (!today.isNullOrEmpty()) {
                item { SectionTitle("Delivered today", Modifier) }
                items(today!!, key = { "t" + it.id }) { o ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(CardColor).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = VegGreen)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("#${o.number} · ${o.customerName}", style = MaterialTheme.typography.titleSmall)
                            Text(formatTime(o.completedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(o.cashCollected?.let { "Cash ${rupees(it)}" } ?: "Paid online", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Log out?") },
        text = { Text("You won't get new delivery alerts on this phone until you log in again.") },
        confirmButton = { TextButton(onClick = { confirmLogout = false; loggingOut = true; vm.signOut() }) { Text("Log out") } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancel") } },
    )
    if (loggingOut) androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
        Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), color = CardColor) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = Forest)
                Spacer(Modifier.width(16.dp))
                Text("Logging out…", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Card(colors = CardDefaults.cardColors(containerColor = CardColor), elevation = CardDefaults.cardElevation(2.dp), modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier) =
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp))

@Composable
private fun Hint(text: String, modifier: Modifier) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(horizontal = 20.dp, vertical = 4.dp))

@Composable
private fun PaymentTag(o: Order) {
    val cod = o.paymentMethod == PaymentMethod.COD
    Text(
        when {
            o.status == OrderStatus.COMPLETED -> if (cod) "Cash collected ${rupees(o.cashCollected ?: o.total)}" else "Paid online"
            cod -> "Collect ${rupees(o.total)} cash"
            else -> "Paid online · don't collect cash"
        },
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        color = if (cod) GoldDark else Forest,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (cod) GoldLight.copy(alpha = 0.35f) else GreenTint).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun JobCard(o: Order, modifier: Modifier, onClick: () -> Unit, action: @Composable () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = CardColor), modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${o.number}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Pill(o.statusText(), if (o.status == OrderStatus.OUT_FOR_DELIVERY) VegGreen else Forest)
            }
            Text(o.customerName, style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.LocationOn, null, tint = NonVegRed, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(listOfNotNull(o.address?.oneLine, o.kmFromRestaurant()?.let { "%.1f km".format(it) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PaymentTag(o)
                Spacer(Modifier.weight(1f))
                Text("${o.itemCount} item${if (o.itemCount == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

@Composable
fun DeliveryOrderScreen(vm: DeliveryViewModel, orderId: String, onBack: () -> Unit) {
    val order by remember(orderId) { vm.order(orderId) }.collectAsState(initial = null)
    val user by vm.user.collectAsState()
    val busy by vm.busy.collectAsState()
    val sharing by LocationShareService.activeOrderId.collectAsState()
    val lastSent by LocationShareService.lastSent.collectAsState()
    val rider by remember(orderId) { LiveLocation.observe(orderId) }.collectAsState(initial = null)
    val route by remember(orderId) { LiveLocation.route(orderId) }.collectAsState(initial = null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    var confirmDeliver by remember { mutableStateOf(false) }
    var pendingPickup by remember { mutableStateOf(false) }
    var locationDenied by remember { mutableStateOf(false) }

    fun startSharing(o: Order) = LocationShareService.start(context, o.id, o.number, target = "delivery")
    suspend fun pickUp(o: Order, canShare: Boolean) {
        val err = vm.act(o.id, "PICKED_UP")
        if (err != null) { host.showSnackbar(err); return }
        if (canShare) startSharing(o)
        host.showSnackbar(if (canShare) "Delivery started. The customer can now follow you on the map." else "Delivery started, but location is off, so the customer can't see you on the map.")
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val ok = granted[Manifest.permission.ACCESS_FINE_LOCATION] == true || granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        locationDenied = !ok
        val o = order
        if (o != null) {
            if (pendingPickup) { pendingPickup = false; scope.launch { pickUp(o, ok) } }
            else if (ok) startSharing(o)
        }
    }
    fun requestLocation() = permission.launch(buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray())

    Scaffold(containerColor = Canvas, topBar = { BackTopBar(order?.let { "Order #${it.number}" } ?: "Order", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        val o = order
        if (o == null) { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        val mine = o.riderUid != null && o.riderUid == user?.uid
        val home = o.address?.takeIf { it.lat != null && it.lng != null }?.let { LatLng(it.lat!!, it.lng!!) }
        val onTrip = o.status == OrderStatus.OUT_FOR_DELIVERY
        val sharingThis = sharing == o.id
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            DeliveryMap(home, rider?.takeIf { onTrip }?.let { LatLng(it.lat, it.lng) }, route?.takeIf { onTrip }, height = 240.dp)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Status + payment
                Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(o.statusText(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            if (onTrip && route != null) Text("${route!!.minutesLeft(System.currentTimeMillis())} min · ${"%.1f".format(route!!.distanceMeters / 1000.0)} km", style = MaterialTheme.typography.titleSmall, color = Forest)
                        }
                        PaymentTag(o)
                        if (onTrip && mine) Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(if (sharingThis) VegGreen else NonVegRed, CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (sharingThis) "Sharing live location" + (lastSent?.let { " · updated ${((System.currentTimeMillis() - it) / 1000).coerceAtLeast(0)} s ago" } ?: "")
                                else "Live location is off",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                            )
                            if (!sharingThis) TextButton(onClick = { if (LocationShareService.hasPermission(context)) startSharing(o) else requestLocation() }) { Text("Turn on") }
                        }
                        if (locationDenied) Text("Location permission is off. Allow it in Settings › Apps › Parichayam › Permissions so customers can track you.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                // Customer
                Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Deliver to", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(o.address?.name?.ifBlank { null } ?: o.customerName, style = MaterialTheme.typography.titleMedium)
                        o.address?.let { a ->
                            Text(listOf(a.line, a.hostel).filter { it.isNotBlank() }.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                            if (a.landmark.isNotBlank()) Text("Landmark: ${a.landmark}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (o.instructions.isNotBlank()) Text("Note: ${o.instructions}", style = MaterialTheme.typography.bodySmall, color = GoldDark)
                        Spacer(Modifier.height(6.dp))
                        val callPhone = o.address?.phone?.ifBlank { null } ?: o.phone
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { context.dial(callPhone) }, modifier = Modifier.weight(1f), enabled = mine) {
                                Icon(Icons.Outlined.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Call")
                            }
                            Button(onClick = { home?.let { context.navigateTo(it.latitude, it.longitude) } }, modifier = Modifier.weight(1f), enabled = home != null,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandFill, contentColor = OnBrandFill)) {
                                Icon(Icons.Outlined.Navigation, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Navigate")
                            }
                        }
                    }
                }
                // Items
                Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Items (${o.itemCount})", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        o.lines.forEach { l -> Text("${l.qty} × ${l.name}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Hairline)
                        Row { Text("Order total", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text(rupees(o.total), style = MaterialTheme.typography.titleSmall) }
                    }
                }
                // Actions
                when {
                    o.status == OrderStatus.COMPLETED -> InfoBanner("Delivered at ${formatTime(o.completedAt)}. Thank you!")
                    o.status == OrderStatus.CANCELLED -> ErrorBanner("This order was cancelled. Return the food to the restaurant.")
                    o.riderUid == null -> PrimaryButton("Accept delivery", loading = busy == o.id, onClick = {
                        scope.launch { host.showSnackbar(vm.act(o.id, "ACCEPT") ?: "Order #${o.number} is yours. Pick it up from the counter when it's ready.") }
                    })
                    !mine -> InfoBanner("This order is assigned to another delivery partner.")
                    onTrip -> PrimaryButton("Mark delivered", loading = busy == o.id, onClick = { confirmDeliver = true })
                    else -> {
                        Text("Pick up the packed order at the counter, then tap below. The customer will be notified and can follow you live.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PrimaryButton("Picked up · start delivery", loading = busy == o.id, onClick = {
                            if (LocationShareService.hasPermission(context)) scope.launch { pickUp(o, true) }
                            else { pendingPickup = true; requestLocation() }
                        })
                        TextButton(onClick = { scope.launch { vm.act(o.id, "RELEASE")?.let { host.showSnackbar(it) } ?: onBack() } }, modifier = Modifier.fillMaxWidth()) {
                            Text("I can't take this order", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        if (confirmDeliver) AlertDialog(
            onDismissRequest = { confirmDeliver = false },
            title = { Text("Mark as delivered?") },
            text = { Text(if (o.paymentMethod == PaymentMethod.COD) "Confirm you have handed over the order and collected ${rupees(o.total)} in cash." else "Confirm you have handed over the order. It is already paid online.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeliver = false
                    scope.launch {
                        val err = vm.act(o.id, "DELIVERED")
                        if (err == null) { LocationShareService.stop(context); host.showSnackbar("Delivered. Great job!") } else host.showSnackbar(err)
                    }
                }) { Text(if (o.paymentMethod == PaymentMethod.COD) "Yes, cash collected" else "Yes, delivered") }
            },
            dismissButton = { TextButton(onClick = { confirmDeliver = false }) { Text("Cancel") } },
        )
    }
}

/**
 * Delivery partners must share location: blocks the delivery screens until the
 * location permission is granted and the phone's GPS is on. Re-checks whenever the app resumes.
 */
@Composable
fun DeliveryLocationGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    fun gpsOn(): Boolean {
        val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
        return androidx.core.location.LocationManagerCompat.isLocationEnabled(lm)
    }
    var permitted by remember { mutableStateOf(LocationShareService.hasPermission(context)) }
    var gps by remember { mutableStateOf(gpsOn()) }
    var asked by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        permitted = LocationShareService.hasPermission(context); gps = gpsOn()
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        asked = true
        permitted = granted.values.any { it } || LocationShareService.hasPermission(context)
    }
    fun request() = launcher.launch(buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray())
    LaunchedEffect(Unit) { if (!permitted) request() }

    if (permitted && gps) { content(); return }
    Surface(color = Canvas, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(96.dp).clip(CircleShape).background(GreenTint), contentAlignment = Alignment.Center) {
                Icon(if (permitted) Icons.Outlined.LocationOff else Icons.Outlined.LocationOn, null, tint = Forest, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.height(22.dp))
            Text(if (permitted) "Turn on GPS" else "Location is required",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.height(10.dp))
            Text(
                if (permitted) "Your phone's location (GPS) is off. Turn it on to see orders and deliver them."
                else "Delivery partners must share their location so customers can track their orders live. Allow location to continue.",
                style = MaterialTheme.typography.bodyMedium, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(26.dp))
            if (!permitted) {
                PrimaryButton("Allow location", onClick = { request() })
                if (asked) {
                    Spacer(Modifier.height(10.dp))
                    Text("If no prompt appears, open Settings › Permissions › Location and choose \"Allow only while using the app\".",
                        style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    TextButton(onClick = {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package", context.packageName, null)))
                    }) { Text("Open app settings", color = Forest, fontWeight = FontWeight.SemiBold) }
                }
            } else {
                PrimaryButton("Turn on location", onClick = {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                })
            }
        }
    }
}
