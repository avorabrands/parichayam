package com.parichayam.cafe.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import com.parichayam.cafe.BuildConfig
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.delivery.DeliveryRoute
import com.parichayam.cafe.delivery.RiderLocation
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.Geo
import com.parichayam.cafe.util.dial
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/** Quiet, low-contrast map style so the route and pins stand out (no shops, bus stops or clutter). */
private const val MAP_STYLE = """[
 {"featureType":"poi","stylers":[{"visibility":"off"}]},
 {"featureType":"transit","stylers":[{"visibility":"off"}]},
 {"featureType":"administrative.land_parcel","stylers":[{"visibility":"off"}]},
 {"featureType":"landscape","elementType":"geometry","stylers":[{"color":"#f4f5f3"}]},
 {"featureType":"landscape.man_made","elementType":"geometry","stylers":[{"color":"#eceeec"}]},
 {"featureType":"road","elementType":"geometry","stylers":[{"color":"#ffffff"}]},
 {"featureType":"road","elementType":"geometry.stroke","stylers":[{"color":"#e3e6e4"}]},
 {"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#e8eee9"}]},
 {"featureType":"road","elementType":"labels.icon","stylers":[{"visibility":"off"}]},
 {"featureType":"water","elementType":"geometry","stylers":[{"color":"#d4e6ec"}]},
 {"elementType":"labels.text.fill","stylers":[{"color":"#70757a"}]},
 {"elementType":"labels.text.stroke","stylers":[{"color":"#ffffff"}]}
]"""

/** Straight-line estimate used when no road route is available: × 1.35 for roads, ~20 km/h in town. */
fun estimateMinutes(km: Double) = max(2, (km * 1.35 / 20.0 * 60).roundToInt())

private fun ago(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return when { s < 20 -> "just now"; s < 60 -> "$s s ago"; else -> "${s / 60} min ago" }
}

/**
 * Map with the restaurant, the customer's address, the delivery partner (animated) and the road route
 * when the server has one (otherwise a dashed direct line).
 */
@Composable
fun DeliveryMap(
    home: LatLng?,
    rider: LatLng?,
    route: DeliveryRoute?,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
) {
    val restaurant = remember { LatLng(RestaurantInfo.LAT, RestaurantInfo.LNG) }
    if (!BuildConfig.MAPS_ENABLED) return
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(home ?: restaurant, 15f) }
    var loaded by remember { mutableStateOf(false) }
    var recenter by remember { mutableIntStateOf(0) }
    val routePts = remember(route) { route?.points?.map { LatLng(it.first, it.second) }.orEmpty() }
    // Only re-frame when the partner has moved noticeably, so the map doesn't jump every few seconds.
    val frameKey = rider?.let { (it.latitude * 400).roundToInt() to (it.longitude * 400).roundToInt() }
    LaunchedEffect(loaded, home, frameKey, rider != null, recenter) {
        if (!loaded) return@LaunchedEffect
        val pts = listOfNotNull(if (rider == null) restaurant else null, home, rider)
        runCatching {
            if (pts.size >= 2) camera.animate(CameraUpdateFactory.newLatLngBounds(LatLngBounds.builder().apply { pts.forEach { include(it) } }.build(), 150), 800)
            else camera.animate(CameraUpdateFactory.newLatLngZoom(pts.firstOrNull() ?: restaurant, 16f), 800)
        }
    }
    Box(modifier.fillMaxWidth().height(height)) {
        GoogleMap(
            modifier = Modifier.matchParentSize(),
            cameraPositionState = camera,
            properties = MapProperties(mapStyleOptions = MapStyleOptions(MAP_STYLE), isBuildingEnabled = false),
            uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false, myLocationButtonEnabled = false,
                rotationGesturesEnabled = false, tiltGesturesEnabled = false, compassEnabled = false, indoorLevelPickerEnabled = false),
            onMapLoaded = { loaded = true },
        ) {
            if (home != null) {
                if (routePts.size >= 2) {
                    // Road route: white casing under a brand-green line, like navigation apps.
                    Polyline(points = routePts, color = Color.White, width = 22f, jointType = JointType.ROUND, startCap = RoundCap(), endCap = RoundCap())
                    Polyline(points = routePts, color = Forest, width = 12f, jointType = JointType.ROUND, startCap = RoundCap(), endCap = RoundCap(), zIndex = 1f)
                } else {
                    Polyline(points = listOf(rider ?: restaurant, home), color = Forest.copy(alpha = 0.8f), width = 8f, pattern = listOf(Dash(24f), Gap(16f)))
                }
            }
            if (rider == null) MarkerComposable(keys = arrayOf("restaurant"), state = rememberMarkerState(position = restaurant), title = "Parichayam Cafe & Restaurant", zIndex = 2f) {
                Pin(Icons.Filled.Storefront, Forest)
            }
            if (home != null) MarkerComposable(keys = arrayOf("home"), state = rememberMarkerState(position = home), title = "Delivery address", zIndex = 2f) {
                Pin(Icons.Filled.Home, NonVegRed)
            }
            if (rider != null) {
                val st = rememberMarkerState(position = rider)
                // Glide smoothly to each new position instead of jumping.
                LaunchedEffect(rider) {
                    val from = st.position
                    animate(0f, 1f, animationSpec = tween(1200)) { v, _ ->
                        st.position = LatLng(from.latitude + (rider.latitude - from.latitude) * v, from.longitude + (rider.longitude - from.longitude) * v)
                    }
                }
                MarkerComposable(keys = arrayOf("rider"), state = st, title = "Delivery partner", anchor = Offset(0.5f, 0.5f), zIndex = 3f) {
                    Box(Modifier.size(54.dp).background(Forest.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                        Pin(Icons.Filled.TwoWheeler, Gold, iconTint = Forest, size = 40.dp)
                    }
                }
            }
        }
        SmallFloatingActionButton(
            onClick = { recenter++ }, containerColor = Color.White, contentColor = Forest,
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
        ) { Icon(Icons.Filled.MyLocation, "Re-centre map", Modifier.size(20.dp)) }
    }
}

/** Customer view: map, arrival time and the delivery partner, as one card on the order page. */
@Composable
fun TrackingMapCard(o: Order, rider: RiderLocation?, route: DeliveryRoute?) {
    val context = LocalContext.current
    val restaurant = LatLng(RestaurantInfo.LAT, RestaurantInfo.LNG)
    val home = o.address?.takeIf { o.type == OrderType.DELIVERY && it.lat != null && it.lng != null }?.let { LatLng(it.lat!!, it.lng!!) }
    val onTheWay = o.status == OrderStatus.OUT_FOR_DELIVERY
    val riderPos = rider?.takeIf { onTheWay }?.let { LatLng(it.lat, it.lng) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); now = System.currentTimeMillis() } }

    Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
        DeliveryMap(home, riderPos, route?.takeIf { onTheWay }, Modifier.clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)))
        Column(Modifier.padding(16.dp)) {
            when {
                riderPos != null && home != null -> {
                    val km = route?.let { it.distanceMeters / 1000.0 } ?: Geo.distanceKm(riderPos.latitude, riderPos.longitude, home.latitude, home.longitude)
                    val arrived = Geo.distanceKm(riderPos.latitude, riderPos.longitude, home.latitude, home.longitude) < 0.12
                    val mins = route?.minutesLeft(now) ?: estimateMinutes(km)
                    val stale = now - rider!!.updatedAt > 120_000
                    Text(if (arrived) "Arrived at your location" else "Arriving in $mins min", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!stale) Box(Modifier.size(8.dp).background(VegGreen, CircleShape))
                        if (!stale) Spacer(Modifier.width(6.dp))
                        Text(
                            (if (arrived) "Please collect your order at the door" else "${"%.1f".format(km)} km away") +
                                " · " + (if (stale) "location may be out of date, " else "live, ") + "updated ${ago(now - rider.updatedAt)}",
                            style = MaterialTheme.typography.bodyMedium, color = if (stale) GoldDark else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                onTheWay -> {
                    Text("On the way", style = MaterialTheme.typography.headlineSmall)
                    Text("The live location appears as soon as your delivery partner starts the trip.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                home != null -> {
                    val km = Geo.distanceKm(restaurant.latitude, restaurant.longitude, home.latitude, home.longitude)
                    Text("Your food is being prepared", style = MaterialTheme.typography.titleLarge)
                    Text("${"%.1f".format(km)} km from Parichayam · live tracking starts at pickup", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    Text("Pick up at Parichayam", style = MaterialTheme.typography.titleLarge)
                    Text("Angallu, near MITS College, Madanapalle", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (o.type == OrderType.DELIVERY) {
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Hairline)
                val name = o.riderName
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(GreenTint, CircleShape), contentAlignment = Alignment.Center) {
                        if (name != null) Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = Forest, fontWeight = FontWeight.Bold)
                        else Icon(Icons.Filled.TwoWheeler, null, tint = Forest)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name ?: "Delivery partner", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (name == null) "Will be assigned shortly" else if (onTheWay) "Is delivering your order" else "Will deliver your order",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val phone = o.riderPhone
                    if (name != null && !phone.isNullOrBlank()) OutlinedIconButton(onClick = { context.dial(phone) }, border = androidx.compose.foundation.BorderStroke(1.dp, Hairline)) {
                        Icon(Icons.Filled.Call, "Call delivery partner", tint = Forest)
                    }
                }
            }
        }
    }
}

@Composable
fun Pin(icon: ImageVector, color: Color, iconTint: Color = Color.White, size: Dp = 36.dp) {
    Box(
        Modifier.size(size).shadow(4.dp, CircleShape).background(color, CircleShape).border(2.5.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(size * 0.55f)) }
}
