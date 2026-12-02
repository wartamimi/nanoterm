package com.nanoterm.app

import android.os.Handler
import android.os.Looper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nanoterm.app.session.SessionState
import com.nanoterm.app.session.SshTerminalTransport
import com.nanoterm.core.database.NanoTermDatabase
import com.nanoterm.core.database.SecretStore
import com.nanoterm.core.database.ServerRepository
import com.nanoterm.core.model.AuthMethod
import com.nanoterm.core.model.ServerProfile
import com.nanoterm.core.security.SecretCipher
import com.nanoterm.localruntime.LocalRuntime
import com.nanoterm.ssh.InMemoryKnownHostStore
import com.nanoterm.ssh.SshAuth
import com.nanoterm.ssh.SshConnectOptions
import com.nanoterm.ssh.SshEndpoint
import com.nanoterm.ssh.SshSecurity
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.terminal.TerminalTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Collects transport output; lets tests wait for text and for exit. */
private class CollectingSink : TerminalTransport.Sink {
    val out = StringBuffer()
    val exitCode = AtomicReference<Int?>(null)
    val exited = CountDownLatch(1)
    override fun onOutput(buffer: ByteArray, offset: Int, length: Int) { out.append(String(buffer, offset, length, Charsets.UTF_8)) }
    override fun onExit(exitCode: Int, message: String) { this.exitCode.set(exitCode); out.append(message); exited.countDown() }
    fun await(marker: String, timeoutMs: Long = 15_000) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!out.contains(marker)) {
            if (System.currentTimeMillis() > end) fail("Timed out waiting for '$marker'. Output so far:\n$out")
            Thread.sleep(25)
        }
    }
}

/**
 * Runs on an Android device or emulator: these exercise the real PTY JNI library, the real
 * Android Keystore, Room, and sshj on ART.
 */
@RunWith(AndroidJUnit4::class)
class DeviceTests {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()

    @Test fun localShellRunsRealCommandsOnPty() {
        val transport = LocalRuntime(context).newShellTransport()
        val sink = CollectingSink()
        transport.start(80, 24, 10, 20, sink)
        assertTrue("shell pid", transport.pid > 0)
        // Enter is CR on a terminal (what TerminalView sends); wait for the prompt like a user would.
        fun send(s: String) { val b = s.replace("\n", "\r").toByteArray(); transport.write(b, 0, b.size) }
        sink.await("$ ")
        send("echo NANO_\$((6*7))\n")
        sink.await("NANO_42")
        send("stty size | sed 's/^/SIZE=/'\n")
        sink.await("SIZE=24 80")
        send("test -t 0 && test -t 1 && echo STDIO_TTY_\$((40+2))\n")
        sink.await("STDIO_TTY_42")
        send("echo HOME_IS_\$HOME\n")
        sink.await("HOME_IS_${context.filesDir.absolutePath}/home")

        transport.resize(100, 30, 10, 20)
        send("stty size | sed 's/^/NEW=/'\n")
        sink.await("NEW=30 100")

        // Toybox utilities the spec lists as default commands.
        send("for c in ls mkdir rm cp mv cat touch grep find chmod ps df du tar gzip; do command -v \$c >/dev/null && echo HAVE_\$c; done; echo LISTED_\$((1+1))\n")
        sink.await("LISTED_2")
        listOf("ls", "mkdir", "cat", "grep", "ps").forEach { assertTrue("missing $it:\n${sink.out}", sink.out.contains("HAVE_$it")) }

        // Ctrl+C reaches the foreground process group through the PTY line discipline.
        send("sleep 30; echo NOT_INTERRUPTED\n")
        Thread.sleep(500)
        send("\u0003")
        send("echo AFTER_INT=\$?\n")
        sink.await("AFTER_INT=130")

        send("exit 5\n")
        assertTrue(sink.exited.await(10, TimeUnit.SECONDS))
        assertEquals(5, sink.exitCode.get())
    }

    @Test fun terminalSessionRendersShellOutputIntoEmulator() {
        val main = Handler(Looper.getMainLooper())
        val finished = CountDownLatch(1)
        val updates = AtomicInteger()
        val client = object : TerminalSessionClient {
            override fun onTextChanged(changedSession: TerminalSession) { updates.incrementAndGet() }
            override fun onTitleChanged(changedSession: TerminalSession) = Unit
            override fun onSessionFinished(finishedSession: TerminalSession) { finished.countDown() }
            override fun onCopyTextToClipboard(session: TerminalSession, text: String?) = Unit
            override fun onPasteTextFromClipboard(session: TerminalSession?) = Unit
            override fun onBell(session: TerminalSession) = Unit
            override fun onColorsChanged(session: TerminalSession) = Unit
            override fun onTerminalCursorStateChange(state: Boolean) = Unit
            override fun setTerminalShellPid(session: TerminalSession, pid: Int) = Unit
            override fun getTerminalCursorStyle(): Int? = null
            override fun logError(tag: String?, message: String?) = Unit
            override fun logWarn(tag: String?, message: String?) = Unit
            override fun logInfo(tag: String?, message: String?) = Unit
            override fun logDebug(tag: String?, message: String?) = Unit
            override fun logVerbose(tag: String?, message: String?) = Unit
            override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
            override fun logStackTrace(tag: String?, e: Exception?) = Unit
        }
        lateinit var session: TerminalSession
        val ready = CountDownLatch(1)
        main.post {
            session = TerminalSession(LocalRuntime(context).newShellTransport(), 1000, client)
            session.updateSize(80, 24, 10, 20)
            ready.countDown()
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS))
        Thread.sleep(1500) // let mksh print its prompt and enter line-editing mode
        main.post { session.write("printf '\\033[1;31mBOLD_RED\\033[0m\\n'; exit\r") }
        assertTrue("session did not finish", finished.await(15, TimeUnit.SECONDS))
        val text = AtomicReference<String>()
        val read = CountDownLatch(1)
        main.post { text.set(session.emulator.screen.transcriptText); read.countDown() }
        assertTrue(read.await(5, TimeUnit.SECONDS))
        // The escape sequences were interpreted, not printed: the output line is exactly the word.
        // (The echoed command line still shows the literal \033 text, as typed.)
        assertTrue(text.get(), text.get().lines().any { it.trim() == "BOLD_RED" })
        assertTrue(updates.get() > 0)
    }

    @Test fun keystoreCipherRoundTripAndTamperDetection() {
        val cipher = SecretCipher("nanoterm_test_key")
        val secret = "hunter2-ünïcode".toCharArray()
        val blob = cipher.encryptChars(secret)
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("hunter2"))
        assertArrayEquals(secret, cipher.decryptChars(blob))
        assertFalse("random IV", blob.contentEquals(cipher.encryptChars(secret)))
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 1).toByte()
        try {
            cipher.decrypt(blob)
            fail("tampered ciphertext must not decrypt")
        } catch (e: Exception) {
            // AEADBadTagException
        }
    }

    @Test fun savedPasswordIsEncryptedInDatabase() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, NanoTermDatabase::class.java).build()
        val store = SecretStore(db.secrets(), SecretCipher("nanoterm_test_key"))
        val repo = ServerRepository(db, store)
        val id = repo.save(ServerProfile(name = "t", host = "example.com", username = "u", authMethod = AuthMethod.PASSWORD), "plain-secret".toCharArray())
        val profile = repo.get(id)!!
        val raw = db.secrets().get(profile.passwordSecretId!!)!!
        assertFalse(String(raw.ciphertext, Charsets.ISO_8859_1).contains("plain-secret"))
        assertArrayEquals("plain-secret".toCharArray(), store.get(profile.passwordSecretId!!))
        repo.delete(id)
        assertEquals(null, db.secrets().get(profile.passwordSecretId!!))
        db.close()
    }

    /** Needs instrumentation args sshHost/sshPort/sshUser/sshPassword (CI passes a throwaway sshd on the host). */
    @Test fun sshSessionFromAndroidToRealServer() {
        val host = args.getString("sshHost")
        assumeTrue("sshHost argument not set", host != null)
        SshSecurity.install()
        val endpoint = SshEndpoint(host!!, args.getString("sshPort")!!.toInt(), args.getString("sshUser")!!)
        val known = InMemoryKnownHostStore()
        val states = mutableListOf<SessionState>()
        val transport = SshTerminalTransport(
            endpoint, SshAuth.Password(args.getString("sshPassword")!!.toCharArray()), SshConnectOptions(15_000, 30),
            known, { true }, startDirectory = "/tmp", tmuxSession = null,
        ) { s, _ -> synchronized(states) { states += s } }
        val sink = CollectingSink()
        transport.start(90, 25, 10, 20, sink)
        sink.await("$ ", 30_000)
        fun send(s: String) { val b = s.toByteArray(); transport.write(b, 0, b.size) }
        send("echo REMOTE_\$((6*7)) \$(pwd) \$TERM; stty size | sed 's/^/RSIZE=/'\n")
        sink.await("REMOTE_42 /tmp xterm-256color")
        sink.await("RSIZE=25 90")
        transport.resize(120, 40, 10, 20)
        Thread.sleep(500)
        send("stty size | sed 's/^/RNEW=/'\n")
        sink.await("RNEW=40 120")
        send("exit 4\n")
        assertTrue(sink.exited.await(15, TimeUnit.SECONDS))
        assertEquals(4, sink.exitCode.get())
        assertEquals(1, known.find(endpoint.host, endpoint.port).size)
        synchronized(states) { assertEquals(listOf(SessionState.CONNECTING, SessionState.RUNNING, SessionState.ENDED), states) }
        assertNotNull(known.find(endpoint.host, endpoint.port).first().fingerprintSha256)
    }
}
