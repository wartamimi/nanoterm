package com.nanoterm.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Saved VPS profile. No secret material: credentials are referenced by id in [SecretEntity]. */
@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    @ColumnInfo(name = "auth_method") val authMethod: String,
    @ColumnInfo(name = "password_secret_id") val passwordSecretId: String?,
    @ColumnInfo(name = "key_id") val keyId: Long?,
    @ColumnInfo(name = "default_directory") val defaultDirectory: String?,
    @ColumnInfo(name = "connect_timeout_s") val connectTimeoutSeconds: Int,
    @ColumnInfo(name = "keepalive_s") val keepAliveSeconds: Int,
    @ColumnInfo(name = "use_tmux") val useTmux: Boolean,
    @ColumnInfo(name = "tmux_session") val tmuxSessionName: String,
    val notes: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "last_connected_at") val lastConnectedAt: Long? = null,
)

/** Trusted SSH host keys (the app's known_hosts). */
@Entity(tableName = "known_hosts", indices = [Index(value = ["host", "port", "key_type"], unique = true)])
data class KnownHostEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val host: String,
    val port: Int,
    @ColumnInfo(name = "key_type") val keyType: String,
    @ColumnInfo(name = "public_key") val publicKeyBase64: String,
    val fingerprint: String,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

/** SSH key pair. The private key is stored encrypted in [SecretEntity] under [privateKeySecretId]. */
@Entity(tableName = "ssh_keys")
data class SshKeyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "key_type") val keyType: String,
    @ColumnInfo(name = "public_key_line") val publicKeyLine: String,
    val fingerprint: String,
    @ColumnInfo(name = "private_key_secret_id") val privateKeySecretId: String,
    @ColumnInfo(name = "passphrase_secret_id") val passphraseSecretId: String?,
    @ColumnInfo(name = "passphrase_protected") val passphraseProtected: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

/** Keystore-encrypted blobs (passwords, private keys, passphrases). Excluded from backups. */
@Entity(tableName = "secrets")
data class SecretEntity(
    @PrimaryKey val id: String,
    val ciphertext: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?) = other is SecretEntity && other.id == id
    override fun hashCode() = id.hashCode()
}

@Entity(tableName = "snippets", indices = [Index("category")])
data class SnippetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val command: String,
    val category: String,
    val description: String = "",
    val favorite: Boolean = false,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
)

/** Commands NanoTerm itself ran (snippets, quick actions). Shell history stays in the shell. */
@Entity(
    tableName = "command_history",
    indices = [Index("server_id"), Index("executed_at")],
    foreignKeys = [ForeignKey(entity = ServerEntity::class, parentColumns = ["id"], childColumns = ["server_id"], onDelete = ForeignKey.SET_NULL)],
)
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "local" or "remote" */
    val environment: String,
    @ColumnInfo(name = "server_id") val serverId: Long?,
    val command: String,
    @ColumnInfo(name = "executed_at") val executedAt: Long = System.currentTimeMillis(),
)

/** Terminal session metadata, used for "recent sessions" and to restore tabs after process death. */
@Entity(tableName = "terminal_sessions", indices = [Index("last_activity_at")])
data class TerminalSessionEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** "local" or "ssh" */
    val kind: String,
    @ColumnInfo(name = "server_id") val serverId: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "last_activity_at") val lastActivityAt: Long,
    @ColumnInfo(name = "last_cwd") val lastCwd: String?,
    @ColumnInfo(name = "ended_at") val endedAt: Long? = null,
)

@Entity(tableName = "recent_files", indices = [Index(value = ["location", "server_id", "path"], unique = true)])
data class RecentFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "local" or "remote" */
    val location: String,
    @ColumnInfo(name = "server_id") val serverId: Long?,
    val path: String,
    @ColumnInfo(name = "opened_at") val openedAt: Long,
)

@Entity(tableName = "transfers", indices = [Index("server_id"), Index("started_at")])
data class TransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "server_id") val serverId: Long,
    /** "upload" or "download" */
    val direction: String,
    @ColumnInfo(name = "local_uri") val localUri: String,
    @ColumnInfo(name = "remote_path") val remotePath: String,
    @ColumnInfo(name = "bytes_total") val bytesTotal: Long,
    @ColumnInfo(name = "bytes_done") val bytesDone: Long,
    /** queued, running, done, failed, cancelled */
    val status: String,
    val error: String?,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "finished_at") val finishedAt: Long?,
)
