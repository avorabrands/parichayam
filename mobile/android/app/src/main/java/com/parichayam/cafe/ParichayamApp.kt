package com.parichayam.cafe

import android.app.Application
import com.parichayam.cafe.data.remote.Backend
import com.parichayam.cafe.di.AppContainer
import com.parichayam.cafe.notifications.NotificationChannels
import com.razorpay.Checkout

class ParichayamApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Backend.init(this)
        container = AppContainer(this)
        NotificationChannels.create(this)
        runCatching { Checkout.preload(applicationContext) }
    }
}
