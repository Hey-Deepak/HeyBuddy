package com.heybuddy.phone

import android.app.Application
import com.heybuddy.phone.di.androidModule
import com.heybuddy.phone.di.initKoin
import com.heybuddy.phone.platform.AndroidAnalytics

class PhoneApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        initKoin(androidModule(this, AndroidAnalytics.start(this)))
    }
}
