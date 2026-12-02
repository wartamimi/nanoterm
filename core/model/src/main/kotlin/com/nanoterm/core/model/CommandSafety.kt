package com.nanoterm.core.model

/**
 * Flags commands that are commonly destructive so the UI can ask for confirmation before running
 * a snippet or quick action. This never changes the command, and it is not applied to text typed
 * directly into the terminal (that would break legitimate use).
 */
object CommandSafety {

    data class Warning(val pattern: String, val reason: String)

    private data class Rule(val regex: Regex, val pattern: String, val reason: String)

    /** Start of a command: line start, after a separator, or after a command wrapper such as sudo. */
    private const val CMD = """(?:^|[;&|(`]\s*|\b(?:sudo|doas|xargs|exec|nohup|time|env)\s+(?:-\S+\s+)*)\s*"""

    private val rules = listOf(
        Rule(Regex("""${CMD}rm\s+(-[A-Za-z]*[rR][A-Za-z]*\s+-?[A-Za-z]*f|-[A-Za-z]*f[A-Za-z]*\s+-?[A-Za-z]*[rR]|-[A-Za-z]*([rR][A-Za-z]*f|f[A-Za-z]*[rR])|--recursive.*--force|--force.*--recursive)"""),
            "rm -rf", "Recursively force-deletes files without asking"),
        Rule(Regex("""${CMD}mkfs(\.[a-z0-9]+)?\b"""), "mkfs", "Formats a filesystem, destroying its data"),
        Rule(Regex("""${CMD}dd\s+.*\bof="""), "dd of=", "Writes raw data over a file or device"),
        Rule(Regex("""${CMD}chmod\s+(-[A-Za-z]*R|--recursive)"""), "chmod -R", "Recursively changes permissions"),
        Rule(Regex("""${CMD}chown\s+(-[A-Za-z]*R|--recursive)"""), "chown -R", "Recursively changes ownership"),
        Rule(Regex("""${CMD}(wipefs|shred|fdisk|sfdisk|parted|gdisk|blkdiscard)\b"""), "disk tool", "Modifies or wipes disks or partitions"),
        Rule(Regex(""">\s*/dev/(sd[a-z]|nvme\d|vd[a-z]|xvd[a-z]|mmcblk\d)"""), "> /dev/disk", "Writes directly to a block device"),
        Rule(Regex("""${CMD}(shutdown|reboot|poweroff|halt)\b"""), "shutdown/reboot", "Stops or restarts the machine"),
        Rule(Regex(""":\(\)\s*\{\s*:\s*\|\s*:\s*&\s*\}\s*;\s*:"""), "fork bomb", "Spawns processes until the system is unusable"),
        Rule(Regex("""${CMD}docker\s+(system\s+prune|volume\s+(rm|prune))"""), "docker prune/rm volume", "Deletes Docker data"),
        Rule(Regex("""${CMD}git\s+(push\s+.*(--force|-f\b)|reset\s+--hard|clean\s+-[A-Za-z]*f)"""), "git force/reset/clean", "Discards or overwrites Git history or files"),
    )

    fun check(command: String): List<Warning> =
        rules.filter { it.regex.containsMatchIn(command) }.map { Warning(it.pattern, it.reason) }

    fun isDestructive(command: String): Boolean = check(command).isNotEmpty()
}
