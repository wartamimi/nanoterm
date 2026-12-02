package com.nanoterm.ssh

import net.schmizz.sshj.connection.channel.direct.Session
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream

/** An interactive remote shell on a PTY channel. Streams are raw bytes for the terminal emulator. */
class RemoteShell internal constructor(private val session: Session, private val shell: Session.Shell) : Closeable {
    /** Remote PTY output (stdout and stderr are merged by the PTY). */
    val output: InputStream get() = shell.inputStream
    /** Keystrokes to the remote PTY. */
    val input: OutputStream get() = shell.outputStream

    val isOpen: Boolean get() = shell.isOpen

    /** Exit status if the remote shell exited normally, else null. */
    val exitStatus: Int? get() = runCatching { (shell as? Session.Command)?.exitStatus }.getOrNull()

    /** Wait for the remote side to close the channel (e.g. after `exit`). Returns true if closed in time. */
    fun awaitClose(timeoutMs: Long): Boolean =
        runCatching { shell.join(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS); true }.getOrDefault(false) && !shell.isOpen

    fun resize(columns: Int, rows: Int, widthPx: Int = 0, heightPx: Int = 0) {
        if (shell.isOpen) shell.changeWindowDimensions(columns, rows, widthPx, heightPx)
    }

    override fun close() {
        runCatching { shell.close() }
        runCatching { session.close() }
    }
}
