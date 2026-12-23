package com.foldledger.app

import android.app.Application
import com.foldledger.app.core.di.AppContainer

open class FoldLedgerApplication : Application() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            if(::appContainer.isInitialized) appContainer.trimModels()
            com.foldledger.app.core.designsystem.CategoryIconAssetLoader.trimCache(level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        }
    }


    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        appContainer = AppContainer(this)
        com.foldledger.app.widget.WidgetUpdates.observe(this)
    }
}
