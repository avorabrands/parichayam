@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.parichayam.cafe.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.repo.SessionUser
import com.parichayam.cafe.ui.CartViewModel
import com.parichayam.cafe.ui.CheckoutResult
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.findActivity
import com.parichayam.cafe.util.normalizeIndianMobile
import com.parichayam.cafe.util.prettyTime
import com.parichayam.cafe.util.rupees
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
private fun BillCard(quote: Quote?, loading: Boolean, type: OrderType) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bill details", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Spacer(Modifier.height(8.dp))
            if (quote == null) { Text("Calculating…", style = MaterialTheme.typography.bodyMedium); return@Column }
            BillRow("Item total", rupees(quote.subtotal))
            if (quote.discount > 0) BillRow("Coupon ${quote.couponApplied.orEmpty()}", "− " + rupees(quote.discount), color = VegGreen)
            if (type == OrderType.DELIVERY) BillRow("Delivery", when {
                quote.localOnly -> "Calculated at checkout"
                quote.deliveryFee == 0 -> "Free"
                else -> rupees(quote.deliveryFee)
            })
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            BillRow("To pay", rupees(quote.total), bold = true)
            if (quote.etaMinutes > 0) Text("Estimated time: about ${quote.etaMinutes} minutes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CartScreen(vm: CartViewModel, onBack: () -> Unit, onBrowse: () -> Unit, onCheckout: () -> Unit, onOpenItem: (String) -> Unit) {
    val lines by vm.lines.collectAsState()
    val cart by vm.cart.collectAsState()
    val quote by vm.quote.collectAsState()
    val loading by vm.quoteLoading.collectAsState()
    val quoteError by vm.quoteError.collectAsState()
    var coupon by remember(cart.coupon) { mutableStateOf(cart.coupon) }
    var instructions by remember { mutableStateOf(cart.instructions) }
    var editingNote by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = { BackTopBar("Your cart", onBack) },
        bottomBar = {
            if (lines.isNotEmpty()) Surface(shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                val blocked = quote?.unavailable?.isNotEmpty() == true || (quote?.minOrderShortfall ?: 0) > 0
                Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                    PrimaryButton("Proceed to checkout · ${rupees(quote?.total ?: lines.sumOf { it.lineTotal })}", onClick = { vm.setInstructions(instructions); onCheckout() }, enabled = !blocked)
                }
            }
        },
    ) { pad ->
        if (lines.isEmpty()) {
            EmptyState(Icons.Outlined.ShoppingBag, "Your cart is empty", "Add a biryani, starter or milkshake to get started.", Modifier.padding(pad), action = "Browse menu", onAction = onBrowse)
            return@Scaffold
        }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(lines, key = { it.line.itemId }) { l ->
                val item = l.item
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FoodImage(item?.image ?: "", item?.name, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                item?.let { VegMark(it.veg, 14.dp); Spacer(Modifier.width(6.dp)) }
                                Text(item?.name ?: "Item no longer on menu", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(rupees(item?.price ?: 0) + " each", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (item?.available == false || item == null) Text("Unavailable — please remove", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { editingNote = l.line.itemId }, contentPadding = PaddingValues(0.dp)) {
                                Text(if (l.line.note.isBlank()) "+ Add cooking note" else "Note: ${l.line.note}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            QuantityStepper(l.line.qty, { vm.setQty(l.line.itemId, it) }, compact = true)
                            Spacer(Modifier.height(4.dp))
                            Text(rupees(l.lineTotal), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            item {
                OutlinedTextField(instructions, { instructions = it.take(300) }, label = { Text("Cooking instructions for the kitchen") },
                    placeholder = { Text("e.g. make it mild for kids") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.LocalOffer, null, tint = GoldDark); Spacer(Modifier.width(8.dp))
                            Text("Coupon", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(coupon, { coupon = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(20) }, placeholder = { Text("Enter code") },
                                singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
                            Spacer(Modifier.width(8.dp))
                            if (cart.coupon.isNotBlank() && cart.coupon == coupon) TextButton(onClick = { vm.applyCoupon(""); coupon = "" }) { Text("Remove") }
                            else Button(onClick = { vm.applyCoupon(coupon) }, enabled = coupon.length >= 3, modifier = Modifier.height(52.dp)) { Text("Apply") }
                        }
                        quote?.couponMessage?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = if (quote?.couponApplied != null) VegGreen else MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            quote?.let { q ->
                if (q.unavailable.isNotEmpty()) item { ErrorBanner("Not available right now: ${q.unavailable.joinToString()}. Please remove to continue.") }
                if (q.minOrderShortfall > 0) item { InfoBanner("Add ${rupees(q.minOrderShortfall)} more to reach the minimum order value.") }
            }
            quoteError?.let { item { ErrorBanner(it, onRetry = { vm.refreshQuote() }) } }
            item { BillCard(quote, loading, cart.type) }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    editingNote?.let { id ->
        val current = lines.firstOrNull { it.line.itemId == id }?.line?.note.orEmpty()
        var text by remember(id) { mutableStateOf(current) }
        AlertDialog(
            onDismissRequest = { editingNote = null },
            title = { Text("Cooking note") },
            text = { OutlinedTextField(text, { text = it.take(200) }, placeholder = { Text("e.g. less spicy") }, minLines = 2) },
            confirmButton = { TextButton(onClick = { vm.setNote(id, text); editingNote = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editingNote = null }) { Text("Cancel") } },
        )
    }
}

/** Pickup slots every 30 minutes from about 30 minutes from now until closing. */
private fun pickupSlots(openTime: String, closeTime: String): List<String> {
    fun mins(s: String) = s.split(":").let { (it[0].toIntOrNull() ?: 11) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    val now = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
    val open = mins(openTime); val close = mins(closeTime)
    var start = maxOf(open, now + 30); start = ((start + 29) / 30) * 30
    return (start..close step 30).map { "%02d:%02d".format(it / 60, it % 60) }.take(12)
}

@Composable
fun CheckoutScreen(
    vm: CartViewModel,
    user: SessionUser?,
    profile: UserProfile?,
    addresses: List<Address>,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onAddAddress: () -> Unit,
    onPlaced: (orderId: String, paymentMessage: String?) -> Unit,
) {
    val cart by vm.cart.collectAsState()
    val lines by vm.lines.collectAsState()
    val quote by vm.quote.collectAsState()
    val loading by vm.quoteLoading.collectAsState()
    val settings by vm.delivery.collectAsState()
    val selected by vm.selectedAddress.collectAsState()
    val placing by vm.placing.collectAsState()
    val error by vm.checkoutError.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    var phone by remember(user?.phone) { mutableStateOf(user?.phone?.let { normalizeIndianMobile(it) }.orEmpty()) }
    var pickup by remember { mutableStateOf("ASAP") }
    val methods = buildList {
        if (settings.onlinePaymentEnabled) add(PaymentMethod.ONLINE)
        if (settings.codEnabled) add(PaymentMethod.COD)
    }
    var method by remember(methods) { mutableStateOf(methods.firstOrNull()) }

    LaunchedEffect(addresses) {
        if (selected == null || addresses.none { it.id == selected?.id }) vm.selectedAddress.value = addresses.firstOrNull { it.hasLocation } ?: addresses.firstOrNull()
    }
    LaunchedEffect(Unit) { vm.clearError() }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    if (user == null) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            BackTopBar("Checkout", onBack)
            EmptyState(Icons.Outlined.Person, "Log in to place your order", "We use your mobile number to send order updates. Your cart is saved.", action = "Log in with OTP", onAction = onLogin)
        }
        return
    }

    val type = cart.type
    val deliveryOk = type == OrderType.TAKEAWAY || (selected?.hasLocation == true && quote?.deliveryAvailable == true)
    val phoneOk = normalizeIndianMobile(phone) != null
    val canPlace = lines.isNotEmpty() && !loading && quote != null && quote?.localOnly != true &&
        quote?.unavailable.isNullOrEmpty() && (quote?.minOrderShortfall ?: 0) == 0 &&
        deliveryOk && name.trim().length >= 2 && phoneOk && method != null &&
        (if (type == OrderType.DELIVERY) settings.deliveryEnabled else settings.takeawayEnabled)

    Scaffold(
        topBar = { BackTopBar("Checkout", onBack) },
        bottomBar = {
            Surface(shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                    error?.let { ErrorBanner(it); Spacer(Modifier.height(8.dp)) }
                    PrimaryButton(
                        text = when (method) { PaymentMethod.ONLINE -> "Pay ${rupees(quote?.total ?: 0)}"; else -> "Place order · ${rupees(quote?.total ?: 0)}" },
                        enabled = canPlace, loading = placing,
                        onClick = {
                            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            val activity = context.findActivity() ?: return@PrimaryButton
                            scope.launch {
                                val result = vm.checkout(activity, user, name, normalizeIndianMobile(phone)!!, profile?.email,
                                    selected, if (pickup == "ASAP") "ASAP" else pickup, method!!)
                                when (result) {
                                    is CheckoutResult.Done -> onPlaced(result.orderId, null)
                                    is CheckoutResult.PaymentFailed -> onPlaced(result.orderId, result.message)
                                    null -> {}
                                }
                            }
                        },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Order type
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                OrderType.entries.forEachIndexed { i, t ->
                    val enabled = if (t == OrderType.DELIVERY) settings.deliveryEnabled else settings.takeawayEnabled
                    SegmentedButton(selected = type == t, onClick = { vm.setOrderType(t) }, enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(i, OrderType.entries.size), modifier = Modifier.height(50.dp)) {
                        Text(if (enabled) t.label else "${t.label} (paused)")
                    }
                }
            }

            // Contact
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Your details", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text("Mobile number") }, prefix = { Text("+91 ") },
                        singleLine = true, isError = phone.isNotEmpty() && !phoneOk, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                }
            }

            if (type == OrderType.DELIVERY) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Deliver to", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = onAddAddress) { Text("+ New address") }
                        }
                        if (addresses.isEmpty()) {
                            Text("Add your address with its location so we can check the delivery distance.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = onAddAddress, modifier = Modifier.fillMaxWidth().height(50.dp)) { Icon(Icons.Outlined.AddLocationAlt, null); Spacer(Modifier.width(8.dp)); Text("Add delivery address") }
                        }
                        addresses.forEach { a ->
                            val isSel = a.id == selected?.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(if (isSel) 2.dp else 1.dp, if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).selectable(isSel, role = Role.RadioButton) { vm.selectedAddress.value = a },
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = isSel, onClick = null)
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(a.label, style = MaterialTheme.typography.titleSmall)
                                        Text(a.oneLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (!a.hasLocation) Text("Location missing — edit to add it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                        quote?.let { q ->
                            if (selected != null && !q.localOnly) {
                                Spacer(Modifier.height(10.dp))
                                if (q.deliveryAvailable) {
                                    Text(q.deliveryMessage ?: "We deliver to this address.", style = MaterialTheme.typography.bodySmall, color = VegGreen)
                                } else {
                                    ErrorBanner(q.deliveryMessage ?: "Sorry, this address is outside our delivery area.")
                                    if (settings.takeawayEnabled) TextButton(onClick = { vm.setOrderType(OrderType.TAKEAWAY) }) { Text("Switch to takeaway instead") }
                                }
                            }
                        }
                    }
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Pickup time", style = MaterialTheme.typography.titleMedium)
                        Text(RestaurantInfo.ADDRESS, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        val slots = remember(settings) { pickupSlots(settings.openTime, settings.closeTime) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(pickup == "ASAP", { pickup = "ASAP" }, label = { Text("As soon as ready (~${settings.prepMinutes} min)") })
                            slots.forEach { s -> FilterChip(pickup == s, { pickup = s }, label = { Text(prettyTime(s)) }) }
                        }
                    }
                }
            }

            // Payment
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Payment", style = MaterialTheme.typography.titleMedium)
                    if (methods.isEmpty()) Text("Ordering is paused right now. Please call the restaurant.", color = MaterialTheme.colorScheme.error)
                    methods.forEach { m ->
                        Row(Modifier.fillMaxWidth().selectable(method == m, role = Role.RadioButton) { method = m }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = method == m, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Icon(if (m == PaymentMethod.ONLINE) Icons.Outlined.Payments else Icons.Outlined.Money, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(if (m == PaymentMethod.ONLINE) "Pay online" else if (type == OrderType.DELIVERY) "Cash on delivery" else "Pay at pickup", style = MaterialTheme.typography.titleSmall)
                                Text(if (m == PaymentMethod.ONLINE) "UPI, Google Pay, PhonePe, cards, net banking" else "Cash or UPI at the counter / to the rider",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // Items summary
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Order summary", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    lines.forEach { l -> BillRow("${l.item?.name ?: l.line.itemId} × ${l.line.qty}", rupees(l.lineTotal)) }
                    if (cart.instructions.isNotBlank()) Text("Note: ${cart.instructions}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            BillCard(quote, loading, type)
            if (quote?.localOnly == true) ErrorBanner(com.parichayam.cafe.data.remote.Backend.NOT_CONFIGURED, onRetry = { vm.refreshQuote() })
            Text("Prices and delivery charges are confirmed by the restaurant's server before you pay.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
