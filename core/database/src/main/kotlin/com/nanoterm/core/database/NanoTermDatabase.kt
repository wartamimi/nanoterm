package com.nanoterm.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ServerEntity::class, KnownHostEntity::class, SshKeyEntity::class, SecretEntity::class,
        SnippetEntity::class, CommandHistoryEntity::class, TerminalSessionEntity::class,
        RecentFileEntity::class, TransferEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class NanoTermDatabase : RoomDatabase() {
    abstract fun servers(): ServerDao
    abstract fun knownHosts(): KnownHostDao
    abstract fun sshKeys(): SshKeyDao
    abstract fun secrets(): SecretDao
    abstract fun snippets(): SnippetDao
    abstract fun commandHistory(): CommandHistoryDao
    abstract fun terminalSessions(): TerminalSessionDao
    abstract fun recentFiles(): RecentFileDao
    abstract fun transfers(): TransferDao

    companion object {
        const val NAME = "nanoterm.db"

        fun create(context: Context): NanoTermDatabase =
            Room.databaseBuilder(context.applicationContext, NanoTermDatabase::class.java, NAME).build()
    }
}
