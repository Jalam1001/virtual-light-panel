package io.github.jalam1001.vlp

import android.app.Application
import io.github.jalam1001.vlp.data.Store

class VlpApp : Application() {
    lateinit var store: Store
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
    }
}
