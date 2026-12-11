package com.homebase.app

import android.app.Application
import com.homebase.app.data.HomeStore
import com.homebase.app.system.HomeWidget
import com.homebase.app.system.Notify
import com.homebase.app.system.Reminders

class HomeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        HomeStore.init(this)
        HomeStore.onChange { HomeWidget.refresh(it) }
        HomeStore.rollForward()
        Notify.createChannels(this)
        Reminders.scheduleAll(this)
    }
}
