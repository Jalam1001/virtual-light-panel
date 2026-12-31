package io.github.jalam1001.vlp

import android.app.Application
import io.github.jalam1001.vlp.data.MeasureStore
import io.github.jalam1001.vlp.data.Store
import io.github.jalam1001.vlp.ui.LuxState

class VlpApp : Application() {
    lateinit var store: Store
        private set
    lateinit var measureStore: MeasureStore
        private set
    /** v0.6.0: the Lux Meter session lives here so a rotation does not end a measurement. */
    val lux: LuxState by lazy { LuxState(this) }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        measureStore = MeasureStore(this)
    }
}
