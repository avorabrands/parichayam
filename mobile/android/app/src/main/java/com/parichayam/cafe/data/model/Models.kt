package com.parichayam.cafe.data.model

import kotlinx.serialization.Serializable

/** Menu groups exactly as on the Parichayam website. */
enum class FoodGroup(val code: String, val label: String, val veg: Boolean) {
    /** Meal deals: one menu item at a set price, e.g. biryani + starter + drink. Shown first. */
    COMBO("cb", "Combos & Meal Deals", false),
    NV_BIRYANI("nvb", "Non-Veg Biryani", false),
    VEG_BIRYANI("vb", "Veg Biryani", true),
    /** One snack-combo deal; the admin edits what is in it and its price like any dish. */
    SNACKS_COMBO("sc", "Snacks Combo", true),
    NV_STARTERS("st", "Non-Veg Starters", false),
    VEG_STARTERS("vst", "Veg Starters", true),
    NV_NOODLES("nvn", "Non-Veg Noodles", false),
    VEG_NOODLES("vn", "Veg Noodles", true),
    FAST_FOOD("ff", "Fast Food", false),
    FRIED_RICE("fr", "Fried Rice", false),
    SOUPS("sp", "Soups", true),
    REG_SHAKES("rm", "Regular Milkshakes", true),
    DOUBLE_SHAKES("dm", "Double Milkshakes", true),
    DESSERTS("ds", "Desserts", true),
    BEVERAGES("bv", "Beverages", true);

    companion object {
        fun from(code: String?): FoodGroup? = entries.firstOrNull { it.code == code }
    }
}

/** Diet filters plus one filter per menu category (same order as [FoodGroup]). */
enum class MenuFilter(val label: String, val group: FoodGroup? = null) {
    ALL("All Items"), VEG("Pure Veg"), NON_VEG("Non-Veg"),
    COMBOS("Combos", FoodGroup.COMBO),
    NV_BIRYANI("Non-Veg Biryani", FoodGroup.NV_BIRYANI), VEG_BIRYANI("Veg Biryani", FoodGroup.VEG_BIRYANI),
    SNACKS_COMBO("Snacks Combo", FoodGroup.SNACKS_COMBO),
    NV_STARTERS("Non-Veg Starters", FoodGroup.NV_STARTERS), VEG_STARTERS("Veg Starters", FoodGroup.VEG_STARTERS),
    NV_NOODLES("Non-Veg Noodles", FoodGroup.NV_NOODLES), VEG_NOODLES("Veg Noodles", FoodGroup.VEG_NOODLES),
    FAST_FOOD("Fast Food", FoodGroup.FAST_FOOD),
    FRIED_RICE("Fried Rice", FoodGroup.FRIED_RICE), SOUPS("Soups", FoodGroup.SOUPS),
    REG_SHAKES("Regular Milkshakes", FoodGroup.REG_SHAKES), DOUBLE_SHAKES("Double Milkshakes", FoodGroup.DOUBLE_SHAKES),
    DESSERTS("Desserts", FoodGroup.DESSERTS), BEVERAGES("Beverages", FoodGroup.BEVERAGES);

    fun matches(item: MenuItem): Boolean = when (this) {
        ALL -> true
        VEG -> item.veg
        NON_VEG -> !item.veg
        else -> item.group == group?.code
    }

    companion object {
        /** Category filters only, in menu order. */
        val categories get() = entries.filter { it.group != null }
        fun of(g: FoodGroup) = entries.first { it.group == g }
    }
}

enum class MenuSort(val label: String) { RECOMMENDED("Recommended"), PRICE_LOW("Price: low to high"), PRICE_HIGH("Price: high to low"), NAME("Name A–Z") }

enum class PriceBand(val label: String, val min: Int, val max: Int) {
    ANY("Any price", 0, Int.MAX_VALUE), UNDER_100("Under ₹100", 0, 99), FROM_100_TO_150("₹100 – ₹150", 100, 150), ABOVE_150("Above ₹150", 151, Int.MAX_VALUE);
    fun matches(price: Int) = price in min..max
}

/** Extra menu filters from the Filters sheet (on top of the category chip and sort). */
data class MenuExtras(val bestseller: Boolean = false, val price: PriceBand = PriceBand.ANY, val inStockOnly: Boolean = false) {
    val count: Int get() = listOf(bestseller, price != PriceBand.ANY, inStockOnly).count { it }
    fun matches(item: MenuItem) = (!bestseller || item.popular || item.chefFavourite) && price.matches(item.price) && (!inStockOnly || item.available)
}

data class MenuItem(
    val id: String,
    val name: String,
    val price: Int,
    val veg: Boolean,
    val group: String,
    val description: String = "",
    /** Complimentary items / offer text, e.g. "Free 250ml Coke + Water Bottle". */
    val offer: String = "",
    val popular: Boolean = false,
    val chefFavourite: Boolean = false,
    val available: Boolean = true,
    val imageUrl: String? = null,
    val sortOrder: Int = 0,
) {
    val groupLabel: String get() = FoodGroup.from(group)?.label ?: if (veg) "Veg" else "Non-Veg"
    /** Admin-uploaded photo wins; otherwise the photo bundled from the website. */
    val image: String get() = imageUrl?.takeIf { it.isNotBlank() } ?: "file:///android_asset/menu/$id.jpg"
}

enum class OrderType(val label: String) { DELIVERY("Delivery"), TAKEAWAY("Takeaway") }
enum class PaymentMethod(val label: String) { ONLINE("Pay online"), COD("Pay at delivery / pickup") }

@Serializable
data class CartLine(val itemId: String, val qty: Int, val note: String = "")

@Serializable
data class StoredCart(
    val lines: List<CartLine> = emptyList(),
    val instructions: String = "",
    val coupon: String = "",
    val orderType: String = OrderType.DELIVERY.name,
) {
    val count: Int get() = lines.sumOf { it.qty }
    val type: OrderType get() = runCatching { OrderType.valueOf(orderType) }.getOrDefault(OrderType.DELIVERY)
}

enum class OrderStatus {
    AWAITING_PAYMENT, PLACED, CONFIRMED, PREPARING, READY, OUT_FOR_DELIVERY, COMPLETED, CANCELLED;

    fun label(type: OrderType): String = when (this) {
        AWAITING_PAYMENT -> "Awaiting payment"
        PLACED -> "Order placed"
        CONFIRMED -> "Order confirmed"
        PREPARING -> "Preparing your food"
        READY -> "Ready for pickup"
        OUT_FOR_DELIVERY -> "Out for delivery"
        COMPLETED -> if (type == OrderType.DELIVERY) "Delivered" else "Picked up"
        CANCELLED -> "Cancelled"
    }

    val isActive: Boolean get() = this in listOf(PLACED, CONFIRMED, PREPARING, READY, OUT_FOR_DELIVERY)

    companion object {
        fun from(s: String?) = entries.firstOrNull { it.name == s } ?: PLACED
        fun steps(type: OrderType) = if (type == OrderType.DELIVERY)
            listOf(PLACED, CONFIRMED, PREPARING, OUT_FOR_DELIVERY, COMPLETED)
        else listOf(PLACED, CONFIRMED, PREPARING, READY, COMPLETED)

        /** Next status staff can move an order to (mirrors the server rules). */
        fun next(current: OrderStatus, type: OrderType): OrderStatus? = when (current) {
            PLACED -> CONFIRMED
            CONFIRMED -> PREPARING
            PREPARING -> if (type == OrderType.DELIVERY) OUT_FOR_DELIVERY else READY
            READY, OUT_FOR_DELIVERY -> COMPLETED
            else -> null
        }
    }
}

enum class PaymentStatus(val label: String) {
    PENDING("Payment pending"), PAID("Paid"), FAILED("Payment failed"), COD("Pay on delivery/pickup"),
    REFUND_PENDING("Refund in progress"), REFUNDED("Refunded");
    companion object { fun from(s: String?) = entries.firstOrNull { it.name == s } ?: PENDING }
}

data class OrderLine(val itemId: String, val name: String, val price: Int, val qty: Int, val veg: Boolean, val note: String)
data class StatusEvent(val status: OrderStatus, val at: Long, val note: String)

/** The delivery location shown under the greeting on Home; remembered on the phone. */
@kotlinx.serialization.Serializable
data class SavedLocation(
    val title: String,              // e.g. "Angallu" or "Hostel"
    val detail: String = "",        // full address line
    val lat: Double? = null,
    val lng: Double? = null,
    val addressId: String? = null,  // set when picked from saved addresses
)

data class Address(
    val id: String = "",
    val label: String = "Home",
    val name: String = "",
    val phone: String = "",
    val line: String = "",
    val hostel: String = "",
    val landmark: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
) {
    val oneLine: String get() = listOf(line, hostel, landmark).filter { it.isNotBlank() }.joinToString(", ")
    val hasLocation: Boolean get() = lat != null && lng != null
}

data class Order(
    val id: String,
    val number: String,
    val userId: String,
    val lines: List<OrderLine>,
    val subtotal: Int,
    val discount: Int,
    val deliveryFee: Int,
    val total: Int,
    val couponCode: String?,
    val type: OrderType,
    val status: OrderStatus,
    val paymentMethod: PaymentMethod,
    val paymentStatus: PaymentStatus,
    val customerName: String,
    val phone: String,
    val address: Address?,
    val pickupTime: String?,
    /** Takeaway only: 4-digit code the customer can say at the counter instead of their name. */
    val pickupCode: String? = null,
    val instructions: String,
    val etaMinutes: Int,
    val timeline: List<StatusEvent>,
    val cancelReason: String?,
    val createdAt: Long,
    val rated: Boolean,
    val riderUid: String? = null,
    val riderName: String? = null,
    val riderPhone: String? = null,
    val cashCollected: Int? = null,
    val completedAt: Long = 0L,
) {
    val itemCount: Int get() = lines.sumOf { it.qty }
    val summary: String get() = lines.joinToString { "${it.name} × ${it.qty}" }
}

data class Quote(
    val subtotal: Int,
    val discount: Int,
    val deliveryFee: Int,
    val total: Int,
    val couponApplied: String?,
    val couponMessage: String?,
    val deliveryAvailable: Boolean,
    val deliveryMessage: String?,
    val distanceKm: Double?,
    val unavailable: List<String>,
    val minOrderShortfall: Int,
    val etaMinutes: Int,
    /** True when computed on the phone only (backend not reachable / not configured). */
    val localOnly: Boolean = false,
)

data class PlacedOrder(val orderId: String, val number: String, val total: Int, val payment: OnlinePayment?)
data class OnlinePayment(val keyId: String, val razorpayOrderId: String, val amountPaise: Long)

data class DeliverySettings(
    val deliveryEnabled: Boolean = true,
    val takeawayEnabled: Boolean = true,
    val codEnabled: Boolean = true,
    val onlinePaymentEnabled: Boolean = true,
    val restaurantLat: Double = RestaurantInfo.LAT,
    val restaurantLng: Double = RestaurantInfo.LNG,
    val maxRadiusKm: Double = 4.0,
    val freeRadiusKm: Double = 4.0,
    val chargeBeyondFree: Int = 0,
    val minOrderValue: Int = 0,
    val prepMinutes: Int = 25,
    val deliveryMinutes: Int = 20,
    val openTime: String = "11:00",
    val closeTime: String = "23:00",
)

data class Banner(val title: String, val subtitle: String, val image: String, val action: String = "")

data class UserProfile(val uid: String, val name: String, val phone: String, val email: String, val role: String?, val createdAt: Long, val photoUrl: String = "", val mobile: String = "") {
    /** Number to contact the customer on: the verified login number, or the one a Google user typed in. */
    val contactPhone: String get() = phone.ifBlank { mobile }
}

enum class BookingType(val label: String, val maxGuests: Int) {
    TABLE("Table reservation", 50),
    BIRTHDAY("Birthday celebration", 50),
    FAMILY("Family function", 50),
    COLLEGE("College gathering", 50),
    PARTY_HALL("Private party hall", 50),
    CATERING("Outdoor catering", 1000);
    companion object { fun from(s: String?) = entries.firstOrNull { it.name == s } ?: TABLE }
}

enum class BookingStatus(val label: String) { PENDING("Waiting for confirmation"), CONFIRMED("Confirmed"), REJECTED("Not available"), CANCELLED("Cancelled");
    companion object { fun from(s: String?) = entries.firstOrNull { it.name == s } ?: PENDING } }

data class Reservation(
    val id: String,
    val type: BookingType,
    val date: String,
    val time: String,
    val guests: Int,
    val name: String,
    val phone: String,
    val notes: String,
    val status: BookingStatus,
    val adminNote: String,
    val userId: String,
    val createdAt: Long,
)

enum class CouponType { PERCENT, FLAT }
data class Coupon(
    val code: String,
    val type: CouponType,
    val value: Int,
    val minOrder: Int,
    val maxDiscount: Int,
    val expiresAt: Long?,
    val active: Boolean,
    val public: Boolean,
    val description: String,
)

data class AppNotification(val id: String, val title: String, val body: String, val orderId: String?, val createdAt: Long, val read: Boolean)

data class SalesReport(
    val orders: Int,
    val revenue: Int,
    val averageOrder: Int,
    val cancelled: Int,
    val onlineRevenue: Int,
    val codRevenue: Int,
    val deliveryOrders: Int,
    val takeawayOrders: Int,
    val bestSellers: List<Pair<String, Int>>,
    val cancelReasons: List<Pair<String, Int>>,
    val daily: List<Pair<String, Int>>,
)

/** Facts published on the Parichayam website (index.html). */
object RestaurantInfo {
    const val NAME = "Parichayam Restaurant"
    const val TAGLINE = "Good food • Good mood • Authentic dum biryani"
    const val ABOUT_1 = "Our biryani is cooked dum-style with aged basmati rice and hand-ground spices, sealed and slow-cooked so every grain carries the aroma of Hyderabad."
    const val ABOUT_2 = "Dine in our open garden with family and friends, or have it delivered straight to your hostel."
    const val INTRO = "A perfect blend of tradition, taste and togetherness. Experience authentic Hyderabadi flavours, generous portions, and heartfelt hospitality in Angallu."
    const val ADDRESS = "Angallu, Near MITS College, Madanapalle, Andhra Pradesh"
    const val PHONE_1 = "9347209229"
    const val PHONE_2 = "6281665773"
    const val WHATSAPP = "919347209229"
    const val PROPRIETOR = "Macha Kiran Kumar Naidu"
    const val HOURS = "Monday–Sunday, 11:00 AM – 11:00 PM (Lunch & Dinner)"
    const val DELIVERY_NOTE = "Free delivery anywhere in Angallu — homes, hostels, PGs and the MITS campus."
    const val PARTY_HALL = "Private party hall for up to 50 guests"
    const val CATERING = "College & family outdoor catering available"
    const val LAT = 13.6318002
    const val LNG = 78.4823367
    const val MAPS_URL = "https://www.google.com/maps?q=13.6318002,78.4823367"
}
