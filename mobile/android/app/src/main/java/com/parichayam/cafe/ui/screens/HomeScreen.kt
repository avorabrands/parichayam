@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.parichayam.cafe.ui.screens

import com.parichayam.cafe.util.formatTime
import androidx.compose.animation.core.*
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.SoupKitchen
import kotlinx.coroutines.launch
import com.parichayam.cafe.util.openAppSettings
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.ui.MenuViewModel
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    vm: MenuViewModel,
    userName: String?,
    recentOrders: List<Order>,
    onSearch: () -> Unit,
    onOpenItem: (String) -> Unit,
    onCategory: (MenuFilter) -> Unit,
    onCart: () -> Unit,
    onBanner: (String) -> Unit,
    onSeeAll: () -> Unit,
    contentPadding: PaddingValues,
    addresses: List<Address> = emptyList(),
    onPickAddress: (Address) -> Unit = {},
    onAddAddress: () -> Unit = {},
    onTrackOrder: (String) -> Unit = {},
    onAllOrders: () -> Unit = {},
    onReorder: (Order) -> Unit = {},
    coupons: List<Coupon> = emptyList(),
    onApplyCoupon: (String) -> Unit = {},
) {
    val items by vm.items.collectAsState()
    // ---- Delivery location: ask on app open, fall back to the last one, let the customer change it.
    val location by vm.location.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var locating by remember { mutableStateOf(false) }
    var locationError by remember { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    fun fetchLocation(fromPicker: Boolean) {
        scope.launch {
            locating = true; locationError = null
            val found = com.parichayam.cafe.data.repo.LocationLookup.current(context)
            if (found != null) { vm.setLocation(found); if (fromPicker) showPicker = false }
            else if (fromPicker) locationError = "Couldn't get your location. Turn on GPS (Location) and try again."
            locating = false
        }
    }
    var askedFromPicker by remember { mutableStateOf(false) }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) fetchLocation(askedFromPicker)
        else if (askedFromPicker) locationError = "Location permission is off. Pick a saved address or allow location in Settings."
        // Cancelled on app open: keep showing the previous location.
    }
    LaunchedEffect(Unit) {
        if (!vm.autoLocateDone) {
            vm.autoLocateDone = true
            if (com.parichayam.cafe.data.repo.LocationLookup.hasPermission(context)) fetchLocation(false)
            else { askedFromPicker = false; permissionLauncher.launch(com.parichayam.cafe.data.repo.LocationLookup.PERMISSIONS) }
        }
    }
    // From the picker: full flow with the permission prompt, "turn on location" prompt and a Settings hint.
    val locator = com.parichayam.cafe.util.rememberCurrentLocation { r ->
        when (r) {
            is com.parichayam.cafe.util.LocateResult.Found -> fetchLocation(true)
            is com.parichayam.cafe.util.LocateResult.Failed -> locationError = r.message
        }
    }
    fun useCurrent() { locationError = null; locator.request() }
    // Order alerts: ask once after login so customers hear when their food is ready or on the way.
    val notifPrompt = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(userName) {
        if (!userName.isNullOrBlank() && android.os.Build.VERSION.SDK_INT >= 33 && !vm.notifAsked &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            vm.notifAsked = true
            kotlinx.coroutines.delay(1500)
            notifPrompt.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val qty by vm.quantities.collectAsState()
    val cart by vm.cart.collectAsState()
    val banners by vm.banners.collectAsState()
    val delivery by vm.delivery.collectAsState()

    val chef = items.filter { it.chefFavourite }
    val combos = items.filter { it.group == FoodGroup.COMBO.code }
    val biryanis = items.filter { (it.group == FoodGroup.NV_BIRYANI.code || it.group == FoodGroup.VEG_BIRYANI.code) && it.popular }
        .ifEmpty { items.filter { it.group == FoodGroup.NV_BIRYANI.code }.take(6) }

    if (showPicker) LocationPickerSheet(
        current = location, addresses = addresses, locating = locating, error = locationError,
        onUseCurrent = { useCurrent() },
        onPick = { a ->
            vm.setLocation(SavedLocation(a.label, a.oneLine, a.lat, a.lng, a.id)); onPickAddress(a); showPicker = false
        },
        onAdd = { showPicker = false; onAddAddress() },
        onDismiss = { showPicker = false },
    )

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().background(CardColor), contentPadding = contentPadding) {
        // Header: location, cart and search stay pinned at the top while the page scrolls.
        stickyHeader(key = "home-top") {
            Column(Modifier.fillMaxWidth().background(CardColor).statusBarsPadding().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, null, tint = Forest, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (userName.isNullOrBlank()) "Parichayam Restaurant" else "Hi, ${userName.substringBefore(' ')}",
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(
                            Modifier.clip(RoundedCornerShape(6.dp)).clickable { locationError = null; showPicker = true }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val loc = location
                            val label = when {
                                locating && loc == null -> "Finding your location…"
                                loc == null -> "Select your delivery location"
                                else -> loc.title
                            }
                            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1)
                            if (loc != null && loc.detail.isNotBlank() && loc.detail != loc.title) {
                                Text(" · " + loc.detail, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            }
                            if (locating && loc != null) { Spacer(Modifier.width(6.dp)); CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = Forest) }
                            Icon(Icons.Filled.KeyboardArrowDown, "Change location", tint = Forest, modifier = Modifier.size(20.dp))
                        }
                    }
                    IconButton(onClick = onCart) {
                        BadgedBox(badge = { if (cart.count > 0) Badge(containerColor = BrandFill, contentColor = OnBrandFill) { Text("${cart.count}") } }) {
                            Icon(Icons.Outlined.ShoppingBag, "Cart", tint = Ink)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    onClick = onSearch, shape = RoundedCornerShape(14.dp), color = CardColor,
                    border = BorderStroke(1.dp, Hairline), shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp).height(52.dp),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Search, null, tint = Forest)
                        Spacer(Modifier.width(10.dp))
                        Text("Search \"biryani\", \"lollipop\", \"oreo\"…", color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                }
            }
        }
        // Delivery / takeaway switch and open status scroll with the page.
        item {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp)) {
                Spacer(Modifier.height(2.dp))
                Row(
                    Modifier.padding(end = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Canvas).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModeChip(Icons.Outlined.TwoWheeler, "Delivery", if (delivery.deliveryEnabled) (if (delivery.freeRadiusKm >= 4.0) "Free across Angallu" else "Free within ${trimKm(delivery.freeRadiusKm)} km") else "Paused today",
                        cart.type == OrderType.DELIVERY, delivery.deliveryEnabled, Modifier.weight(1f)) { vm.setOrderType(OrderType.DELIVERY) }
                    ModeChip(Icons.Outlined.Storefront, "Takeaway", if (delivery.takeawayEnabled) "Pick up hot" else "Paused today",
                        cart.type == OrderType.TAKEAWAY, delivery.takeawayEnabled, Modifier.weight(1f)) { vm.setOrderType(OrderType.TAKEAWAY) }
                }
                Spacer(Modifier.height(10.dp))
                StatusStrip(delivery, cart.type)
            }
        }

        // Promo banners.
        if (banners.isNotEmpty()) item {
            val pager = rememberPagerState { banners.size }
            LaunchedEffect(banners.size) {
                while (banners.size > 1) { delay(5000); pager.animateScrollToPage((pager.currentPage + 1) % banners.size) }
            }
            Spacer(Modifier.height(22.dp))
            StripeTitle("Today's offers")
            HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 10.dp, modifier = Modifier.padding(top = 12.dp)) { i ->
                val b = banners[i]
                Box(Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(20.dp)).clickable { onBanner(b.action) }) {
                    FoodImage(b.image, null, Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(ForestDark.copy(alpha = .9f), ForestDark.copy(alpha = .35f), Color.Transparent))))
                    Column(Modifier.align(Alignment.CenterStart).padding(20.dp).fillMaxWidth(0.66f)) {
                        Text(b.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Spacer(Modifier.height(4.dp))
                        Text(b.subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .85f), maxLines = 3)
                        Spacer(Modifier.height(10.dp))
                        Surface(color = CardColor, contentColor = Forest, shape = RoundedCornerShape(8.dp)) {
                            Text("Explore", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                    }
                }
            }
            if (banners.size > 1) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
                repeat(banners.size) { i ->
                    Box(Modifier.padding(horizontal = 3.dp).size(width = if (i == pager.currentPage) 16.dp else 6.dp, height = 6.dp)
                        .clip(CircleShape).background(if (i == pager.currentPage) Forest else Hairline))
                }
            }
        }

        // "What's your craving?": coloured category tiles.
        item {
            Spacer(Modifier.height(26.dp))
            StripeTitle("What's your craving?")
            Spacer(Modifier.height(12.dp))
            // One tile per category that has dishes, plus Pure Veg and Full Menu.
            val short = mapOf(FoodGroup.COMBO to "Combos", FoodGroup.REG_SHAKES to "Milkshakes", FoodGroup.DOUBLE_SHAKES to "Double Shakes")
            val bundled = setOf("chicken-dum-biryani", "paneer-biryani", "dragon-chicken", "chocolate-milkshake", "oreo-with-ice-cream", "veg-dum-biryani", "chicken-65-biryani")
            fun photoOf(list: List<MenuItem>) = (list.firstOrNull { !it.imageUrl.isNullOrBlank() } ?: list.firstOrNull { it.id in bundled } ?: list.first()).image
            // Cut-out pictures bundled in the app for these tiles (assets/tiles/<code>.png).
            val cutouts = setOf("nvb", "vb", "st", "vst", "nvn", "vn", "ff", "rm", "dm", "veg", "all")
            fun tileImg(code: String, list: List<MenuItem>) = if (code in cutouts) "file:///android_asset/tiles/$code.png" else photoOf(list)
            val tiles = buildList {
                MenuFilter.categories.forEach { f ->
                    val inGroup = items.filter { f.matches(it) }
                    if (inGroup.isNotEmpty()) add(Triple(short[f.group] ?: f.label, tileImg(f.group!!.code, inGroup), f))
                }
                items.filter { it.veg }.takeIf { it.isNotEmpty() }?.let { add(Triple("Pure Veg", tileImg("veg", it), MenuFilter.VEG)) }
                add(Triple("Full Menu", tileImg("all", items), MenuFilter.ALL))
            }
            FlavourGrid(tiles.mapIndexed { i, (label, img, f) ->
                val (bg, fg) = TileColors[i % TileColors.size]
                val inCat = items.filter { f.matches(it) }
                val diet = when { f == MenuFilter.ALL -> null; inCat.isNotEmpty() && inCat.all { it.veg } -> true; inCat.isNotEmpty() && inCat.none { it.veg } -> false; else -> null }
                FlavourTile(label, img, bg, fg, diet) { onCategory(f) }
            })
        }

        // "Repeat the treat?": the last completed order, one tap back into the cart.
        val lastDone = recentOrders.filter { it.status == OrderStatus.COMPLETED }.maxByOrNull { it.createdAt }
        if (lastDone != null) item {
            Spacer(Modifier.height(28.dp))
            StripeTitle("Repeat the treat?")
            Spacer(Modifier.height(12.dp))
            val first = lastDone.lines.firstOrNull()?.let { l -> items.firstOrNull { it.id == l.itemId } }
            RepeatCard(lastDone, first?.image) { onReorder(lastDone) }
        }

        // "Steal the deal": coupons customers can apply in one tap.
        if (coupons.isNotEmpty()) item {
            Spacer(Modifier.height(28.dp))
            StripeTitle("Steal the deal")
            Spacer(Modifier.height(12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(coupons, key = { it.code }) { c -> DealCard(c, cart.coupon.equals(c.code, true)) { onApplyCoupon(c.code) } }
            }
        }

        // Themed rows of big photo cards.
        @Composable
        fun Showcase(list: List<MenuItem>) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(list, key = { it.id }) { item ->
                    ShowcaseCard(item, qty[item.id] ?: 0, { onOpenItem(item.id) }, { vm.add(item.id) }, { vm.setQty(item.id, it) })
                }
            }
        }
        val starters = items.filter { (it.group == FoodGroup.NV_STARTERS.code || it.group == FoodGroup.VEG_STARTERS.code) && it.available }.sortedByDescending { it.popular }.take(8)
        val shakes = items.filter { (it.group == FoodGroup.REG_SHAKES.code || it.group == FoodGroup.DOUBLE_SHAKES.code) && it.available }.sortedByDescending { it.popular }.take(8)
        val rows = listOf(
            Triple("Combo cravings", "All your favourites, together", combos) to MenuFilter.COMBOS,
            Triple("Biryani bestsellers", "Slow dum-cooked, loved across Angallu", biryanis) to MenuFilter.NV_BIRYANI,
            Triple("Chef's favourites", "Picked by our kitchen", chef.filter { c -> biryanis.none { it.id == c.id } }) to MenuFilter.ALL,
            Triple("Fast food favourites", "Fried rice, schezwan rice and more", items.filter { it.group == FoodGroup.FAST_FOOD.code && it.available }.take(8)) to MenuFilter.FAST_FOOD,
            Triple("Starters to share", "Hot, spicy and made to order", starters) to MenuFilter.NV_STARTERS,
            Triple("Noodles corner", "Hakka, schezwan and more, veg and non-veg", items.filter { (it.group == FoodGroup.NV_NOODLES.code || it.group == FoodGroup.VEG_NOODLES.code) && it.available }.sortedByDescending { it.popular }.take(8)) to MenuFilter.NV_NOODLES,
            Triple("Sip & chill", "Thick shakes to finish", shakes) to MenuFilter.REG_SHAKES,
        )
        rows.forEach { (row, filter) ->
            val (title, sub, list) = row
            if (list.isNotEmpty()) item(key = "row-$title") {
                Spacer(Modifier.height(28.dp))
                StripeTitle(title, sub, action = "See all") { onCategory(filter) }
                Spacer(Modifier.height(10.dp))
                Showcase(list)
            }
        }
        item {
            Spacer(Modifier.height(20.dp))
            OutlinedButton(
                onClick = onSeeAll, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Forest.copy(alpha = .4f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(52.dp),
            ) { Text("Browse full menu", color = Forest, fontWeight = FontWeight.Bold) }
            // Sign-off footer.
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 36.dp, bottom = 28.dp)) {
                Text("Taste Tradition.\nFeel at Home.", style = MaterialTheme.typography.displaySmall, color = Color(0xFFCDD3D0), fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(10.dp))
                Text("Made with care at Parichayam, Angallu", style = MaterialTheme.typography.bodySmall, color = Color(0xFFA9B1AD))
            }
            // Room for the live order card so it never covers the footer.
            if (recentOrders.any { it.status.isActive || it.status == OrderStatus.AWAITING_PAYMENT }) Spacer(Modifier.height(110.dp))
        }
    }
    // Keep the status bar readable over scrolled content.
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(CardColor))
    // Live order card (like Swiggy/Zomato): tap to open tracking and order details.
    val active = recentOrders.filter { it.status.isActive || it.status == OrderStatus.AWAITING_PAYMENT }.sortedByDescending { it.createdAt }
    if (active.isNotEmpty()) ActiveOrderCard(
        active.first(), more = active.size - 1, onTrack = { onTrackOrder(active.first().id) }, onAll = onAllOrders,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding()),
    )
    }
}

/** Floating card for the customer's live order. */
@Composable
private fun ActiveOrderCard(o: Order, more: Int, onTrack: () -> Unit, onAll: () -> Unit, modifier: Modifier = Modifier) {
    val eta = o.timeline.firstOrNull { it.status == OrderStatus.PLACED }?.at?.let { it + o.etaMinutes * 60_000L }
    val title = when (o.status) {
        OrderStatus.AWAITING_PAYMENT -> "Payment pending"
        OrderStatus.PLACED -> "Order placed"
        OrderStatus.CONFIRMED -> "Order confirmed"
        OrderStatus.PREPARING -> "Preparing your food"
        OrderStatus.READY -> "Ready for pickup"
        OrderStatus.OUT_FOR_DELIVERY -> "On the way to you"
        else -> o.status.label(o.type)
    }
    val sub = when {
        o.status == OrderStatus.AWAITING_PAYMENT -> "Tap to complete payment"
        o.status == OrderStatus.READY -> "Collect it at Parichayam"
        o.status == OrderStatus.OUT_FOR_DELIVERY -> "Track your delivery partner live"
        eta != null && o.etaMinutes > 0 -> (if (o.type == OrderType.DELIVERY) "Arriving by " else "Ready by ") + formatTime(eta)
        else -> "Order #${o.number}"
    }
    val icon = when (o.status) {
        OrderStatus.OUT_FOR_DELIVERY -> Icons.Outlined.TwoWheeler
        OrderStatus.READY -> Icons.Outlined.Storefront
        else -> Icons.Outlined.SoupKitchen
    }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow")
    Surface(
        onClick = onTrack, color = HeroGreen, contentColor = Color.White, shape = RoundedCornerShape(16.dp), shadowElevation = 10.dp,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Gold.copy(alpha = .22f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = GoldLight, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(VegGreen.copy(alpha = glow)))
                        Spacer(Modifier.width(6.dp))
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = GoldLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Track", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Gold)
                Icon(Icons.Filled.KeyboardArrowRight, null, tint = Gold)
            }
            // Progress through the order steps
            val steps = OrderStatus.steps(o.type)
            val reached = steps.indexOf(o.status).coerceAtLeast(0)
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                steps.forEachIndexed { i, _ ->
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= reached) Gold else Color.White.copy(alpha = .2f)))
                }
            }
            if (more > 0) {
                HorizontalDivider(color = Color.White.copy(alpha = .12f))
                Text("+$more more active order${if (more == 1) "" else "s"} · See all", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .85f),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onAll).padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
    }
}

@Composable
private fun QuickFilter(label: String, dot: Color?, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(10.dp), color = CardColor, border = BorderStroke(1.dp, Hairline), shadowElevation = 1.dp) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) { VegMark(dot == VegGreen, 13.dp); Spacer(Modifier.width(6.dp)) }
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

fun trimKm(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v)

@Composable
private fun ModeChip(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(11.dp),
        color = if (selected) CardColor else Color.Transparent,
        contentColor = if (selected) Forest else Muted,
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(sub, style = MaterialTheme.typography.labelSmall, color = if (selected) Muted else Muted.copy(alpha = .8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Swiggy/Zomato-style line under the header: open status and how long the order takes, from the admin settings. */
@Composable
private fun StatusStrip(d: DeliverySettings, type: OrderType) {
    val now = remember { java.time.LocalTime.now() }
    val open = runCatching { java.time.LocalTime.parse(d.openTime) }.getOrNull()
    val close = runCatching { java.time.LocalTime.parse(d.closeTime) }.getOrNull()
    val isOpen = open == null || close == null || if (close > open) now >= open && now < close else now >= open || now < close
    val status = when {
        open == null || close == null -> "Open"
        isOpen -> "Open now · till ${clock(close)}"
        else -> "Closed · opens ${clock(open)}"
    }
    val mins = if (type == OrderType.DELIVERY) d.prepMinutes + d.deliveryMinutes else d.prepMinutes
    Row(Modifier.padding(end = 8.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (isOpen) VegGreen else NonVegRed))
        Spacer(Modifier.width(6.dp))
        Text(status, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = if (isOpen) Ink else NonVegRed)
        if (isOpen) {
            Text("  ·  ", color = Muted, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Outlined.Schedule, null, tint = Muted, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (type == OrderType.DELIVERY) "$mins–${mins + 10} min" else "Ready in ~$mins min",
                style = MaterialTheme.typography.labelLarge, color = Muted)
        }
    }
}

private fun clock(t: java.time.LocalTime): String {
    val h = if (t.hour % 12 == 0) 12 else t.hour % 12
    val ap = if (t.hour < 12) "am" else "pm"
    return if (t.minute == 0) "$h $ap" else "$h:%02d $ap".format(t.minute)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocationPickerSheet(
    current: SavedLocation?, addresses: List<Address>, locating: Boolean, error: String?,
    onUseCurrent: () -> Unit, onPick: (Address) -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardColor) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("Choose delivery location", style = MaterialTheme.typography.titleLarge)
            if (current != null) {
                Spacer(Modifier.height(4.dp))
                Text("Now: ${current.title}${if (current.detail.isNotBlank() && current.detail != current.title) " · " + current.detail else ""}",
                    style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(14.dp))
            Surface(onClick = onUseCurrent, enabled = !locating, shape = RoundedCornerShape(14.dp), color = GreenTint, contentColor = Forest, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (locating) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Forest)
                    else Icon(Icons.Filled.MyLocation, null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (locating) "Finding your location…" else "Use my current location", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("Uses your phone's GPS", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (error.contains("Settings")) {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    TextButton(onClick = { ctx.openAppSettings() }) { Text("Open settings", color = Forest, fontWeight = FontWeight.SemiBold) }
                }
            }
            if (addresses.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("Saved addresses", style = MaterialTheme.typography.titleMedium)
                addresses.forEach { a ->
                    val selected = current?.addressId == a.id
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(a) }.padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.LocationOn, null, tint = if (selected) Forest else Muted)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.titleSmall, color = Ink)
                            Text(a.oneLine, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (selected) Icon(Icons.Filled.CheckCircle, "Selected", tint = Forest)
                    }
                    HorizontalDivider(color = Hairline)
                }
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onAdd) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add a new address", color = Forest, fontWeight = FontWeight.SemiBold) }
        }
    }
}
