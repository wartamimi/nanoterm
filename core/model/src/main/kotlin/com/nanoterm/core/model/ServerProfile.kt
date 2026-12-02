package com.nanoterm.core.model

/** How a server profile authenticates. Secrets are never stored here, only references. */
enum class AuthMethod { PASSWORD, PRIVATE_KEY }

/**
 * A saved VPS connection profile. Contains no secrets: the password or key passphrase lives
 * encrypted in the secret store and is referenced by [passwordSecretId]/[keyId].
 */
data class ServerProfile(
    val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int = 22,
    val username: String,
    val authMethod: AuthMethod,
    val passwordSecretId: String? = null,
    val keyId: Long? = null,
    val defaultDirectory: String? = null,
    val connectTimeoutSeconds: Int = 15,
    val keepAliveSeconds: Int = 30,
    val useTmux: Boolean = false,
    val tmuxSessionName: String = "nanoterm",
    val notes: String = "",
)

/** A single validation problem, attached to the form field it concerns. */
data class FieldError(val field: String, val message: String)

object ServerProfileValidator {

    private val HOSTNAME_LABEL = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    private val IPV4 = Regex("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$")
    // POSIX portable user names plus the common extensions OpenSSH accepts (e.g. "ec2-user", "first.last", "user@domain").
    private val USERNAME = Regex("^[A-Za-z0-9._][A-Za-z0-9._@-]{0,63}$")

    fun validate(profile: ServerProfile): List<FieldError> {
        val errors = mutableListOf<FieldError>()
        if (profile.name.isBlank()) errors += FieldError("name", "Give the server a name")
        if (!isValidHost(profile.host)) errors += FieldError("host", "Enter a hostname or IP address")
        if (profile.port !in 1..65535) errors += FieldError("port", "Port must be between 1 and 65535")
        if (!USERNAME.matches(profile.username)) errors += FieldError("username", "Enter a valid username")
        when (profile.authMethod) {
            AuthMethod.PASSWORD -> Unit // A missing password means "ask on connect", which is allowed.
            AuthMethod.PRIVATE_KEY -> if (profile.keyId == null) errors += FieldError("key", "Choose a private key")
        }
        if (profile.connectTimeoutSeconds !in 1..300) errors += FieldError("timeout", "Timeout must be 1 to 300 seconds")
        if (profile.keepAliveSeconds !in 0..3600) errors += FieldError("keepAlive", "Keepalive must be 0 to 3600 seconds")
        if (profile.useTmux && !TMUX_NAME.matches(profile.tmuxSessionName)) {
            errors += FieldError("tmux", "tmux session names may use letters, digits, '-' and '_'")
        }
        return errors
    }

    private val TMUX_NAME = Regex("^[A-Za-z0-9_-]{1,64}$")

    fun isValidHost(host: String): Boolean {
        val h = host.trim()
        if (h.isEmpty() || h.length > 253 || h != host) return false
        if (IPV4.matches(h)) return true
        if (isIpv6(h)) return true
        // A dotted-quad that failed IPV4 (e.g. 300.1.1.1) is not a hostname either.
        if (h.split('.').all { it.isNotEmpty() && it.all(Char::isDigit) }) return false
        return h.trimEnd('.').split('.').all { HOSTNAME_LABEL.matches(it) }
    }

    private fun isIpv6(h: String): Boolean {
        val s = h.removePrefix("[").removeSuffix("]")
        if (!s.contains(':')) return false
        if (s.count { it == ':' } > 7) return false
        if (s.split("::").size > 2) return false
        return s.split(':').all { it.isEmpty() || (it.length <= 4 && it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' }) }
    }
}
