package com.nanoterm.ssh

import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.security.MessageDigest
import java.security.PublicKey
import java.util.Base64

object HostKeys {
    fun wireBytes(key: PublicKey): ByteArray = Buffer.PlainBuffer().putPublicKey(key).compactData

    /** OpenSSH-style fingerprint, e.g. "SHA256:uNiVztksCsDhcc0u9e8BujQXVUpKZIDTMczCvj3tD2s". */
    fun sha256Fingerprint(wire: ByteArray): String =
        "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(wire))

    fun describe(host: String, port: Int, key: PublicKey): PresentedHostKey {
        val wire = wireBytes(key)
        return PresentedHostKey(host, port, KeyType.fromKey(key).toString(), sha256Fingerprint(wire), Base64.getEncoder().encodeToString(wire))
    }
}

/**
 * Strict host key checking, equivalent to OpenSSH StrictHostKeyChecking=ask:
 *  - known and matching: accept;
 *  - known with a different key: reject, record [SshFailure.HostKeyChanged] (never bypassed);
 *  - unknown: ask [prompt]; store the key only if the user accepts.
 */
class StrictHostKeyVerifier(
    private val store: KnownHostStore,
    private val prompt: HostKeyPrompt,
    private val storeHost: String,
) : HostKeyVerifier {

    @Volatile var failure: SshFailure? = null
        private set

    override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
        val presented = HostKeys.describe(storeHost, port, key)
        val known = store.find(storeHost, port)
        if (known.any { it.keyType == presented.keyType && it.publicKeyBase64 == presented.publicKeyBase64 }) return true
        if (known.isNotEmpty()) {
            failure = SshFailure.HostKeyChanged(presented, known)
            return false
        }
        return if (prompt.trustNewHost(presented)) {
            store.add(KnownHostKey(storeHost, port, presented.keyType, presented.publicKeyBase64, presented.fingerprintSha256))
            true
        } else {
            failure = SshFailure.HostKeyRejected(presented)
            false
        }
    }

    /** Prefer the algorithms we already trust, so a server with several host keys presents the known one. */
    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> =
        store.find(storeHost, port).map { it.keyType }.distinct()
}
