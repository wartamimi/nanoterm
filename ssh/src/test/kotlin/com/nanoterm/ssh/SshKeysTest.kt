package com.nanoterm.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SshKeysTest {
    @Test fun generatedEd25519RoundTrips() {
        val k = SshKeys.generate(SshKeyAlgorithm.ED25519, "me@phone")
        assertTrue(k.privateKeyPem.startsWith("-----BEGIN OPENSSH PRIVATE KEY-----"))
        assertTrue(k.publicKeyLine.startsWith("ssh-ed25519 "))
        assertTrue(k.publicKeyLine.endsWith(" me@phone"))
        val info = SshKeys.inspect(k.privateKeyPem, null)
        assertEquals("ssh-ed25519", info.keyType)
        assertEquals(k.fingerprintSha256, info.fingerprintSha256)
        assertFalse(info.encrypted)
    }

    @Test fun generatedRsaRoundTrips() {
        val k = SshKeys.generate(SshKeyAlgorithm.RSA_4096)
        assertTrue(k.publicKeyLine.startsWith("ssh-rsa "))
        assertEquals(k.fingerprintSha256, SshKeys.inspect(k.privateKeyPem, null).fingerprintSha256)
    }

    @Test(expected = IllegalArgumentException::class)
    fun garbageIsRejected() { SshKeys.inspect("not a key", null) }
}
