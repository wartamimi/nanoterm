package com.nanoterm.ssh

import net.schmizz.keepalive.KeepAliveProvider
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.IOUtils
import net.schmizz.sshj.connection.channel.direct.Parameters
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.transport.TransportException
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.password.PasswordUtils
import java.io.Closeable
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class ExecResult(val exitStatus: Int?, val stdout: String, val stderr: String)

/**
 * An authenticated SSH connection. Thread-safe for opening channels; each [RemoteShell],
 * exec or SFTP client is an independent channel multiplexed over the same transport.
 */
class SshConnection internal constructor(
    val endpoint: SshEndpoint,
    internal val client: SSHClient,
    private val jump: SshConnection?,
) : Closeable {

    val isConnected: Boolean get() = client.isConnected && client.isAuthenticated

    /**
     * Open an interactive shell with a remote PTY. With [command], runs that command on the PTY
     * instead of the login shell (e.g. `tmux new -As name`), exactly like `ssh -t host command`.
     */
    fun openShell(term: String = "xterm-256color", columns: Int = 80, rows: Int = 24, widthPx: Int = 0, heightPx: Int = 0, command: String? = null): RemoteShell {
        val session = client.startSession()
        try {
            session.allocatePTY(term, columns, rows, widthPx, heightPx, emptyMap())
            // sshj's SessionChannel implements both Shell and Command, so an exec'd channel can be resized too.
            val channel = if (command != null) session.exec(command) as Session.Shell else session.startShell()
            return RemoteShell(session, channel)
        } catch (e: IOException) {
            runCatching { session.close() }
            throw e
        }
    }

    /** Run one non-interactive command and collect its output (bounded to [maxOutputBytes]). */
    fun exec(command: String, timeoutSeconds: Long = 30, maxOutputBytes: Int = 1 shl 20): ExecResult {
        client.startSession().use { session ->
            val cmd = session.exec(command)
            val stderrReader = StreamCollector(cmd.errorStream, maxOutputBytes).also { it.start() }
            val stdout = StreamCollector(cmd.inputStream, maxOutputBytes).run { run(); text() }
            cmd.join(timeoutSeconds, TimeUnit.SECONDS)
            stderrReader.join(TimeUnit.SECONDS.toMillis(timeoutSeconds))
            return ExecResult(cmd.exitStatus, stdout, stderrReader.text())
        }
    }

    fun openSftp(): SftpSession = SftpSession(client.newSFTPClient())

    /**
     * Local port forwarding (ssh -L). Listens on [bindHost]:[localPort] on the device and forwards
     * each connection to [remoteHost]:[remotePort] as seen from the server. Pass 0 to pick a free port.
     */
    fun forwardLocalPort(localPort: Int, remoteHost: String, remotePort: Int, bindHost: String = "127.0.0.1"): LocalForward {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName(bindHost), localPort))
        val forwarder = client.newLocalPortForwarder(Parameters(bindHost, server.localPort, remoteHost, remotePort), server)
        val thread = Thread({ runCatching { forwarder.listen() } }, "NanoTermLocalForward-${server.localPort}").apply { isDaemon = true; start() }
        return LocalForward(server.localPort, remoteHost, remotePort, server, forwarder, thread)
    }

    /** Open a connection to [endpoint] through this one (ProxyJump). */
    fun jumpTo(endpoint: SshEndpoint, auth: SshAuth, store: KnownHostStore, prompt: HostKeyPrompt, options: SshConnectOptions = SshConnectOptions()): SshConnection =
        SshConnector.connect(endpoint, auth, store, prompt, options, via = this)

    override fun close() {
        runCatching { client.disconnect() }
        jump?.close()
    }
}

class LocalForward internal constructor(
    val localPort: Int,
    val remoteHost: String,
    val remotePort: Int,
    private val server: ServerSocket,
    private val forwarder: net.schmizz.sshj.connection.channel.direct.LocalPortForwarder,
    private val thread: Thread,
) : Closeable {
    val isRunning get() = forwarder.isRunning
    override fun close() {
        runCatching { forwarder.close() }
        runCatching { server.close() }
        thread.interrupt()
    }
}

private class StreamCollector(private val input: java.io.InputStream, private val limit: Int) : Thread("NanoTermExecStream") {
    private val out = java.io.ByteArrayOutputStream()
    init { isDaemon = true }
    override fun run() {
        val buf = ByteArray(8192)
        try {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                val room = limit - out.size()
                if (room > 0) out.write(buf, 0, minOf(n, room))
            }
        } catch (_: IOException) {
        }
    }
    fun text(): String = synchronized(out) { out.toString(Charsets.UTF_8) }
}

object SshConnector {

    init {
        SshSecurity.install()
    }

    /**
     * Connect, verify the host key strictly, and authenticate. Blocking: call from a background thread.
     * Throws [SshFailure] with a user-presentable message on any failure.
     */
    fun connect(
        endpoint: SshEndpoint,
        auth: SshAuth,
        store: KnownHostStore,
        prompt: HostKeyPrompt,
        options: SshConnectOptions = SshConnectOptions(),
        via: SshConnection? = null,
    ): SshConnection {
        val config = DefaultConfig().apply { keepAliveProvider = KeepAliveProvider.KEEP_ALIVE }
        val client = SSHClient(config)
        val verifier = StrictHostKeyVerifier(store, prompt, endpoint.host)
        client.addHostKeyVerifier(verifier)
        client.connectTimeout = options.connectTimeoutMs
        client.timeout = 0 // Interactive sessions may be idle indefinitely; liveness is checked by keepalive.
        try {
            if (via != null) {
                client.connectVia(via.client.newDirectConnection(endpoint.host, endpoint.port))
            } else {
                client.connect(endpoint.host, endpoint.port)
            }
            if (options.keepAliveSeconds > 0) client.connection.keepAlive.keepAliveInterval = options.keepAliveSeconds
            authenticate(client, endpoint.username, auth)
            return SshConnection(endpoint, client, via)
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            throw classify(e, endpoint, verifier.failure)
        }
    }

    private fun authenticate(client: SSHClient, username: String, auth: SshAuth) {
        when (auth) {
            is SshAuth.Password -> client.authPassword(username, PasswordUtils.createOneOff(auth.password.copyOf()))
            is SshAuth.PrivateKey -> {
                val provider = try {
                    if (auth.passphrase != null) client.loadKeys(auth.privateKey, null, PasswordUtils.createOneOff(auth.passphrase.copyOf()))
                    else client.loadKeys(auth.privateKey, null, null)
                } catch (e: Exception) {
                    throw KeyLoadException(e)
                }
                try {
                    provider.private // Force decryption now so a wrong passphrase is reported as such.
                } catch (e: Exception) {
                    throw KeyLoadException(e)
                }
                client.authPublickey(username, provider)
            }
        }
    }

    private class KeyLoadException(cause: Throwable) : IOException(cause)

    internal fun classify(e: Throwable, endpoint: SshEndpoint, hostKeyFailure: SshFailure?): SshFailure {
        if (hostKeyFailure != null) return hostKeyFailure
        if (e is SshFailure) return e
        val chain = generateSequence(e) { it.cause }.toList()
        chain.firstOrNull { it is KeyLoadException }?.let { return SshFailure.KeyDecryptionFailed(it.cause) }
        chain.firstOrNull { it is UserAuthException }?.let { return SshFailure.AuthenticationFailed(it) }
        chain.firstOrNull { it is UnknownHostException }?.let { return SshFailure.UnknownHost(endpoint.host, it) }
        chain.firstOrNull { it is ConnectException }?.let {
            val msg = it.message.orEmpty()
            return when {
                msg.contains("refused", true) -> SshFailure.ConnectionRefused(it)
                msg.contains("unreachable", true) && msg.contains("network", true) -> SshFailure.NetworkUnavailable(it)
                msg.contains("timed out", true) -> SshFailure.TimedOut(it)
                else -> SshFailure.HostUnreachable(it)
            }
        }
        chain.firstOrNull { it is SocketTimeoutException }?.let { return SshFailure.TimedOut(it) }
        chain.firstOrNull { it is NoRouteToHostException }?.let { return SshFailure.HostUnreachable(it) }
        chain.firstOrNull { it is SocketException && it.message.orEmpty().contains("Network is unreachable", true) }
            ?.let { return SshFailure.NetworkUnavailable(it) }
        chain.firstOrNull { it is TransportException }?.let { return SshFailure.Disconnected(it.message ?: "SSH transport error", it) }
        return SshFailure.Other(e.message ?: e.javaClass.simpleName, e)
    }

    /** Read a stream fully; for small diagnostic outputs. */
    internal fun readAll(input: java.io.InputStream): String = IOUtils.readFully(input).toString(Charsets.UTF_8)
}
