package com.parichayam.cafe.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.parichayam.cafe.data.model.Coupon
import com.parichayam.cafe.data.model.CouponType
import com.parichayam.cafe.data.model.MenuItem
import com.parichayam.cafe.data.model.Order
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.rupees

/*
 * Food-app style building blocks for the Home and Menu screens: section titles with a gold
 * stripe, coloured category tiles, big photo cards with a solid Add button, the "order again"
 * card and coupon tickets. Parichayam's own green and gold colours throughout.
 */

/** Heading with a fading gold stripe after it, and an optional line underneath. */
@Composable
fun StripeTitle(title: String, subtitle: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.width(10.dp))
            Canvas(Modifier.weight(1f).height(12.dp)) {
                val step = 9.dp.toPx(); var x = 0f
                while (x < size.width) {
                    val a = (1f - x / size.width).coerceIn(0.15f, 1f)
                    drawLine(Gold.copy(alpha = a), Offset(x, size.height), Offset(x + 6.dp.toPx(), 0f), strokeWidth = 2.dp.toPx())
                    x += step
                }
            }
            if (action != null) TextButton(onClick = onAction) { Text(action, color = Forest, fontWeight = FontWeight.Bold) }
        }
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}

/** Solid "Add" button (becomes a − n + stepper once in the cart). */
@Composable
fun SolidAdd(item: MenuItem, qty: Int, onAdd: () -> Unit, onQty: (Int) -> Unit, width: Dp = 104.dp) {
    Box(Modifier.width(width).height(42.dp), contentAlignment = Alignment.Center) {
        when {
            !item.available -> Surface(color = CardColor, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Hairline), modifier = Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) { Text("Sold out", style = MaterialTheme.typography.labelLarge, color = Muted) }
            }
            qty > 0 -> QuantityStepper(qty, onQty, compact = true, modifier = Modifier.fillMaxSize())
            else -> Surface(onClick = onAdd, color = BrandFill, contentColor = OnBrandFill, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxSize().semantics { contentDescription = "Add ${item.name} to cart" }) {
                Box(contentAlignment = Alignment.Center) { Text("Add", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Small gold flag in a photo's top-left corner, e.g. "Bestseller". */
@Composable
fun Ribbon(text: String, modifier: Modifier = Modifier) {
    Surface(color = Gold, contentColor = ForestDark, shape = RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp), modifier = modifier) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

fun MenuItem.ribbon(): String? = when {
    chefFavourite -> "Chef's pick"
    popular -> "Bestseller"
    else -> null
}

/** Big photo card for the sideways rows on Home: photo, name, short line, price and Add. */
@Composable
fun ShowcaseCard(item: MenuItem, qty: Int, onOpen: () -> Unit, onAdd: () -> Unit, onQty: (Int) -> Unit, width: Dp = 292.dp) {
    Surface(color = CardColor, shape = RoundedCornerShape(20.dp), shadowElevation = 3.dp, modifier = Modifier.width(width)) {
        Column(Modifier.clickable(onClick = onOpen)) {
            Box(Modifier.fillMaxWidth().height(width)) {
                FoodImage(item.image, item.name, Modifier.matchParentSize(), grey = !item.available)
                item.ribbon()?.let { Ribbon(it, Modifier.align(Alignment.TopStart).padding(top = 12.dp)) }
            }
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VegMark(item.veg, 14.dp); Spacer(Modifier.width(6.dp))
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(item.description.ifBlank { item.offer.ifBlank { item.groupLabel } }, style = MaterialTheme.typography.bodySmall, color = Muted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 34.dp).padding(top = 4.dp))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(rupees(item.price), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
                    if (item.offer.isNotBlank() && item.description.isNotBlank()) Spacer(Modifier.width(4.dp))
                    SolidAdd(item, qty, onAdd, onQty)
                }
            }
        }
    }
}

/** One coloured tile in the "What's your craving?" grid. */
data class FlavourTile(val label: String, val image: String, val color: Color, val text: Color, val veg: Boolean? = null, val onClick: () -> Unit)

/** Light, food-friendly tile colours that read the same in both app themes. */
val TileColors = listOf(
    Color(0xFFF6E2A6) to Color(0xFF6B4E0E),   // gold
    Color(0xFF1B5A3F) to Color(0xFFFFF4D6),   // forest
    Color(0xFFFBE0CF) to Color(0xFF8A3B12),   // peach
    Color(0xFFDDEFE3) to Color(0xFF0F3D2A),   // mint
    Color(0xFFF9D7DB) to Color(0xFF8E1F33),   // rose
    Color(0xFFE6E0F5) to Color(0xFF3D2A73),   // lavender
    Color(0xFFD9ECF7) to Color(0xFF12466B),   // sky
)

@Composable
fun FlavourGrid(tiles: List<FlavourTile>) {
    // First two tiles are wide, the rest go three to a row.
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val wide = tiles.take(2); val rest = tiles.drop(2)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { wide.forEachIndexed { i, t -> TileBox(t, Modifier.weight(1f), 118.dp, i) } }
        rest.chunked(3).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // A lone last tile stretches across the row instead of leaving gaps.
                row.forEachIndexed { c, t -> TileBox(t, Modifier.weight(1f), 112.dp, 2 + r * 3 + c) }
                if (row.size == 2) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TileBox(t: FlavourTile, modifier: Modifier, height: Dp, index: Int = 0) {
    // The picture drops in from above and settles on the tile's bottom edge, one tile after another.
    val drop = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(-1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(index * 70L)
        drop.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 260f))
    }
    Surface(onClick = t.onClick, color = t.color, shape = RoundedCornerShape(16.dp), modifier = modifier.height(height)) {
        Box {
            Text(t.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = t.text, textAlign = TextAlign.Center,
                maxLines = 2, modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp, start = 6.dp, end = 6.dp))
            // Cut-out dish pictures (no background) sit straight on the tile colour.
            coil.compose.AsyncImage(model = t.image, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                alignment = Alignment.BottomCenter,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 6.dp, end = 6.dp).fillMaxWidth().height(height * 0.62f)
                    .graphicsLayer { translationY = drop.value * size.height * 1.4f + size.height * 0.06f; alpha = (1f + drop.value).coerceIn(0f, 1f) })
            if (t.veg != null) Surface(color = Color.White, shape = RoundedCornerShape(4.dp), modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)) {
                Box(Modifier.padding(2.dp)) { VegMark(t.veg, 11.dp) }
            }
        }
    }
}

/** "Repeat the treat?": the last order on a dark card with one-tap Reorder. */
@Composable
fun RepeatCard(order: Order, image: String?, onReorder: () -> Unit) {
    Surface(color = ForestDark, contentColor = Color.White, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            if (image != null) FoodImage(image, null, Modifier.width(118.dp).fillMaxHeight().heightIn(min = 112.dp))
            Column(Modifier.weight(1f).padding(14.dp)) {
                Text(order.lines.firstOrNull()?.name.orEmpty() + if (order.lines.size > 1) " + ${order.lines.size - 1} more" else "",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(order.summary, style = MaterialTheme.typography.bodySmall, color = GoldLight, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(rupees(order.total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Surface(onClick = onReorder, color = Gold, contentColor = ForestDark, shape = RoundedCornerShape(10.dp)) {
                        Text("Reorder", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
                    }
                }
            }
        }
    }
}

/** "Steal the deal": coupon ticket with a dashed code box and Apply. */
@Composable
fun DealCard(c: Coupon, applied: Boolean, onApply: () -> Unit) {
    val headline = when (c.type) { CouponType.FLAT -> "Save ${rupees(c.value)}"; CouponType.PERCENT -> "${c.value}% off" }
    Surface(color = CardColor, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.5.dp, Forest), modifier = Modifier.width(280.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().background(BrandFill).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = OnBrandFill, modifier = Modifier.weight(1f))
                Box(Modifier.padding(start = 8.dp)) {
                    Canvas(Modifier.matchParentSize()) {
                        drawRoundRect(GoldLight, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                    }
                    Text(c.code, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = GoldLight, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                }
            }
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.description.ifBlank { if (c.minOrder > 0) "On orders above ${rupees(c.minOrder)}" else "On any order" },
                    style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                if (applied) Text("Applied ✓", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = VegGreen)
                else OutlinedButton(onClick = onApply, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Forest), contentPadding = PaddingValues(horizontal = 16.dp)) {
                    Text("Apply", color = Forest, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
