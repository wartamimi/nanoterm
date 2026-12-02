package com.nanoterm.ssh

/** Credentials for one connection attempt. Callers should [wipe] after connecting. */
sealed class SshAuth {
    class Password(val password: CharArray) : SshAuth() {
        override fun wipe() = password.fill('\u0000')
    }

    /** [privateKey] is the key file text (OpenSSH, PEM/PKCS#8 or PuTTY). */
    class PrivateKey(val privateKey: String, val passphrase: CharArray?) : SshAuth() {
        override fun wipe() { passphrase?.fill('\u0000') }
    }

    abstract fun wipe()
}

data class SshEndpoint(val host: String, val port: Int = 22, val username: String)

data class SshConnectOptions(
    val connectTimeoutMs: Int = 15_000,
    /** 0 disables keepalive. */
    val keepAliveSeconds: Int = 30,
)

/** A trusted host key, as stored by the app. [publicKeyBase64] is the SSH wire encoding. */
data class KnownHostKey(
    val host: String,
    val port: Int,
    val keyType: String,
    val publicKeyBase64: String,
    val fingerprintSha256: String,
    val addedAtMillis: Long = System.currentTimeMillis(),
)

/** Persistence for trusted host keys (Room in the app, in-memory in tests). */
interface KnownHostStore {
    fun find(host: String, port: Int): List<KnownHostKey>
    fun add(key: KnownHostKey)
}

class InMemoryKnownHostStore : KnownHostStore {
    private val keys = mutableListOf<KnownHostKey>()
    @Synchronized override fun find(host: String, port: Int) = keys.filter { it.host.equals(host, true) && it.port == port }
    @Synchronized override fun add(key: KnownHostKey) { keys += key }
}

/** What the server presented, for display in a trust prompt or a "host key changed" warning. */
data class PresentedHostKey(val host: String, val port: Int, val keyType: String, val fingerprintSha256: String, val publicKeyBase64: String)

/**
 * Asks the user whether to trust a host key the first time a host is seen. Called on an SSH
 * transport thread and allowed to block until the user answers. Never called for a changed key:
 * that is always a hard failure ([SshFailure.HostKeyChanged]).
 */
fun interface HostKeyPrompt {
    fun trustNewHost(key: PresentedHostKey): Boolean
}

/** User-facing classification of connection failures. */
sealed class SshFailure(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class ConnectionRefused(cause: Throwable?) : SshFailure("Connection refused. Is SSH running on that port?", cause)
    class HostUnreachable(cause: Throwable?) : SshFailure("Host unreachable. Check the address and your network.", cause)
    class UnknownHost(host: String, cause: Throwable?) : SshFailure("Could not resolve host '$host'.", cause)
    class TimedOut(cause: Throwable?) : SshFailure("Connection timed out.", cause)
    class NetworkUnavailable(cause: Throwable?) : SshFailure("Network unavailable.", cause)
    class AuthenticationFailed(cause: Throwable?) : SshFailure("Authentication failed. Check the username and credentials.", cause)
    class KeyDecryptionFailed(cause: Throwable?) : SshFailure("Could not read the private key. Is the passphrase correct?", cause)
    class HostKeyRejected(val presented: PresentedHostKey) : SshFailure("Host key for ${presented.host} was not trusted.")
    class HostKeyChanged(val presented: PresentedHostKey, val known: List<KnownHostKey>) :
        SshFailure("WARNING: the host key for ${presented.host}:${presented.port} has CHANGED. This could be a man-in-the-middle attack, or the server was reinstalled. Connection refused.")
    class Disconnected(message: String, cause: Throwable?) : SshFailure(message, cause)
    class Other(message: String, cause: Throwable?) : SshFailure(message, cause)
}
