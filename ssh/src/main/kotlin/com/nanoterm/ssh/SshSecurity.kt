package com.nanoterm.ssh

import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

object SshSecurity {
    @Volatile private var installed = false

    /**
     * Android ships a stripped-down provider named "BC" that lacks algorithms sshj needs
     * (e.g. X25519, Ed25519). Replace it with the full BouncyCastle provider. Idempotent.
     */
    @Synchronized fun install() {
        if (installed) return
        val existing = Security.getProvider(BouncyCastleProvider.PROVIDER_NAME)
        if (existing == null || existing.javaClass != BouncyCastleProvider::class.java) {
            Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
            Security.insertProviderAt(BouncyCastleProvider(), 1)
        }
        installed = true
    }
}
