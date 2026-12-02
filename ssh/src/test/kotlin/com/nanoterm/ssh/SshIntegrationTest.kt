package com.nanoterm.ssh

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Runs against a real OpenSSH server started by scripts/test-sshd.sh. Skipped when
 * NANOTERM_TEST_SSH_HOST is not set.
 */
class SshIntegrationTest {

    private lateinit var endpoint: SshEndpoint
    private lateinit var password: String
    private val env = System.getenv()

    @Before fun setUp() {
        assumeTrue("NANOTERM_TEST_SSH_HOST not set; run scripts/test-sshd.sh", env["NANOTERM_TEST_SSH_HOST"] != null)
        endpoint = SshEndpoint(env.getValue("NANOTERM_TEST_SSH_HOST"), env.getValue("NANOTERM_TEST_SSH_PORT").toInt(), env.getValue("NANOTERM_TEST_SSH_USER"))
        password = env.getValue("NANOTERM_TEST_SSH_PASSWORD")
    }

    private fun pw() = SshAuth.Password(password.toCharArray())
    private val acceptAll = HostKeyPrompt { true }
    private val neverAsk = HostKeyPrompt { fail("must not prompt for a known host"); false }

    private fun trustedStore(): InMemoryKnownHostStore {
        val store = InMemoryKnownHostStore()
        SshConnector.connect(endpoint, pw(), store, acceptAll).close()
        return store
    }

    @Test fun firstConnectPromptsWithCorrectFingerprintThenTrusts() {
        val store = InMemoryKnownHostStore()
        val prompts = AtomicInteger()
        var shown: PresentedHostKey? = null
        SshConnector.connect(endpoint, pw(), store, HostKeyPrompt { prompts.incrementAndGet(); shown = it; true }).use { c ->
            val r = c.exec("echo hello-from-\$(whoami)")
            assertEquals(0, r.exitStatus)
            assertEquals("hello-from-${endpoint.username}", r.stdout.trim())
        }
        assertEquals(1, prompts.get())
        // Fingerprint must equal what `ssh-keygen -lf` reports for the server's host key.
        val pub = File(env.getValue("NANOTERM_TEST_SSH_HOSTKEY_PUB")).readText().trim().split(" ")
        val expected = HostKeys.sha256Fingerprint(Base64.getDecoder().decode(pub[1]))
        assertEquals(expected, shown!!.fingerprintSha256)
        assertEquals("ssh-ed25519", shown!!.keyType)
        assertEquals(1, store.find(endpoint.host, endpoint.port).size)

        // Second connection: known key, no prompt.
        SshConnector.connect(endpoint, pw(), store, neverAsk).close()
    }

    @Test fun changedHostKeyIsRefusedWithoutPrompt() {
        val store = InMemoryKnownHostStore()
        val other = SshKeys.generate(SshKeyAlgorithm.ED25519).publicKeyLine.split(" ")[1]
        store.add(KnownHostKey(endpoint.host, endpoint.port, "ssh-ed25519", other, "SHA256:fake"))
        try {
            SshConnector.connect(endpoint, pw(), store, neverAsk)
            fail("expected HostKeyChanged")
        } catch (e: SshFailure.HostKeyChanged) {
            assertEquals("ssh-ed25519", e.presented.keyType)
            assertTrue(e.message!!.contains("CHANGED"))
        }
        assertEquals(1, store.find(endpoint.host, endpoint.port).size) // not silently replaced
    }

    @Test fun rejectingUnknownHostKeyAbortsAndStoresNothing() {
        val store = InMemoryKnownHostStore()
        try {
            SshConnector.connect(endpoint, pw(), store, HostKeyPrompt { false })
            fail("expected HostKeyRejected")
        } catch (e: SshFailure.HostKeyRejected) {
            // expected
        }
        assertTrue(store.find(endpoint.host, endpoint.port).isEmpty())
    }

    @Test fun wrongPasswordIsAuthenticationFailure() {
        try {
            SshConnector.connect(endpoint, SshAuth.Password("wrong-password".toCharArray()), trustedStore(), neverAsk)
            fail("expected AuthenticationFailed")
        } catch (e: SshFailure.AuthenticationFailed) {
            // expected
        }
    }

    @Test fun privateKeyAuthentication() {
        val store = trustedStore()
        val key = File(env.getValue("NANOTERM_TEST_SSH_KEY")).readText()
        SshConnector.connect(endpoint, SshAuth.PrivateKey(key, null), store, neverAsk).use {
            assertEquals("ok", it.exec("echo ok").stdout.trim())
        }
        val enc = File(env.getValue("NANOTERM_TEST_SSH_KEY_ENC")).readText()
        val pass = env.getValue("NANOTERM_TEST_SSH_KEY_ENC_PASSPHRASE")
        assertTrue(SshKeys.inspect(enc, pass.toCharArray()).encrypted)
        SshConnector.connect(endpoint, SshAuth.PrivateKey(enc, pass.toCharArray()), store, neverAsk).use {
            assertEquals("ok", it.exec("echo ok").stdout.trim())
        }
        try {
            SshConnector.connect(endpoint, SshAuth.PrivateKey(enc, "wrong".toCharArray()), store, neverAsk)
            fail("expected KeyDecryptionFailed")
        } catch (e: SshFailure.KeyDecryptionFailed) {
            // expected
        }
    }

    @Test fun generatedKeysAuthenticateAfterInstall() {
        val store = trustedStore()
        for (alg in SshKeyAlgorithm.values()) {
            val key = SshKeys.generate(alg, "nanoterm-test-${alg.name}")
            val info = SshKeys.inspect(key.privateKeyPem, null)
            assertEquals(key.fingerprintSha256, info.fingerprintSha256)
            SshConnector.connect(endpoint, pw(), store, neverAsk).use {
                val r = it.exec("echo '${key.publicKeyLine}' >> ~/.ssh/authorized_keys")
                assertEquals(0, r.exitStatus)
            }
            SshConnector.connect(endpoint, SshAuth.PrivateKey(key.privateKeyPem, null), store, neverAsk).use {
                assertEquals(alg.name, it.exec("echo ${alg.name}").stdout.trim())
            }
        }
    }

    @Test fun interactivePtyShellWithResize() {
        SshConnector.connect(endpoint, pw(), trustedStore(), neverAsk).use { c ->
            val shell = c.openShell("xterm-256color", columns = 100, rows = 30)
            val out = StringBuffer()
            val reader = thread(isDaemon = true) {
                val buf = ByteArray(4096)
                while (true) {
                    val n = runCatching { shell.output.read(buf) }.getOrDefault(-1)
                    if (n < 0) break
                    out.append(String(buf, 0, n, Charsets.UTF_8))
                }
            }
            fun send(s: String) { shell.input.write(s.toByteArray()); shell.input.flush() }
            fun await(marker: String) {
                val deadline = System.currentTimeMillis() + 10_000
                while (!out.contains(marker)) {
                    if (System.currentTimeMillis() > deadline) fail("timeout waiting for '$marker'; got:\n$out")
                    Thread.sleep(20)
                }
            }
            send("echo T=\$TERM; stty size | sed 's/^/SIZE=/'; tty | sed 's/^/TTY=/'\n")
            await("SIZE=30 100")
            assertTrue(out.contains("T=xterm-256color"))
            assertTrue(Regex("TTY=/dev/pts/\\d+").containsMatchIn(out))

            shell.resize(120, 40)
            send("stty size | sed 's/^/NEW=/'\n")
            await("NEW=40 120")

            // Ctrl+C as a raw byte interrupts a running foreground command.
            send("sleep 30; echo NOT-INTERRUPTED\n")
            Thread.sleep(300)
            send("\u0003")
            send("echo AFTER=\$?\n")
            await("AFTER=130")
            assertFalse(Regex("(^|\n)NOT-INTERRUPTED\r").containsMatchIn(out)) // only the echoed command line may contain it

            send("exit 7\n")
            assertTrue(shell.awaitClose(10_000))
            reader.join(10_000)
            assertEquals(7, shell.exitStatus)
        }
    }

    @Test fun ptyCommandInsteadOfLoginShell() {
        SshConnector.connect(endpoint, pw(), trustedStore(), neverAsk).use { c ->
            val shell = c.openShell(columns = 90, rows = 20, command = "cd /tmp && stty size && tty && exit 3")
            val text = shell.output.readBytes().toString(Charsets.UTF_8)
            assertTrue(text, text.contains("20 90"))
            assertTrue(text, Regex("/dev/pts/\\d+").containsMatchIn(text))
            assertTrue(shell.awaitClose(5000))
            assertEquals(3, shell.exitStatus)
            shell.close()
        }
    }

    @Test fun sftpUploadDownloadOverwriteAndCancel() {
        SshConnector.connect(endpoint, pw(), trustedStore(), neverAsk).use { c ->
            c.openSftp().use { sftp ->
                val home = sftp.home()
                val dir = "$home/nanoterm-sftp-${System.nanoTime()}"
                sftp.mkdirs("$dir/sub/deeper")
                val data = Random.nextBytes(300_000)
                val path = "$dir/file.bin"
                var lastProgress = 0L
                assertEquals(data.size.toLong(), sftp.uploadAtomic(ByteArrayInputStream(data), path, data.size.toLong(), { done, _ -> lastProgress = done; true }))
                assertEquals(data.size.toLong(), lastProgress)
                assertEquals(data.size.toLong(), sftp.size(path))

                // Server-side checksum matches what we sent.
                val sha = java.security.MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
                assertEquals(sha, c.exec("sha256sum '$path' | cut -d' ' -f1").stdout.trim())

                val back = ByteArrayOutputStream()
                sftp.download(path, back)
                assertArrayEquals(data, back.toByteArray())

                // Resume a partial download from an offset.
                val tail = ByteArrayOutputStream()
                sftp.download(path, tail, offset = 100_000)
                assertArrayEquals(data.copyOfRange(100_000, data.size), tail.toByteArray())

                // Overwrite keeps the existing permissions and leaves no temp/backup files.
                sftp.chmod(path, "600".toInt(8))
                val v2 = "version two".toByteArray()
                sftp.uploadAtomic(ByteArrayInputStream(v2), path, v2.size.toLong())
                assertEquals("version two", c.exec("cat '$path'").stdout)
                assertEquals("600", c.exec("stat -c %a '$path'").stdout.trim())

                // Cancelling mid-upload leaves the target untouched and cleans up.
                try {
                    sftp.uploadAtomic(ByteArrayInputStream(data), path, data.size.toLong(), { done, _ -> done < 64_000 })
                    fail("expected cancellation")
                } catch (e: TransferCancelledException) {
                    // expected
                }
                assertEquals("version two", c.exec("cat '$path'").stdout)
                val names = sftp.list(dir).map { it.name }
                assertEquals(listOf("sub", "file.bin"), names) // directories first, no leftovers

                val entry = sftp.list(dir).first { it.name == "file.bin" }
                assertEquals("-rw-------", entry.permissionString)

                sftp.rename(path, "$dir/sub/renamed.bin")
                assertTrue(sftp.exists("$dir/sub/renamed.bin"))
                sftp.deleteRecursively(dir)
                assertFalse(sftp.exists(dir))
            }
        }
    }

    @Test fun localPortForwarding() {
        val echo = ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!echo.isClosed) {
                val s = runCatching { echo.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { s.use { it.getInputStream().copyTo(it.getOutputStream()) } }
            }
        }
        SshConnector.connect(endpoint, pw(), trustedStore(), neverAsk).use { c ->
            c.forwardLocalPort(0, "127.0.0.1", echo.localPort).use { fwd ->
                assertTrue(fwd.localPort > 0)
                Socket("127.0.0.1", fwd.localPort).use { s ->
                    s.soTimeout = 10_000
                    s.getOutputStream().write("through-the-tunnel\n".toByteArray())
                    s.getOutputStream().flush()
                    assertEquals("through-the-tunnel", s.getInputStream().bufferedReader().readLine())
                }
            }
        }
        echo.close()
    }

    @Test fun proxyJump() {
        val store = trustedStore()
        SshConnector.connect(endpoint, pw(), store, neverAsk).use { jump ->
            jump.jumpTo(endpoint, pw(), store, neverAsk).use { target ->
                assertEquals("via-jump", target.exec("echo via-jump").stdout.trim())
            }
        }
    }

    @Test fun connectionRefusedIsClassified() {
        val closed = ServerSocket(0).use { it.localPort }
        try {
            SshConnector.connect(endpoint.copy(port = closed), pw(), InMemoryKnownHostStore(), neverAsk, SshConnectOptions(connectTimeoutMs = 5000))
            fail("expected ConnectionRefused")
        } catch (e: SshFailure.ConnectionRefused) {
            assertNotNull(e.message)
        }
    }

    @Test fun unknownHostIsClassified() {
        try {
            SshConnector.connect(endpoint.copy(host = "no-such-host.invalid"), pw(), InMemoryKnownHostStore(), neverAsk, SshConnectOptions(connectTimeoutMs = 5000))
            fail("expected UnknownHost")
        } catch (e: SshFailure.UnknownHost) {
            // expected
        }
    }
}
