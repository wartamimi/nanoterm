package com.nanoterm.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY COALESCE(last_connected_at, 0) DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun get(id: Long): ServerEntity?

    @Insert suspend fun insert(server: ServerEntity): Long
    @Update suspend fun update(server: ServerEntity)
    @Delete suspend fun delete(server: ServerEntity)

    @Query("UPDATE servers SET last_connected_at = :at WHERE id = :id")
    suspend fun markConnected(id: Long, at: Long)

    @Query("SELECT COUNT(*) FROM servers WHERE key_id = :keyId")
    suspend fun countUsingKey(keyId: Long): Int
}

@Dao
interface KnownHostDao {
    @Query("SELECT * FROM known_hosts ORDER BY host, port")
    fun observeAll(): Flow<List<KnownHostEntity>>

    /** Blocking: called from the SSH transport thread during key exchange. */
    @Query("SELECT * FROM known_hosts WHERE host = :host COLLATE NOCASE AND port = :port")
    fun findBlocking(host: String, port: Int): List<KnownHostEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertBlocking(entity: KnownHostEntity): Long

    @Delete suspend fun delete(entity: KnownHostEntity)
}

@Dao
interface SshKeyDao {
    @Query("SELECT * FROM ssh_keys ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SshKeyEntity>>

    @Query("SELECT * FROM ssh_keys WHERE id = :id")
    suspend fun get(id: Long): SshKeyEntity?

    @Insert suspend fun insert(key: SshKeyEntity): Long
    @Delete suspend fun delete(key: SshKeyEntity)
}

@Dao
interface SecretDao {
    @Query("SELECT * FROM secrets WHERE id = :id")
    suspend fun get(id: String): SecretEntity?

    @Upsert suspend fun upsert(secret: SecretEntity)

    @Query("DELETE FROM secrets WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM secrets")
    suspend fun deleteAll()
}

@Dao
interface SnippetDao {
    @Query("SELECT * FROM snippets ORDER BY favorite DESC, category, title COLLATE NOCASE")
    fun observeAll(): Flow<List<SnippetEntity>>

    @Query("SELECT COUNT(*) FROM snippets")
    suspend fun count(): Int

    @Upsert suspend fun upsert(snippet: SnippetEntity): Long
    @Insert suspend fun insertAll(snippets: List<SnippetEntity>)
    @Delete suspend fun delete(snippet: SnippetEntity)
}

@Dao
interface CommandHistoryDao {
    @Query("SELECT * FROM command_history ORDER BY executed_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<CommandHistoryEntity>>

    @Insert suspend fun insert(entry: CommandHistoryEntity)

    @Query("DELETE FROM command_history")
    suspend fun clear()
}

@Dao
interface TerminalSessionDao {
    @Query("SELECT * FROM terminal_sessions ORDER BY last_activity_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TerminalSessionEntity>>

    @Upsert suspend fun upsert(session: TerminalSessionEntity)

    @Query("UPDATE terminal_sessions SET ended_at = :at, last_activity_at = :at WHERE id = :id")
    suspend fun markEnded(id: String, at: Long)

    /** Sessions that were open when the process died: their processes/channels are gone. */
    @Query("UPDATE terminal_sessions SET ended_at = :at WHERE ended_at IS NULL")
    suspend fun markAllOpenEnded(at: Long)

    @Query("DELETE FROM terminal_sessions")
    suspend fun clear()
}

@Dao
interface RecentFileDao {
    @Query("SELECT * FROM recent_files ORDER BY opened_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<RecentFileEntity>>

    @Upsert suspend fun upsert(file: RecentFileEntity)
}

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfers ORDER BY started_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransferEntity>>

    @Insert suspend fun insert(t: TransferEntity): Long
    @Update suspend fun update(t: TransferEntity)
}
