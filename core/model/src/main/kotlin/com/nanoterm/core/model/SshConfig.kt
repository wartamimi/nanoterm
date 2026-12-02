package com.nanoterm.core.model

/**
 * Parser for the subset of OpenSSH client config (ssh_config(5)) that NanoTerm uses to import
 * server profiles. Unknown keywords are preserved as [SshHostEntry.other] and reported as notices,
 * never silently dropped.
 */
data class SshHostEntry(
    val patterns: List<String>,
    val hostName: String? = null,
    val user: String? = null,
    val port: Int? = null,
    val identityFiles: List<String> = emptyList(),
    val proxyJump: String? = null,
    val serverAliveInterval: Int? = null,
    val connectTimeout: Int? = null,
    val other: Map<String, String> = emptyMap(),
    val line: Int,
)

data class SshConfigIssue(val line: Int, val severity: Severity, val message: String) {
    enum class Severity { ERROR, NOTICE }
}

data class SshConfigParseResult(val hosts: List<SshHostEntry>, val issues: List<SshConfigIssue>) {
    val hasErrors get() = issues.any { it.severity == SshConfigIssue.Severity.ERROR }

    /** Resolve settings for an alias the way ssh does: first obtained value wins, in file order. */
    fun resolve(alias: String): SshHostEntry? {
        val matching = hosts.filter { e -> e.patterns.any { matchesPattern(it, alias) } && e.patterns.none { it.startsWith("!") && matchesPattern(it.drop(1), alias) } }
        if (matching.isEmpty()) return null
        return SshHostEntry(
            patterns = listOf(alias),
            hostName = matching.firstNotNullOfOrNull { it.hostName }?.replace("%h", alias) ?: alias,
            user = matching.firstNotNullOfOrNull { it.user },
            port = matching.firstNotNullOfOrNull { it.port },
            identityFiles = matching.flatMap { it.identityFiles },
            proxyJump = matching.firstNotNullOfOrNull { it.proxyJump },
            serverAliveInterval = matching.firstNotNullOfOrNull { it.serverAliveInterval },
            connectTimeout = matching.firstNotNullOfOrNull { it.connectTimeout },
            line = matching.first().line,
        )
    }

    companion object {
        fun matchesPattern(pattern: String, host: String): Boolean {
            val regex = buildString {
                append('^')
                pattern.forEach { c ->
                    when (c) {
                        '*' -> append(".*")
                        '?' -> append('.')
                        else -> append(Regex.escape(c.toString()))
                    }
                }
                append('$')
            }
            return Regex(regex, RegexOption.IGNORE_CASE).matches(host)
        }
    }
}

object SshConfigParser {

    fun parse(text: String): SshConfigParseResult {
        val hosts = mutableListOf<SshHostEntry>()
        val issues = mutableListOf<SshConfigIssue>()
        var current: SshHostEntry? = null

        text.lineSequence().forEachIndexed { index, raw ->
            val lineNo = index + 1
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val (key, value) = splitKeyValue(line) ?: run {
                issues += SshConfigIssue(lineNo, SshConfigIssue.Severity.ERROR, "Expected 'Keyword value'")
                return@forEachIndexed
            }
            when (key.lowercase()) {
                "host" -> {
                    current?.let { hosts += it }
                    val patterns = value.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    current = SshHostEntry(patterns = patterns, line = lineNo)
                }
                "match" -> {
                    current?.let { hosts += it }
                    current = null
                    issues += SshConfigIssue(lineNo, SshConfigIssue.Severity.NOTICE, "'Match' blocks are not supported and were skipped")
                }
                else -> {
                    val entry = current
                    if (entry == null) {
                        // Settings before any Host line apply to all hosts.
                        current = SshHostEntry(patterns = listOf("*"), line = lineNo)
                    }
                    current = apply(current!!, key, value, lineNo, issues)
                }
            }
        }
        current?.let { hosts += it }
        return SshConfigParseResult(hosts, issues)
    }

    private fun apply(e: SshHostEntry, key: String, value: String, line: Int, issues: MutableList<SshConfigIssue>): SshHostEntry {
        fun intValue(range: IntRange): Int? = value.toIntOrNull()?.takeIf { it in range } ?: run {
            issues += SshConfigIssue(line, SshConfigIssue.Severity.ERROR, "$key must be a number in ${range.first}..${range.last}")
            null
        }
        return when (key.lowercase()) {
            "hostname" -> if (ServerProfileValidator.isValidHost(value) || value.contains("%h")) e.copy(hostName = value) else {
                issues += SshConfigIssue(line, SshConfigIssue.Severity.ERROR, "Invalid HostName '$value'"); e
            }
            "user" -> e.copy(user = value)
            "port" -> e.copy(port = intValue(1..65535) ?: e.port)
            "identityfile" -> e.copy(identityFiles = e.identityFiles + value)
            "proxyjump" -> e.copy(proxyJump = value)
            "serveraliveinterval" -> e.copy(serverAliveInterval = intValue(0..86400) ?: e.serverAliveInterval)
            "connecttimeout" -> e.copy(connectTimeout = intValue(1..3600) ?: e.connectTimeout)
            "stricthostkeychecking" -> {
                if (value.equals("no", true) || value.equals("off", true)) {
                    issues += SshConfigIssue(line, SshConfigIssue.Severity.NOTICE, "StrictHostKeyChecking=$value is ignored: NanoTerm always verifies host keys")
                }
                e.copy(other = e.other + (key to value))
            }
            else -> {
                issues += SshConfigIssue(line, SshConfigIssue.Severity.NOTICE, "'$key' is not used by NanoTerm")
                e.copy(other = e.other + (key to value))
            }
        }
    }

    private fun splitKeyValue(line: String): Pair<String, String>? {
        val m = Regex("""^([A-Za-z]+)\s*(?:=\s*|\s+)(.+)$""").find(line) ?: return null
        val value = m.groupValues[2].trim().let { if (it.length >= 2 && it.startsWith('"') && it.endsWith('"')) it.substring(1, it.length - 1) else it }
        return m.groupValues[1] to value
    }
}
