package com.icansoft.island

import android.app.Application
import com.icansoft.island.di.AppGraph

class IcanIslandApp : Application() {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            CrashLog.record(this, thread, error)
            previous?.uncaughtException(thread, error)
        }
        graph = AppGraph(this)
    }
}
