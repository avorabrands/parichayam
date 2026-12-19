@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.parichayam.cafe.ui.admin

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import android.media.RingtoneManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlin.math.roundToInt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.screens.statusColor
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.*
import kotlinx.coroutines.launch

/** Blocks the admin area for anyone without a staff/admin role claim. */
@Composable
fun StaffGuard(vm: AdminViewModel, adminOnly: Boolean = false, onBack: () -> Unit, content: @Composable () -> Unit) {
    val user by vm.user.collectAsState()
    val ok = if (adminOnly) user?.isAdmin == true else user?.isStaff == true
    if (ok) content() else Column(Modifier.fillMaxSize().systemBarsPadding()) {
        BackTopBar("Restricted", onBack)
        EmptyState(Icons.Outlined.Lock, "Staff only", if (adminOnly) "This section needs admin access." else "This area is for Parichayam staff.")
    }
}

@Composable
fun AdminErrorSnackbar(vm: AdminViewModel, host: SnackbarHostState) {
    val err by vm.error.collectAsState()
    LaunchedEffect(err) { err?.let { host.showSnackbar(it); vm.clearError() } }
}

/** Plays an alert sound whenever a new order arrives while the dashboard is open. */
@Composable
private fun NewOrderAlert(orders: List<Order>?) {
    val context = LocalContext.current
    var known by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(orders) {
        val placed = orders?.filter { it.status == OrderStatus.PLACED }?.map { it.id }?.toSet() ?: return@LaunchedEffect
        val prev = known
        if (prev != null && (placed - prev).isNotEmpty()) {
            runCatching {
                RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play()
            }
        }
        known = (prev ?: emptySet()) + placed
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier, icon: ImageVector? = null, highlight: Boolean = false, alert: Boolean = false) {
    val green = LocalPalette.current.isGreen
    val container = when {
        highlight -> HeroGreen
        alert -> if (green) Gold.copy(alpha = .18f) else GoldLight.copy(alpha = .35f)
        else -> CardColor
    }
    Card(modifier, colors = CardDefaults.cardColors(containerColor = container, contentColor = if (highlight) Color.White else Ink),
        border = if (highlight || alert) null else BorderStroke(1.dp, Hairline)) {
        Column(Modifier.padding(14.dp)) {
            if (icon != null) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(if (highlight) Color.White.copy(alpha = .12f) else GreenTint), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(18.dp), tint = if (highlight) GoldLight else Forest)
                }
                Spacer(Modifier.height(10.dp))
            }
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                color = when { highlight -> GoldLight; alert -> if (green) GoldLight else GoldDark; else -> Forest })
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (highlight) Color.White.copy(alpha = .8f) else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun AdminDashboardScreen(vm: AdminViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val orders by vm.orders.collectAsState()
    val stats by vm.stats.collectAsState()
    val user by vm.user.collectAsState()
    val host = remember { SnackbarHostState() }
    AdminErrorSnackbar(vm, host)
    NewOrderAlert(orders)
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Restaurant dashboard", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (stats.pending > 0) Card(onClick = { onNavigate("admin/orders") }, colors = CardDefaults.cardColors(containerColor = Gold, contentColor = ForestDark)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.NotificationsActive, null); Spacer(Modifier.width(12.dp))
                    Text("${stats.pending} new order${if (stats.pending == 1) "" else "s"} waiting for you", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("Open")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Today's revenue", rupees(stats.todayRevenue), Modifier.weight(1f), Icons.Outlined.CurrencyRupee, highlight = true)
                StatCard("This month", rupees(stats.monthRevenue), Modifier.weight(1f), Icons.Outlined.CalendarMonth, highlight = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Today's orders", "${stats.todayOrders}", Modifier.weight(1f), Icons.Outlined.Receipt)
                StatCard("Pending", "${stats.pending}", Modifier.weight(1f), Icons.Outlined.HourglassTop, alert = stats.pending > 0)
                StatCard("In progress", "${stats.inProgress}", Modifier.weight(1f), Icons.Outlined.SoupKitchen)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Completed today", "${stats.completedToday}", Modifier.weight(1f), Icons.Outlined.TaskAlt)
                StatCard("Cancelled today", "${stats.cancelledToday}", Modifier.weight(1f), Icons.Outlined.Block)
            }
            Text("Manage", style = MaterialTheme.typography.titleLarge)
            val tiles = buildList {
                add(Triple(Icons.Outlined.Receipt, "Orders", "admin/orders"))
                add(Triple(Icons.Outlined.EventSeat, "Bookings", "admin/bookings"))
                add(Triple(Icons.Outlined.StarOutline, "Ratings", "admin/ratings"))
                if (user?.isAdmin == true) {
                    add(Triple(Icons.Outlined.RestaurantMenu, "Menu", "admin/menu"))
                    add(Triple(Icons.Outlined.ViewCarousel, "Home banners", "admin/banners"))
                    add(Triple(Icons.Outlined.DeliveryDining, "Delivery partners", "admin/partners"))
                    add(Triple(Icons.Outlined.AdminPanelSettings, "Admins", "admin/admins"))
                    add(Triple(Icons.Outlined.TwoWheeler, "Delivery settings", "admin/delivery"))
                    add(Triple(Icons.Outlined.LocalOffer, "Coupons", "admin/coupons"))
                    add(Triple(Icons.Outlined.People, "Customers", "admin/customers"))
                    add(Triple(Icons.Outlined.BarChart, "Reports", "admin/reports"))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 3) {
                tiles.forEach { (icon, label, route) -> Tile(icon, label, Modifier.weight(1f)) { onNavigate(route) } }
            }
            if (stats.popular.isNotEmpty()) {
                Text("Popular this month", style = MaterialTheme.typography.titleLarge)
                Card(colors = CardDefaults.cardColors(containerColor = CardColor, contentColor = Ink), border = BorderStroke(1.dp, Hairline)) {
                    Column(Modifier.padding(16.dp)) {
                        val max = stats.popular.maxOf { it.second }.coerceAtLeast(1)
                        stats.popular.forEach { (name, n) ->
                            Text("$name · $n sold", style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(progress = { n / max.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(8.dp), color = Gold, trackColor = GreenTint)
                        }
                    }
                }
            }
            Text("Recent orders", style = MaterialTheme.typography.titleLarge)
            when {
                orders == null -> LoadingBox()
                orders!!.isEmpty() -> Text("No orders yet this month.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> orders!!.take(8).forEach { o -> OrderMiniRow(o) { onNavigate("admin/order/${o.id}") } }
            }
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, colors = CardDefaults.cardColors(containerColor = CardColor, contentColor = Ink),
        border = BorderStroke(1.dp, Hairline)) {
        Column(Modifier.padding(vertical = 16.dp, horizontal = 6.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(GreenTint), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Forest, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, minLines = 2)
        }
    }
}

@Composable
private fun OrderMiniRow(o: Order, onClick: () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = CardColor, contentColor = Ink), border = BorderStroke(1.dp, Hairline)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("#${o.number} · ${o.customerName}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${formatTime(o.createdAt)} · ${o.type.label} · ${rupees(o.total)}", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Pill(o.status.label(o.type), statusColor(o.status))
        }
    }
}

private enum class QueueTab(val label: String) { NEW("New"), ACTIVE("In progress"), DONE("Completed"), CANCELLED("Cancelled") }

@Composable
fun AdminOrdersScreen(vm: AdminViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val orders by vm.orders.collectAsState()
    val busy by vm.busy.collectAsState()
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(QueueTab.NEW) }
    var rejecting by remember { mutableStateOf<Order?>(null) }
    var handingOver by remember { mutableStateOf<Order?>(null) }
    AdminErrorSnackbar(vm, host)
    NewOrderAlert(orders)
    val list = (orders ?: emptyList()).filter {
        when (tab) {
            QueueTab.NEW -> it.status == OrderStatus.PLACED
            QueueTab.ACTIVE -> it.status in listOf(OrderStatus.CONFIRMED, OrderStatus.PREPARING, OrderStatus.READY, OrderStatus.OUT_FOR_DELIVERY)
            QueueTab.DONE -> it.status == OrderStatus.COMPLETED
            QueueTab.CANCELLED -> it.status == OrderStatus.CANCELLED
        }
    }.let { if (tab == QueueTab.NEW || tab == QueueTab.ACTIVE) it.sortedBy { o -> o.createdAt } else it }

    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Orders", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        Column(Modifier.padding(pad)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 12.dp) {
                QueueTab.entries.forEach { t ->
                    val n = (orders ?: emptyList()).count { o -> when (t) {
                        QueueTab.NEW -> o.status == OrderStatus.PLACED
                        QueueTab.ACTIVE -> o.status.isActive && o.status != OrderStatus.PLACED
                        else -> false } }
                    Tab(tab == t, { tab = t }, text = { Text(if (n > 0) "${t.label} ($n)" else t.label) })
                }
            }
            if (orders == null) LoadingBox()
            else if (list.isEmpty()) EmptyState(Icons.Outlined.Receipt, "Nothing here", if (tab == QueueTab.NEW) "New orders will appear here with a sound alert." else "No orders in this list.")
            else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(list, key = { it.id }) { o ->
                    Card(onClick = { onOpen(o.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("#${o.number}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Pill(o.type.label, if (o.type == OrderType.DELIVERY) ForestSoft else GoldDark)
                            }
                            Text("${o.customerName} · ${formatTime(o.createdAt)}", style = MaterialTheme.typography.bodyMedium)
                            if (o.type == OrderType.TAKEAWAY && !o.pickupCode.isNullOrBlank()) Text("Pickup code ${o.pickupCode}", style = MaterialTheme.typography.titleSmall, color = GoldDark)
                            Spacer(Modifier.height(6.dp))
                            o.lines.forEach { l -> Text("• ${l.name} × ${l.qty}" + if (l.note.isNotBlank()) " (${l.note})" else "", style = MaterialTheme.typography.bodyMedium) }
                            if (o.instructions.isNotBlank()) Text("Note: ${o.instructions}", style = MaterialTheme.typography.bodySmall, color = GoldDark)
                            Spacer(Modifier.height(6.dp))
                            Text("${rupees(o.total)} · ${if (o.paymentMethod == PaymentMethod.ONLINE) "Online" else "Cash"} · ${o.paymentStatus.label}", style = MaterialTheme.typography.bodySmall)
                            val next = OrderStatus.next(o.status, o.type)
                            if (o.status.isActive) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (o.status == OrderStatus.PLACED) OutlinedButton(onClick = { rejecting = o }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Reject", color = MaterialTheme.colorScheme.error) }
                                    if (next != null) Button(onClick = { if (needsPickupCheck(o, next)) handingOver = o else scope.launch { vm.setStatus(o, next) } }, enabled = busy != o.id, modifier = Modifier.weight(1.4f).height(48.dp)) {
                                        Text(when (next) { OrderStatus.CONFIRMED -> "Accept"; OrderStatus.PREPARING -> "Start preparing"; OrderStatus.READY -> "Mark ready"
                                            OrderStatus.OUT_FOR_DELIVERY -> "Out for delivery"; OrderStatus.COMPLETED -> if (o.type == OrderType.DELIVERY) "Delivered" else "Picked up"; else -> next.name })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    rejecting?.let { o -> CancelDialog(o, onDismiss = { rejecting = null }) { reason -> rejecting = null; scope.launch { vm.cancel(o, reason) } } }
    handingOver?.let { o -> PickupCheckDialog(o, onDismiss = { handingOver = null }) { handingOver = null; scope.launch { vm.setStatus(o, OrderStatus.COMPLETED) } } }
}

private fun needsPickupCheck(o: Order, next: OrderStatus) = o.type == OrderType.TAKEAWAY && next == OrderStatus.COMPLETED

/** Before handing over a takeaway order: the customer must tell their name or pickup code. */
@Composable
private fun PickupCheckDialog(o: Order, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var nameOk by remember { mutableStateOf(false) }
    val hasCode = !o.pickupCode.isNullOrBlank()
    val codeOk = hasCode && code.trim() == o.pickupCode
    val wrongCode = code.length == 4 && !codeOk
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hand over order #${o.number}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ask the customer for their name or pickup code.")
                if (hasCode) OutlinedTextField(
                    value = code, onValueChange = { v -> code = v.filter { it.isDigit() }.take(4) },
                    label = { Text("Pickup code they say") }, singleLine = true,
                    isError = wrongCode,
                    supportingText = { Text(when { codeOk -> "Code matches ✓"; wrongCode -> "Code doesn't match"; else -> "4 digits" }) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { nameOk = !nameOk }) {
                    Checkbox(checked = nameOk, onCheckedChange = { nameOk = it })
                    Text("They said the name: ${o.customerName}")
                }
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = codeOk || nameOk) { Text("Hand over") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun CancelDialog(o: Order, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val reasons = listOf("Item not available", "Kitchen too busy", "Outside delivery area", "Restaurant closing", "Customer request", "Suspected fake order")
    var reason by remember { mutableStateOf(reasons.first()) }
    var other by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cancel order #${o.number}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (o.paymentStatus == PaymentStatus.PAID) Text("The online payment of ${rupees(o.total)} will be refunded through Razorpay.", style = MaterialTheme.typography.bodySmall, color = GoldDark)
                reasons.forEach { r -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(reason == r, { reason = r }); Text(r) } }
                OutlinedTextField(other, { other = it.take(150) }, placeholder = { Text("Message to customer (optional)") })
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(if (other.isBlank()) reason else "$reason – ${other.trim()}") }) { Text("Cancel order", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Back") } },
    )
}

@Composable
fun AdminOrderDetailScreen(vm: AdminViewModel, orderId: String, onBack: () -> Unit) {
    val orders by vm.orders.collectAsState()
    val busy by vm.busy.collectAsState()
    val o = orders?.firstOrNull { it.id == orderId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    var cancelling by remember { mutableStateOf(false) }
    var handingOver by remember { mutableStateOf(false) }
    AdminErrorSnackbar(vm, host)
    Scaffold(containerColor = Canvas, topBar = { BackTopBar(o?.let { "Order #${it.number}" } ?: "Order", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        if (o == null) { if (orders == null) LoadingBox(Modifier.padding(pad)) else EmptyState(Icons.Outlined.Receipt, "Order not found", "It may be older than this month.", Modifier.padding(pad)); return@Scaffold }
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(o.status.label(o.type), statusColor(o.status)); Spacer(Modifier.width(8.dp)); Pill(o.type.label, ForestSoft)
            }
            Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Customer", style = MaterialTheme.typography.titleMedium)
                    Text(o.customerName, style = MaterialTheme.typography.bodyLarge)
                    Text("+91 ${o.phone}")
                    Row { TextButton(onClick = { context.dial(o.phone) }) { Text("Call") }; TextButton(onClick = { context.openUrl("https://wa.me/91${o.phone}") }) { Text("WhatsApp") } }
                    if (o.type == OrderType.DELIVERY && o.address != null) {
                        Text("Deliver to", style = MaterialTheme.typography.titleSmall)
                        Text(o.address.oneLine)
                        if (o.address.name.isNotBlank() && o.address.name != o.customerName) Text("Receiver: ${o.address.name} · ${o.address.phone}", style = MaterialTheme.typography.bodySmall)
                        if (o.address.lat != null && o.address.lng != null) TextButton(onClick = { context.navigateTo(o.address.lat, o.address.lng) }, contentPadding = PaddingValues(0.dp)) { Text("Navigate in Google Maps") }
                    } else {
                        Text("Pickup: " + (o.pickupTime?.takeIf { it != "ASAP" }?.let { prettyTime(it) } ?: "as soon as ready"))
                        if (!o.pickupCode.isNullOrBlank()) Text("Pickup code: ${o.pickupCode}", style = MaterialTheme.typography.titleMedium, color = GoldDark)
                        Text("Hand over only when the customer tells this name or code.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Items", style = MaterialTheme.typography.titleMedium)
                    o.lines.forEach { l ->
                        BillRow("${l.name} × ${l.qty}", rupees(l.price * l.qty))
                        if (l.note.isNotBlank()) Text("   ↳ ${l.note}", style = MaterialTheme.typography.bodySmall, color = GoldDark)
                    }
                    if (o.instructions.isNotBlank()) Text("Kitchen note: ${o.instructions}", color = GoldDark)
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    BillRow("Subtotal", rupees(o.subtotal))
                    if (o.discount > 0) BillRow("Coupon ${o.couponCode.orEmpty()}", "− " + rupees(o.discount))
                    if (o.type == OrderType.DELIVERY) BillRow("Delivery", rupees(o.deliveryFee))
                    BillRow("Total", rupees(o.total), bold = true)
                    Text(if (o.paymentMethod == PaymentMethod.ONLINE) "Online payment · ${o.paymentStatus.label}" else if (o.type == OrderType.DELIVERY) "Cash on delivery" else "Pay at pickup", style = MaterialTheme.typography.bodySmall)
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("History", style = MaterialTheme.typography.titleMedium)
                    o.timeline.forEach { e -> Text("${formatTime(e.at)} — ${e.status.label(o.type)}" + if (e.note.isNotBlank()) " (${e.note})" else "", style = MaterialTheme.typography.bodySmall) }
                }
            }
            if (o.type == OrderType.DELIVERY && o.status.isActive) RiderCard(vm, o)
            if (o.type == OrderType.DELIVERY && o.status == OrderStatus.OUT_FOR_DELIVERY && o.riderUid == null) LiveSharingCard(o)
            val next = OrderStatus.next(o.status, o.type)
            if (next != null && o.status.isActive) PrimaryButton(
                text = when (next) { OrderStatus.CONFIRMED -> "Accept order"; OrderStatus.PREPARING -> "Start preparing"; OrderStatus.READY -> "Mark ready for pickup"
                    OrderStatus.OUT_FOR_DELIVERY -> "Out for delivery"; else -> if (o.type == OrderType.DELIVERY) "Mark delivered" else "Mark picked up" },
                loading = busy == o.id, onClick = { if (needsPickupCheck(o, next)) handingOver = true else scope.launch { vm.setStatus(o, next) } })
            if (o.status.isActive) OutlinedButton(onClick = { cancelling = true }, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text(if (o.status == OrderStatus.PLACED) "Reject order" else "Cancel order", color = MaterialTheme.colorScheme.error) }
            if (o.cancelReason != null) InfoBanner("Cancelled: ${o.cancelReason}")
        }
        if (cancelling) CancelDialog(o, { cancelling = false }) { r -> cancelling = false; scope.launch { vm.cancel(o, r) } }
        if (handingOver) PickupCheckDialog(o, { handingOver = false }) { handingOver = false; scope.launch { vm.setStatus(o, OrderStatus.COMPLETED) } }
    }
}


/** Lets the delivery person share their live location with the customer while the order is out for delivery. */
@Composable
private fun LiveSharingCard(o: Order) {
    val context = LocalContext.current
    val active by com.parichayam.cafe.delivery.LocationShareService.activeOrderId.collectAsState()
    val lastSent by com.parichayam.cafe.delivery.LocationShareService.lastSent.collectAsState()
    var denied by remember { mutableStateOf(false) }
    val sharingThis = active == o.id
    fun begin() = com.parichayam.cafe.delivery.LocationShareService.start(context, o.id, o.number)
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[android.Manifest.permission.ACCESS_FINE_LOCATION] == true || granted[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true) { denied = false; begin() } else denied = true
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sharingThis) { while (sharingThis) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(5_000) } }
    Card(colors = CardDefaults.cardColors(containerColor = if (sharingThis) GreenTint else CardColor), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MyLocation, null, tint = Forest)
                Spacer(Modifier.width(8.dp))
                Text("Live tracking", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (sharingThis) Pill("Sharing", VegGreen)
            }
            Text(
                when {
                    sharingThis && lastSent != null -> "The customer can see you on the map. Last update ${((now - lastSent!!) / 1000).coerceAtLeast(0)} s ago."
                    sharingThis -> "Waiting for GPS… keep location turned on."
                    active != null -> "This phone is sharing location for another order. Starting here will switch to this order."
                    else -> "If you are delivering this order, share your location so the customer can follow you on the map. It stops automatically when you mark it delivered."
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (denied) Text("Location permission is needed to share your position. Allow it in Settings › Apps › Parichayam › Permissions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (sharingThis) OutlinedButton(onClick = { com.parichayam.cafe.delivery.LocationShareService.stop(context) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Stop sharing") }
            else PrimaryButton("Start sharing my location", onClick = {
                if (com.parichayam.cafe.delivery.LocationShareService.hasPermission(context)) begin()
                else permission.launch(buildList {
                    add(android.Manifest.permission.ACCESS_FINE_LOCATION); add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (android.os.Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
                }.toTypedArray())
            })
        }
    }
}


@Composable
fun AdminRatingsScreen(vm: AdminViewModel, onBack: () -> Unit, onOpenOrder: (String) -> Unit) {
    val reviews by vm.reviews.collectAsState()
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Ratings", onBack) }) { pad ->
        val list = reviews
        when {
            list == null -> LoadingBox(Modifier.padding(pad))
            list.isEmpty() -> EmptyState(Icons.Outlined.StarOutline, "No ratings yet", "Customers can rate an order after it is delivered or picked up.", Modifier.padding(pad))
            else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    val avg = list.map { it.rating }.average()
                    Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.width(110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("%.1f".format(avg), style = MaterialTheme.typography.displaySmall)
                                Stars(avg.roundToInt(), 16)
                                Text("${list.size} rating${if (list.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                (5 downTo 1).forEach { star ->
                                    val n = list.count { it.rating == star }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("$star", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(12.dp))
                                        Spacer(Modifier.width(6.dp))
                                        LinearProgressIndicator(progress = { n / list.size.toFloat() }, modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                            color = if (star >= 4) VegGreen else if (star == 3) Gold else NonVegRed, trackColor = Parchment, drawStopIndicator = {})
                                        Spacer(Modifier.width(8.dp))
                                        Text("$n", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(24.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                items(list.size) { i ->
                    val r = list[i]
                    Card(onClick = { onOpenOrder(r.orderId) }, colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Stars(r.rating, 18)
                                Spacer(Modifier.weight(1f))
                                Text(formatDateTime(r.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(listOfNotNull(r.customerName.ifBlank { null }, r.orderNumber?.let { "Order #$it" }).joinToString(" · ").ifBlank { "Customer" },
                                style = MaterialTheme.typography.titleSmall)
                            if (r.comment.isNotBlank()) Text(r.comment, style = MaterialTheme.typography.bodyMedium)
                            else Text("No comment", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stars(n: Int, size: Int) = Row {
    (1..5).forEach { i -> Icon(if (i <= n) Icons.Filled.Star else Icons.Outlined.StarOutline, null, tint = Gold, modifier = Modifier.size(size.dp)) }
}


/** Shows who is delivering this order, and lets staff assign or change the delivery partner before pickup. */
@Composable
private fun RiderCard(vm: AdminViewModel, o: Order) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val partners by vm.partners.collectAsState()
    val busy by vm.busy.collectAsState()
    var picking by remember { mutableStateOf(false) }
    val canChange = o.status in listOf(OrderStatus.PLACED, OrderStatus.CONFIRMED, OrderStatus.PREPARING)
    Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Delivery partner", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(GreenTint, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    if (o.riderName != null) Text(o.riderName.take(1).uppercase(), color = Forest, style = MaterialTheme.typography.titleMedium)
                    else Icon(Icons.Outlined.DeliveryDining, null, tint = Forest)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.riderName ?: "Not assigned", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        when {
                            o.riderName == null -> "Assign someone, or any partner can accept it from their app."
                            o.status == OrderStatus.OUT_FOR_DELIVERY -> "Picked up · on the way"
                            else -> "+91 ${o.riderPhone.orEmpty()} · waiting for pickup"
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!o.riderPhone.isNullOrBlank()) IconButton(onClick = { context.dial(o.riderPhone) }) { Icon(Icons.Outlined.Call, "Call delivery partner", tint = Forest) }
            }
            if (canChange) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { picking = true }, enabled = busy != o.id, modifier = Modifier.fillMaxWidth()) {
                    Text(if (o.riderUid == null) "Assign delivery partner" else "Change delivery partner")
                }
            }
        }
    }
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text("Assign delivery partner") },
        text = {
            val list = partners
            when {
                list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list.isEmpty() -> Text("No delivery partners yet. Add them from Dashboard › Delivery partners.")
                else -> Column {
                    list.forEach { p ->
                        Row(Modifier.fillMaxWidth().clickable { picking = false; scope.launch { vm.assignRider(o, p.uid) } }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = p.uid == o.riderUid, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column { Text(p.name, style = MaterialTheme.typography.bodyLarge); Text("+91 ${p.phone}", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }) { Text("Close") } },
        dismissButton = if (o.riderUid != null) ({ TextButton(onClick = { picking = false; scope.launch { vm.assignRider(o, null) } }) { Text("Unassign", color = MaterialTheme.colorScheme.error) } }) else null,
    )
}

/** Admin: add and remove delivery partners. They log in with their own mobile number and OTP. */
@Composable
fun AdminPartnersScreen(vm: AdminViewModel, onBack: () -> Unit) {
    val partners by vm.partners.collectAsState()
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<com.parichayam.cafe.data.repo.DeliveryPartner?>(null) }
    AdminErrorSnackbar(vm, host)
    Scaffold(
        containerColor = Canvas, topBar = { BackTopBar("Delivery partners", onBack) }, snackbarHost = { SnackbarHost(host) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, containerColor = BrandFill, contentColor = OnBrandFill,
            icon = { Icon(Icons.Outlined.PersonAdd, null) }, text = { Text("Add partner") }) },
    ) { pad ->
        val list = partners
        when {
            list == null -> LoadingBox(Modifier.padding(pad))
            list.isEmpty() -> EmptyState(Icons.Outlined.DeliveryDining, "No delivery partners yet", "Add your delivery staff by mobile number. They log in to this app with an OTP and get their own delivery dashboard.", Modifier.padding(pad))
            else -> LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("They log in with their mobile number and OTP. Removing someone signs them out of the delivery dashboard.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(list, key = { it.uid }) { p ->
                    Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).background(GreenTint, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                                Text(p.name.take(1).uppercase(), color = Forest, style = MaterialTheme.typography.titleMedium)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium)
                                Text("+91 ${p.phone}" + (if (p.since > 0) " · since ${formatDate(p.since)}" else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (busy == p.uid) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else TextButton(onClick = { removing = p }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        val valid = name.trim().length >= 2 && normalizeIndianMobile(phone) != null
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add delivery partner") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text("Mobile number") }, prefix = { Text("+91 ") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    Text("They will log in with this number and get the delivery dashboard.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = valid && busy != "partner", onClick = {
                    val n = name.trim(); val ph = normalizeIndianMobile(phone)!!
                    scope.launch { if (vm.addPartner(n, ph)) { adding = false; host.showSnackbar("$n added as a delivery partner") } }
                }) { Text(if (busy == "partner") "Adding…" else "Add") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${p.name}?") },
            text = { Text("They will lose access to the delivery dashboard. Orders assigned to them that haven't been picked up will become available to other partners.") },
            confirmButton = { TextButton(onClick = { removing = null; scope.launch { if (vm.removePartner(p.uid)) host.showSnackbar("${p.name} removed") } }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

/** Admin: add and remove other admins. They log in with their own mobile number and OTP. */
@Composable
fun AdminAdminsScreen(vm: AdminViewModel, onBack: () -> Unit) {
    val admins by vm.admins.collectAsState()
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    val me = remember { com.parichayam.cafe.data.remote.Backend.auth.currentUser?.uid }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<com.parichayam.cafe.data.repo.DeliveryPartner?>(null) }
    AdminErrorSnackbar(vm, host)
    Scaffold(
        containerColor = Canvas, topBar = { BackTopBar("Admins", onBack) }, snackbarHost = { SnackbarHost(host) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, containerColor = BrandFill, contentColor = OnBrandFill,
            icon = { Icon(Icons.Outlined.PersonAdd, null) }, text = { Text("Add admin") }) },
    ) { pad ->
        val list = admins
        if (list == null) LoadingBox(Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Admins can manage orders, the menu, prices, coupons, delivery partners and other admins, and get new-order alerts. They log in with their mobile number and OTP.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { it.uid }) { p ->
                Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).background(GreenTint, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                            Text(p.name.ifBlank { "A" }.take(1).uppercase(), color = Forest, style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name.ifBlank { "Admin" } + if (p.uid == me) " (you)" else "", style = MaterialTheme.typography.titleMedium)
                            Text("+91 ${p.phone}" + (if (p.since > 0) " · since ${formatDate(p.since)}" else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            busy == p.uid -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            p.uid != me && list.size > 1 -> TextButton(onClick = { removing = p }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        val valid = name.trim().length >= 2 && normalizeIndianMobile(phone) != null
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add admin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text("Mobile number") }, prefix = { Text("+91 ") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    Text("They get full admin access. Only add people you trust.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = valid && busy != "admin", onClick = {
                    val n = name.trim(); val ph = normalizeIndianMobile(phone)!!
                    scope.launch { if (vm.addAdmin(n, ph)) { adding = false; host.showSnackbar("$n is now an admin") } }
                }) { Text(if (busy == "admin") "Adding…" else "Add") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${p.name.ifBlank { "this admin" }}?") },
            text = { Text("They will lose admin access and be signed out of the admin dashboard. Their customer account stays.") },
            confirmButton = { TextButton(onClick = { removing = null; scope.launch { if (vm.removeAdmin(p.uid)) host.showSnackbar("${p.name} removed as admin") } }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}
