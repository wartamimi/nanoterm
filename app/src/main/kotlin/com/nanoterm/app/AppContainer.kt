package com.nanoterm.app

import android.content.Context
import com.nanoterm.app.session.HostKeyBroker
import com.nanoterm.app.session.SessionManager
import com.nanoterm.app.settings.SettingsRepository
import com.nanoterm.core.database.NanoTermDatabase
import com.nanoterm.core.database.RoomKnownHostStore
import com.nanoterm.core.database.SecretStore
import com.nanoterm.core.database.ServerRepository
import com.nanoterm.core.security.SecretCipher
import com.nanoterm.localruntime.LocalRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container: the graph is small enough that a DI framework would only add weight. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: NanoTermDatabase by lazy { NanoTermDatabase.create(appContext) }
    val secretStore: SecretStore by lazy { SecretStore(database.secrets(), SecretCipher()) }
    val servers: ServerRepository by lazy { ServerRepository(database, secretStore) }
    val knownHosts: RoomKnownHostStore by lazy { RoomKnownHostStore(database.knownHosts()) }
    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }
    val localRuntime: LocalRuntime by lazy { LocalRuntime(appContext) }
    val hostKeyBroker = HostKeyBroker()
    val sessions: SessionManager by lazy { SessionManager(this) }

    fun onAppStart() {
        appScope.launch(Dispatchers.IO) {
            // A new process means any previously open sessions are gone; record that honestly.
            database.terminalSessions().markAllOpenEnded(System.currentTimeMillis())
        }
    }
}

val Context.container: AppContainer get() = (applicationContext as NanoTermApplication).container
