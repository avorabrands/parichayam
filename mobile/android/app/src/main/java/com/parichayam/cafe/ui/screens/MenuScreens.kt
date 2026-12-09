@file:OptIn(ExperimentalMaterial3Api::class)

package com.parichayam.cafe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.parichayam.cafe.data.model.MenuFilter
import com.parichayam.cafe.data.model.MenuSort
import com.parichayam.cafe.ui.MenuViewModel
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.rupees

@Composable
fun ExploreScreen(vm: MenuViewModel, focusSearch: Boolean, onOpenItem: (String) -> Unit, contentPadding: PaddingValues) {
    val list by vm.filtered.collectAsState()
    val query by vm.query.collectAsState()
    val filter by vm.filter.collectAsState()
    val sort by vm.sort.collectAsState()
    val qty by vm.quantities.collectAsState()
    val suggestions by vm.suggestions.collectAsState()
    val recent by vm.recentSearches.collectAsState()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var searchFocused by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    LaunchedEffect(focusSearch) { if (focusSearch) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = contentPadding.calculateTopPadding())) {
        Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Menu", style = MaterialTheme.typography.headlineMedium)
            Text("Biryani, starters and milkshakes from our kitchen", style = MaterialTheme.typography.bodySmall, color = Muted)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query, onValueChange = { vm.query.value = it.take(40) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Filled.Close, "Clear search") } },
                placeholder = { Text("Search dishes") }, singleLine = true, shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Hairline, focusedBorderColor = Forest, focusedLeadingIconColor = Forest),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.saveSearch(query); focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChangedCompat { searchFocused = it },
            )
            if (searchFocused && (suggestions.isNotEmpty() || (query.isBlank() && recent.isNotEmpty()))) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), modifier = Modifier.padding(top = 6.dp)) {
                    val rows = if (query.isBlank()) recent.map { it to true } else suggestions.map { it to false }
                    rows.forEach { (s, isRecent) ->
                        ListItem(
                            headlineContent = { Text(s) },
                            leadingContent = { Icon(if (isRecent) Icons.Outlined.History else Icons.Outlined.Search, null) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickableNoRipple { vm.query.value = s; vm.saveSearch(s); focusManager.clearFocus() },
                        )
                    }
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MenuFilter.entries) { f ->
                FilterChip(
                    selected = f == filter, onClick = { vm.filter.value = f }, label = { Text(f.label) },
                    leadingIcon = when (f) { MenuFilter.VEG -> { { VegMark(true, 13.dp) } }; MenuFilter.NON_VEG -> { { VegMark(false, 13.dp) } }; else -> null },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White, labelColor = Ink,
                        selectedContainerColor = GreenTint, selectedLabelColor = Forest,
                    ),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = f == filter, borderColor = Hairline, selectedBorderColor = Forest, selectedBorderWidth = 1.dp),
                    modifier = Modifier.height(38.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${list.size} item${if (list.size == 1) "" else "s"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortOpen = true }) { Icon(Icons.AutoMirrored.Filled.Sort, null, tint = Forest); Spacer(Modifier.width(6.dp)); Text(sort.label, color = Forest) }
                DropdownMenu(sortOpen, { sortOpen = false }) {
                    MenuSort.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.sort.value = s; sortOpen = false }) }
                }
            }
        }
        if (list.isEmpty()) {
            EmptyState(Icons.Outlined.SearchOff, "No dishes found", "Try another word or clear the filters.", action = "Show all items") {
                vm.query.value = ""; vm.filter.value = MenuFilter.ALL
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp),
            ) {
                items(list, key = { it.id }) { item ->
                    FoodRow(item, qty[item.id] ?: 0, { onOpenItem(item.id) }, { vm.add(item.id) }, { vm.setQty(item.id, it) })
                }
            }
        }
    }
}

@Composable
fun ItemDetailScreen(vm: MenuViewModel, id: String, onBack: () -> Unit, onGoToCart: () -> Unit) {
    val items by vm.items.collectAsState()
    val favs by vm.favourites.collectAsState()
    val qtyMap by vm.quantities.collectAsState()
    val item = items.firstOrNull { it.id == id }
    if (item == null) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            BackTopBar("Dish", onBack)
            EmptyState(Icons.Outlined.SearchOff, "Dish not found", "It may have been removed from the menu.", action = "Back") { onBack() }
        }
        return
    }
    val inCart = qtyMap[item.id] ?: 0
    var qty by remember { mutableIntStateOf(1) }
    var note by remember { mutableStateOf("") }
    var added by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 110.dp)) {
            Box {
                FoodImage(item.image, item.name, Modifier.fillMaxWidth().aspectRatio(1.1f), grey = !item.available)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .35f), Color.Transparent, Color.Transparent))))
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
                    FilledIconButton(onClick = onBack, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Forest)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                    Spacer(Modifier.weight(1f))
                    val fav = item.id in favs
                    FilledIconButton(onClick = { vm.toggleFavourite(item.id) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = NonVegRed)) {
                        Icon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, if (fav) "Remove from favourites" else "Add to favourites")
                    }
                }
            }
            Column(Modifier.offset(y = (-24).dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Color.White).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VegMark(item.veg, 18.dp); Spacer(Modifier.width(8.dp))
                    Text(if (item.veg) "Vegetarian · ${item.groupLabel}" else "Non-vegetarian · ${item.groupLabel}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (item.popular) { Spacer(Modifier.width(8.dp)); PopularBadge() }
                }
                Spacer(Modifier.height(10.dp))
                Text(item.name, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
                PriceText(item.price, big = true)
                if (!item.available) { Spacer(Modifier.height(10.dp)); ErrorBanner("Currently unavailable. Please check back later.") }
                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(item.description, style = MaterialTheme.typography.bodyLarge)
                }
                if (item.offer.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text("Comes with", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp)); OfferBox(item.offer)
                }
                if (item.available) {
                    Spacer(Modifier.height(22.dp))
                    Text("Quantity", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    QuantityStepper(qty, { qty = it.coerceIn(1, 50) })
                    Spacer(Modifier.height(18.dp))
                    OutlinedTextField(note, { note = it.take(200) }, label = { Text("Special instructions (optional)") },
                        placeholder = { Text("e.g. less spicy, extra raita") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                    if (inCart > 0) {
                        Spacer(Modifier.height(10.dp))
                        Text("$inCart already in your cart", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (item.available) Surface(shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Row(Modifier.navigationBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (added) {
                    OutlinedButton(onClick = onGoToCart, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Forest.copy(alpha = .4f)), modifier = Modifier.weight(1f).height(54.dp)) { Text("Go to cart", color = Forest, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                    Spacer(Modifier.width(12.dp))
                }
                Button(onClick = { vm.add(item.id, qty, note.ifBlank { null }); added = true; qty = 1 }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1.4f).height(54.dp)) {
                    Text(if (added) "Add more · ${rupees(item.price * qty)}" else "Add to cart · ${rupees(item.price * qty)}", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
fun FavouritesScreen(vm: MenuViewModel, onOpenItem: (String) -> Unit, onBrowse: () -> Unit, contentPadding: PaddingValues) {
    val items by vm.items.collectAsState()
    val favs by vm.favourites.collectAsState()
    val qty by vm.quantities.collectAsState()
    val list = items.filter { it.id in favs }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Text("Favourites", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
        if (list.isEmpty()) {
            EmptyState(Icons.Outlined.FavoriteBorder, "No favourites yet", "Tap the heart on any dish to save it here for quick ordering.", action = "Browse menu", onAction = onBrowse)
        } else LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp),
        ) {
            items(list, key = { it.id }) { item ->
                FoodRow(item, qty[item.id] ?: 0, { onOpenItem(item.id) }, { vm.add(item.id) }, { vm.setQty(item.id, it) })
            }
        }
    }
}
