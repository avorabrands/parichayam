@file:OptIn(ExperimentalMaterial3Api::class)

package com.parichayam.cafe.ui.screens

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
import androidx.compose.material.icons.outlined.LocationOn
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
) {
    val items by vm.items.collectAsState()
    val qty by vm.quantities.collectAsState()
    val cart by vm.cart.collectAsState()
    val banners by vm.banners.collectAsState()
    val delivery by vm.delivery.collectAsState()

    val chef = items.filter { it.chefFavourite }
    val biryanis = items.filter { (it.group == FoodGroup.NV_BIRYANI.code || it.group == FoodGroup.VEG_BIRYANI.code) && it.popular }
        .ifEmpty { items.filter { it.group == FoodGroup.NV_BIRYANI.code }.take(6) }
    val offers = items.filter { it.offer.isNotBlank() && it.available }
    val recommended = items.filter { it.popular || it.chefFavourite }.filter { it.available }.take(8)
    val recentIds = recentOrders.flatMap { o -> o.lines.map { it.itemId } }.distinct()
    val recent = recentIds.mapNotNull { id -> items.firstOrNull { it.id == id } }.take(8)

    @Composable
    fun Carousel(list: List<MenuItem>) {
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(list, key = { it.id }) { item ->
                FoodCard(item, qty[item.id] ?: 0, { onOpenItem(item.id) }, { vm.add(item.id) }, { vm.setQty(item.id, it) })
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentPadding = contentPadding) {
        item {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(ForestDark, Forest)), RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                    .statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 22.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandLogo(42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (userName.isNullOrBlank()) "Welcome to Parichayam" else "Hi ${userName.substringBefore(' ')}, welcome back",
                            style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.LocationOn, null, tint = Gold, modifier = Modifier.size(14.dp))
                            Text(" Angallu, near MITS College", style = MaterialTheme.typography.labelMedium, color = GoldLight)
                        }
                    }
                    IconButton(onClick = onCart) {
                        BadgedBox(badge = { if (cart.count > 0) Badge(containerColor = Gold, contentColor = ForestDark) { Text("${cart.count}") } }) {
                            Icon(Icons.Outlined.ShoppingBag, "Cart", tint = Color.White)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Surface(onClick = onSearch, shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth().padding(end = 8.dp).height(52.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Search, null, tint = Forest)
                        Spacer(Modifier.width(10.dp))
                        Text("Search biryani, starters, milkshakes…", color = Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModeChip(Icons.Outlined.TwoWheeler, "Delivery", if (delivery.deliveryEnabled) "Free within ${trimKm(delivery.freeRadiusKm)} km" else "Paused today",
                        cart.type == OrderType.DELIVERY, delivery.deliveryEnabled, Modifier.weight(1f)) { vm.setOrderType(OrderType.DELIVERY) }
                    ModeChip(Icons.Outlined.Storefront, "Takeaway", if (delivery.takeawayEnabled) "Pick up hot" else "Paused today",
                        cart.type == OrderType.TAKEAWAY, delivery.takeawayEnabled, Modifier.weight(1f)) { vm.setOrderType(OrderType.TAKEAWAY) }
                }
            }
        }

        item {
            val pager = rememberPagerState { banners.size }
            LaunchedEffect(banners.size) {
                while (banners.size > 1) { delay(5000); pager.animateScrollToPage((pager.currentPage + 1) % banners.size) }
            }
            HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp, modifier = Modifier.padding(top = 20.dp)) { i ->
                val b = banners[i]
                Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(24.dp)).clickable { onBanner(b.action) }) {
                    FoodImage(b.image, null, Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(ForestDark.copy(alpha = .92f), Color.Transparent))))
                    Column(Modifier.align(Alignment.CenterStart).padding(20.dp).fillMaxWidth(0.68f)) {
                        Text(b.title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                        Spacer(Modifier.height(4.dp))
                        Text(b.subtitle, style = MaterialTheme.typography.bodySmall, color = GoldLight, maxLines = 3)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(24.dp))
            SectionHeader("Categories")
            Spacer(Modifier.height(8.dp))
            val cats = listOf(
                MenuFilter.NV_BIRYANI to "chicken-dum-biryani", MenuFilter.VEG_BIRYANI to "paneer-biryani",
                MenuFilter.NV_STARTERS to "dragon-chicken", MenuFilter.REG_SHAKES to "chocolate-milkshake",
                MenuFilter.DOUBLE_SHAKES to "oreo-with-ice-cream", MenuFilter.VEG to "veg-dum-biryani",
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(cats) { (f, img) ->
                    Column(Modifier.width(84.dp).clickable { onCategory(f) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(shape = CircleShape, border = BorderStroke(2.dp, Gold), modifier = Modifier.size(76.dp)) {
                            FoodImage("file:///android_asset/menu/$img.jpg", null, Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(f.label, style = MaterialTheme.typography.labelMedium, maxLines = 2, lineHeight = 15.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }

        if (recent.isNotEmpty()) item {
            Spacer(Modifier.height(24.dp)); SectionHeader("Order again"); Spacer(Modifier.height(6.dp)); Carousel(recent)
        }
        if (chef.isNotEmpty()) item {
            Spacer(Modifier.height(24.dp)); SectionHeader("Chef's favourites", action = "See menu", onAction = onSeeAll); Spacer(Modifier.height(6.dp)); Carousel(chef)
        }
        if (biryanis.isNotEmpty()) item {
            Spacer(Modifier.height(24.dp)); SectionHeader("Popular biryanis", action = "All biryani") { onCategory(MenuFilter.NV_BIRYANI) }; Spacer(Modifier.height(6.dp)); Carousel(biryanis)
        }
        if (offers.isNotEmpty()) item {
            Spacer(Modifier.height(24.dp)); SectionHeader("Special offers"); 
            Text("Complimentary items with these dishes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(10.dp)); Carousel(offers)
        }
        if (recommended.isNotEmpty()) item {
            Spacer(Modifier.height(24.dp)); SectionHeader("Recommended for you"); Spacer(Modifier.height(8.dp))
        }
        items(recommended, key = { "rec-" + it.id }) { item ->
            FoodRow(item, qty[item.id] ?: 0, { onOpenItem(item.id) }, { vm.add(item.id) }, { vm.setQty(item.id, it) },
                Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        item {
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = onSeeAll, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(50.dp)) { Text("Browse full menu") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

fun trimKm(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v)

@Composable
private fun ModeChip(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp),
        color = if (selected) Gold else Color.White.copy(alpha = .08f),
        contentColor = if (selected) ForestDark else Color.White,
        border = BorderStroke(1.dp, if (selected) Gold else GoldLight.copy(alpha = .4f)),
        modifier = modifier,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(sub, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
