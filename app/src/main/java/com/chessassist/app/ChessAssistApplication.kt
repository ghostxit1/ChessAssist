package com.chessassist.app

import android.app.Application
import android.content.Context
import timber.log.Timber

class ChessAssistApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }

    companion object {
        @Volatile
        private var instance: ChessAssistApplication? = null

        fun getContext(): Context =
            instance?.applicationContext
                ?: error("ChessAssistApplication not initialized")
    }
}