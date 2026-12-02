package com.nanoterm.core.model

/** POSIX shell single-quoting, used when NanoTerm itself builds a remote command (never for user-typed commands). */
object ShellQuote {
    fun quote(arg: String): String =
        if (arg.isNotEmpty() && arg.all { it.isLetterOrDigit() || it in "@%+=:,./_-" }) arg
        else "'" + arg.replace("'", "'\\''") + "'"
}
