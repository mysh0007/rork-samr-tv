package com.mysh.turkish

import android.app.Application
import com.mysh.turkish.data.ContentRepository
import com.mysh.turkish.data.DeviceIdentityProvider
import com.mysh.turkish.data.Reporter
import com.mysh.turkish.data.GateRepository
import com.mysh.turkish.data.LocalStore
import com.mysh.turkish.data.TvImageLoader

class SamrApp : Application() {

    lateinit var gate: GateRepository
        private set
    lateinit var content: ContentRepository
        private set
    lateinit var store: LocalStore
        private set

    override fun onCreate() {
        super.onCreate()
        Reporter.init(DeviceIdentityProvider.fingerprint(this))
        TvImageLoader.init(this)
        gate = GateRepository(this)
        content = ContentRepository(this)
        store = LocalStore(this)
    }
}
