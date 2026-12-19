package com.parichayam.cafe.ui.navigation

import com.parichayam.cafe.ui.theme.CardColor
import androidx.compose.material3.NavigationBarItemDefaults

import androidx.compose.material3.HorizontalDivider

import androidx.compose.ui.graphics.Color

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.parichayam.cafe.di.AppContainer
import com.parichayam.cafe.data.model.FoodGroup
import com.parichayam.cafe.data.model.MenuFilter
import com.parichayam.cafe.notifications.NotificationChannels
import com.parichayam.cafe.ui.*
import com.parichayam.cafe.ui.admin.*
import com.parichayam.cafe.ui.components.CartBar
import com.parichayam.cafe.ui.screens.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.net.URLEncoder

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("explore", "Explore", Icons.Outlined.Search, Icons.Filled.Search),
    Tab("orders", "Orders", Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong),
    Tab("favourites", "Favourites", Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    Tab("profile", "Profile", Icons.Outlined.Person, Icons.Filled.Person),
)
private val CART_BAR_ROUTES = setOf("home", "explore?focus={focus}", "favourites")

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

fun NavHostController.goTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Entry point of the UI. [pendingIntent] carries notification taps from MainActivity. */
@Composable
fun AppRoot(container: AppContainer, pendingIntent: MutableStateFlow<Intent?>) {
    CompositionLocalProvider(LocalAppContainer provides container) {
        val nav = rememberNavController()
        val menuVm: MenuViewModel = viewModel { MenuViewModel(container) }
        val cartVm: CartViewModel = viewModel { CartViewModel(container) }
        val authVm: AuthViewModel = viewModel { AuthViewModel(container) }
        val ordersVm: OrdersViewModel = viewModel { OrdersViewModel(container) }
        val profileVm: ProfileViewModel = viewModel { ProfileViewModel(container) }
        val bookingVm: BookingViewModel = viewModel { BookingViewModel(container) }
        val user by authVm.user.collectAsState()
        val profile by authVm.profile.collectAsState()
        val orders by ordersVm.orders.collectAsState()
        val cart by menuVm.cart.collectAsState()
        val cartTotal by menuVm.cartTotal.collectAsState()
        val addresses by profileVm.addresses.collectAsState()
        val homeCoupons by profileVm.coupons.collectAsState()
        val delivery by cartVm.delivery.collectAsState()
        val onboardingDone by container.prefs.onboardingDone.collectAsState(initial = null)
        val scope = rememberCoroutineScope()
        // APK installs get no Play Store updates, so the app checks for a newer published version itself.
        com.parichayam.cafe.ui.components.AppUpdatePrompt()

        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        val baseRoute = route?.substringBefore("?")
        val showTabs = TABS.any { it.route == baseRoute }

        // Google logins must add a mobile number (and everyone a name) before using the app.
        LaunchedEffect(user, profile, baseRoute) {
            val p = profile ?: return@LaunchedEffect
            if (user == null || user?.isDelivery == true || baseRoute == "register" || baseRoute == "login") return@LaunchedEffect
            if (p.name.isBlank() || (authVm.needsMobile && p.mobile.isBlank())) nav.navigate("register")
        }

        // Delivery partners get their own dashboard instead of the customer tabs.
        LaunchedEffect(user?.isDelivery, baseRoute) {
            if (user?.isDelivery == true && TABS.any { it.route == baseRoute }) nav.navigate("delivery") { popUpTo(nav.graph.id) { inclusive = true } }
        }

        // Notification taps: open the order (or the admin queue for staff alerts) once past splash.
        val pending by pendingIntent.collectAsState()
        LaunchedEffect(pending, route) {
            val intent = pending ?: return@LaunchedEffect
            if (route == null || route == "splash" || route == "onboarding") return@LaunchedEffect
            val orderId = intent.getStringExtra(NotificationChannels.EXTRA_ORDER_ID)
            val target = intent.getStringExtra(NotificationChannels.EXTRA_TARGET)
            pendingIntent.value = null
            when {
                target == "delivery" && orderId != null -> nav.navigate("delivery/order/$orderId")
                target == "delivery" -> nav.navigate("delivery")
                target?.startsWith("admin") == true && orderId != null -> nav.navigate("admin/order/$orderId")
                target?.startsWith("admin/") == true -> nav.navigate(target)
                target == "admin" -> nav.navigate("admin/orders")
                target == "my_bookings" -> nav.navigate("my_bookings")
                orderId != null -> nav.navigate("track/$orderId")
            }
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (showTabs) Column {
                    HorizontalDivider(color = com.parichayam.cafe.ui.theme.Hairline)
                    NavigationBar(containerColor = CardColor, tonalElevation = 0.dp) {
                    TABS.forEach { t ->
                        val sel = baseRoute == t.route
                        NavigationBarItem(
                            selected = sel,
                            onClick = { if (!sel) nav.goTab(t.route) },
                            icon = { Icon(if (sel) t.selectedIcon else t.icon, null) },
                            label = { Text(t.label, fontWeight = if (sel) androidx.compose.ui.text.font.FontWeight.SemiBold else null) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = com.parichayam.cafe.ui.theme.Forest, selectedTextColor = com.parichayam.cafe.ui.theme.Forest,
                                indicatorColor = com.parichayam.cafe.ui.theme.GreenTint,
                                unselectedIconColor = com.parichayam.cafe.ui.theme.Muted, unselectedTextColor = com.parichayam.cafe.ui.theme.Muted,
                            ),
                        )
                    }
                }
                }
            },
        ) { outer ->
            Box(Modifier.fillMaxSize()) {
                val count = cart.lines.sumOf { it.qty }
                val showCartBar = route in CART_BAR_ROUTES && count > 0
                val tabPadding = PaddingValues(bottom = outer.calculateBottomPadding() + if (showCartBar) 80.dp else 0.dp)
                NavHost(nav, startDestination = "splash", modifier = Modifier.fillMaxSize()) {
                    composable("splash") {
                        SplashScreen(onDone = {
                            val next = if (onboardingDone == false) "onboarding" else "home"
                            nav.navigate(next) { popUpTo("splash") { inclusive = true } }
                        })
                    }
                    composable("onboarding") {
                        OnboardingScreen(onFinish = {
                            scope.launch { container.prefs.setOnboardingDone() }
                            nav.navigate("home") { popUpTo("onboarding") { inclusive = true } }
                        })
                    }
                    composable("login") {
                        LoginScreen(authVm, onBack = { nav.popBackStack() }, onLoggedIn = { needsProfile ->
                            // Only leave once: the login screen can report success twice (sign-in, then the role arriving),
                            // and a second pop would close the delivery dashboard a partner was just sent to.
                            if (nav.currentDestination?.route == "login") {
                                if (needsProfile) nav.navigate("register") { popUpTo("login") { inclusive = true } } else nav.popBackStack()
                            }
                        })
                    }
                    composable("register") { RegisterScreen(authVm, onDone = { nav.popBackStack() }) }

                    // ---- Tabs
                    composable("home") {
                        HomeScreen(
                            vm = menuVm, userName = profile?.name, recentOrders = orders.orEmpty(),
                            onSearch = { nav.goTab("explore"); nav.navigate("explore?focus=true") { launchSingleTop = true } },
                            onOpenItem = { nav.navigate("item/$it") },
                            onCategory = { f -> menuVm.filter.value = f; nav.goTab("explore") },
                            onCart = { nav.navigate("cart") },
                            onBanner = { a -> when {
                                a == "booking" -> nav.navigate("booking")
                                a == "combos" -> { menuVm.filter.value = MenuFilter.COMBOS; nav.goTab("explore") }
                                a.startsWith("cat/") -> { menuVm.filter.value = FoodGroup.from(a.removePrefix("cat/"))?.let { MenuFilter.of(it) } ?: MenuFilter.ALL; nav.goTab("explore") }
                                a.startsWith("item/") -> nav.navigate(a)
                                else -> { menuVm.filter.value = MenuFilter.ALL; nav.goTab("explore") }
                            } },
                            onSeeAll = { nav.goTab("explore") },
                            contentPadding = tabPadding,
                            addresses = if (user != null) addresses else emptyList(),
                            onPickAddress = { a -> cartVm.selectedAddress.value = a },
                            onAddAddress = { if (user == null) nav.navigate("login") else nav.navigate("address") },
                            onTrackOrder = { nav.navigate("track/$it") },
                            onAllOrders = { nav.goTab("orders") },
                            onReorder = { o -> cartVm.reorder(o) { nav.navigate("cart") } },
                            coupons = homeCoupons,
                            onApplyCoupon = { code -> cartVm.applyCoupon(code) },
                        )
                    }
                    composable("explore?focus={focus}", arguments = listOf(navArgument("focus") { type = NavType.BoolType; defaultValue = false })) { e ->
                        ExploreScreen(menuVm, focusSearch = e.arguments?.getBoolean("focus") == true, onOpenItem = { nav.navigate("item/$it") }, contentPadding = tabPadding)
                    }
                    composable("orders") {
                        OrdersScreen(ordersVm, loggedIn = user != null, onLogin = { nav.navigate("login") }, onOpen = { nav.navigate("track/$it") },
                            onReorder = { o -> cartVm.reorder(o) { nav.navigate("cart") } }, onBookings = { nav.navigate("my_bookings") },
                            onBrowse = { nav.goTab("explore") }, contentPadding = tabPadding)
                    }
                    composable("favourites") {
                        FavouritesScreen(menuVm, onOpenItem = { nav.navigate("item/$it") }, onBrowse = { nav.goTab("explore") }, contentPadding = tabPadding)
                    }
                    composable("profile") {
                        ProfileScreen(user, profile, onLogin = { nav.navigate("login") }, onEditProfile = { nav.navigate("my_profile") },
                            onNavigate = { r -> when (r) { "orders", "favourites" -> nav.goTab(r); else -> nav.navigate(r) } },
                            onLogout = { authVm.signOut(); nav.goTab("home") },
                            onDeleteAccount = { authVm.deleteAccount().also { if (it == null) nav.goTab("home") } },
                            contentPadding = tabPadding)
                    }

                    // ---- Ordering
                    composable("item/{id}") { e ->
                        ItemDetailScreen(menuVm, e.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() }, onGoToCart = { nav.navigate("cart") })
                    }
                    composable("cart") {
                        CartScreen(cartVm, onBack = { nav.popBackStack() }, onBrowse = { nav.goTab("explore") }, onCheckout = { nav.navigate("checkout") },
                            onOpenItem = { nav.navigate("item/$it") })
                    }
                    composable("checkout") {
                        CheckoutScreen(cartVm, user, profile, addresses, onBack = { nav.popBackStack() }, onLogin = { nav.navigate("login") },
                            onAddAddress = { nav.navigate("address") },
                            onPlaced = { id, msg ->
                                nav.navigate("track/$id" + (msg?.let { "?msg=${enc(it)}" } ?: "")) { popUpTo("home") }
                            })
                    }
                    composable("track/{id}?msg={msg}", arguments = listOf(navArgument("msg") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                        TrackingScreen(ordersVm, cartVm, e.arguments?.getString("id").orEmpty(), e.arguments?.getString("msg"), profile?.email,
                            onBack = { if (!nav.popBackStack()) nav.goTab("orders") },
                            onReorder = { o -> cartVm.reorder(o) { nav.navigate("cart") } })
                    }

                    // ---- Account
                    composable("my_profile") {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        MyProfileScreen(profile, user?.phone.orEmpty(), addresses,
                            onSave = { n, e, m -> authVm.saveProfile(n, e, m) },
                            onUploadPhoto = { authVm.uploadPhoto(ctx, it) },
                            onRemovePhoto = { authVm.removePhoto() },
                            onEditAddress = { id -> nav.navigate("address" + (id?.let { "?id=$it" } ?: "")) },
                            onBack = { nav.popBackStack() })
                    }
                    composable("addresses") { AddressesScreen(profileVm, onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate("address" + (id?.let { "?id=$it" } ?: "")) }) }
                    composable("address?id={id}", arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                        AddressEditScreen(profileVm, e.arguments?.getString("id"), defaultName = profile?.name.orEmpty(),
                            defaultPhone = (profile?.contactPhone?.ifBlank { null } ?: user?.phone).orEmpty().takeLast(10), delivery = delivery, onBack = { nav.popBackStack() })
                    }
                    composable("notifications") { NotificationsScreen(profileVm, onBack = { nav.popBackStack() }, onOpenOrder = { nav.navigate("track/$it") }) }
                    composable("coupons") { CouponsScreen(profileVm, onBack = { nav.popBackStack() }, onUse = { code -> cartVm.applyCoupon(code); nav.navigate("cart") }) }
                    composable("help") { HelpScreen(onBack = { nav.popBackStack() }) }
                    composable("about") { AboutScreen(onBack = { nav.popBackStack() }, onBook = { nav.navigate("booking") }) }
                    composable("legal/{doc}") { e -> LegalScreen(e.arguments?.getString("doc").orEmpty(), onBack = { nav.popBackStack() }) }
                    composable("booking") {
                        BookingScreen(bookingVm, user, profile, onBack = { nav.popBackStack() }, onLogin = { nav.navigate("login") },
                            onMyBookings = { nav.navigate("my_bookings") { popUpTo("booking") { inclusive = true } } })
                    }
                    composable("my_bookings") { MyBookingsScreen(bookingVm, onBack = { nav.popBackStack() }, onNew = { nav.navigate("booking") }) }

                    // ---- Delivery partners
                    composable("delivery") {
                        val dvm: com.parichayam.cafe.ui.delivery.DeliveryViewModel = viewModel { com.parichayam.cafe.ui.delivery.DeliveryViewModel(container) }
                        com.parichayam.cafe.ui.delivery.DeliveryLocationGate {
                            com.parichayam.cafe.ui.delivery.DeliveryDashboardScreen(dvm, onOpen = { nav.navigate("delivery/order/$it") },
                                onSignedOut = { nav.navigate("home") { popUpTo(nav.graph.id) { inclusive = true } } })
                        }
                    }
                    composable("delivery/order/{id}") { e ->
                        val dvm: com.parichayam.cafe.ui.delivery.DeliveryViewModel = viewModel { com.parichayam.cafe.ui.delivery.DeliveryViewModel(container) }
                        com.parichayam.cafe.ui.delivery.DeliveryLocationGate {
                            com.parichayam.cafe.ui.delivery.DeliveryOrderScreen(dvm, e.arguments?.getString("id").orEmpty(), onBack = {
                                if (!nav.popBackStack()) nav.navigate("delivery") { popUpTo(nav.graph.id) { inclusive = true } }
                            })
                        }
                    }

                    // ---- Staff / admin (server rules enforce roles; the guard only hides screens)
                    adminGraph(nav, container)
                }
                CartBar(
                    visible = showCartBar, count = count, total = cartTotal, onClick = { nav.navigate("cart") },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = outer.calculateBottomPadding()),
                )
            }
        }
    }
}

private fun androidx.navigation.NavGraphBuilder.adminGraph(nav: NavHostController, container: AppContainer) {
    val back: () -> Unit = { nav.popBackStack() }
    @Composable fun vm(): AdminViewModel {
        // Share one AdminViewModel across all admin screens by scoping it to the "admin" entry.
        val parent = remember(nav.currentBackStackEntry) { runCatching { nav.getBackStackEntry("admin") }.getOrNull() }
        return if (parent != null) viewModel(parent) { AdminViewModel(container) } else viewModel { AdminViewModel(container) }
    }
    composable("admin") { val v = vm(); StaffGuard(v, onBack = back) { AdminDashboardScreen(v, onBack = back, onNavigate = { nav.navigate(it) }) } }
    composable("admin/orders") { val v = vm(); StaffGuard(v, onBack = back) { AdminOrdersScreen(v, onBack = back, onOpen = { nav.navigate("admin/order/$it") }) } }
    composable("admin/order/{id}") { e -> val v = vm(); StaffGuard(v, onBack = back) { AdminOrderDetailScreen(v, e.arguments?.getString("id").orEmpty(), onBack = back) } }
    composable("admin/ratings") { val v = vm(); StaffGuard(v, onBack = back) { AdminRatingsScreen(v, onBack = back, onOpenOrder = { nav.navigate("admin/order/$it") }) } }
    composable("admin/bookings") { val v = vm(); StaffGuard(v, onBack = back) { AdminBookingsScreen(v, onBack = back) } }
    composable("admin/banners") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminBannersScreen(v, onBack = back) } }
    composable("admin/menu") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminMenuScreen(v, onBack = back, onEdit = { id -> nav.navigate("admin/item" + (id?.let { "?id=$it" } ?: "")) }) } }
    composable("admin/item?id={id}", arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
        val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminItemEditScreen(v, e.arguments?.getString("id"), onBack = back) }
    }
    composable("admin/admins") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminAdminsScreen(v, onBack = back) } }
    composable("admin/partners") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminPartnersScreen(v, onBack = back) } }
    composable("admin/delivery") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminDeliveryScreen(v, onBack = back) } }
    composable("admin/coupons") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminCouponsScreen(v, onBack = back) } }
    composable("admin/customers") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminCustomersScreen(v, onBack = back, onOpen = { nav.navigate("admin/customer/$it") }) } }
    composable("admin/customer/{uid}") { e -> val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminCustomerScreen(v, e.arguments?.getString("uid").orEmpty(), onBack = back, onOpenOrder = { nav.navigate("admin/order/$it") }) } }
    composable("admin/reports") { val v = vm(); StaffGuard(v, adminOnly = true, onBack = back) { AdminReportsScreen(v, onBack = back) } }
}
