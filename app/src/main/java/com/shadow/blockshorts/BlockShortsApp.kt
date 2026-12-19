package com.shadow.blockshorts

import android.app.Application
import com.shadow.blockshorts.worker.ensureDailySchedule

class BlockShortsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ensureDailySchedule(this, 9, 0)
    }
}
