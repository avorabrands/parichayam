package com.parichayam.cafe.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.parichayam.cafe.data.model.*

private fun Any?.asInt(): Int = (this as? Number)?.toInt() ?: 0
private fun Any?.asDouble(): Double? = (this as? Number)?.toDouble()
private fun Any?.asStr(): String = this as? String ?: ""
private fun Any?.asMillis(): Long = when (this) {
    is Timestamp -> toDate().time
    is Number -> toLong()
    else -> 0L
}

@Suppress("UNCHECKED_CAST")
private fun Any?.asMap(): Map<String, Any?>? = this as? Map<String, Any?>

@Suppress("UNCHECKED_CAST")
private fun Any?.asList(): List<Any?> = this as? List<Any?> ?: emptyList()

fun DocumentSnapshot.toMenuItem(): MenuItem? {
    val name = getString("name") ?: return null
    return MenuItem(
        id = id,
        name = name,
        price = get("price").asInt(),
        veg = getBoolean("veg") ?: true,
        group = getString("group").orEmpty(),
        description = getString("description").orEmpty(),
        offer = getString("offer").orEmpty(),
        popular = getBoolean("popular") == true,
        chefFavourite = getBoolean("chefFavourite") == true,
        available = getBoolean("available") != false,
        imageUrl = getString("imageUrl"),
        sortOrder = get("sortOrder").asInt(),
    )
}

fun MenuItem.toFirestore(): Map<String, Any?> = mapOf(
    "name" to name, "price" to price, "veg" to veg, "group" to group, "description" to description,
    "offer" to offer, "popular" to popular, "chefFavourite" to chefFavourite, "available" to available,
    "imageUrl" to imageUrl, "sortOrder" to sortOrder,
)

fun Map<String, Any?>.toAddress(id: String = this["id"].asStr()): Address = Address(
    id = id,
    label = this["label"].asStr().ifBlank { "Home" },
    name = this["name"].asStr(),
    phone = this["phone"].asStr(),
    line = this["line"].asStr(),
    hostel = this["hostel"].asStr(),
    landmark = this["landmark"].asStr(),
    lat = this["lat"].asDouble(),
    lng = this["lng"].asDouble(),
)

fun Address.toMap(): Map<String, Any?> = mapOf(
    "label" to label, "name" to name, "phone" to phone, "line" to line, "hostel" to hostel,
    "landmark" to landmark, "lat" to lat, "lng" to lng,
)

fun DocumentSnapshot.toOrder(): Order? {
    val d = data ?: return null
    val type = runCatching { OrderType.valueOf(d["type"].asStr()) }.getOrDefault(OrderType.DELIVERY)
    return Order(
        id = id,
        number = d["number"].asStr().ifBlank { id.take(6).uppercase() },
        userId = d["userId"].asStr(),
        lines = d["items"].asList().mapNotNull { it.asMap() }.map {
            OrderLine(it["id"].asStr(), it["name"].asStr(), it["price"].asInt(), it["qty"].asInt(), it["veg"] == true, it["note"].asStr())
        },
        subtotal = d["subtotal"].asInt(),
        discount = d["discount"].asInt(),
        deliveryFee = d["deliveryFee"].asInt(),
        total = d["total"].asInt(),
        couponCode = d["couponCode"] as? String,
        type = type,
        status = OrderStatus.from(d["status"] as? String),
        paymentMethod = if (d["paymentMethod"] == "ONLINE") PaymentMethod.ONLINE else PaymentMethod.COD,
        paymentStatus = PaymentStatus.from(d["paymentStatus"] as? String),
        customerName = d["customerName"].asStr(),
        phone = d["phone"].asStr(),
        address = d["address"].asMap()?.toAddress(""),
        pickupTime = d["pickupTime"] as? String,
        pickupCode = d["pickupCode"] as? String,
        instructions = d["instructions"].asStr(),
        etaMinutes = d["etaMinutes"].asInt(),
        timeline = d["timeline"].asList().mapNotNull { it.asMap() }.map {
            StatusEvent(OrderStatus.from(it["status"] as? String), it["at"].asMillis(), it["note"].asStr())
        },
        cancelReason = d["cancelReason"] as? String,
        createdAt = d["createdAt"].asMillis(),
        rated = d["rated"] == true,
        riderUid = d["riderUid"] as? String,
        riderName = d["riderName"] as? String,
        riderPhone = d["riderPhone"] as? String,
        cashCollected = (d["cashCollected"] as? Number)?.toInt(),
        completedAt = d["completedAt"].asMillis(),
    )
}

fun DocumentSnapshot.toReservation(): Reservation? {
    val d = data ?: return null
    return Reservation(
        id = id,
        type = BookingType.from(d["type"] as? String),
        date = d["date"].asStr(),
        time = d["time"].asStr(),
        guests = d["guests"].asInt(),
        name = d["name"].asStr(),
        phone = d["phone"].asStr(),
        notes = d["notes"].asStr(),
        status = BookingStatus.from(d["status"] as? String),
        adminNote = d["adminNote"].asStr(),
        userId = d["userId"].asStr(),
        createdAt = d["createdAt"].asMillis(),
    )
}

fun DocumentSnapshot.toCoupon(): Coupon? {
    val d = data ?: return null
    return Coupon(
        code = id,
        type = if (d["type"] == "FLAT") CouponType.FLAT else CouponType.PERCENT,
        value = d["value"].asInt(),
        minOrder = d["minOrder"].asInt(),
        maxDiscount = d["maxDiscount"].asInt(),
        expiresAt = (d["expiresAt"] as? Timestamp)?.toDate()?.time,
        active = d["active"] == true,
        public = d["public"] == true,
        description = d["description"].asStr(),
    )
}

fun DocumentSnapshot.toDeliverySettings(): DeliverySettings {
    val def = DeliverySettings()
    val d = data ?: return def
    fun b(k: String, v: Boolean) = d[k] as? Boolean ?: v
    fun i(k: String, v: Int) = (d[k] as? Number)?.toInt() ?: v
    fun db(k: String, v: Double) = (d[k] as? Number)?.toDouble() ?: v
    fun s(k: String, v: String) = d[k] as? String ?: v
    return DeliverySettings(
        deliveryEnabled = b("deliveryEnabled", def.deliveryEnabled),
        takeawayEnabled = b("takeawayEnabled", def.takeawayEnabled),
        codEnabled = b("codEnabled", def.codEnabled),
        onlinePaymentEnabled = b("onlinePaymentEnabled", def.onlinePaymentEnabled),
        restaurantLat = db("restaurantLat", def.restaurantLat),
        restaurantLng = db("restaurantLng", def.restaurantLng),
        maxRadiusKm = db("maxRadiusKm", def.maxRadiusKm),
        freeRadiusKm = db("freeRadiusKm", def.freeRadiusKm),
        chargeBeyondFree = i("chargeBeyondFree", def.chargeBeyondFree),
        minOrderValue = i("minOrderValue", def.minOrderValue),
        prepMinutes = i("prepMinutes", def.prepMinutes),
        deliveryMinutes = i("deliveryMinutes", def.deliveryMinutes),
        openTime = s("openTime", def.openTime),
        closeTime = s("closeTime", def.closeTime),
    )
}

fun DeliverySettings.toMap(): Map<String, Any?> = mapOf(
    "deliveryEnabled" to deliveryEnabled, "takeawayEnabled" to takeawayEnabled, "codEnabled" to codEnabled,
    "onlinePaymentEnabled" to onlinePaymentEnabled, "restaurantLat" to restaurantLat, "restaurantLng" to restaurantLng,
    "maxRadiusKm" to maxRadiusKm, "freeRadiusKm" to freeRadiusKm, "chargeBeyondFree" to chargeBeyondFree,
    "minOrderValue" to minOrderValue, "prepMinutes" to prepMinutes, "deliveryMinutes" to deliveryMinutes,
    "openTime" to openTime, "closeTime" to closeTime,
)

fun Map<String, Any?>.toQuote(): Quote = Quote(
    subtotal = this["subtotal"].asInt(),
    discount = this["discount"].asInt(),
    deliveryFee = this["deliveryFee"].asInt(),
    total = this["total"].asInt(),
    couponApplied = this["couponApplied"] as? String,
    couponMessage = this["couponMessage"] as? String,
    deliveryAvailable = this["deliveryAvailable"] != false,
    deliveryMessage = this["deliveryMessage"] as? String,
    distanceKm = this["distanceKm"].asDouble(),
    unavailable = this["unavailable"].asList().map { it.asStr() },
    minOrderShortfall = this["minOrderShortfall"].asInt(),
    etaMinutes = this["etaMinutes"].asInt(),
)

fun Map<String, Any?>.toPlacedOrder(): PlacedOrder {
    val p = this["payment"].asMap()
    return PlacedOrder(
        orderId = this["orderId"].asStr(),
        number = this["number"].asStr(),
        total = this["total"].asInt(),
        payment = p?.let { OnlinePayment(it["keyId"].asStr(), it["razorpayOrderId"].asStr(), (it["amountPaise"] as? Number)?.toLong() ?: 0L) },
    )
}

fun Map<String, Any?>.toSalesReport(): SalesReport {
    fun pairs(k: String) = this[k].asList().mapNotNull { it.asMap() }.map { it["name"].asStr() to it["value"].asInt() }
    return SalesReport(
        orders = this["orders"].asInt(), revenue = this["revenue"].asInt(), averageOrder = this["averageOrder"].asInt(),
        cancelled = this["cancelled"].asInt(), onlineRevenue = this["onlineRevenue"].asInt(), codRevenue = this["codRevenue"].asInt(),
        deliveryOrders = this["deliveryOrders"].asInt(), takeawayOrders = this["takeawayOrders"].asInt(),
        bestSellers = pairs("bestSellers"), cancelReasons = pairs("cancelReasons"), daily = pairs("daily"),
    )
}
