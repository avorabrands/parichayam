package com.parichayam.cafe.ui

import android.app.Activity
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.analytics
import com.google.firebase.analytics.logEvent
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.remote.Backend
import com.parichayam.cafe.data.remote.friendly
import com.parichayam.cafe.data.repo.CheckoutRequest
import com.parichayam.cafe.data.repo.PhoneEvent
import com.parichayam.cafe.data.repo.SessionUser
import com.parichayam.cafe.di.AppContainer
import com.parichayam.cafe.payment.PaymentManager
import com.parichayam.cafe.payment.PaymentOutcome
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer") }

private fun analytics(block: FirebaseAnalytics.() -> Unit) {
    if (Backend.ready) runCatching { Firebase.analytics.block() }
}

/** Menu, favourites and cart quantities shared by Home, Explore, Detail and Favourites. */
class MenuViewModel(private val c: AppContainer) : ViewModel() {
    val items = c.menu.items
    val favourites = c.favourites.ids
    val banners = c.settings.banners
    val delivery = c.settings.delivery
    val cart = c.cart.cart
    val quantities: StateFlow<Map<String, Int>> = c.cart.cart.map { cart -> cart.lines.associate { it.itemId to it.qty } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val cartTotal: StateFlow<Int> = combine(c.cart.cart, c.menu.items) { cart, items ->
        cart.lines.sumOf { l -> (items.firstOrNull { it.id == l.itemId }?.price ?: 0) * l.qty }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val recentSearches = c.prefs.searches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val location = c.prefs.location.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun setLocation(l: SavedLocation) { viewModelScope.launch { c.prefs.setLocation(l) } }
    /** Location is looked up once per app launch (the view model lives as long as the app). */
    var autoLocateDone = false
    var notifAsked = false

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(MenuFilter.ALL)
    val sort = MutableStateFlow(MenuSort.RECOMMENDED)

    val extras = MutableStateFlow(MenuExtras())

    fun clearFilters() { query.value = ""; filter.value = MenuFilter.ALL; sort.value = MenuSort.RECOMMENDED; extras.value = MenuExtras() }

    val filtered: StateFlow<List<MenuItem>> = combine(items, query, filter, sort, extras) { list, q, f, s, x ->
        val t = q.trim().lowercase()
        val base = list.filter { f.matches(it) && x.matches(it) && (t.isEmpty() || it.name.lowercase().contains(t) || it.groupLabel.lowercase().contains(t) || it.offer.lowercase().contains(t)) }
        when (s) {
            MenuSort.RECOMMENDED -> base.sortedWith(compareByDescending<MenuItem> { it.available }.thenBy { it.sortOrder })
            MenuSort.PRICE_LOW -> base.sortedBy { it.price }
            MenuSort.PRICE_HIGH -> base.sortedByDescending { it.price }
            MenuSort.NAME -> base.sortedBy { it.name }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Suggestions while typing: matching dish names. */
    val suggestions: StateFlow<List<String>> = combine(items, query) { list, q ->
        val t = q.trim().lowercase()
        if (t.length < 2) emptyList() else list.map { it.name }.filter { it.lowercase().contains(t) && it.lowercase() != t }.take(5)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun item(id: String): MenuItem? = c.menu.byId(id)
    fun add(id: String, qty: Int = 1, note: String? = null) = viewModelScope.launch {
        c.cart.add(id, qty, note)
        analytics { logEvent(FirebaseAnalytics.Event.ADD_TO_CART) { param(FirebaseAnalytics.Param.ITEM_ID, id) } }
    }
    fun setQty(id: String, qty: Int) = viewModelScope.launch { c.cart.setQty(id, qty) }
    fun toggleFavourite(id: String) = viewModelScope.launch { c.favourites.toggle(id) }
    fun setOrderType(t: OrderType) = viewModelScope.launch { c.cart.setOrderType(t) }
    fun saveSearch(q: String) = viewModelScope.launch { c.prefs.addSearch(q) }
}

data class CartLineUi(val line: CartLine, val item: MenuItem?) {
    val lineTotal: Int get() = (item?.price ?: 0) * line.qty
}

sealed interface CheckoutResult {
    data class Done(val orderId: String) : CheckoutResult
    data class PaymentFailed(val orderId: String, val message: String) : CheckoutResult
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class CartViewModel(private val c: AppContainer) : ViewModel() {
    val cart = c.cart.cart
    val delivery = c.settings.delivery
    val lines: StateFlow<List<CartLineUi>> = combine(c.cart.cart, c.menu.items) { cart, items ->
        cart.lines.map { l -> CartLineUi(l, items.firstOrNull { it.id == l.itemId }) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedAddress = MutableStateFlow<Address?>(null)

    private val _quote = MutableStateFlow<Quote?>(null)
    val quote: StateFlow<Quote?> = _quote.asStateFlow()
    private val _quoteLoading = MutableStateFlow(false)
    val quoteLoading = _quoteLoading.asStateFlow()
    private val _quoteError = MutableStateFlow<String?>(null)
    val quoteError = _quoteError.asStateFlow()

    private val _placing = MutableStateFlow(false)
    val placing = _placing.asStateFlow()
    private val _checkoutError = MutableStateFlow<String?>(null)
    val checkoutError = _checkoutError.asStateFlow()

    /** One key per checkout attempt; reused for retries so the server can de-duplicate. */
    private var idempotencyKey = UUID.randomUUID().toString()

    init {
        viewModelScope.launch {
            combine(c.cart.cart, selectedAddress) { cart, addr -> Triple(cart.lines, cart.type to cart.coupon, addr) }
                .distinctUntilChanged()
                .debounce(350)
                .collectLatest { (lines, typeCoupon, addr) -> computeQuote(lines, typeCoupon.first, typeCoupon.second, addr) }
        }
    }

    private suspend fun computeQuote(lines: List<CartLine>, type: OrderType, coupon: String, addr: Address?) {
        if (lines.isEmpty()) { _quote.value = null; _quoteError.value = null; return }
        val local = lines.sumOf { l -> (c.menu.byId(l.itemId)?.price ?: 0) * l.qty }
        if (!Backend.ready) {
            _quote.value = Quote(local, 0, 0, local, null, null, true, null, null, emptyList(), 0, 0, localOnly = true)
            return
        }
        _quoteLoading.value = true
        try {
            _quote.value = c.orders.quote(lines, type, coupon, if (type == OrderType.DELIVERY) addr else null)
            _quoteError.value = null
        } catch (e: Exception) {
            _quote.value = Quote(local, 0, 0, local, null, null, true, null, null, emptyList(), 0, 0, localOnly = true)
            _quoteError.value = e.friendly()
        } finally {
            _quoteLoading.value = false
        }
    }

    fun refreshQuote() = viewModelScope.launch {
        val cart = c.cart.cart.value
        computeQuote(cart.lines, cart.type, cart.coupon, selectedAddress.value)
    }

    fun setQty(id: String, qty: Int) = viewModelScope.launch { c.cart.setQty(id, qty) }
    fun setNote(id: String, note: String) = viewModelScope.launch { c.cart.setNote(id, note) }
    fun setInstructions(t: String) = viewModelScope.launch { c.cart.setInstructions(t) }
    fun applyCoupon(code: String) = viewModelScope.launch { c.cart.setCoupon(code) }
    fun setOrderType(t: OrderType) = viewModelScope.launch { c.cart.setOrderType(t) }
    fun clearError() { _checkoutError.value = null }

    fun reorder(order: Order, onDone: () -> Unit) = viewModelScope.launch {
        val lines = order.lines.filter { c.menu.byId(it.itemId)?.available == true }.map { CartLine(it.itemId, it.qty, it.note) }
        c.cart.replaceLines(lines)
        onDone()
    }

    suspend fun checkout(
        activity: Activity, user: SessionUser, name: String, phone: String, email: String?,
        address: Address?, pickupTime: String?, method: PaymentMethod,
    ): CheckoutResult? {
        val cart = c.cart.cart.value
        if (cart.lines.isEmpty()) return null
        _placing.value = true; _checkoutError.value = null
        try {
            val placed = c.orders.place(CheckoutRequest(
                lines = cart.lines, type = cart.type, couponCode = cart.coupon, instructions = cart.instructions,
                customerName = name.trim(), phone = phone, address = if (cart.type == OrderType.DELIVERY) address else null,
                pickupTime = if (cart.type == OrderType.TAKEAWAY) pickupTime else null, paymentMethod = method,
                idempotencyKey = idempotencyKey,
            ))
            // The order exists on the server now: start a fresh key and empty the cart.
            idempotencyKey = UUID.randomUUID().toString()
            c.cart.clear()
            analytics { logEvent(FirebaseAnalytics.Event.BEGIN_CHECKOUT) { param(FirebaseAnalytics.Param.VALUE, placed.total.toDouble()); param(FirebaseAnalytics.Param.CURRENCY, "INR") } }
            val payment = placed.payment ?: return CheckoutResult.Done(placed.orderId)
            return pay(activity, placed.orderId, placed.number, payment, phone, email)
        } catch (e: Exception) {
            _checkoutError.value = e.friendly()
            return null
        } finally {
            _placing.value = false
        }
    }

    /** Opens Razorpay, then asks the server to verify. Used for first attempt and retries. */
    suspend fun pay(activity: Activity, orderId: String, number: String, payment: OnlinePayment, phone: String, email: String?): CheckoutResult {
        return when (val outcome = PaymentManager.pay(activity, payment, number, phone, email)) {
            is PaymentOutcome.Success -> try {
                c.orders.verifyPayment(orderId, outcome.razorpayOrderId.ifBlank { payment.razorpayOrderId }, outcome.paymentId, outcome.signature)
                analytics { logEvent(FirebaseAnalytics.Event.PURCHASE) { param(FirebaseAnalytics.Param.CURRENCY, "INR"); param(FirebaseAnalytics.Param.VALUE, payment.amountPaise / 100.0) } }
                CheckoutResult.Done(orderId)
            } catch (e: Exception) {
                // The webhook will still confirm a genuine payment; never mark paid on the phone.
                CheckoutResult.PaymentFailed(orderId, "We're confirming your payment with the bank. This can take a minute.")
            }
            is PaymentOutcome.Failure -> {
                c.orders.reportPaymentFailure(orderId, outcome.message)
                CheckoutResult.PaymentFailed(orderId, outcome.message)
            }
        }
    }

    suspend fun retryPayment(activity: Activity, order: Order, email: String?): CheckoutResult? {
        _placing.value = true
        return try {
            val payment = c.orders.retryPayment(order.id) ?: return null
            pay(activity, order.id, order.number, payment, order.phone, email)
        } catch (e: Exception) {
            _checkoutError.value = e.friendly(); null
        } finally { _placing.value = false }
    }
}

data class LoginUi(
    val step: Int = 0, // 0 phone, 1 code
    val phone: String = "",
    val verificationId: String? = null,
    val resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val secondsLeft: Int = 0,
    /** True when the code comes from our own SMS sender and is checked by the backend. */
    val serverOtp: Boolean = false,
    /** Increases with every code we send, so the SMS reader restarts on resend. */
    val sends: Int = 0,
)

class AuthViewModel(private val c: AppContainer) : ViewModel() {
    val user = c.auth.user
    val profile = c.auth.profile
    val profileLoaded = c.auth.profileLoaded
    private val _ui = MutableStateFlow(LoginUi())
    val ui = _ui.asStateFlow()
    private var timer: Job? = null

    val truecallerUsable = com.parichayam.cafe.data.repo.TruecallerLogin.usable

    init {
        viewModelScope.launch {
            com.parichayam.cafe.data.repo.TruecallerLogin.results.collect { r ->
                when (r) {
                    is com.parichayam.cafe.data.repo.TruecallerLogin.Result.Failed -> _ui.update { it.copy(loading = false, error = r.message) }
                    is com.parichayam.cafe.data.repo.TruecallerLogin.Result.Code -> {
                        _ui.update { it.copy(loading = true, error = null) }
                        try { c.auth.truecallerLogin(r.code, r.verifier); _ui.update { it.copy(loading = false) } }
                        catch (e: Exception) { _ui.update { it.copy(loading = false, error = e.friendly()) } }
                    }
                }
            }
        }
    }

    fun reset() { _ui.value = LoginUi() }
    fun editPhone() { _ui.update { it.copy(step = 0, error = null) } }

    fun sendCode(activity: Activity, phone10: String, resend: Boolean = false) {
        _ui.update { it.copy(phone = phone10, loading = true, error = null) }
        viewModelScope.launch {
            val server = try { c.auth.requestServerOtp(phone10) } catch (e: Exception) {
                // An older backend without requestOtp: keep using Firebase phone auth.
                if ((e as? com.google.firebase.functions.FirebaseFunctionsException)?.code == com.google.firebase.functions.FirebaseFunctionsException.Code.NOT_FOUND) false
                else { _ui.update { it.copy(loading = false, error = e.friendly()) }; return@launch }
            }
            if (server) {
                _ui.update { it.copy(step = 1, serverOtp = true, loading = false, sends = it.sends + 1) }; startTimer()
                return@launch
            }
            c.auth.startPhoneVerification(activity, phone10, if (resend) _ui.value.resendToken else null) { ev ->
                when (ev) {
                    is PhoneEvent.CodeSent -> { _ui.update { it.copy(step = 1, serverOtp = false, verificationId = ev.verificationId, resendToken = ev.token, loading = false) }; startTimer() }
                    PhoneEvent.AutoVerified -> _ui.update { it.copy(loading = false) }
                    is PhoneEvent.Failed -> _ui.update { it.copy(loading = false, error = ev.message) }
                }
            }
        }
    }

    private fun startTimer() {
        timer?.cancel()
        timer = viewModelScope.launch {
            for (s in 30 downTo 0) { _ui.update { it.copy(secondsLeft = s) }; delay(1000) }
        }
    }

    fun verify(code: String) = viewModelScope.launch {
        if (_ui.value.loading) return@launch
        if (_ui.value.serverOtp) {
            _ui.update { it.copy(loading = true, error = null) }
            try { c.auth.verifyServerOtp(_ui.value.phone, code.trim()); _ui.update { it.copy(loading = false) } }
            catch (e: Exception) { _ui.update { it.copy(loading = false, error = e.friendly()) } }
            return@launch
        }
        val id = _ui.value.verificationId ?: return@launch
        _ui.update { it.copy(loading = true, error = null) }
        try { c.auth.verifyCode(id, code.trim()); _ui.update { it.copy(loading = false) } }
        catch (e: Exception) {
            android.util.Log.w("PhoneLogin", "verify failed", e)
            val code = (e as? com.google.firebase.auth.FirebaseAuthException)?.errorCode
            val msg = when (code) {
                "ERROR_INVALID_VERIFICATION_CODE" -> "That code didn't match. Use the latest SMS code and try again."
                "ERROR_SESSION_EXPIRED" -> "That code has expired. Tap Resend code to get a new one."
                "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Please wait a few minutes and try again."
                else -> "Couldn't verify the code (${code ?: e.javaClass.simpleName}). Try again."
            }
            _ui.update { it.copy(loading = false, error = msg) }
        }
    }

    fun googleLogin(activity: Activity) = viewModelScope.launch {
        if (_ui.value.loading) return@launch
        _ui.update { it.copy(loading = true, error = null) }
        try {
            val token = com.parichayam.cafe.data.repo.GoogleLogin.idToken(activity)
            if (token != null) c.auth.googleLogin(token)
            _ui.update { it.copy(loading = false) }
        } catch (e: Exception) {
            android.util.Log.w("GoogleLogin", "failed", e)
            _ui.update { it.copy(loading = false, error = (e as? IllegalStateException)?.message ?: e.friendly()) }
        }
    }

    suspend fun saveProfile(name: String, email: String, mobile: String? = null): String? = try { c.auth.saveProfile(name, email, mobile); null } catch (e: Exception) { e.friendly() }
    val needsMobile: Boolean get() = c.auth.needsMobile
    suspend fun uploadPhoto(context: android.content.Context, uri: android.net.Uri): String? = try { c.auth.uploadPhoto(context, uri); null } catch (e: Exception) { e.friendly() }
    suspend fun removePhoto(): String? = try { c.auth.removePhoto(); null } catch (e: Exception) { e.friendly() }
    fun refreshRole() = viewModelScope.launch { c.auth.refreshRole() }
    fun signOut() { c.auth.signOut() }
    suspend fun deleteAccount(): String? = try { c.auth.deleteAccount(); null } catch (e: Exception) { e.friendly() }
}

class OrdersViewModel(private val c: AppContainer) : ViewModel() {
    val orders: StateFlow<List<Order>?> = c.auth.user.flatMapLatest { u ->
        if (u == null) flowOf(emptyList()) else c.orders.myOrders(u.uid).catch { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun order(id: String): Flow<Order?> = c.orders.order(id).catch { emit(null) }

    suspend fun cancel(id: String, reason: String): String? = try { c.orders.cancel(id, reason); null } catch (e: Exception) { e.friendly() }
    suspend fun rate(o: Order, stars: Int, comment: String): String? = try { c.orders.rate(o, stars, comment); null } catch (e: Exception) { e.friendly() }
}

class ProfileViewModel(private val c: AppContainer) : ViewModel() {
    val user = c.auth.user
    val addresses: StateFlow<List<Address>> = c.auth.user.flatMapLatest { u ->
        if (u == null) flowOf(emptyList()) else c.users.addressesFlow(u.uid).catch { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val notifications: StateFlow<List<AppNotification>> = c.auth.user.flatMapLatest { u ->
        if (u == null) flowOf(emptyList()) else c.users.notifications(u.uid).catch { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val coupons = c.users.publicCoupons().catch { emit(emptyList()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun saveAddress(a: Address): String? {
        val u = c.auth.user.value ?: return "Please log in first."
        return try { c.users.saveAddress(u.uid, a); null } catch (e: Exception) { e.friendly() }
    }
    fun deleteAddress(id: String) = viewModelScope.launch { c.auth.user.value?.let { runCatching { c.users.deleteAddress(it.uid, id) } } }
    fun markRead(ids: List<String>) = viewModelScope.launch { c.auth.user.value?.let { runCatching { c.users.markNotificationsRead(it.uid, ids) } } }
}

class BookingViewModel(private val c: AppContainer) : ViewModel() {
    val mine: StateFlow<List<Reservation>> = c.auth.user.flatMapLatest { u ->
        if (u == null) flowOf(emptyList()) else c.bookings.mine(u.uid).catch { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun submit(type: BookingType, date: String, time: String, guests: Int, name: String, phone: String, notes: String): String? {
        val u = c.auth.user.value ?: return "Please log in to book."
        return try { c.bookings.create(u.uid, type, date, time, guests, name, phone, notes); null } catch (e: Exception) { e.friendly() }
    }
    fun cancel(id: String) = viewModelScope.launch { runCatching { c.bookings.cancel(id) } }
}
