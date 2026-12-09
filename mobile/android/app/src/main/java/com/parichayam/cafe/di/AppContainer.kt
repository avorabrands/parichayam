package com.parichayam.cafe.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.parichayam.cafe.data.repo.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.dataStore by preferencesDataStore(name = "parichayam")

/** Manual dependency container: one instance of each repository for the whole app. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = context.applicationContext.dataStore

    val menu = MenuRepository()
    val settings = SettingsRepository()
    val cart = CartRepository(store, appScope)
    val favourites = FavouritesRepository(store, appScope)
    val prefs = PrefsRepository(store)
    val auth = AuthRepository(appScope)
    val orders = OrderRepository()
    val users = UserRepository()
    val bookings = BookingRepository()
    val admin = AdminRepository()
    val delivery = DeliveryRepository()
}
