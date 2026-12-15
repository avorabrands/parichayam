@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.parichayam.cafe.ui.screens

import com.parichayam.cafe.ui.theme.AppTheme
import com.parichayam.cafe.ui.theme.LocalThemeController
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import android.Manifest
import android.annotation.SuppressLint
import android.widget.Toast
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.rememberCameraPositionState
import com.parichayam.cafe.BuildConfig
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.repo.SessionUser
import com.parichayam.cafe.ui.ProfileViewModel
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun ProfileScreen(
    user: SessionUser?,
    profile: UserProfile?,
    onLogin: () -> Unit,
    onEditProfile: () -> Unit,
    onNavigate: (String) -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: suspend () -> String?,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(bottom = contentPadding.calculateBottomPadding())) {
        Box(Modifier.fillMaxWidth().background(CardColor).statusBarsPadding().padding(horizontal = 16.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(profile, 60.dp, Modifier.clip(RoundedCornerShape(50)).clickableNoRipple { if (user != null) onEditProfile() })
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    if (user == null) {
                        Text("Hello, guest", style = MaterialTheme.typography.headlineSmall)
                        Text("Log in to order and track", style = MaterialTheme.typography.bodySmall, color = Muted)
                    } else {
                        Text(profile?.name?.ifBlank { null } ?: "Your profile", style = MaterialTheme.typography.headlineSmall)
                        val shownPhone = user.phone?.ifBlank { null } ?: profile?.mobile?.ifBlank { null }?.let { "+91 $it" }
                        Text(shownPhone ?: "Add your mobile number", style = MaterialTheme.typography.bodyMedium,
                            color = if (shownPhone == null) MaterialTheme.colorScheme.error else Muted)
                        profile?.email?.ifBlank { null }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
                    }
                }
                if (user == null) GoldButton("Log in", onLogin) else IconButton(onClick = onEditProfile) { Icon(Icons.Outlined.Edit, "Edit profile", tint = Forest) }
            }
        }
        if (user?.isStaff == true) {
            Card(onClick = { onNavigate("admin") }, colors = CardDefaults.cardColors(containerColor = GreenTint, contentColor = Forest), modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Dashboard, null); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Restaurant dashboard", style = MaterialTheme.typography.titleMedium)
                        Text(if (user.isAdmin) "Admin access" else "Staff access", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }
        val section: @Composable (String) -> Unit = { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp)) }
        if (user != null) {
            section("Account")
            ListRow(Icons.Outlined.Person, "My profile", "Photo, name, email and addresses", onEditProfile)
            ListRow(Icons.Outlined.Receipt, "My orders", null, { onNavigate("orders") })
            ListRow(Icons.Outlined.Home, "Saved addresses", null, { onNavigate("addresses") })
            ListRow(Icons.Outlined.FavoriteBorder, "Favourite foods", null, { onNavigate("favourites") })
            ListRow(Icons.Outlined.LocalOffer, "Coupons", null, { onNavigate("coupons") })
            ListRow(Icons.Outlined.Notifications, "Notifications", null, { onNavigate("notifications") })
            NotificationSwitchRow()
            ListRow(Icons.Outlined.EventSeat, "My bookings", null, { onNavigate("my_bookings") })
        }
        section("Theme")
        ThemePicker()
        section("Restaurant")
        ListRow(Icons.Outlined.Celebration, "Book a table or party", RestaurantInfo.PARTY_HALL, { onNavigate("booking") })
        ListRow(Icons.Outlined.Call, "Contact restaurant", "${RestaurantInfo.PHONE_1} · ${RestaurantInfo.PHONE_2}", { context.dial(RestaurantInfo.PHONE_1) })
        ListRow(Icons.Outlined.SupportAgent, "Help & support", "Call, WhatsApp, FAQs", { onNavigate("help") })
        ListRow(Icons.Outlined.Info, "About Parichayam", null, { onNavigate("about") })
        section("Legal")
        ListRow(Icons.Outlined.Policy, "Privacy policy", null, { onNavigate("legal/privacy") })
        ListRow(Icons.Outlined.Description, "Terms & conditions", null, { onNavigate("legal/terms") })
        if (user != null) {
            Spacer(Modifier.height(8.dp))
            ListRow(Icons.AutoMirrored.Outlined.Logout, "Log out", null, { confirmLogout = true })
            ListRow(Icons.Outlined.DeleteForever, "Delete account", "Remove your profile, addresses and notifications", { confirmDelete = true })
        }
        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
    }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false }, title = { Text("Log out?") },
        text = { Text("Your cart stays on this phone.") },
        confirmButton = { TextButton(onClick = { confirmLogout = false; onLogout() }) { Text("Log out") } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancel") } },
    )
    if (confirmDelete || deleting || deleteError != null) AlertDialog(
        onDismissRequest = { if (!deleting) { confirmDelete = false; deleteError = null } },
        title = { Text("Delete your account?") },
        text = {
            Text(deleteError ?: "Your profile, saved addresses and notifications will be deleted and you will be logged out. " +
                "Past order records are kept only as required for accounts and tax, without being linked to a login. This cannot be undone.")
        },
        confirmButton = {
            TextButton(enabled = !deleting, onClick = {
                deleting = true
                scope.launch {
                    val err = onDeleteAccount()
                    deleting = false; confirmDelete = false; deleteError = err
                }
            }) { if (deleting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (deleteError != null) "Try again" else "Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(enabled = !deleting, onClick = { confirmDelete = false; deleteError = null }) { Text("Cancel") } },
    )
}

/** Round profile photo, or the first letter of the name when there is no photo. */
/** Shows whether order alerts can reach this phone and fixes it in one tap (prompt, or Settings once blocked). */
@Composable
private fun NotificationSwitchRow() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.notificationsAllowed()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) allowed = context.notificationsAllowed() }
        lifecycle.addObserver(obs); onDispose { lifecycle.removeObserver(obs) }
    }
    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = context.notificationsAllowed()
        if (!ok) context.openNotificationSettings()
    }
    fun turnOn() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            prompt.launch(Manifest.permission.POST_NOTIFICATIONS)
        else context.openNotificationSettings()
    }
    ListItem(
        headlineContent = { Text("Order alerts on this phone") },
        supportingContent = { Text(if (allowed) "On — you'll get a notification when your order status changes" else "Off — you won't be told when your order is ready or on the way",
            color = if (allowed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error) },
        leadingContent = { Icon(if (allowed) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff, null) },
        trailingContent = { Switch(checked = allowed, onCheckedChange = { if (it) turnOn() else context.openNotificationSettings() }) },
        modifier = Modifier.padding(horizontal = 4.dp),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
fun ProfileAvatar(profile: UserProfile?, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(50), color = GreenTint, modifier = modifier.size(size)) {
        if (!profile?.photoUrl.isNullOrBlank()) FoodImage(profile!!.photoUrl, "Profile photo", Modifier.fillMaxSize())
        else Box(contentAlignment = Alignment.Center) {
            Text(profile?.name?.firstOrNull()?.uppercase() ?: "P", style = when { size > 80.dp -> MaterialTheme.typography.displaySmall; size < 50.dp -> MaterialTheme.typography.titleMedium; else -> MaterialTheme.typography.headlineMedium }, color = Forest)
        }
    }
}

/** "My profile": photo, name, email, phone and saved addresses in one place, with a back arrow. */
@Composable
fun MyProfileScreen(
    profile: UserProfile?,
    phone: String,
    addresses: List<Address>,
    onSave: suspend (name: String, email: String, mobile: String?) -> String?,
    onUploadPhoto: suspend (android.net.Uri) -> String?,
    onRemovePhoto: suspend () -> String?,
    onEditAddress: (String?) -> Unit,
    onBack: () -> Unit,
) {
    var name by remember(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    var email by remember(profile?.email) { mutableStateOf(profile?.email.orEmpty()) }
    // Phone logins have a verified number (locked). Google logins keep a mobile they typed in, which they can change.
    val verifiedPhone = phone.isNotBlank()
    var mobile by remember(profile?.mobile) { mutableStateOf(profile?.mobile.orEmpty()) }
    val mobileOk = verifiedPhone || normalizeIndianMobile(mobile) != null
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var photoMenu by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val emailOk = email.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val changed = name.trim() != profile?.name.orEmpty() || email.trim() != profile?.email.orEmpty() ||
        (!verifiedPhone && normalizeIndianMobile(mobile) != profile?.mobile?.ifBlank { null })
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            uploading = true; error = onUploadPhoto(uri); uploading = false
            if (error == null) message = "Photo updated"
        }
    }
    fun pick() = picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Scaffold(topBar = { BackTopBar("My profile", onBack) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.align(Alignment.CenterHorizontally)) {
                ProfileAvatar(profile, 112.dp, Modifier.clip(RoundedCornerShape(50)).clickableNoRipple { if (!uploading) { if (profile?.photoUrl.isNullOrBlank()) pick() else photoMenu = true } })
                if (uploading) Box(Modifier.size(112.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .35f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = OnBrandFill, strokeWidth = 3.dp)
                }
                Surface(
                    onClick = { if (!uploading) { if (profile?.photoUrl.isNullOrBlank()) pick() else photoMenu = true } },
                    shape = RoundedCornerShape(50), color = BrandFill, contentColor = OnBrandFill, shadowElevation = 3.dp,
                    border = androidx.compose.foundation.BorderStroke(2.dp, CardColor),
                    modifier = Modifier.align(Alignment.BottomEnd).size(36.dp),
                ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PhotoCamera, "Change photo", Modifier.size(18.dp)) } }
                DropdownMenu(photoMenu, { photoMenu = false }) {
                    DropdownMenuItem(text = { Text("Choose new photo") }, leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) }, onClick = { photoMenu = false; pick() })
                    DropdownMenuItem(text = { Text("Remove photo") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = {
                        photoMenu = false
                        scope.launch { uploading = true; error = onRemovePhoto(); uploading = false }
                    })
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(if (profile?.photoUrl.isNullOrBlank()) "Add a photo" else "Change photo", color = Forest, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally).clickableNoRipple { if (!uploading) { if (profile?.photoUrl.isNullOrBlank()) pick() else photoMenu = true } }.padding(6.dp))

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Outlined.Person, null) })
            Spacer(Modifier.height(12.dp))
            if (verifiedPhone) OutlinedTextField(phone, {}, label = { Text("Mobile number") }, singleLine = true, readOnly = true, enabled = false, modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Outlined.Call, null) }, trailingIcon = { Icon(Icons.Outlined.Lock, "Can't be changed", Modifier.size(18.dp)) },
                supportingText = { Text("This is the number you log in with") })
            else OutlinedTextField(mobile, { mobile = it.filter(Char::isDigit).take(10) }, label = { Text("Mobile number *") }, singleLine = true,
                prefix = { Text("+91 ") }, isError = !mobileOk, modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Outlined.Call, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                supportingText = { Text(if (mobileOk) "Required, so the restaurant and delivery partner can call you" else "Enter a valid 10-digit mobile number") })
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(email, { email = it.take(80) }, label = { Text("Email (optional)") }, singleLine = true, isError = !emailOk, modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Outlined.Email, null) },
                supportingText = { Text(if (emailOk) "For order receipts from the payment gateway" else "Enter a valid email or leave it empty") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            error?.let { Spacer(Modifier.height(8.dp)); ErrorBanner(it) }
            message?.let { Spacer(Modifier.height(8.dp)); InfoBanner(it) }
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Save changes", enabled = changed && name.trim().length >= 2 && emailOk && mobileOk, loading = saving, onClick = {
                scope.launch {
                    saving = true; message = null
                    error = onSave(name, email, if (verifiedPhone) null else normalizeIndianMobile(mobile))
                    saving = false; if (error == null) message = "Profile saved"
                }
            })

            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Saved addresses", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { onEditAddress(null) }) { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add new") }
            }
            if (addresses.isEmpty()) {
                OutlinedCard(onClick = { onEditAddress(null) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AddLocationAlt, null, tint = Forest); Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Add your first address", style = MaterialTheme.typography.titleSmall)
                            Text("Hostel, PG, home or work, for faster checkout", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
            } else addresses.forEach { a ->
                Card(onClick = { onEditAddress(a.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(when (a.label.lowercase()) { "home" -> Icons.Outlined.Home; "work" -> Icons.Outlined.Work; else -> Icons.Outlined.LocationOn }, null, tint = Forest)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.titleSmall)
                            Text(a.oneLine, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2)
                            if (!a.hasLocation) Text("Location not set", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Icon(Icons.Outlined.Edit, "Edit address", tint = Muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun AddressesScreen(vm: ProfileViewModel, onBack: () -> Unit, onEdit: (String?) -> Unit) {
    val list by vm.addresses.collectAsState()
    val context = LocalContext.current
    var deleting by remember { mutableStateOf<Address?>(null) }
    Scaffold(topBar = { BackTopBar("Saved addresses", onBack) }, floatingActionButton = {
        ExtendedFloatingActionButton(onClick = { onEdit(null) }, icon = { Icon(Icons.Outlined.AddLocationAlt, null) }, text = { Text("Add address") })
    }) { pad ->
        if (list.isEmpty()) EmptyState(Icons.Outlined.Home, "No saved addresses", "Save your hostel, PG or home for faster checkout.", Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { a ->
                Card(onClick = { onEdit(a.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.LocationOn, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, style = MaterialTheme.typography.titleSmall)
                            Text(a.oneLine, style = MaterialTheme.typography.bodySmall)
                            if (!a.hasLocation) Text("Location not set", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        IconButton(onClick = { deleting = a }) { Icon(Icons.Outlined.Delete, "Delete address") }
                    }
                }
            }
        }
    }
    deleting?.let { a ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this address?") }, text = { Text(a.oneLine) },
            confirmButton = { TextButton(onClick = { vm.deleteAddress(a.id); deleting = null; Toast.makeText(context, "Address deleted", Toast.LENGTH_SHORT).show() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}

@SuppressLint("MissingPermission")
@Composable
fun AddressEditScreen(vm: ProfileViewModel, id: String?, defaultName: String, defaultPhone: String, delivery: DeliverySettings, onBack: () -> Unit) {
    val existing = vm.addresses.collectAsState().value.firstOrNull { it.id == id }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var label by remember { mutableStateOf(existing?.label ?: "Hostel") }
    var name by remember { mutableStateOf(existing?.name ?: defaultName) }
    var phone by remember { mutableStateOf(existing?.phone ?: defaultPhone) }
    var line by remember { mutableStateOf(existing?.line.orEmpty()) }
    var hostel by remember { mutableStateOf(existing?.hostel.orEmpty()) }
    var landmark by remember { mutableStateOf(existing?.landmark.orEmpty()) }
    var lat by remember { mutableStateOf(existing?.lat) }
    var lng by remember { mutableStateOf(existing?.lng) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needsSettings by remember { mutableStateOf(false) }
    val locator = rememberCurrentLocation { r ->
        when (r) {
            is LocateResult.Found -> { lat = r.lat; lng = r.lng; error = null; needsSettings = false }
            is LocateResult.Failed -> { error = r.message; needsSettings = r.needsSettings }
        }
    }
    val locating = locator.busy

    Scaffold(topBar = { BackTopBar(if (existing == null) "Add address" else "Edit address", onBack) }) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Hostel", "PG", "College", "Home", "Other").forEach { l -> FilterChip(label == l, { label = l }, label = { Text(l) }) }
            }
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Receiver's name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text("Receiver's mobile") }, prefix = { Text("+91 ") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(line, { line = it.take(150) }, label = { Text("House / room no., street, area") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            OutlinedTextField(hostel, { hostel = it.take(100) }, label = { Text("Hostel / PG / college name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(landmark, { landmark = it.take(100) }, label = { Text("Landmark (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Delivery location", style = MaterialTheme.typography.titleMedium)
                    Text("Needed to check the distance from the restaurant.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = { error = null; needsSettings = false; locator.request() },
                        modifier = Modifier.fillMaxWidth().height(50.dp), enabled = !locating) {
                        if (locating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.MyLocation, null)
                        Spacer(Modifier.width(8.dp)); Text(if (locating) "Finding your location…" else "Use my current location")
                    }
                    if (needsSettings) TextButton(onClick = { context.openAppSettings() }) { Text("Open settings") }
                    if (BuildConfig.MAPS_ENABLED) {
                        Spacer(Modifier.height(12.dp))
                        Text("Or move the map to place the pin on your building", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        val camera = rememberCameraPositionState {
                            position = CameraPosition.fromLatLngZoom(LatLng(lat ?: delivery.restaurantLat, lng ?: delivery.restaurantLng), 16f)
                        }
                        LaunchedEffect(lat, lng) {
                            val la = lat; val ln = lng
                            if (la != null && ln != null && !camera.isMoving) {
                                val t = camera.position.target
                                if (Geo.distanceKm(t.latitude, t.longitude, la, ln) > 0.02) camera.position = CameraPosition.fromLatLngZoom(LatLng(la, ln), 17f)
                            }
                        }
                        LaunchedEffect(camera.isMoving) {
                            if (!camera.isMoving && camera.cameraMoveStartedReason.value >= 0) { lat = camera.position.target.latitude; lng = camera.position.target.longitude }
                        }
                        Box(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(16.dp))) {
                            GoogleMap(cameraPositionState = camera, uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false), modifier = Modifier.matchParentSize())
                            Icon(Icons.Filled.LocationOn, "Delivery pin", tint = NonVegRed, modifier = Modifier.align(Alignment.Center).offset(y = (-18).dp).size(40.dp))
                        }
                    }
                    val la = lat; val ln = lng
                    if (la != null && ln != null) {
                        val km = Geo.distanceKm(delivery.restaurantLat, delivery.restaurantLng, la, ln)
                        Spacer(Modifier.height(10.dp))
                        Text("About ${"%.1f".format(km)} km from Parichayam (straight line)", style = MaterialTheme.typography.bodyMedium,
                            color = if (km <= delivery.maxRadiusKm) VegGreen else MaterialTheme.colorScheme.error)
                        if (km > delivery.maxRadiusKm) Text("This looks outside our ${trimKm(delivery.maxRadiusKm)} km delivery area. You can still choose takeaway.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            error?.let { ErrorBanner(it) }
            PrimaryButton("Save address", loading = saving,
                enabled = name.trim().length >= 2 && normalizeIndianMobile(phone) != null && line.trim().length >= 5 && lat != null,
                onClick = {
                    scope.launch {
                        saving = true
                        error = vm.saveAddress(Address(id ?: "", label, name.trim(), normalizeIndianMobile(phone)!!, line.trim(), hostel.trim(), landmark.trim(), lat, lng))
                        saving = false
                        if (error == null) onBack()
                    }
                })
            if (lat == null) Text("Set the location to save.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun NotificationsScreen(vm: ProfileViewModel, onBack: () -> Unit, onOpenOrder: (String) -> Unit) {
    val list by vm.notifications.collectAsState()
    LaunchedEffect(list) { vm.markRead(list.filter { !it.read }.map { it.id }) }
    Scaffold(topBar = { BackTopBar("Notifications", onBack) }) { pad ->
        if (list.isEmpty()) EmptyState(Icons.Outlined.Notifications, "No notifications", "Order and booking updates will show here.", Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { n ->
                Card(onClick = { n.orderId?.let(onOpenOrder) }, colors = CardDefaults.cardColors(containerColor = if (n.read) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .5f))) {
                    Column(Modifier.padding(14.dp)) {
                        Text(n.title, style = MaterialTheme.typography.titleSmall)
                        Text(n.body, style = MaterialTheme.typography.bodyMedium)
                        Text(formatDateTime(n.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun CouponsScreen(vm: ProfileViewModel, onBack: () -> Unit, onUse: (String) -> Unit) {
    val list by vm.coupons.collectAsState()
    Scaffold(topBar = { BackTopBar("Coupons", onBack) }) { pad ->
        if (list.isEmpty()) EmptyState(Icons.Outlined.LocalOffer, "No coupons right now", "Offers from Parichayam will appear here. Many dishes already come with free items.", Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.code }) { c ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Pill(c.code, Gold, ForestDark)
                            Spacer(Modifier.height(6.dp))
                            Text(if (c.type == CouponType.PERCENT) "${c.value}% off" + (if (c.maxDiscount > 0) " up to ${rupees(c.maxDiscount)}" else "") else "${rupees(c.value)} off",
                                style = MaterialTheme.typography.titleMedium)
                            if (c.description.isNotBlank()) Text(c.description, style = MaterialTheme.typography.bodySmall)
                            Text(buildString {
                                if (c.minOrder > 0) append("On orders above ${rupees(c.minOrder)}. ")
                                c.expiresAt?.let { append("Valid till ${formatDate(it)}.") }
                            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { onUse(c.code) }) { Text("Use") }
                    }
                }
            }
        }
    }
}

@Composable
fun HelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val faqs = listOf(
        "Where do you deliver?" to RestaurantInfo.DELIVERY_NOTE + " The app checks your address distance before you pay.",
        "What are your timings?" to RestaurantInfo.HOURS,
        "How do I pay?" to "Pay online with UPI (Google Pay, PhonePe and others), cards or net banking, or choose cash where available.",
        "Can I cancel my order?" to "Yes, until the restaurant confirms it. Open the order and tap Cancel. Online payments are refunded to the original method.",
        "My payment was deducted but the order shows unpaid" to "Payments are confirmed with the bank automatically within a few minutes. If it still shows unpaid, call or WhatsApp us with your order number.",
        "Can I book the party hall?" to RestaurantInfo.PARTY_HALL + ". Use Book a table or party in the app and we'll confirm.",
    )
    Scaffold(topBar = { BackTopBar("Help & support", onBack) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { context.dial(RestaurantInfo.PHONE_1) }, modifier = Modifier.weight(1f).height(54.dp)) { Icon(Icons.Outlined.Call, null); Spacer(Modifier.width(6.dp)); Text("Call") }
                OutlinedButton(onClick = { context.whatsapp() }, modifier = Modifier.weight(1f).height(54.dp)) { Icon(Icons.Outlined.Chat, null); Spacer(Modifier.width(6.dp)); Text("WhatsApp") }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Contact", style = MaterialTheme.typography.titleMedium)
                    Text("📍 " + RestaurantInfo.ADDRESS)
                    Text("📞 ${RestaurantInfo.PHONE_1} · ${RestaurantInfo.PHONE_2}")
                    Text("🕚 " + RestaurantInfo.HOURS)
                    TextButton(onClick = { context.openMaps() }, contentPadding = PaddingValues(0.dp)) { Text("Open in Google Maps") }
                }
            }
            Text("Frequently asked", style = MaterialTheme.typography.titleLarge)
            faqs.forEach { (q, a) ->
                var open by remember { mutableStateOf(false) }
                Card(onClick = { open = !open }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(q, style = MaterialTheme.typography.titleSmall)
                        if (open) { Spacer(Modifier.height(6.dp)); Text(a, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit, onBook: () -> Unit) {
    val context = LocalContext.current
    Scaffold(topBar = { BackTopBar("About Parichayam", onBack) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            AboutBrandHeader()
            FoodImage("file:///android_asset/brand/spread.png", "Restaurant spread", Modifier.fillMaxWidth().aspectRatio(4f / 3f))
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("The Taste of Parichayam", style = MaterialTheme.typography.headlineSmall)
                Text(RestaurantInfo.INTRO, style = MaterialTheme.typography.bodyLarge)
                Text(RestaurantInfo.ABOUT_1, style = MaterialTheme.typography.bodyLarge)
                Text(RestaurantInfo.ABOUT_2, style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("📜" to "Authentic recipes", "🌾" to "Premium ingredients", "❤️" to "Made with love").forEach { (e, t) ->
                        Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                            Column(Modifier.padding(12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(e, style = MaterialTheme.typography.headlineSmall); Text(t, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                }
                InfoBanner("✦ ${RestaurantInfo.PARTY_HALL}\n✦ ${RestaurantInfo.CATERING}\n✦ ${RestaurantInfo.DELIVERY_NOTE}")
                Text("Proprietor: ${RestaurantInfo.PROPRIETOR}", style = MaterialTheme.typography.bodyMedium)
                Text(RestaurantInfo.ADDRESS, style = MaterialTheme.typography.bodyMedium)
                Text(RestaurantInfo.HOURS, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onBook, modifier = Modifier.weight(1f).height(50.dp)) { Text("Book a party") }
                    OutlinedButton(onClick = { context.openMaps() }, modifier = Modifier.weight(1f).height(50.dp)) { Text("Directions") }
                }
            }
        }
    }
}

@Composable
fun LegalScreen(doc: String, onBack: () -> Unit) {
    val (title, body) = if (doc == "terms") "Terms & conditions" to LegalText.TERMS else "Privacy policy" to LegalText.PRIVACY
    Scaffold(topBar = { BackTopBar(title, onBack) }) { pad ->
        Text(body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(20.dp))
    }
}

/** White / Green theme choice; saved on this phone and applied straight away. */
@Composable
private fun ThemePicker() {
    val controller = LocalThemeController.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppTheme.entries.forEach { t ->
            val selected = controller.theme == t
            val (page, card, dot) = if (t == AppTheme.GREEN) Triple(BrandForest, androidx.compose.ui.graphics.Color(0xFF174A34), Gold)
                else Triple(androidx.compose.ui.graphics.Color(0xFFF6F7F6), androidx.compose.ui.graphics.Color.White, BrandForest)
            Surface(
                onClick = { controller.set(t) }, shape = RoundedCornerShape(14.dp), color = CardColor,
                border = androidx.compose.foundation.BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Forest else Hairline),
                modifier = Modifier.weight(1f).semantics { this.selected = selected },
            ) {
                Column(Modifier.padding(10.dp)) {
                    // Mini preview of the theme
                    Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(10.dp)).background(page).padding(8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)).background(card))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(4.dp)).background(card))
                                Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(4.dp)).background(card))
                            }
                        }
                        Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(dot))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = { controller.set(t) }, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t.label, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}
