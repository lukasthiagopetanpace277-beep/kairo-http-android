package com.example

import android.app.Application
import com.example.data.cloud.FirebaseRuntime

/**
 * Application entry point performing safe, single-shot Firebase initialization
 * before any Activity or ViewModel touches auth or Firestore services.
 */
class KairoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseRuntime.initialize(this)
    }
}
