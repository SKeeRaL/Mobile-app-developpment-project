package com.splittrip.app

import android.app.Application

class SplitTripApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
