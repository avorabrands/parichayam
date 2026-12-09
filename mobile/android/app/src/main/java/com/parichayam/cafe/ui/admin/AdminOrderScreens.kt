@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.parichayam.cafe.ui.admin

import android.media.RingtoneManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
private fun StatCard(label: String, value: String, modifier: Modifier, highlight: Boolean = false) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = if (highlight) Forest else MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = if (highlight) Color.White else MaterialTheme.colorScheme.onSurface)) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = if (highlight) GoldLight else MaterialTheme.colorScheme.primary, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium)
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
                StatCard("Today's revenue", rupees(stats.todayRevenue), Modifier.weight(1f), highlight = true)
                StatCard("This month", rupees(stats.monthRevenue), Modifier.weight(1f), highlight = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Today's orders", "${stats.todayOrders}", Modifier.weight(1f))
                StatCard("Pending", "${stats.pending}", Modifier.weight(1f))
                StatCard("In progress", "${stats.inProgress}", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Completed today", "${stats.completedToday}", Modifier.weight(1f))
                StatCard("Cancelled today", "${stats.cancelledToday}", Modifier.weight(1f))
            }
            Text("Manage", style = MaterialTheme.typography.titleLarge)
            val tiles = buildList {
                add(Triple(Icons.Outlined.Receipt, "Orders", "admin/orders"))
                add(Triple(Icons.Outlined.EventSeat, "Bookings", "admin/bookings"))
                if (user?.isAdmin == true) {
                    add(Triple(Icons.Outlined.RestaurantMenu, "Menu", "admin/menu"))
                    add(Triple(Icons.Outlined.TwoWheeler, "Delivery", "admin/delivery"))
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
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        val max = stats.popular.maxOf { it.second }.coerceAtLeast(1)
                        stats.popular.forEach { (name, n) ->
                            Text("$name · $n sold", style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(progress = { n / max.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(8.dp), color = Gold, trackColor = MaterialTheme.colorScheme.surfaceVariant)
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
    Card(onClick = onClick, modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(vertical = 18.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(6.dp)); Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun OrderMiniRow(o: Order, onClick: () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("#${o.number} · ${o.customerName}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${formatTime(o.createdAt)} · ${o.type.label} · ${rupees(o.total)}", style = MaterialTheme.typography.bodySmall)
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
                                    if (next != null) Button(onClick = { scope.launch { vm.setStatus(o, next) } }, enabled = busy != o.id, modifier = Modifier.weight(1.4f).height(48.dp)) {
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
    AdminErrorSnackbar(vm, host)
    Scaffold(containerColor = Canvas, topBar = { BackTopBar(o?.let { "Order #${it.number}" } ?: "Order", onBack) }, snackbarHost = { SnackbarHost(host) }) { pad ->
        if (o == null) { if (orders == null) LoadingBox(Modifier.padding(pad)) else EmptyState(Icons.Outlined.Receipt, "Order not found", "It may be older than this month.", Modifier.padding(pad)); return@Scaffold }
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(o.status.label(o.type), statusColor(o.status)); Spacer(Modifier.width(8.dp)); Pill(o.type.label, ForestSoft)
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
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
                    } else Text("Pickup: " + (o.pickupTime?.takeIf { it != "ASAP" }?.let { prettyTime(it) } ?: "as soon as ready"))
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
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
                    Text("${if (o.paymentMethod == PaymentMethod.ONLINE) "Online" else "Cash / pay on delivery"} · ${o.paymentStatus.label}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("History", style = MaterialTheme.typography.titleMedium)
                    o.timeline.forEach { e -> Text("${formatTime(e.at)} — ${e.status.label(o.type)}" + if (e.note.isNotBlank()) " (${e.note})" else "", style = MaterialTheme.typography.bodySmall) }
                }
            }
            val next = OrderStatus.next(o.status, o.type)
            if (next != null && o.status.isActive) PrimaryButton(
                text = when (next) { OrderStatus.CONFIRMED -> "Accept order"; OrderStatus.PREPARING -> "Start preparing"; OrderStatus.READY -> "Mark ready for pickup"
                    OrderStatus.OUT_FOR_DELIVERY -> "Out for delivery"; else -> if (o.type == OrderType.DELIVERY) "Mark delivered" else "Mark picked up" },
                loading = busy == o.id, onClick = { scope.launch { vm.setStatus(o, next) } })
            if (o.status.isActive) OutlinedButton(onClick = { cancelling = true }, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text(if (o.status == OrderStatus.PLACED) "Reject order" else "Cancel order", color = MaterialTheme.colorScheme.error) }
            if (o.cancelReason != null) InfoBanner("Cancelled: ${o.cancelReason}")
        }
        if (cancelling) CancelDialog(o, { cancelling = false }) { r -> cancelling = false; scope.launch { vm.cancel(o, r) } }
    }
}
