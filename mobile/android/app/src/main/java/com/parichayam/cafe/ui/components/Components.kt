@file:OptIn(ExperimentalMaterial3Api::class)

package com.parichayam.cafe.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.parichayam.cafe.R
import com.parichayam.cafe.data.model.MenuItem
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.rupees

@Composable
fun FoodImage(url: String, contentDescription: String?, modifier: Modifier = Modifier, grey: Boolean = false) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        placeholder = ColorPainter(Parchment),
        error = ColorPainter(Parchment),
        colorFilter = if (grey) ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) else null,
        alpha = if (grey) 0.6f else 1f,
        modifier = modifier,
    )
}

/** Indian food-safety style veg / non-veg mark. */
@Composable
fun VegMark(veg: Boolean, size: Dp = 16.dp) {
    val c = if (veg) VegGreen else NonVegRed
    Box(
        Modifier.size(size).border(1.5.dp, c, RoundedCornerShape(3.dp)).semantics { contentDescription = if (veg) "Vegetarian" else "Non-vegetarian" },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(size * 0.45f).clip(CircleShape).background(c)) }
}

@Composable
fun PopularBadge() {
    Surface(color = Color(0xFFFDF3D6), contentColor = GoldDark, shape = CircleShape) {
        Text("🔥 Popular", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

@Composable
fun OfferBox(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, Gold.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    ) {
        Text("🎁 $text", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

@Composable
fun QuantityStepper(qty: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val h = if (compact) 38.dp else 46.dp
    Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shape = CircleShape, modifier = modifier.height(h)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(qty - 1) }, modifier = Modifier.size(h)) { Icon(Icons.Filled.Remove, "Decrease quantity") }
            Text("$qty", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 22.dp), textAlign = TextAlign.Center)
            IconButton(onClick = { onChange(qty + 1) }, enabled = qty < 50, modifier = Modifier.size(h)) { Icon(Icons.Filled.Add, "Increase quantity") }
        }
    }
}

/** Add button that turns into a stepper once the item is in the cart. */
@Composable
fun AddToCartControl(item: MenuItem, qty: Int, onAdd: () -> Unit, onQty: (Int) -> Unit, compact: Boolean = true) {
    when {
        !item.available -> Text("Unavailable", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        qty > 0 -> QuantityStepper(qty, onQty, compact = compact)
        else -> OutlinedButton(
            onClick = onAdd,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
            contentPadding = PaddingValues(horizontal = 18.dp),
            modifier = Modifier.height(if (compact) 38.dp else 46.dp),
        ) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add") }
    }
}

@Composable
fun PriceText(value: Int, modifier: Modifier = Modifier, big: Boolean = false) {
    Text(rupees(value), modifier = modifier, fontWeight = FontWeight.Bold, maxLines = 1,
        style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
}

/** Horizontal list card used in Explore, search, favourites. */
@Composable
fun FoodRow(item: MenuItem, qty: Int, onOpen: () -> Unit, onAdd: () -> Unit, onQty: (Int) -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VegMark(item.veg); Spacer(Modifier.width(8.dp))
                    Text(item.groupLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    if (item.popular) { Spacer(Modifier.width(8.dp)); PopularBadge() }
                }
                Spacer(Modifier.height(6.dp))
                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                PriceText(item.price)
                if (item.offer.isNotBlank()) { Spacer(Modifier.height(6.dp)); OfferBox(item.offer) }
                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FoodImage(item.image, item.name, Modifier.size(112.dp).clip(RoundedCornerShape(16.dp)), grey = !item.available)
                Spacer(Modifier.height(8.dp))
                AddToCartControl(item, qty, onAdd, onQty)
            }
        }
    }
}

/** Vertical card used in horizontal carousels on Home. */
@Composable
fun FoodCard(item: MenuItem, qty: Int, onOpen: () -> Unit, onAdd: () -> Unit, onQty: (Int) -> Unit, width: Dp = 220.dp) {
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.width(width),
    ) {
        Box {
            FoodImage(item.image, item.name, Modifier.fillMaxWidth().height(width * 0.72f), grey = !item.available)
            Surface(color = Forest, contentColor = GoldLight, shape = CircleShape, border = BorderStroke(1.dp, Gold.copy(alpha = .6f)),
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                Text(rupees(item.price), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
            if (item.popular) Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { PopularBadge() }
        }
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VegMark(item.veg, 14.dp); Spacer(Modifier.width(6.dp))
                Text(item.groupLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Spacer(Modifier.height(4.dp))
            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 42.dp))
            if (item.offer.isNotBlank()) Text("🎁 " + item.offer, style = MaterialTheme.typography.bodySmall, color = GoldDark, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { AddToCartControl(item, qty, onAdd, onQty) }
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun BackTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .5f), modifier = Modifier.size(96.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.secondary) }
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(20.dp)); Button(onClick = onAction, modifier = Modifier.height(50.dp)) { Text(action) } }
    }
}

@Composable
fun ErrorBanner(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = RoundedCornerShape(14.dp), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ErrorOutline, null); Spacer(Modifier.width(10.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (onRetry != null) TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
fun InfoBanner(message: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .55f), shape = RoundedCornerShape(14.dp), modifier = modifier.fillMaxWidth()) {
        Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false) {
    Button(onClick = onClick, enabled = enabled && !loading, modifier = modifier.fillMaxWidth().height(54.dp), shape = CircleShape) {
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Gold gradient button, as on the website. */
@Composable
fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.height(50.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(Gold, GoldLight))).clickable(onClick = onClick).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = ForestDark, style = MaterialTheme.typography.titleSmall) }
}

@Composable
fun BrandLogo(size: Dp = 44.dp, ring: Color = Gold) {
    Box(Modifier.size(size).border(1.5.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_leaf), "Parichayam logo", tint = ring, modifier = Modifier.size(size * 0.5f))
    }
}

/** Sticky "View cart" bar shown above the bottom navigation. */
@Composable
fun CartBar(visible: Boolean, count: Int, total: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible, enter = slideInVertically { it }, exit = slideOutVertically { it }, modifier = modifier) {
        Surface(
            onClick = onClick, color = Forest, contentColor = Color.White, shape = RoundedCornerShape(18.dp),
            shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ShoppingBag, null, tint = GoldLight); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("$count item${if (count == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = GoldLight)
                    Text(rupees(total), style = MaterialTheme.typography.titleMedium)
                }
                Text("View cart", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
fun BillRow(label: String, value: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, color = color, fontWeight = if (bold) FontWeight.Bold else null)
    }
}

@Composable
fun ListRow(icon: ImageVector, title: String, subtitle: String? = null, onClick: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.bodyLarge) },
        supportingContent = subtitle?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun Pill(text: String, color: Color, contentColor: Color = Color.White) {
    Surface(color = color, contentColor = contentColor, shape = CircleShape) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}
