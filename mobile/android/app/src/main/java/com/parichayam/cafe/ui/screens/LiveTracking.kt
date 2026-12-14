package com.parichayam.cafe.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.model.LatLng
import com.parichayam.cafe.BuildConfig
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.delivery.DeliveryRoute
import com.parichayam.cafe.delivery.RiderLocation
import com.parichayam.cafe.ui.components.BillRow
import com.parichayam.cafe.ui.components.VegMark
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.*
import kotlinx.coroutines.delay

/** What the live screen says right now, worked out from the order, the partner's position and the road route. */
private data class TrackState(
    val headline: String, val detail: String, val etaLabel: String?, val etaValue: String?,
    val liveDot: Boolean, val stale: Boolean, val late: Boolean, val step: Int,
)

private fun trackState(o: Order, rider: RiderLocation?, riderPos: LatLng?, home: LatLng?, route: DeliveryRoute?, now: Long): TrackState {
    val delivery = o.type == OrderType.DELIVERY
    val eta = o.timeline.firstOrNull { it.status == OrderStatus.PLACED }?.at?.let { it + o.etaMinutes * 60_000L }?.takeIf { o.etaMinutes > 0 }
    val late = eta != null && now > eta + 2 * 60_000L
    val step = when (o.status) {
        OrderStatus.PLACED, OrderStatus.AWAITING_PAYMENT -> 0
        OrderStatus.CONFIRMED, OrderStatus.PREPARING -> 1
        OrderStatus.READY -> if (delivery) 1 else 2
        OrderStatus.OUT_FOR_DELIVERY -> 2
        else -> 3
    }
    val byLabel = if (delivery) "Arriving by" else "Ready by"
    val byValue = eta?.let { formatTime(it) }
    if (o.status == OrderStatus.OUT_FOR_DELIVERY && riderPos != null && home != null && rider != null) {
        val straight = Geo.distanceKm(riderPos.latitude, riderPos.longitude, home.latitude, home.longitude)
        val km = route?.let { it.distanceMeters / 1000.0 } ?: straight
        val stale = now - rider.updatedAt > 120_000
        val updated = "updated ${ago(now - rider.updatedAt)}"
        if (straight < 0.12) return TrackState("Arrived at your door", "Your delivery partner is outside · $updated", null, null, !stale, stale, false, 2)
        val mins = route?.minutesLeft(now) ?: estimateMinutes(km)
        return TrackState("On the way to you", "${"%.1f".format(km)} km away · " + (if (stale) "location may be out of date, " else "") + updated,
            "Arriving in", "$mins min", !stale, stale, false, 2)
    }
    return when (o.status) {
        OrderStatus.PLACED -> TrackState("Order placed", "Waiting for Parichayam to accept your order", byLabel, byValue, false, false, late, step)
        OrderStatus.CONFIRMED -> TrackState("Order accepted", "The kitchen will start on it right away", byLabel, byValue, false, false, late, step)
        OrderStatus.PREPARING -> TrackState("Food is being prepared", if (delivery) "Live tracking starts when your order is picked up" else "We'll tell you the moment it's ready", byLabel, byValue, false, false, late, step)
        OrderStatus.READY -> if (delivery) TrackState("Packed and ready", "Waiting for your delivery partner to pick it up", byLabel, byValue, false, false, late, step)
            else TrackState("Ready for pickup", "Collect it at Parichayam, Angallu", null, null, false, false, false, step)
        OrderStatus.OUT_FOR_DELIVERY -> TrackState("On the way to you", "Live location appears as soon as your partner starts the trip", byLabel, byValue, false, false, late, step)
        else -> TrackState(o.status.label(o.type), "", null, null, false, false, false, step)
    }
}

/**
 * Live order screen in the style of food-delivery apps: a coloured status header with the ETA,
 * the live map, then stacked cards (progress, delivery partner, address, order summary, help).
 */
@Composable
fun LiveOrderContent(o: Order, rider: RiderLocation?, route: DeliveryRoute?, onBack: () -> Unit, onCancel: (() -> Unit)?) {
    val context = LocalContext.current
    val delivery = o.type == OrderType.DELIVERY
    val home = o.address?.takeIf { delivery && it.lat != null && it.lng != null }?.let { LatLng(it.lat!!, it.lng!!) }
    val onTheWay = o.status == OrderStatus.OUT_FOR_DELIVERY
    val riderPos = rider?.takeIf { onTheWay }?.let { LatLng(it.lat, it.lng) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); now = System.currentTimeMillis() } }
    val st = trackState(o, rider, riderPos, home, route, now)

    Column(Modifier.fillMaxSize().background(Canvas).verticalScroll(rememberScrollState())) {
        // ---- Status header
        Column(Modifier.fillMaxWidth().background(HeroGreen).statusBarsPadding().padding(bottom = 22.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text("Parichayam Restaurant", style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Order #${o.number}", style = MaterialTheme.typography.labelSmall, color = GoldLight)
                }
                IconButton(onClick = { context.whatsapp("Hi, I need help with my order #${o.number}") }) {
                    Icon(Icons.Outlined.HelpOutline, "Help with this order", tint = Color.White)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(st.headline, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color.White,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            if (st.etaValue != null) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${st.etaLabel} ${st.etaValue}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    Box(Modifier.padding(horizontal = 8.dp).size(4.dp).background(Color.White.copy(alpha = 0.6f), CircleShape))
                    Box(Modifier.size(7.dp).background(if (st.late) Gold else Color(0xFF7CE0A0), CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Text(if (st.late) "Running a little late" else "On time", style = MaterialTheme.typography.labelMedium, color = if (st.late) GoldLight else Color.White)
                }
            }
        }

        // ---- Map (delivery: partner, route and home; takeaway: the restaurant)
        if (BuildConfig.MAPS_ENABLED) DeliveryMap(home, riderPos, route?.takeIf { onTheWay }, height = 300.dp)

        // ---- Cards sheet
        Column(
            Modifier.fillMaxWidth().offset(y = if (BuildConfig.MAPS_ENABLED) (-18).dp else 0.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Canvas)
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProgressCard(o, st)
            if (delivery) PartnerCard(o, onTheWay)
            PlaceCard(o)
            SummaryCard(o)
            HelpCard(o)
            if (onCancel != null) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton(onClick = onCancel) { Text("Cancel order", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }
                    Text("You can cancel until the restaurant accepts your order.", style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = CardColor, contentColor = Ink, shape = RoundedCornerShape(18.dp), shadowElevation = 1.dp, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

/** Segmented progress bar: finished parts solid green, the current part pulsing. */
@Composable
private fun ProgressCard(o: Order, st: TrackState) {
    val delivery = o.type == OrderType.DELIVERY
    val labels = if (delivery) listOf("Placed", "Preparing", "On the way", "Delivered") else listOf("Placed", "Preparing", "Ready", "Picked up")
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Sheet {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.indices.forEach { i ->
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Hairline)) {
                    if (i < st.step) Box(Modifier.matchParentSize().background(VegGreen))
                    else if (i == st.step) Box(Modifier.matchParentSize().alpha(pulse).background(VegGreen))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { i, l ->
                Text(l, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 1,
                    color = if (i <= st.step) Ink else Muted, fontWeight = if (i == st.step) FontWeight.Bold else FontWeight.Normal)
            }
        }
        if (st.detail.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (st.liveDot) {
                    Box(Modifier.size(8.dp).alpha(pulse).background(VegGreen, CircleShape)); Spacer(Modifier.width(8.dp))
                    Text("LIVE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = VegGreen); Spacer(Modifier.width(8.dp))
                }
                Text(st.detail, style = MaterialTheme.typography.bodyMedium, color = if (st.stale) GoldDark else Muted)
            }
        }
    }
}

@Composable
private fun PartnerCard(o: Order, onTheWay: Boolean) {
    val context = LocalContext.current
    val name = o.riderName
    Sheet {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(GreenTint, CircleShape), contentAlignment = Alignment.Center) {
                if (name != null) Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = Forest, fontWeight = FontWeight.Bold)
                else Icon(Icons.Filled.TwoWheeler, null, tint = Forest)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (name != null) "$name is your delivery partner" else "Assigning a delivery partner", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    when { name == null -> "You'll see their name and number here soon"; onTheWay -> "Delivering your order now"; else -> "Will pick up your order once it's packed" },
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
            }
            val phone = o.riderPhone
            if (name != null && !phone.isNullOrBlank()) FilledIconButton(onClick = { context.dial(phone) },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = GreenTint, contentColor = Forest)) {
                Icon(Icons.Filled.Call, "Call delivery partner")
            }
        }
    }
}

@Composable
private fun PlaceCard(o: Order) {
    val context = LocalContext.current
    Sheet {
        if (o.type == OrderType.DELIVERY && o.address != null) {
            IconRow(Icons.Filled.Home, NonVegRed, "Delivering to ${o.address.label}", o.address.oneLine)
        } else {
            IconRow(Icons.Filled.Storefront, Forest, "Pick up from Parichayam", RestaurantInfo.ADDRESS)
            TextButton(onClick = { context.openMaps() }, modifier = Modifier.padding(start = 32.dp)) { Text("Get directions") }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Hairline)
        IconRow(Icons.Filled.Person, Forest, o.customerName, "+91 ${o.phone}")
    }
}

@Composable
private fun IconRow(icon: ImageVector, tint: Color, title: String, sub: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One-line order summary that expands into the items and the bill. */
@Composable
private fun SummaryCard(o: Order) {
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Sheet {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Receipt, null, tint = Forest, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Order summary", style = MaterialTheme.typography.titleSmall)
                Text("${o.itemCount} item${if (o.itemCount == 1) "" else "s"} · ${rupees(o.total)} · " +
                    (if (o.paymentMethod == PaymentMethod.ONLINE) "Paid online" else if (o.type == OrderType.DELIVERY) "Cash on delivery" else "Pay at pickup"),
                    style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Icon(Icons.Filled.KeyboardArrowDown, if (open) "Hide items" else "Show items", tint = Muted, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(top = 12.dp)) {
                o.lines.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        VegMark(l.veg, 14.dp); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${l.qty} × ${l.name}", style = MaterialTheme.typography.bodyMedium)
                            if (l.note.isNotBlank()) Text(l.note, style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        Text(rupees(l.price * l.qty), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (o.instructions.isNotBlank()) Text("Kitchen note: ${o.instructions}", style = MaterialTheme.typography.bodySmall, color = Muted)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Hairline)
                BillRow("Item total", rupees(o.subtotal))
                if (o.discount > 0) BillRow("Coupon ${o.couponCode.orEmpty()}", "− " + rupees(o.discount), color = VegGreen)
                if (o.type == OrderType.DELIVERY) BillRow("Delivery", if (o.deliveryFee == 0) "Free" else rupees(o.deliveryFee), color = if (o.deliveryFee == 0) VegGreen else Color.Unspecified)
                BillRow("Grand total", rupees(o.total), bold = true)
            }
        }
    }
}

@Composable
private fun HelpCard(o: Order) {
    val context = LocalContext.current
    Sheet {
        Text("Need help with your order?", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { context.dial(RestaurantInfo.PHONE_1) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Call")
            }
            OutlinedButton(onClick = { context.whatsapp("Hi, about my order #${o.number}") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Chat, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("WhatsApp")
            }
        }
    }
}
