@file:OptIn(ExperimentalMaterial3Api::class)

package com.parichayam.cafe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.ui.CartViewModel
import com.parichayam.cafe.ui.CheckoutResult
import com.parichayam.cafe.ui.OrdersViewModel
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.*
import kotlinx.coroutines.launch

@Composable
fun statusColor(s: OrderStatus): Color = when (s) {
    OrderStatus.CANCELLED -> MaterialTheme.colorScheme.error
    OrderStatus.COMPLETED -> VegGreen
    OrderStatus.AWAITING_PAYMENT -> GoldDark
    else -> MaterialTheme.colorScheme.primary
}

@Composable
fun OrdersScreen(vm: OrdersViewModel, loggedIn: Boolean, onLogin: () -> Unit, onOpen: (String) -> Unit, onReorder: (Order) -> Unit, onBookings: () -> Unit, onBrowse: () -> Unit, contentPadding: PaddingValues) {
    val orders by vm.orders.collectAsState()
    Column(Modifier.fillMaxSize().background(Canvas).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("My orders", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (loggedIn) TextButton(onClick = onBookings) { Text("My bookings") }
        }
        when {
            !loggedIn -> EmptyState(Icons.Outlined.Receipt, "Log in to see your orders", "Track live orders and reorder favourites in one tap.", action = "Log in", onAction = onLogin)
            orders == null -> LoadingBox()
            orders!!.isEmpty() -> EmptyState(Icons.Outlined.Receipt, "No orders yet", "Your orders and their live status will appear here.", action = "Order now", onAction = onBrowse)
            else -> LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(orders!!, key = { it.id }) { o ->
                    Card(onClick = { onOpen(o.id) }, colors = CardDefaults.cardColors(containerColor = CardColor)) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("#${o.number}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Pill(if (o.status == OrderStatus.AWAITING_PAYMENT) "Payment pending" else o.status.label(o.type), statusColor(o.status))
                            }
                            Text(formatDateTime(o.createdAt) + " · " + o.type.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Text(o.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(rupees(o.total), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (!o.status.isActive && o.status != OrderStatus.AWAITING_PAYMENT) OutlinedButton(onClick = { onReorder(o) }) { Icon(Icons.Outlined.Replay, null); Spacer(Modifier.width(6.dp)); Text("Reorder") }
                                else TextButton(onClick = { onOpen(o.id) }) { Text("Track") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrackingScreen(
    vm: OrdersViewModel,
    cartVm: CartViewModel,
    orderId: String,
    initialMessage: String?,
    email: String?,
    onBack: () -> Unit,
    onReorder: (Order) -> Unit,
) {
    val order by remember(orderId) { vm.order(orderId) }.collectAsState(initial = null)
    val placing by cartVm.placing.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showCancel by remember { mutableStateOf(false) }
    var showRate by remember { mutableStateOf(false) }
    LaunchedEffect(initialMessage) { initialMessage?.let { snackbar.showSnackbar(it) } }

    val isLive = order?.let { it.status.isActive && it.status != OrderStatus.AWAITING_PAYMENT } == true
    Scaffold(
        containerColor = Canvas, contentWindowInsets = if (isLive) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
        topBar = { if (!isLive) BackTopBar(order?.let { "Order #${it.number}" } ?: "Order", onBack) }, snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        val o = order
        if (o == null) { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        val live = isLive
        // Live orders: status header, live map and cards, like food-delivery apps.
        if (live) {
            val rider by remember(o.id) { com.parichayam.cafe.delivery.LiveLocation.observe(o.id) }.collectAsState(initial = null)
            val route by remember(o.id) { com.parichayam.cafe.delivery.LiveLocation.route(o.id) }.collectAsState(initial = null)
            LiveOrderContent(o, rider, route, onBack, onCancel = if (o.status == OrderStatus.PLACED) ({ showCancel = true }) else null)
        } else Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Header card (finished or unpaid orders)
            if (!live) Card(colors = CardDefaults.cardColors(containerColor = HeroGreen, contentColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text(if (o.status == OrderStatus.AWAITING_PAYMENT) "Waiting for payment" else o.status.label(o.type), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    val eta = o.timeline.firstOrNull { it.status == OrderStatus.PLACED }?.at?.let { it + o.etaMinutes * 60_000L }
                    Text(when {
                        o.status == OrderStatus.CANCELLED -> o.cancelReason ?: "This order was cancelled."
                        o.status == OrderStatus.COMPLETED -> "Thank you for ordering from Parichayam."
                        o.status == OrderStatus.OUT_FOR_DELIVERY && o.type == OrderType.DELIVERY -> "Follow your delivery partner live on the map"
                        o.status.isActive && eta != null && o.etaMinutes > 0 -> "Estimated ${if (o.type == OrderType.DELIVERY) "delivery" else "ready"} by ${formatTime(eta)}"
                        else -> "Order #${o.number}"
                    }, style = MaterialTheme.typography.bodyMedium, color = GoldLight)
                }
            }

            if (o.status == OrderStatus.AWAITING_PAYMENT || o.paymentStatus == PaymentStatus.FAILED && o.status != OrderStatus.CANCELLED) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Payment not completed", style = MaterialTheme.typography.titleMedium)
                        Text("Your order is reserved. Complete the payment to send it to the kitchen. If money was deducted, it will be confirmed automatically in a few minutes.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Retry payment · ${rupees(o.total)}", loading = placing, onClick = {
                            val act = context.findActivity() ?: return@PrimaryButton
                            scope.launch {
                                when (val r = cartVm.retryPayment(act, o, email)) {
                                    is CheckoutResult.PaymentFailed -> snackbar.showSnackbar(r.message)
                                    is CheckoutResult.Done -> snackbar.showSnackbar("Payment successful")
                                    null -> cartVm.checkoutError.value?.let { snackbar.showSnackbar(it) }
                                }
                            }
                        })
                    }
                }
            }

            // Full timeline with times (live orders show the step bar in the sheet instead)
            if (o.status != OrderStatus.AWAITING_PAYMENT) Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(if (live) "Order timeline" else "Status", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    val steps = if (o.status == OrderStatus.CANCELLED) o.timeline.map { it.status }.distinct() else OrderStatus.steps(o.type)
                    val reachedIndex = steps.indexOf(o.status)
                    steps.forEachIndexed { i, s ->
                        val ev = o.timeline.lastOrNull { it.status == s }
                        val done = o.status == OrderStatus.CANCELLED || i <= reachedIndex
                        Row {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(26.dp).clip(CircleShape).background(if (done) (if (s == OrderStatus.CANCELLED) MaterialTheme.colorScheme.error else VegGreen) else MaterialTheme.colorScheme.outlineVariant),
                                    contentAlignment = Alignment.Center) { if (done) Icon(Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                                if (i < steps.lastIndex) Box(Modifier.width(2.dp).height(34.dp).background(if (i < reachedIndex) VegGreen else MaterialTheme.colorScheme.outlineVariant))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.padding(top = 2.dp)) {
                                Text(s.label(o.type), style = MaterialTheme.typography.titleSmall, color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                                ev?.let { Text(formatTime(it.at) + if (it.note.isNotBlank()) " · ${it.note}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            }

            // Details
            Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Order details", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text("#${o.number} · ${o.itemCount} item${if (o.itemCount == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    o.lines.forEach { l ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                            VegMark(l.veg, 14.dp); Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${l.name} × ${l.qty}", style = MaterialTheme.typography.bodyMedium)
                                if (l.note.isNotBlank()) Text(l.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(rupees(l.price * l.qty))
                        }
                    }
                    if (o.instructions.isNotBlank()) Text("Kitchen note: ${o.instructions}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    BillRow("Item total", rupees(o.subtotal))
                    if (o.discount > 0) BillRow("Coupon ${o.couponCode.orEmpty()}", "− " + rupees(o.discount), color = VegGreen)
                    if (o.type == OrderType.DELIVERY) BillRow("Delivery", if (o.deliveryFee == 0) "Free" else rupees(o.deliveryFee))
                    BillRow("Total", rupees(o.total), bold = true)
                    Spacer(Modifier.height(6.dp))
                    val method = if (o.paymentMethod == PaymentMethod.ONLINE) "Online payment" else if (o.type == OrderType.DELIVERY) "Cash on delivery" else "Pay at pickup"
                    Text(if (o.paymentStatus == PaymentStatus.COD) method else "$method · ${o.paymentStatus.label}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = CardColor), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (o.type == OrderType.DELIVERY && o.address != null) {
                        Text("Delivery address", style = MaterialTheme.typography.titleMedium)
                        Text(o.address.oneLine, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text("Pickup", style = MaterialTheme.typography.titleMedium)
                        if (o.status.isActive && o.status != OrderStatus.AWAITING_PAYMENT) PickupProof(o)
                        Text(RestaurantInfo.ADDRESS, style = MaterialTheme.typography.bodyMedium)
                        Text("Pickup time: " + (o.pickupTime?.takeIf { it != "ASAP" }?.let { prettyTime(it) } ?: "As soon as ready"), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { context.openMaps() }, contentPadding = PaddingValues(0.dp)) { Text("Directions to restaurant") }
                    }
                    Text("${o.customerName} · +91 ${o.phone}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Placed ${formatDateTime(o.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { context.dial(RestaurantInfo.PHONE_1) }, modifier = Modifier.weight(1f).height(50.dp)) { Icon(Icons.Outlined.Call, null); Spacer(Modifier.width(6.dp)); Text("Call") }
                OutlinedButton(onClick = { context.whatsapp("Hi, about my order #${o.number}") }, modifier = Modifier.weight(1f).height(50.dp)) { Icon(Icons.Outlined.Chat, null); Spacer(Modifier.width(6.dp)); Text("WhatsApp") }
            }
            if (o.status == OrderStatus.PLACED || o.status == OrderStatus.AWAITING_PAYMENT) {
                TextButton(onClick = { showCancel = true }, modifier = Modifier.fillMaxWidth()) { Text("Cancel order", color = MaterialTheme.colorScheme.error) }
            }
            if (o.status == OrderStatus.COMPLETED || o.status == OrderStatus.CANCELLED) {
                PrimaryButton("Reorder", onClick = { onReorder(o) })
            }
            if (o.status == OrderStatus.COMPLETED && !o.rated) {
                OutlinedButton(onClick = { showRate = true }, modifier = Modifier.fillMaxWidth().height(50.dp)) { Icon(Icons.Outlined.StarOutline, null); Spacer(Modifier.width(6.dp)); Text("Rate this order") }
            }
        }

        }
        if (showCancel) {
            var reason by remember { mutableStateOf("Changed my mind") }
            AlertDialog(
                onDismissRequest = { showCancel = false },
                title = { Text("Cancel this order?") },
                text = {
                    Column {
                        Text("You can cancel until the restaurant confirms it. Online payments are refunded to the original method.")
                        Spacer(Modifier.height(8.dp))
                        listOf("Changed my mind", "Ordered by mistake", "Taking too long", "Other").forEach { r ->
                            Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(reason == r, { reason = r }); Text(r) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showCancel = false; scope.launch { vm.cancel(o.id, reason)?.let { snackbar.showSnackbar(it) } } }) { Text("Cancel order", color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { showCancel = false }) { Text("Keep order") } },
            )
        }
        if (showRate) {
            var stars by remember { mutableIntStateOf(5) }
            var comment by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showRate = false },
                title = { Text("How was your food?") },
                text = {
                    Column {
                        Row { (1..5).forEach { i -> IconButton(onClick = { stars = i }) { Icon(if (i <= stars) Icons.Filled.Star else Icons.Outlined.StarOutline, "$i stars", tint = Gold) } } }
                        OutlinedTextField(comment, { comment = it.take(500) }, placeholder = { Text("Tell us more (optional)") }, minLines = 2)
                    }
                },
                confirmButton = { TextButton(onClick = { showRate = false; scope.launch { snackbar.showSnackbar(vm.rate(o, stars, comment) ?: "Thanks for your feedback!") } }) { Text("Submit") } },
                dismissButton = { TextButton(onClick = { showRate = false }) { Text("Later") } },
            )
        }
    }
}


/** Takeaway: what the customer tells the counter to collect the order (their name, or the pickup code). */
@Composable
private fun PickupProof(o: com.parichayam.cafe.data.model.Order) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp)
            .background(com.parichayam.cafe.ui.theme.GoldDark.copy(alpha = 0.12f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Text("At the counter, tell your name or pickup code", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Name", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(o.customerName, style = MaterialTheme.typography.titleMedium)
            }
            if (!o.pickupCode.isNullOrBlank()) Column(horizontalAlignment = Alignment.End) {
                Text("Pickup code", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(o.pickupCode, style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit(4f, androidx.compose.ui.unit.TextUnitType.Sp))
            }
        }
    }
}
