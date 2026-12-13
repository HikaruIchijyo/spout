package com.shadow.spout

import android.app.Application
import com.shadow.spout.worker.ensureDailySchedule

class SpoutApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ensureDailySchedule(this, 9, 0)
    }
}
