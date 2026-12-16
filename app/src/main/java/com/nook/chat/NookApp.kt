package com.nook.chat

import android.app.Application
import com.nook.chat.di.AppContainer

class NookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Start loading the model weights immediately so the engine is warm
        // by the time the user has typed their first message.
        container.prewarmEngineIfModelPresent()
    }
}
