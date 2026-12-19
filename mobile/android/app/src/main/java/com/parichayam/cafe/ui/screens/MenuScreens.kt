@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.parichayam.cafe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.parichayam.cafe.data.model.FoodGroup
import com.parichayam.cafe.data.model.MenuExtras
import com.parichayam.cafe.data.model.PriceBand
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tune
import kotlinx.coroutines.launch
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
    val extras by vm.extras.collectAsState()
    var filtersOpen by remember { mutableStateOf(false) }
    LaunchedEffect(focusSearch) { if (focusSearch) runCatching { focus.requestFocus() } }
    // The "Menu" title and the item count slide away once the list scrolls, so search and filters sit at the top.
    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 40 } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = contentPadding.calculateTopPadding())) {
        Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            androidx.compose.animation.AnimatedVisibility(visible = !collapsed) {
                Column {
                    Text("Menu", style = MaterialTheme.typography.headlineMedium)
                    Text("Biryani, starters and milkshakes from our kitchen", style = MaterialTheme.typography.bodySmall, color = Muted)
                    Spacer(Modifier.height(12.dp))
                }
            }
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
            item {
                val n = extras.count + (if (sort != MenuSort.RECOMMENDED) 1 else 0)
                FilterChip(
                    selected = n > 0, onClick = { filtersOpen = true },
                    label = { Text(if (n > 0) "Filters · $n" else "Filters") },
                    leadingIcon = { Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp)) },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(containerColor = CardColor, labelColor = Ink, selectedContainerColor = GreenTint, selectedLabelColor = Forest,
                        iconColor = Ink, selectedLeadingIconColor = Forest, selectedTrailingIconColor = Forest),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = n > 0, borderColor = Hairline, selectedBorderColor = Forest, selectedBorderWidth = 1.dp),
                    modifier = Modifier.height(38.dp),
                )
            }
            item {
                FilterChip(
                    selected = extras.bestseller, onClick = { vm.extras.value = extras.copy(bestseller = !extras.bestseller) },
                    label = { Text("Bestseller") },
                    leadingIcon = { Icon(Icons.Outlined.Star, null, Modifier.size(16.dp), tint = Gold) },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(containerColor = CardColor, labelColor = Ink, selectedContainerColor = GreenTint, selectedLabelColor = Forest),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = extras.bestseller, borderColor = Hairline, selectedBorderColor = Forest, selectedBorderWidth = 1.dp),
                    modifier = Modifier.height(38.dp),
                )
            }
            items(listOf(MenuFilter.ALL, MenuFilter.VEG, MenuFilter.NON_VEG)) { f ->
                FilterChip(
                    selected = f == filter, onClick = { vm.filter.value = f }, label = { Text(f.label) },
                    leadingIcon = when (f) { MenuFilter.VEG -> { { VegMark(true, 13.dp) } }; MenuFilter.NON_VEG -> { { VegMark(false, 13.dp) } }; else -> null },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = CardColor, labelColor = Ink,
                        selectedContainerColor = GreenTint, selectedLabelColor = Forest,
                    ),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = f == filter, borderColor = Hairline, selectedBorderColor = Forest, selectedBorderWidth = 1.dp),
                    modifier = Modifier.height(38.dp),
                )
            }
        }
        // Category tabs with an underline, like a food-delivery app. Tap again to go back to everything.
        val all = vm.items.collectAsState().value
        // Only categories that have dishes right now.
        val cats = listOf(MenuFilter.ALL) + MenuFilter.categories.filter { f -> all.any { f.matches(it) } }
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.padding(top = 6.dp)) {
            items(cats) { f ->
                // "Recommended" (first) shows every category; the rest narrow to one.
                val on = f == filter
                val inCat = all.filter { f.group != null && f.matches(it) }
                val diet = when { inCat.isEmpty() -> null; inCat.all { it.veg } -> true; inCat.none { it.veg } -> false; else -> null }
                Column(Modifier.clip(RoundedCornerShape(8.dp)).clickableNoRipple { vm.filter.value = if (on) MenuFilter.ALL else f }.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (diet != null) { VegMark(diet, 12.dp); Spacer(Modifier.width(5.dp)) }
                        if (f == MenuFilter.ALL) { Icon(Icons.Outlined.Star, null, Modifier.size(15.dp), tint = Gold); Spacer(Modifier.width(4.dp)) }
                        Text(if (f == MenuFilter.ALL) "Recommended" else f.label, style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium, color = if (on) Ink else Muted)
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.height(3.dp).width(if (on) 36.dp else 0.dp).clip(RoundedCornerShape(2.dp)).background(Gold))
                }
            }
        }
        HorizontalDivider(color = Hairline)
        androidx.compose.animation.AnimatedVisibility(visible = !collapsed) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${list.size} item${if (list.size == 1) "" else "s"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortOpen = true }) { Icon(Icons.AutoMirrored.Filled.Sort, null, tint = Forest); Spacer(Modifier.width(6.dp)); Text(sort.label, color = Forest) }
                DropdownMenu(sortOpen, { sortOpen = false }) {
                    MenuSort.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.sort.value = s; sortOpen = false }) }
                }
            }
        }
        }
        if (list.isEmpty()) {
            EmptyState(Icons.Outlined.SearchOff, "No dishes found", "Try another word or clear the filters.", action = "Show all items") { vm.clearFilters() }
        } else {
            // Like a Swiggy restaurant page: whole menu split into categories with sticky headings
            // and a floating MENU button to jump between them. Searches, filters and sorts stay one flat list.
            val grouped = query.isBlank() && filter == MenuFilter.ALL && sort == MenuSort.RECOMMENDED && extras == MenuExtras()
            val sections = remember(list, grouped) {
                if (!grouped) emptyList() else
                    FoodGroup.entries.map { g -> g.label to list.filter { it.group == g.code } }
                        .plus("More" to list.filter { FoodGroup.from(it.group) == null })
                        .filter { it.second.isNotEmpty() }
            }
            val scope = rememberCoroutineScope()
            var menuOpen by remember { mutableStateOf(false) }
            LaunchedEffect(query, filter, sort) { listState.scrollToItem(0) }
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState, horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = contentPadding.calculateBottomPadding() + 88.dp),
                ) {
                    if (sections.isEmpty()) {
                        items(list, key = { it.id }) { item ->
                            FoodRow(item, qty[item.id] ?: 0, { onOpenItem(item.id) }, { vm.add(item.id) }, { vm.setQty(item.id, it) })
                        }
                    } else sections.forEach { (title, group) ->
                        stickyHeader(key = "h-$title") {
                            Row(Modifier.fillMaxWidth().background(CardColor).padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                                Spacer(Modifier.width(8.dp))
                                Text("${group.size}", style = MaterialTheme.typography.titleSmall, color = Muted)
                            }
                        }
                        items(group, key = { it.id }) { item ->
                            FoodRow(item, qty[item.id] ?: 0, { onOpenItem(item.id) }, { vm.add(item.id) }, { vm.setQty(item.id, it) })
                        }
                    }
                }
                val darkPill = if (LocalPalette.current.isGreen) ForestDark else Ink
                if (sections.size > 1) Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp)) {
                    Surface(
                        onClick = { menuOpen = true }, color = darkPill, contentColor = Color.White, shape = RoundedCornerShape(50),
                        shadowElevation = 6.dp,
                    ) {
                        Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.MenuBook, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("MENU", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.08.em)
                        }
                    }
                    DropdownMenu(menuOpen, { menuOpen = false }, containerColor = darkPill, shape = RoundedCornerShape(16.dp)) {
                        var index = 0
                        sections.forEach { (title, group) ->
                            val target = index
                            index += 1 + group.size
                            DropdownMenuItem(
                                text = {
                                    Row(Modifier.widthIn(min = 220.dp)) {
                                        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        Text("${group.size}", color = Color.White.copy(alpha = .7f))
                                    }
                                },
                                onClick = { menuOpen = false; scope.launch { listState.animateScrollToItem(target) } },
                            )
                        }
                    }
                }
            }
        }
    }
    if (filtersOpen) FiltersSheet(vm, list.size, onDismiss = { filtersOpen = false })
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
                    FilledIconButton(onClick = onBack, colors = IconButtonDefaults.filledIconButtonColors(containerColor = CardColor, contentColor = Forest)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                    Spacer(Modifier.weight(1f))
                    val fav = item.id in favs
                    FilledIconButton(onClick = { vm.toggleFavourite(item.id) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = CardColor, contentColor = NonVegRed)) {
                        Icon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, if (fav) "Remove from favourites" else "Add to favourites")
                    }
                }
            }
            Column(Modifier.offset(y = (-24).dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(CardColor).padding(20.dp)) {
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

/** Swiggy-style "Filters" bottom sheet. Choices apply straight away; the button shows how many dishes match. */
@Composable
private fun FiltersSheet(vm: MenuViewModel, matching: Int, onDismiss: () -> Unit) {
    val sort by vm.sort.collectAsState()
    val filter by vm.filter.collectAsState()
    val extras by vm.extras.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardColor, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filter and sort", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.sort.value = MenuSort.RECOMMENDED; vm.extras.value = MenuExtras(); if (filter == MenuFilter.VEG || filter == MenuFilter.NON_VEG) vm.filter.value = MenuFilter.ALL }) {
                    Text("Clear all", color = NonVegRed)
                }
            }
            val heading: @Composable (String) -> Unit = { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)) }
            heading("Sort by")
            MenuSort.entries.forEach { s ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickableNoRipple { vm.sort.value = s }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = sort == s, onClick = { vm.sort.value = s })
                    Text(s.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
            heading("Food type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(MenuFilter.ALL to "Veg & Non-veg", MenuFilter.VEG to "Pure Veg", MenuFilter.NON_VEG to "Non-Veg").forEach { (f, label) ->
                    val selected = filter == f || (f == MenuFilter.ALL && filter != MenuFilter.VEG && filter != MenuFilter.NON_VEG)
                    SheetChip(label, selected, dot = when (f) { MenuFilter.VEG -> true; MenuFilter.NON_VEG -> false; else -> null }) { vm.filter.value = f }
                }
            }
            heading("Price")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PriceBand.entries.forEach { b -> SheetChip(b.label, extras.price == b) { vm.extras.value = extras.copy(price = b) } }
            }
            heading("Show only")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Bestsellers", style = MaterialTheme.typography.bodyLarge)
                    Text("Popular dishes and chef's favourites", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Switch(extras.bestseller, { vm.extras.value = extras.copy(bestseller = it) })
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Available now", style = MaterialTheme.typography.bodyLarge)
                    Text("Hide dishes that are sold out", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                Switch(extras.inStockOnly, { vm.extras.value = extras.copy(inStockOnly = it) })
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton(if (matching == 0) "No dishes match" else "Show $matching dish${if (matching == 1) "" else "es"}", onClick = onDismiss, enabled = matching > 0)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SheetChip(label: String, selected: Boolean, dot: Boolean? = null, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) },
        leadingIcon = dot?.let { { VegMark(it, 13.dp) } },
        shape = RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(containerColor = CardColor, labelColor = Ink, selectedContainerColor = GreenTint, selectedLabelColor = Forest),
        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected, borderColor = Hairline, selectedBorderColor = Forest, selectedBorderWidth = 1.dp),
        modifier = Modifier.height(38.dp),
    )
}
