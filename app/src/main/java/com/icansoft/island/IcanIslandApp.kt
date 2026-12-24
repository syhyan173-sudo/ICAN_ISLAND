package com.icansoft.island

import android.app.Application
import com.icansoft.island.di.AppGraph

class IcanIslandApp : Application() {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}
