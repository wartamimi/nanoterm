package com.nanoterm.app.session

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import com.nanoterm.app.AppContainer
import com.nanoterm.core.database.TerminalSessionEntity
import com.nanoterm.core.model.ServerProfile
import com.nanoterm.ssh.SshAuth
import com.nanoterm.ssh.SshConnectOptions
import com.nanoterm.ssh.SshEndpoint
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class SessionKind { LOCAL, SSH }

enum class SessionState { CONNECTING, RUNNING, DISCONNECTED, ENDED, FAILED }

class NanoTermSession(
    val id: String,
    name: String,
    val kind: SessionKind,
    val server: ServerProfile?,
    val createdAt: Long,
) {
    lateinit var terminal: TerminalSession
        internal set
    val name = MutableStateFlow(name)
    val state = MutableStateFlow(if (kind == SessionKind.LOCAL) SessionState.RUNNING else SessionState.CONNECTING)
    val statusMessage = MutableStateFlow<String?>(null)
    @Volatile var lastActivity: Long = createdAt
        internal set
}

/** Receives screen updates for the terminal currently on screen. */
interface TerminalScreenListener {
    fun onScreenUpdated(session: TerminalSession)
    fun onSessionFinished(session: TerminalSession)
}

/**
 * Owns all open terminal sessions. Sessions live as long as the process: switching tabs or leaving
 * the terminal screen never stops them. A foreground service runs while at least one session is open
 * so Android is less likely to kill the process in the background (it still can; see docs).
 */
class SessionManager(private val container: AppContainer) {

    private val context: Context get() = container.appContext
    private val _sessions = MutableStateFlow<List<NanoTermSession>>(emptyList())
    val sessions: StateFlow<List<NanoTermSession>> = _sessions
    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId

    @Volatile var screenListener: TerminalScreenListener? = null

    private val client = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            find(changedSession)?.lastActivity = System.currentTimeMillis()
            screenListener?.onScreenUpdated(changedSession)
        }
        override fun onTitleChanged(changedSession: TerminalSession) = Unit
        override fun onSessionFinished(finishedSession: TerminalSession) {
            val s = find(finishedSession) ?: return
            if (s.kind == SessionKind.LOCAL) s.state.value = SessionState.ENDED
            persist(s, ended = true)
            screenListener?.onSessionFinished(finishedSession)
        }
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            val cm = context.getSystemService(ClipboardManager::class.java) ?: return
            cm.setPrimaryClip(ClipData.newPlainText("NanoTerm", text ?: ""))
        }
        override fun onPasteTextFromClipboard(session: TerminalSession?) {
            val cm = context.getSystemService(ClipboardManager::class.java) ?: return
            val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() ?: return
            session?.emulator?.paste(text)
        }
        override fun onBell(session: TerminalSession) = Unit
        override fun onColorsChanged(session: TerminalSession) { screenListener?.onScreenUpdated(session) }
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        override fun setTerminalShellPid(session: TerminalSession, pid: Int) = Unit
        override fun getTerminalCursorStyle(): Int? = null
        override fun logError(tag: String?, message: String?) { Log.e(tag, message ?: "") }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag, message ?: "") }
        override fun logInfo(tag: String?, message: String?) { Log.i(tag, message ?: "") }
        override fun logDebug(tag: String?, message: String?) { Log.d(tag, message ?: "") }
        override fun logVerbose(tag: String?, message: String?) { Log.v(tag, message ?: "") }
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "stack trace", e) }
    }

    private fun find(t: TerminalSession) = _sessions.value.firstOrNull { it.terminal === t }

    fun get(id: String?): NanoTermSession? = _sessions.value.firstOrNull { it.id == id }

    fun setActive(id: String) { if (get(id) != null) _activeId.value = id }

    private suspend fun scrollback(): Int = container.settings.settings.first().scrollbackRows

    suspend fun newLocalSession(): NanoTermSession {
        val count = _sessions.value.count { it.kind == SessionKind.LOCAL } + 1
        val s = NanoTermSession(UUID.randomUUID().toString(), if (count == 1) "Local" else "Local $count", SessionKind.LOCAL, null, System.currentTimeMillis())
        s.terminal = TerminalSession(container.localRuntime.newShellTransport(), scrollback(), client)
        add(s)
        return s
    }

    /** [auth] is consumed (wiped) by the transport once the connection attempt finishes. */
    suspend fun newSshSession(profile: ServerProfile, auth: SshAuth): NanoTermSession {
        val s = NanoTermSession(UUID.randomUUID().toString(), profile.name, SessionKind.SSH, profile, System.currentTimeMillis())
        val transport = SshTerminalTransport(
            endpoint = SshEndpoint(profile.host, profile.port, profile.username),
            auth = auth,
            options = SshConnectOptions(profile.connectTimeoutSeconds * 1000, profile.keepAliveSeconds),
            knownHosts = container.knownHosts,
            hostKeyPrompt = container.hostKeyBroker.prompt,
            startDirectory = profile.defaultDirectory,
            tmuxSession = if (profile.useTmux) profile.tmuxSessionName else null,
        ) { state, message ->
            s.state.value = state
            s.statusMessage.value = message
            if (state == SessionState.RUNNING) container.appScope.launch(Dispatchers.IO) { container.servers.markConnected(profile.id) }
        }
        s.terminal = TerminalSession(transport, scrollback(), client)
        add(s)
        return s
    }

    private fun add(s: NanoTermSession) {
        s.terminal.mSessionName = s.name.value
        _sessions.update { it + s }
        _activeId.value = s.id
        persist(s, ended = false)
        TerminalSessionService.update(context, _sessions.value.size)
    }

    fun rename(id: String, name: String) {
        val s = get(id) ?: return
        s.name.value = name.ifBlank { s.name.value }
        s.terminal.mSessionName = s.name.value
        persist(s, ended = !s.terminal.isRunning && s.terminal.isFinished)
    }

    /** Ends the process / closes the channel and removes the tab. */
    fun close(id: String) {
        val s = get(id) ?: return
        s.terminal.finishIfRunning()
        _sessions.update { list -> list.filterNot { it.id == id } }
        if (_activeId.value == id) _activeId.value = _sessions.value.lastOrNull()?.id
        persist(s, ended = true)
        TerminalSessionService.update(context, _sessions.value.size)
    }

    fun closeAll() {
        _sessions.value.map { it.id }.forEach(::close)
    }

    private fun persist(s: NanoTermSession, ended: Boolean) {
        container.appScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            container.database.terminalSessions().upsert(
                TerminalSessionEntity(
                    id = s.id, name = s.name.value, kind = s.kind.name.lowercase(), serverId = s.server?.id,
                    createdAt = s.createdAt, lastActivityAt = maxOf(s.lastActivity, if (ended) now else 0),
                    lastCwd = runCatching { s.terminal.cwd }.getOrNull(), endedAt = if (ended) now else null,
                )
            )
        }
    }
}
