package com.nanoterm.ssh

import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.RemoteFile
import net.schmizz.sshj.sftp.SFTPClient
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.CancellationException

data class RemoteEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val size: Long,
    val permissions: Int,
    val modifiedEpochSeconds: Long,
    val uid: Int,
    val gid: Int,
) {
    /** e.g. "drwxr-xr-x" */
    val permissionString: String get() = buildString {
        append(if (isDirectory) 'd' else if (isSymlink) 'l' else '-')
        val bits = "rwxrwxrwx"
        for (i in 0 until 9) append(if (permissions and (1 shl (8 - i)) != 0) bits[i] else '-')
    }
}

/** Progress callback; return false to cancel the transfer. */
fun interface TransferProgress {
    fun onProgress(transferred: Long, total: Long): Boolean
}

class TransferCancelledException : CancellationException("Transfer cancelled")

/** All operations are real SFTP requests over the connection's channel. Blocking. */
class SftpSession internal constructor(private val sftp: SFTPClient) : Closeable {

    fun home(): String = sftp.canonicalize(".")

    fun canonicalize(path: String): String = sftp.canonicalize(path)

    fun list(path: String): List<RemoteEntry> = sftp.ls(path).map { info ->
        val attrs = info.attributes
        RemoteEntry(
            name = info.name,
            path = info.path,
            isDirectory = attrs.type == FileMode.Type.DIRECTORY,
            isSymlink = attrs.type == FileMode.Type.SYMLINK,
            size = attrs.size,
            permissions = attrs.mode.permissionsMask,
            modifiedEpochSeconds = attrs.mtime,
            uid = attrs.uid,
            gid = attrs.gid,
        )
    }.sortedWith(compareBy<RemoteEntry>({ !it.isDirectory }, { it.name.lowercase() }))

    fun exists(path: String): Boolean = sftp.statExistence(path) != null
    fun size(path: String): Long = sftp.size(path)
    fun mkdir(path: String) = sftp.mkdir(path)
    fun mkdirs(path: String) = sftp.mkdirs(path)
    fun rename(from: String, to: String) = sftp.rename(from, to)
    fun deleteFile(path: String) = sftp.rm(path)
    fun deleteEmptyDirectory(path: String) = sftp.rmdir(path)
    fun chmod(path: String, mode: Int) = sftp.chmod(path, mode)

    /** Recursively delete a directory tree. Symlinks are removed, never followed. */
    fun deleteRecursively(path: String) {
        val attrs = sftp.lstat(path)
        if (attrs.type == FileMode.Type.DIRECTORY) {
            sftp.ls(path).forEach { deleteRecursively(it.path) }
            sftp.rmdir(path)
        } else {
            sftp.rm(path)
        }
    }

    /** Stream a remote file into [out]. Starting at [offset] resumes a partial download. */
    fun download(remotePath: String, out: OutputStream, offset: Long = 0, progress: TransferProgress? = null): Long {
        sftp.open(remotePath, EnumSet.of(OpenMode.READ)).use { file ->
            val total = file.length()
            val input = file.RemoteFileInputStream(offset)
            return copy(input, out, offset, total, progress)
        }
    }

    /**
     * Upload [input] to [remotePath] safely: data goes to a temporary file in the same directory,
     * then replaces the target. The original is kept as a backup until the new file is in place,
     * so an interrupted upload never leaves a truncated target. [mode] sets permissions on new files;
     * existing files keep their permissions.
     */
    fun uploadAtomic(input: InputStream, remotePath: String, totalBytes: Long, progress: TransferProgress? = null, mode: Int = 0b110_100_100): Long {
        val tmp = "$remotePath.nanoterm-tmp-${System.nanoTime()}"
        val existingMode = sftp.statExistence(remotePath)?.mode?.permissionsMask
        val written: Long
        try {
            sftp.open(tmp, EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.EXCL)).use { file ->
                written = writeAll(file, input, totalBytes, progress)
            }
            sftp.chmod(tmp, existingMode ?: mode)
        } catch (e: Throwable) {
            runCatching { sftp.rm(tmp) }
            throw e
        }
        if (existingMode != null) {
            val backup = "$remotePath.nanoterm-bak-${System.nanoTime()}"
            sftp.rename(remotePath, backup)
            try {
                sftp.rename(tmp, remotePath)
            } catch (e: IOException) {
                runCatching { sftp.rename(backup, remotePath) }
                runCatching { sftp.rm(tmp) }
                throw e
            }
            runCatching { sftp.rm(backup) }
        } else {
            sftp.rename(tmp, remotePath)
        }
        return written
    }

    /** Append-mode upload used to resume an interrupted transfer of [input] starting at [offset]. */
    fun uploadResume(input: InputStream, remotePath: String, offset: Long, totalBytes: Long, progress: TransferProgress? = null): Long {
        sftp.open(remotePath, EnumSet.of(OpenMode.WRITE, OpenMode.CREAT)).use { file ->
            val out = file.RemoteFileOutputStream(offset, 16)
            return copy(input, out, offset, totalBytes, progress).also { out.close() }
        }
    }

    private fun writeAll(file: RemoteFile, input: InputStream, total: Long, progress: TransferProgress?): Long {
        // Up to 16 unconfirmed writes in flight: much faster than one round trip per packet on mobile links.
        val out = file.RemoteFileOutputStream(0, 16)
        val n = copy(input, out, 0, total, progress)
        out.close()
        return n
    }

    private fun copy(input: InputStream, out: OutputStream, start: Long, total: Long, progress: TransferProgress?): Long {
        val buf = ByteArray(32 * 1024)
        var done = start
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            if (progress != null && !progress.onProgress(done, total)) throw TransferCancelledException()
        }
        out.flush()
        return done - start
    }

    override fun close() = sftp.close()
}
