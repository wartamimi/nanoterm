package com.nanoterm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerProfileValidatorTest {
    private val ok = ServerProfile(name = "prod", host = "192.0.2.10", username = "ubuntu", authMethod = AuthMethod.PASSWORD)

    @Test fun validProfileHasNoErrors() = assertEquals(emptyList<FieldError>(), ServerProfileValidator.validate(ok))

    @Test fun hosts() {
        listOf("example.com", "vps-1.example.co.uk", "localhost", "10.0.0.1", "::1", "2001:db8::10", "[2001:db8::1]").forEach {
            assertTrue(it, ServerProfileValidator.isValidHost(it))
        }
        listOf("", " example.com", "300.1.1.1", "bad_host!", "-lead.example.com", "a..b", "1:2:3:4:5:6:7:8:9").forEach {
            assertFalse(it, ServerProfileValidator.isValidHost(it))
        }
    }

    @Test fun portAndUserAndKey() {
        val errs = ServerProfileValidator.validate(ok.copy(port = 70000, username = "bad user", authMethod = AuthMethod.PRIVATE_KEY))
        assertEquals(setOf("port", "username", "key"), errs.map { it.field }.toSet())
    }

    @Test fun usernames() {
        listOf("root", "ec2-user", "first.last", "_svc").forEach {
            assertTrue(it, ServerProfileValidator.validate(ok.copy(username = it)).isEmpty())
        }
        listOf("", "-x", "a b", "x;rm").forEach {
            assertFalse(it, ServerProfileValidator.validate(ok.copy(username = it)).isEmpty())
        }
    }

    @Test fun tmuxName() {
        assertFalse(ServerProfileValidator.validate(ok.copy(useTmux = true, tmuxSessionName = "a;b")).isEmpty())
        assertTrue(ServerProfileValidator.validate(ok.copy(useTmux = true, tmuxSessionName = "nano-term_1")).isEmpty())
    }
}

class CommandSafetyTest {
    @Test fun flagsDestructive() {
        listOf(
            "rm -rf /tmp/x", "sudo rm -fr build", "rm -r -f x", "rm --recursive --force x", "cd / && rm -Rf *",
            "mkfs.ext4 /dev/sdb1", "dd if=/dev/zero of=/dev/sda", "chmod -R 777 /", "sudo chown -R www-data /var",
            "wipefs -a /dev/sdb", "echo x > /dev/sda", "sudo reboot", ":(){ :|:& };:", "docker system prune -a",
            "git push --force origin main", "git reset --hard HEAD~1",
        ).forEach { assertTrue(it, CommandSafety.isDestructive(it)) }
    }

    @Test fun allowsOrdinary() {
        listOf(
            "ls -la", "rm file.txt", "rm -r dir", "df -h", "free -h", "docker ps -a", "chmod 644 a", "git push origin main",
            "echo format", "grep -r mkfs docs", "add of=1", "man rm -rf", "echo reboot later",
        ).forEach { assertFalse(it, CommandSafety.isDestructive(it)) }
    }
}

class SnippetTemplateTest {
    @Test fun extractsAndRenders() {
        val t = "ssh {username}@{host} -p {port} # {{literal}} {host}"
        assertEquals(listOf("username", "host", "port"), SnippetTemplate.variables(t))
        assertEquals("ssh ubuntu@1.2.3.4 -p 22 # {literal} 1.2.3.4",
            SnippetTemplate.render(t, mapOf("username" to "ubuntu", "host" to "1.2.3.4", "port" to "22")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingValueFails() { SnippetTemplate.render("echo {a}", emptyMap()) }
}

class SshConfigParserTest {
    private val sample = """
        # global
        ServerAliveInterval 15

        Host production prod
            HostName 192.0.2.10
            User ubuntu
            Port 22
            IdentityFile ~/.ssh/id_ed25519

        Host db
            HostName=db.internal.example.com
            User postgres
            ProxyJump production
            StrictHostKeyChecking no
            ForwardAgent yes

        Host *
            User fallback
            Port 2222
    """.trimIndent()

    @Test fun parsesHosts() {
        val r = SshConfigParser.parse(sample)
        assertFalse(r.hasErrors)
        assertEquals(4, r.hosts.size)
        val prod = r.resolve("prod")!!
        assertEquals("192.0.2.10", prod.hostName)
        assertEquals("ubuntu", prod.user)
        assertEquals(22, prod.port)
        assertEquals(listOf("~/.ssh/id_ed25519"), prod.identityFiles)
        assertEquals(15, prod.serverAliveInterval)
        val db = r.resolve("db")!!
        assertEquals("production", db.proxyJump)
        assertEquals(2222, db.port) // first obtained value wins: only Host * sets it
        assertTrue(r.issues.any { it.message.contains("StrictHostKeyChecking") })
        assertTrue(r.issues.any { it.message.contains("ForwardAgent") })
        assertEquals("other", r.resolve("other")!!.hostName)
    }

    @Test fun reportsMalformed() {
        val r = SshConfigParser.parse("Host x\n  Port notanumber\n  HostName bad_host!\n  ???\n")
        assertEquals(3, r.issues.count { it.severity == SshConfigIssue.Severity.ERROR })
    }
}

class ShellQuoteTest {
    @Test fun quotes() {
        assertEquals("/var/www", ShellQuote.quote("/var/www"))
        assertEquals("'a b'", ShellQuote.quote("a b"))
        assertEquals("'it'\\''s'", ShellQuote.quote("it's"))
        assertEquals("''", ShellQuote.quote(""))
    }
}
