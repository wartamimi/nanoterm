package com.nanoterm.core.model

/**
 * Snippet commands may contain variables written as `{name}`. Use `{{` and `}}` for literal braces.
 * Substitution is literal: values are inserted exactly as typed, and the final command is shown to
 * the user before it runs.
 */
object SnippetTemplate {

    private val VARIABLE = Regex("""\{([A-Za-z_][A-Za-z0-9_]*)\}""")

    fun variables(template: String): List<String> =
        VARIABLE.findAll(escapeBraces(template)).map { it.groupValues[1] }.distinct().toList()

    fun render(template: String, values: Map<String, String>): String {
        val missing = variables(template).filter { it !in values }
        require(missing.isEmpty()) { "Missing values for: ${missing.joinToString()}" }
        return VARIABLE.replace(escapeBraces(template)) { values.getValue(it.groupValues[1]) }
            .replace(OPEN, "{").replace(CLOSE, "}")
    }

    private const val OPEN = "\u0000OPEN\u0000"
    private const val CLOSE = "\u0000CLOSE\u0000"
    private fun escapeBraces(s: String) = s.replace("{{", OPEN).replace("}}", CLOSE)
}

data class Snippet(
    val id: Long = 0,
    val title: String,
    val command: String,
    val category: String,
    val favorite: Boolean = false,
    val description: String = "",
)

/** Built-in starter snippets from the product spec. Users can edit or delete them. */
object DefaultSnippets {
    val all = listOf(
        Snippet(title = "Update Ubuntu/Debian", command = "sudo apt update && sudo apt upgrade -y", category = "Server Management"),
        Snippet(title = "Check RAM", command = "free -h", category = "System Monitoring"),
        Snippet(title = "Check disk", command = "df -h", category = "System Monitoring"),
        Snippet(title = "List Docker containers", command = "docker ps -a", category = "Docker"),
        Snippet(title = "Running services", command = "systemctl --type=service --state=running", category = "Server Management"),
        Snippet(title = "Nginx status", command = "sudo systemctl status nginx", category = "Nginx"),
        Snippet(title = "Attach tmux session", command = "tmux new -As {session}", category = "Server Management"),
    )
}
