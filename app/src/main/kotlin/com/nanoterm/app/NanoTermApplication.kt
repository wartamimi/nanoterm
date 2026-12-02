package com.nanoterm.app

import android.app.Application
import com.nanoterm.ssh.SshSecurity

class NanoTermApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Replace Android's reduced "BC" provider so sshj has Ed25519/X25519/ChaCha20 etc.
        SshSecurity.install()
        container = AppContainer(this)
        container.onAppStart()
    }
}
