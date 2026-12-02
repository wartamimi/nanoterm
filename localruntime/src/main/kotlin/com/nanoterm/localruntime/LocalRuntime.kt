package com.nanoterm.localruntime

import android.content.Context
import android.os.Build
import com.termux.terminal.LocalPtyTransport
import java.io.File

/**
 * The local execution environment for Phase 2.
 *
 * What it is: Android's own userspace. The shell is /system/bin/sh (mksh on every Android
 * version NanoTerm supports) and most commands come from toybox in /system/bin. Processes run
 * as the app's Linux user inside the app sandbox, with no root.
 *
 * What it is not: a full GNU/Linux distribution. BusyBox, bash, curl, wget and package
 * management arrive in Phase 5 (bundled as native libraries, plus optional PRoot rootfs).
 *
 * Storage layout:
 *  - $HOME        = <app files>/home        (private app storage, executable is NOT allowed for targetSdk >= 29)
 *  - $TMPDIR      = <app cache>/tmp
 *  - $PREFIX      = <app files>/usr         (reserved for Phase 5 runtime)
 *  - shared storage (/sdcard) is reachable only after the user grants access, see docs/ARCHITECTURE.md.
 */
class LocalRuntime(private val context: Context) {

    val homeDir: File get() = File(context.filesDir, "home")
    val tmpDir: File get() = File(context.cacheDir, "tmp")
    val prefixDir: File get() = File(context.filesDir, "usr")

    /** Directory of native libraries extracted by the installer; executable on all Android versions. */
    val nativeLibDir: File get() = File(context.applicationInfo.nativeLibraryDir)

    fun ensureDirectories() {
        homeDir.mkdirs()
        tmpDir.mkdirs()
        prefixDir.mkdirs()
        val rc = File(homeDir, ".nanotermrc")
        if (!rc.exists()) {
            rc.writeText(
                """
                # NanoTerm shell startup file, read by mksh through ${'$'}ENV. Safe to edit.
                PS1='${'$'}(p=${'$'}PWD; [ "${'$'}p" = "${'$'}HOME" ] && p="~"; echo "${'$'}p") ${'$'} '
                alias ll='ls -la'
                """.trimIndent() + "\n"
            )
        }
    }

    fun defaultShell(): String = "/system/bin/sh"

    fun environment(extra: Map<String, String> = emptyMap()): Array<String> {
        val env = LinkedHashMap<String, String>()
        // Keep Android's variables (ANDROID_ROOT, ANDROID_DATA, BOOTCLASSPATH, ...): tools like `am` need them.
        System.getenv().forEach { (k, v) -> env[k] = v }
        env["HOME"] = homeDir.absolutePath
        env["TMPDIR"] = tmpDir.absolutePath
        env["PREFIX"] = prefixDir.absolutePath
        env["ENV"] = File(homeDir, ".nanotermrc").absolutePath
        env["PATH"] = listOf(File(prefixDir, "bin").absolutePath, nativeLibDir.absolutePath, "/system/bin", "/system/xbin", "/vendor/bin")
            .joinToString(":")
        env["TERM"] = "xterm-256color"
        env["COLORTERM"] = "truecolor"
        env["LANG"] = "en_US.UTF-8"
        env["SHELL"] = defaultShell()
        env["NANOTERM_VERSION"] = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"
        env["NANOTERM_ANDROID_SDK"] = Build.VERSION.SDK_INT.toString()
        env.putAll(extra)
        return env.map { (k, v) -> "$k=$v" }.toTypedArray()
    }

    /** A real PTY-backed login shell. */
    fun newShellTransport(cwd: File = homeDir): LocalPtyTransport {
        ensureDirectories()
        // argv[0] starting with '-' makes mksh a login shell.
        return LocalPtyTransport(defaultShell(), cwd.absolutePath, arrayOf("-sh"), environment())
    }
}
