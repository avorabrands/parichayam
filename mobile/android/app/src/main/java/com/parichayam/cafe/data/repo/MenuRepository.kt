package com.parichayam.cafe.data.repo

import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.parichayam.cafe.data.model.Banner
import com.parichayam.cafe.data.model.DeliverySettings
import com.parichayam.cafe.data.model.MenuItem
import com.parichayam.cafe.data.model.RestaurantInfo
import com.parichayam.cafe.data.remote.Backend
import com.parichayam.cafe.data.remote.toDeliverySettings
import com.parichayam.cafe.data.remote.toMenuItem
import com.parichayam.cafe.data.seed.SeedMenu
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live menu from Firestore (cached offline by Firestore). Until the first snapshot arrives,
 * or if Firebase isn't configured yet, the menu published on the website is shown.
 */
class MenuRepository {
    private val _items = MutableStateFlow(SeedMenu.items)
    val items: StateFlow<List<MenuItem>> = _items.asStateFlow()

    private val _synced = MutableStateFlow(false)
    /** True once the menu has been confirmed with the server at least once. */
    val synced: StateFlow<Boolean> = _synced.asStateFlow()

    private var registration: ListenerRegistration? = null

    init { start() }

    fun start() {
        if (!Backend.ready || registration != null) return
        registration = Backend.db.collection("menu_items").orderBy("sortOrder", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val list = snap.documents.mapNotNull { it.toMenuItem() }
                if (list.isNotEmpty()) _items.value = list
                if (!snap.metadata.isFromCache) _synced.value = true
            }
    }

    fun byId(id: String): MenuItem? = _items.value.firstOrNull { it.id == id }
}

/** Restaurant settings the admin can change without an app update. */
class SettingsRepository {
    private val _delivery = MutableStateFlow(DeliverySettings())
    val delivery: StateFlow<DeliverySettings> = _delivery.asStateFlow()

    private val _banners = MutableStateFlow(DEFAULT_BANNERS)
    val banners: StateFlow<List<Banner>> = _banners.asStateFlow()

    init {
        if (Backend.ready) {
            Backend.db.collection("app_settings").document("delivery").addSnapshotListener { s, _ ->
                if (s != null && s.exists()) _delivery.value = s.toDeliverySettings()
            }
            Backend.db.collection("app_settings").document("home").addSnapshotListener { s, _ ->
                @Suppress("UNCHECKED_CAST")
                val list = (s?.get("banners") as? List<Map<String, Any?>>)?.mapNotNull {
                    val title = it["title"] as? String ?: return@mapNotNull null
                    Banner(title, it["subtitle"] as? String ?: "", it["image"] as? String ?: "file:///android_asset/brand/hero.jpg", it["action"] as? String ?: "")
                }
                _banners.value = if (list.isNullOrEmpty()) DEFAULT_BANNERS else list
            }
        }
    }

    companion object {
        /** Taken from the website's hero, delivery and party-booking sections. */
        val DEFAULT_BANNERS = listOf(
            Banner("Born to Biryani", "Dum cooked to perfection · " + "Free delivery across Angallu", "file:///android_asset/brand/hero.jpg", "menu"),
            Banner("Book a party or table", RestaurantInfo.PARTY_HALL + " · Garden dining", "file:///android_asset/brand/spread.png", "booking"),
        )
    }
}
