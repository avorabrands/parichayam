package com.parichayam.cafe.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.parichayam.cafe.data.model.CartLine
import com.parichayam.cafe.data.model.OrderType
import com.parichayam.cafe.data.model.StoredCart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import java.io.IOException

private fun DataStore<Preferences>.safeData(): Flow<Preferences> =
    data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

private val json = Json { ignoreUnknownKeys = true }

/** Cart persisted on the device so it survives app restarts. */
class CartRepository(private val store: DataStore<Preferences>, scope: CoroutineScope) {
    private val key = stringPreferencesKey("cart_v1")

    val cart: StateFlow<StoredCart> = store.safeData().map { p ->
        p[key]?.let { runCatching { json.decodeFromString(StoredCart.serializer(), it) }.getOrNull() } ?: StoredCart()
    }.stateIn(scope, SharingStarted.Eagerly, StoredCart())

    private suspend fun update(transform: (StoredCart) -> StoredCart) {
        store.edit { p ->
            val current = p[key]?.let { runCatching { json.decodeFromString(StoredCart.serializer(), it) }.getOrNull() } ?: StoredCart()
            p[key] = json.encodeToString(StoredCart.serializer(), transform(current))
        }
    }

    suspend fun add(itemId: String, qty: Int = 1, note: String? = null) = update { c ->
        val existing = c.lines.firstOrNull { it.itemId == itemId }
        val lines = if (existing == null) c.lines + CartLine(itemId, qty.coerceIn(1, 50), note.orEmpty())
        else c.lines.map { if (it.itemId == itemId) it.copy(qty = (it.qty + qty).coerceIn(1, 50), note = note ?: it.note) else it }
        c.copy(lines = lines)
    }

    suspend fun setQty(itemId: String, qty: Int) = update { c ->
        c.copy(lines = if (qty <= 0) c.lines.filterNot { it.itemId == itemId }
        else c.lines.map { if (it.itemId == itemId) it.copy(qty = qty.coerceAtMost(50)) else it })
    }

    suspend fun setNote(itemId: String, note: String) = update { c ->
        c.copy(lines = c.lines.map { if (it.itemId == itemId) it.copy(note = note.take(200)) else it })
    }

    suspend fun setInstructions(text: String) = update { it.copy(instructions = text.take(300)) }
    suspend fun setCoupon(code: String) = update { it.copy(coupon = code.trim().uppercase().take(20)) }
    suspend fun setOrderType(type: OrderType) = update { it.copy(orderType = type.name) }
    suspend fun replaceLines(lines: List<CartLine>) = update { it.copy(lines = lines) }
    suspend fun clear() = update { StoredCart(orderType = it.orderType) }
}

/** Favourite dishes kept on the device. */
class FavouritesRepository(private val store: DataStore<Preferences>, scope: CoroutineScope) {
    private val key = stringSetPreferencesKey("favourites")
    val ids: StateFlow<Set<String>> = store.safeData().map { it[key] ?: emptySet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    suspend fun toggle(id: String) {
        store.edit { p -> val cur = p[key] ?: emptySet(); p[key] = if (id in cur) cur - id else cur + id }
    }
}

class PrefsRepository(private val store: DataStore<Preferences>) {
    private val onboarding = booleanPreferencesKey("onboarding_done")
    private val recentSearches = stringPreferencesKey("recent_searches")
    private val themeKey = stringPreferencesKey("theme")
    private val locationKey = stringPreferencesKey("home_location")

    /** Last delivery location the customer used (current location or a saved address). */
    val location: Flow<com.parichayam.cafe.data.model.SavedLocation?> = store.safeData().map { p ->
        p[locationKey]?.let { runCatching { json.decodeFromString(com.parichayam.cafe.data.model.SavedLocation.serializer(), it) }.getOrNull() }
    }
    suspend fun setLocation(l: com.parichayam.cafe.data.model.SavedLocation) =
        store.edit { it[locationKey] = json.encodeToString(com.parichayam.cafe.data.model.SavedLocation.serializer(), l) }

    /** "WHITE" or "GREEN" (see ui.theme.AppTheme). */
    val theme: Flow<String> = store.safeData().map { it[themeKey] ?: "WHITE" }
    suspend fun setTheme(name: String) = store.edit { it[themeKey] = name }

    val onboardingDone: Flow<Boolean> = store.safeData().map { it[onboarding] == true }
    val searches: Flow<List<String>> = store.safeData().map { p -> p[recentSearches]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList() }

    suspend fun setOnboardingDone() = store.edit { it[onboarding] = true }
    suspend fun addSearch(q: String) {
        val t = q.trim(); if (t.length < 2) return
        store.edit { p ->
            val list = (listOf(t) + (p[recentSearches]?.split("\n") ?: emptyList())).filter { it.isNotBlank() }.distinct().take(6)
            p[recentSearches] = list.joinToString("\n")
        }
    }
}
