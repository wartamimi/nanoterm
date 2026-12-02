package com.nanoterm.app.session

import com.nanoterm.core.model.ShellQuote
import com.nanoterm.ssh.HostKeyPrompt
import com.nanoterm.ssh.KnownHostStore
import com.nanoterm.ssh.RemoteShell
import com.nanoterm.ssh.SshAuth
import com.nanoterm.ssh.SshConnectOptions
import com.nanoterm.ssh.SshConnection
import com.nanoterm.ssh.SshConnector
import com.nanoterm.ssh.SshEndpoint
import com.nanoterm.ssh.SshFailure
import com.termux.terminal.TerminalTransport
import java.io.IOException

/**
 * Drives a TerminalSession from a real SSH shell channel with a remote PTY.
 * Status lines ("Connecting to ...") are NanoTerm's own messages, clearly bracketed, and never
 * mixed into the remote output stream.
 */
class SshTerminalTransport(
    private val endpoint: SshEndpoint,
    private val auth: SshAuth,
    private val options: SshConnectOptions,
    private val knownHosts: KnownHostStore,
    private val hostKeyPrompt: HostKeyPrompt,
    private val startDirectory: String?,
    private val tmuxSession: String?,
    private val listener: (SessionState, String?) -> Unit,
) : TerminalTransport {

    @Volatile private var connection: SshConnection? = null
    @Volatile private var shell: RemoteShell? = null
    @Volatile private var terminated = false
    @Volatile private var size = IntArray(4)

    override fun start(columns: Int, rows: Int, cellWidthPixels: Int, cellHeightPixels: Int, sink: TerminalTransport.Sink) {
        size = intArrayOf(columns, rows, cellWidthPixels, cellHeightPixels)
        Thread({ run(sink) }, "NanoTermSsh-${endpoint.host}").start()
    }

    private fun status(sink: TerminalTransport.Sink, text: String) {
        val bytes = "\u001b[2m[$text]\u001b[0m\r\n".toByteArray()
        sink.onOutput(bytes, 0, bytes.size)
    }

    private fun run(sink: TerminalTransport.Sink) {
        listener(SessionState.CONNECTING, null)
        status(sink, "Connecting to ${endpoint.username}@${endpoint.host}:${endpoint.port}")
        val conn = try {
            SshConnector.connect(endpoint, auth, knownHosts, hostKeyPrompt, options)
        } catch (f: SshFailure) {
            auth.wipe()
            val detail = if (f is SshFailure.HostKeyChanged) {
                "${f.message}\r\nServer now presents ${f.presented.keyType} ${f.presented.fingerprintSha256}\r\n" +
                    f.known.joinToString("\r\n") { "Trusted key: ${it.keyType} ${it.fingerprintSha256}" } +
                    "\r\nIf you know why it changed, remove the old key in Settings > Known hosts and reconnect."
            } else f.message ?: "Connection failed"
            listener(SessionState.FAILED, f.message)
            sink.onExit(1, "\u001b[31m[$detail]\u001b[0m\r\n")
            return
        }
        auth.wipe()
        connection = conn
        if (terminated) { conn.close(); return }

        val command = buildList {
            startDirectory?.takeIf { it.isNotBlank() }?.let { add("cd ${ShellQuote.quote(it)} 2>/dev/null") }
            if (tmuxSession != null) add("exec tmux new -As ${ShellQuote.quote(tmuxSession)}")
            else if (startDirectory != null) add("exec \"\$SHELL\" -l")
        }.joinToString("; ").ifEmpty { null }

        val remote = try {
            val s = size
            conn.openShell("xterm-256color", s[0], s[1], s[0] * s[2], s[1] * s[3], command)
        } catch (e: IOException) {
            listener(SessionState.FAILED, e.message)
            sink.onExit(1, "\u001b[31m[Could not open a shell: ${e.message}]\u001b[0m\r\n")
            conn.close()
            return
        }
        shell = remote
        listener(SessionState.RUNNING, null)

        val buffer = ByteArray(8192)
        try {
            while (true) {
                val n = remote.output.read(buffer)
                if (n < 0) break
                sink.onOutput(buffer, 0, n)
            }
        } catch (e: IOException) {
            // Connection dropped; reported below.
        }
        remote.awaitClose(2000)
        val exit = remote.exitStatus
        val stillConnected = conn.isConnected
        conn.close()
        val message = when {
            terminated -> "[Session closed]"
            exit != null -> "[Remote shell exited with status $exit]"
            !stillConnected -> "[Connection lost. Use Reconnect to start a new session" + (if (tmuxSession != null) " and reattach tmux" else "") + ".]"
            else -> "[Connection closed]"
        }
        listener(if (exit != null || terminated) SessionState.ENDED else SessionState.DISCONNECTED, message)
        sink.onExit(exit ?: -1, "\r\n\u001b[2m$message\u001b[0m\r\n")
    }

    override fun write(data: ByteArray, offset: Int, count: Int) {
        val s = shell ?: return // Input typed while connecting is dropped rather than replayed later.
        s.input.write(data, offset, count)
        s.input.flush()
    }

    override fun resize(columns: Int, rows: Int, cellWidthPixels: Int, cellHeightPixels: Int) {
        size = intArrayOf(columns, rows, cellWidthPixels, cellHeightPixels)
        val s = shell ?: return
        Thread { runCatching { s.resize(columns, rows, columns * cellWidthPixels, rows * cellHeightPixels) } }.start()
    }

    override fun terminate() {
        terminated = true
        Thread {
            shell?.close()
            connection?.close()
        }.start()
    }

    override fun getPid(): Int = -1
    override fun getCwd(): String? = null
}
