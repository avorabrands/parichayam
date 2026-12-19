package com.parichayam.cafe.ui.admin

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.remote.friendly
import com.parichayam.cafe.data.repo.Customer
import com.parichayam.cafe.di.AppContainer
import kotlinx.coroutines.flow.*
import java.util.Calendar

data class DashboardStats(
    val todayOrders: Int = 0, val pending: Int = 0, val inProgress: Int = 0, val completedToday: Int = 0,
    val cancelledToday: Int = 0, val todayRevenue: Int = 0, val monthRevenue: Int = 0,
    val popular: List<Pair<String, Int>> = emptyList(),
)

private fun startOfToday() = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
private fun startOfMonth() = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

/** Revenue counts orders that weren't cancelled and are either paid online or completed (cash collected). */
fun Order.countsAsRevenue() = status != OrderStatus.CANCELLED && status != OrderStatus.AWAITING_PAYMENT &&
    (paymentStatus == PaymentStatus.PAID || status == OrderStatus.COMPLETED)

class AdminViewModel(private val c: AppContainer) : ViewModel() {
    val user = c.auth.user
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    fun clearError() { _error.value = null }

    /** Live orders (excluding unpaid online orders, which aren't sent to the kitchen). */
    val orders: StateFlow<List<Order>?> = c.admin.recentOrders()
        .map { list -> list.filter { it.status != OrderStatus.AWAITING_PAYMENT } }
        .catch { _error.value = it.friendly(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val stats: StateFlow<DashboardStats> = orders.map { list ->
        val all = list ?: emptyList()
        val today = startOfToday(); val month = startOfMonth()
        val t = all.filter { it.createdAt >= today }
        val m = all.filter { it.createdAt >= month }
        DashboardStats(
            todayOrders = t.size,
            pending = all.count { it.status == OrderStatus.PLACED },
            inProgress = all.count { it.status in listOf(OrderStatus.CONFIRMED, OrderStatus.PREPARING, OrderStatus.READY, OrderStatus.OUT_FOR_DELIVERY) },
            completedToday = t.count { it.status == OrderStatus.COMPLETED },
            cancelledToday = t.count { it.status == OrderStatus.CANCELLED },
            todayRevenue = t.filter { it.countsAsRevenue() }.sumOf { it.total },
            monthRevenue = m.filter { it.countsAsRevenue() }.sumOf { it.total },
            popular = m.filter { it.status != OrderStatus.CANCELLED }.flatMap { it.lines }.groupBy { it.name }
                .mapValues { (_, v) -> v.sumOf { it.qty } }.toList().sortedByDescending { it.second }.take(5),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardStats())

    private val _busy = MutableStateFlow<String?>(null)
    /** Id of the order/item currently being updated. */
    val busy = _busy.asStateFlow()

    private suspend fun run(id: String, block: suspend () -> Unit): Boolean {
        _busy.value = id
        return try { block(); true } catch (e: Exception) { _error.value = e.friendly(); false } finally { _busy.value = null }
    }

    suspend fun setStatus(o: Order, s: OrderStatus, note: String = "") = run(o.id) { c.admin.setStatus(o.id, s, note) }
    suspend fun cancel(o: Order, reason: String) = run(o.id) { c.admin.cancel(o.id, reason, refund = o.paymentStatus == PaymentStatus.PAID) }

    // Menu
    val menu = c.menu.items
    suspend fun saveItem(item: MenuItem, isNew: Boolean) = run(item.id) { c.admin.saveMenuItem(item, isNew) }
    suspend fun setAvailable(id: String, v: Boolean) = run(id) { c.admin.setAvailable(id, v) }
    suspend fun deleteItem(id: String) = run(id) { c.admin.deleteMenuItem(id) }
    suspend fun uploadPhoto(id: String, uri: Uri): String? {
        _busy.value = "photo"
        return try { c.admin.uploadPhoto(id, uri) } catch (e: Exception) { _error.value = e.friendly(); null } finally { _busy.value = null }
    }

    // Home banners
    val banners = c.settings.banners
    suspend fun saveBanners(list: List<Banner>) = run("banners") { c.admin.saveBanners(list) }

    // Delivery
    val delivery = c.settings.delivery
    suspend fun saveDelivery(s: DeliverySettings) = run("delivery") { c.admin.saveDelivery(s) }

    // Coupons
    val coupons: StateFlow<List<Coupon>> = c.admin.coupons().catch { _error.value = it.friendly(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    suspend fun saveCoupon(cp: Coupon) = run(cp.code) { c.admin.saveCoupon(cp) }
    suspend fun deleteCoupon(code: String) = run(code) { c.admin.deleteCoupon(code) }

    // Bookings
    val reservations: StateFlow<List<Reservation>?> = c.admin.reservations().catch { _error.value = it.friendly(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    suspend fun setReservation(r: Reservation, s: BookingStatus, note: String) = run(r.id) { c.admin.setReservationStatus(r.id, s, note) }

    // Customers
    val customers: StateFlow<List<Customer>?> = c.admin.customers().catch { _error.value = it.friendly(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val reviews: StateFlow<List<com.parichayam.cafe.data.repo.Review>?> = c.admin.reviews().catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val partners: StateFlow<List<com.parichayam.cafe.data.repo.DeliveryPartner>?> = c.admin.partners().catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val admins: StateFlow<List<com.parichayam.cafe.data.repo.DeliveryPartner>?> = c.admin.admins().catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    suspend fun addAdmin(name: String, phone: String) = run("admin") { c.admin.addAdmin(name, phone) }
    suspend fun removeAdmin(uid: String) = run(uid) { c.admin.removeAdmin(uid) }
    suspend fun addPartner(name: String, phone: String) = run("partner") { c.admin.addPartner(name, phone) }
    suspend fun removePartner(uid: String) = run(uid) { c.admin.removePartner(uid) }
    suspend fun assignRider(o: Order, riderUid: String?) = run(o.id) { c.admin.assignRider(o.id, riderUid) }

    fun customerOrders(uid: String) = c.admin.customerOrders(uid).catch { emit(emptyList()) }

    // Reports
    private val _report = MutableStateFlow<SalesReport?>(null)
    val report = _report.asStateFlow()
    suspend fun loadReport(from: Long, to: Long) {
        _report.value = null
        run("report") { _report.value = c.admin.report(from, to) }
    }
}
