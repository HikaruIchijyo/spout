package com.shadow.whalechan

import android.app.Application
import com.shadow.whalechan.worker.ensureDailySchedule

class WhalechanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ensureDailySchedule(this, 9, 0)
    }
}
