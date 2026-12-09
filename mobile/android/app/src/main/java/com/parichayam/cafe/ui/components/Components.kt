@file:OptIn(ExperimentalMaterial3Api::class)

package com.parichayam.cafe.ui.components

import androidx.compose.ui.graphics.luminance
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.unit.em
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.parichayam.cafe.R
import com.parichayam.cafe.data.model.MenuItem
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.findActivity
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
    Surface(color = Color(0xFFFFF4E0), contentColor = Color(0xFFA35A00), shape = RoundedCornerShape(6.dp)) {
        Text("Popular", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
fun OfferBox(text: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    Surface(color = GreenTint, contentColor = Forest, shape = RoundedCornerShape(8.dp), modifier = modifier) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
    }
}

/** White stepper with a green outline: "−  2  +". */
@Composable
fun QuantityStepper(qty: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val h = if (compact) 38.dp else 48.dp
    Surface(
        color = GreenTint, contentColor = Forest, shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Forest.copy(alpha = .35f)), modifier = modifier.height(h),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = { onChange(qty - 1) }, modifier = Modifier.size(h)) { Icon(Icons.Filled.Remove, "Decrease quantity", Modifier.size(18.dp)) }
            Text("$qty", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(min = 20.dp).weight(1f, fill = false), textAlign = TextAlign.Center)
            IconButton(onClick = { onChange(qty + 1) }, enabled = qty < 50, modifier = Modifier.size(h)) { Icon(Icons.Filled.Add, "Increase quantity", Modifier.size(18.dp)) }
        }
    }
}

/** "ADD" button that becomes a stepper once the item is in the cart. */
@Composable
fun AddToCartControl(item: MenuItem, qty: Int, onAdd: () -> Unit, onQty: (Int) -> Unit, compact: Boolean = true) {
    val h = if (compact) 38.dp else 48.dp
    Box(Modifier.width(112.dp).height(h), contentAlignment = Alignment.Center) {
        when {
            !item.available -> Surface(color = CardColor, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Hairline), shadowElevation = 2.dp,
                modifier = Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) { Text("Sold out", style = MaterialTheme.typography.labelMedium, color = Muted) }
            }
            qty > 0 -> QuantityStepper(qty, onQty, compact = compact, modifier = Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(10.dp)))
            else -> Surface(
                onClick = onAdd, color = CardColor, contentColor = Forest, shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Forest.copy(alpha = .35f)), shadowElevation = 2.dp,
                modifier = Modifier.fillMaxSize().semantics { contentDescription = "Add ${item.name} to cart" },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("ADD", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.06.em)
                    Icon(Icons.Filled.Add, null, Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 5.dp).size(13.dp))
                }
            }
        }
    }
}

@Composable
fun PriceText(value: Int, modifier: Modifier = Modifier, big: Boolean = false) {
    Text(rupees(value), modifier = modifier, fontWeight = FontWeight.SemiBold, maxLines = 1,
        style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface)
}

/** Menu row: details on the left, photo on the right with the ADD button sitting on its bottom edge. */
@Composable
fun FoodRow(item: MenuItem, qty: Int, onOpen: () -> Unit, onAdd: () -> Unit, onQty: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 14.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VegMark(item.veg, 15.dp)
                    if (item.popular) { Spacer(Modifier.width(8.dp)); PopularBadge() }
                }
                Spacer(Modifier.height(6.dp))
                Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                PriceText(item.price)
                if (item.offer.isNotBlank()) { Spacer(Modifier.height(8.dp)); OfferBox(item.offer) }
                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text(item.groupLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            Box(Modifier.width(132.dp), contentAlignment = Alignment.TopCenter) {
                FoodImage(item.image, item.name, Modifier.size(132.dp).clip(RoundedCornerShape(16.dp)), grey = !item.available)
                Box(Modifier.padding(top = 112.dp)) { AddToCartControl(item, qty, onAdd, onQty) }
            }
        }
        Spacer(Modifier.height(18.dp))
        HorizontalDivider(color = Hairline)
    }
}

/** Photo-first card used in Home carousels. */
@Composable
fun FoodCard(item: MenuItem, qty: Int, onOpen: () -> Unit, onAdd: () -> Unit, onQty: (Int) -> Unit, width: Dp = 172.dp) {
    Column(Modifier.width(width).clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().height(width * 0.9f + 18.dp)) {
            FoodImage(item.image, item.name, Modifier.fillMaxWidth().height(width * 0.9f).clip(RoundedCornerShape(16.dp)), grey = !item.available)
            if (item.popular) Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { PopularBadge() }
            Box(Modifier.align(Alignment.BottomCenter)) { AddToCartControl(item, qty, onAdd, onQty) }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            VegMark(item.veg, 13.dp); Spacer(Modifier.width(6.dp))
            Text(item.groupLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(3.dp))
        Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 40.dp))
        Text(rupees(item.price), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

/** Bold left-aligned heading with an optional green action, e.g. "See all". */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action, color = Forest, fontWeight = FontWeight.SemiBold) }
    }
}

/** Small centred caps label between hairlines: "── WHAT'S ON YOUR MIND? ──". */
@Composable
fun DividerLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = Hairline)
        Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, letterSpacing = 0.12.em,
            color = Muted, modifier = Modifier.padding(horizontal = 12.dp))
        HorizontalDivider(Modifier.weight(1f), color = Hairline)
    }
}

@Composable
fun BackTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = CardColor, scrolledContainerColor = CardColor),
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = GreenTint, modifier = Modifier.size(96.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(44.dp), tint = Forest) }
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
    Button(onClick = onClick, enabled = enabled && !loading, modifier = modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) {
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Compact solid green button (used on light headers). */
@Composable
fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, shape = RoundedCornerShape(12.dp), modifier = modifier.height(46.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun BrandLogo(size: Dp = 44.dp, ring: Color = Forest) {
    Box(Modifier.size(size).border(1.5.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_leaf), "Parichayam logo", tint = ring, modifier = Modifier.size(size * 0.5f))
    }
}

/** Sticky green "View cart" bar shown above the bottom navigation. */
@Composable
fun CartBar(visible: Boolean, count: Int, total: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible, enter = slideInVertically { it }, exit = slideOutVertically { it }, modifier = modifier) {
        Surface(
            onClick = onClick, color = BrandFill, contentColor = OnBrandFill, shape = RoundedCornerShape(14.dp),
            shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$count item${if (count == 1) "" else "s"} added", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .8f))
                    Text(rupees(total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text("View cart", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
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
fun Pill(text: String, color: Color, contentColor: Color = if (color.luminance() > 0.5f) ForestDark else Color.White) {
    Surface(color = color, contentColor = contentColor, shape = CircleShape) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** White status-bar icons while a dark green brand screen is showing; restores dark icons on exit. */
@Composable
fun LightStatusBarIcons() {
    val view = androidx.compose.ui.platform.LocalView.current
    if (view.isInEditMode) return
    val green = com.parichayam.cafe.ui.theme.LocalPalette.current.isGreen
    androidx.compose.runtime.DisposableEffect(Unit) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = false
        onDispose { controller?.isAppearanceLightStatusBars = !green }
    }
}
