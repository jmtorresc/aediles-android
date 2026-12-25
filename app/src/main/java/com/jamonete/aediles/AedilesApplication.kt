package com.jamonete.aediles

import android.app.Application
import com.jamonete.aediles.data.Notifier

class AedilesApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        graph = AppGraph(this)
        graph.start()
    }
}
