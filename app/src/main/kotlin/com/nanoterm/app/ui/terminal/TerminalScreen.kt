package com.nanoterm.app.ui.terminal

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.container
import com.nanoterm.app.session.NanoTermSession
import com.nanoterm.app.session.SessionKind
import com.nanoterm.app.session.SessionState
import com.nanoterm.app.session.TerminalScreenListener
import com.nanoterm.app.settings.AppSettings
import com.nanoterm.app.ui.components.ConfirmDialog
import com.nanoterm.app.ui.components.EmptyState
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.app.ui.theme.NtColors
import com.nanoterm.core.model.ServerProfile
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.launch

/** CTRL/ALT toggles from the toolbar; consumed by the next key, like a sticky modifier. */
class ModifierKeys {
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)

    fun consumeCtrl(): Boolean = ctrl.also { if (it) ctrl = false }
    fun consumeAlt(): Boolean = alt.also { if (it) alt = false }
}

@Composable
fun TerminalScreen(onConnectServer: () -> Unit, onReconnect: (ServerProfile) -> Unit) {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    val sessions by container.sessions.sessions.collectAsStateWithLifecycle()
    val activeId by container.sessions.activeId.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val active = sessions.firstOrNull { it.id == activeId } ?: sessions.lastOrNull()

    if (active == null) {
        EmptyState(
            title = "No open sessions",
            body = "Start a shell on this device, or connect to a server over SSH.",
        ) {
            Button(onClick = { scope.launch { container.sessions.newLocalSession() } }) { Text("New local terminal") }
            OutlinedButton(onClick = onConnectServer) { Text("Connect to server") }
        }
        return
    }

    val keys = remember { ModifierKeys() }
    var view by remember { mutableStateOf<TerminalView?>(null) }

    Column(Modifier.fillMaxSize().background(NtColors.Background)) {
        SessionTabs(
            sessions = sessions,
            activeId = active.id,
            onSelect = { container.sessions.setActive(it) },
            onNewLocal = { scope.launch { container.sessions.newLocalSession() } },
            onConnectServer = onConnectServer,
        )
        ActiveSessionBar(
            session = active,
            onReconnect = { active.server?.let(onReconnect) },
            onFontSize = { delta -> scope.launch { container.settings.setFontSize(settings.terminalFontSizeSp + delta) } },
            onReset = { active.terminal.reset() },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            TerminalViewHost(
                session = active.terminal,
                fontSizeSp = settings.terminalFontSizeSp,
                keepScreenOn = settings.keepScreenOnInTerminal,
                keys = keys,
                onViewCreated = { view = it },
                onPinchFontSize = { bigger ->
                    scope.launch { container.settings.setFontSize(settings.terminalFontSizeSp + if (bigger) 1 else -1) }
                },
            )
        }
        if (settings.showKeyboardToolbar) KeyboardToolbar(keys) { view }
    }
}

@Composable
private fun SessionTabs(
    sessions: List<NanoTermSession>,
    activeId: String,
    onSelect: (String) -> Unit,
    onNewLocal: () -> Unit,
    onConnectServer: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            sessions.forEach { s ->
                val name by s.name.collectAsStateWithLifecycle()
                val state by s.state.collectAsStateWithLifecycle()
                val selected = s.id == activeId
                Row(
                    Modifier.clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                        .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { onSelect(s.id) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(stateColor(state)))
                    Spacer(Modifier.width(6.dp))
                    Text(name, fontFamily = Mono, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Add, contentDescription = "New session") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("New local terminal") }, onClick = { menu = false; onNewLocal() })
                DropdownMenuItem(text = { Text("Connect to server…") }, onClick = { menu = false; onConnectServer() })
            }
        }
    }
}

private fun stateColor(state: SessionState) = when (state) {
    SessionState.RUNNING -> NtColors.Success
    SessionState.CONNECTING -> NtColors.Warning
    SessionState.DISCONNECTED, SessionState.FAILED -> NtColors.Accent
    SessionState.ENDED -> NtColors.TextMuted
}

@Composable
private fun ActiveSessionBar(session: NanoTermSession, onReconnect: () -> Unit, onFontSize: (Int) -> Unit, onReset: () -> Unit) {
    val container = LocalContext.current.container
    val state by session.state.collectAsStateWithLifecycle()
    val name by session.name.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    val subtitle = when (session.kind) {
        SessionKind.LOCAL -> "local · /system/bin/sh"
        SessionKind.SSH -> session.server!!.let { "${it.username}@${it.host}:${it.port}" + if (it.useTmux) " · tmux" else "" }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "$subtitle · ${state.name.lowercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (session.kind == SessionKind.SSH && (state == SessionState.DISCONNECTED || state == SessionState.FAILED || state == SessionState.ENDED)) {
            TextButton(onClick = onReconnect) { Text("Reconnect") }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Session menu") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                DropdownMenuItem(text = { Text("Larger text") }, onClick = { menu = false; onFontSize(1) })
                DropdownMenuItem(text = { Text("Smaller text") }, onClick = { menu = false; onFontSize(-1) })
                DropdownMenuItem(text = { Text("Reset terminal") }, onClick = { menu = false; onReset() })
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Close session", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Filled.Close, null) },
                    onClick = {
                        menu = false
                        if (session.terminal.isRunning) confirmClose = true else container.sessions.close(session.id)
                    },
                )
            }
        }
    }
    if (renaming) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename session") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { container.sessions.rename(session.id, text.trim()); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (confirmClose) {
        ConfirmDialog(
            title = "Close \"$name\"?",
            text = if (session.kind == SessionKind.LOCAL) "The shell and any programs running in it will be killed."
            else "The SSH connection will be closed. Remote programs not running in tmux or similar will stop.",
            confirmLabel = "Close",
            destructive = true,
            onConfirm = { container.sessions.close(session.id) },
            onDismiss = { confirmClose = false },
        )
    }
}

@Composable
private fun TerminalViewHost(
    session: TerminalSession,
    fontSizeSp: Int,
    keepScreenOn: Boolean,
    keys: ModifierKeys,
    onViewCreated: (TerminalView) -> Unit,
    onPinchFontSize: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val container = context.container
    val density = LocalDensity.current
    val fontPx = with(density) { fontSizeSp.sp.toPx() }.toInt()
    var viewRef by remember { mutableStateOf<TerminalView?>(null) }

    DisposableEffect(viewRef) {
        val v = viewRef
        val listener = object : TerminalScreenListener {
            override fun onScreenUpdated(session: TerminalSession) {
                if (v != null && v.currentSession === session) v.onScreenUpdated()
            }
            override fun onSessionFinished(session: TerminalSession) {
                if (v != null && v.currentSession === session) v.onScreenUpdated()
            }
        }
        container.sessions.screenListener = listener
        onDispose { if (container.sessions.screenListener === listener) container.sessions.screenListener = null }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            TerminalView(ctx, null).apply {
                setTerminalViewClient(NtTerminalViewClient(ctx, this, keys, onPinchFontSize))
                isFocusable = true
                isFocusableInTouchMode = true
                setTextSize(fontPx)
                tag = fontPx
                viewRef = this
                onViewCreated(this)
            }
        },
        update = { v ->
            if (v.tag != fontPx) { v.setTextSize(fontPx); v.tag = fontPx }
            v.keepScreenOn = keepScreenOn
            if (v.currentSession !== session) {
                v.attachSession(session)
                v.onScreenUpdated()
            }
            v.requestFocus()
        },
    )
}

private class NtTerminalViewClient(
    private val context: Context,
    private val view: TerminalView,
    private val keys: ModifierKeys,
    private val onPinchFontSize: (Boolean) -> Unit,
) : TerminalViewClient {
    override fun onScale(scale: Float): Float {
        if (scale < 0.9f || scale > 1.1f) {
            onPinchFontSize(scale > 1f)
            return 1.0f
        }
        return scale
    }
    override fun onSingleTapUp(e: MotionEvent?) {
        view.requestFocus()
        context.getSystemService(InputMethodManager::class.java)?.showSoftInput(view, 0)
    }
    override fun shouldBackButtonBeMappedToEscape() = false
    // Character-based input: predictive keyboards otherwise send whole words and corrections.
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) = Unit
    override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?) = false
    override fun onKeyUp(keyCode: Int, e: KeyEvent?) = false
    override fun onLongPress(event: MotionEvent?) = false
    override fun readControlKey() = keys.consumeCtrl()
    override fun readAltKey() = keys.consumeAlt()
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?) = false
    override fun onEmulatorSet() = Unit
    override fun logError(tag: String?, message: String?) { Log.e(tag, message ?: "") }
    override fun logWarn(tag: String?, message: String?) { Log.w(tag, message ?: "") }
    override fun logInfo(tag: String?, message: String?) { Log.i(tag, message ?: "") }
    override fun logDebug(tag: String?, message: String?) { Log.d(tag, message ?: "") }
    override fun logVerbose(tag: String?, message: String?) { Log.v(tag, message ?: "") }
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
    override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "stack trace", e) }
}

/**
 * ESC | TAB | CTRL | ALT | CTRL+C | CTRL+D | CTRL+Z | ↑ | ↓ | ← | →
 * Keys go through TerminalView's key handling (KeyHandler), so arrows honour application cursor
 * mode (vim, less, htop) and control keys are encoded exactly like a hardware keyboard's.
 */
@Composable
private fun KeyboardToolbar(keys: ModifierKeys, view: () -> TerminalView?) {
    fun withView(block: (TerminalView) -> Unit) {
        val v = view() ?: return
        if (v.currentSession?.emulator == null) return
        block(v)
    }
    fun special(keyCode: Int) = withView { v ->
        var mod = 0
        if (keys.consumeCtrl()) mod = mod or KeyHandler.KEYMOD_CTRL
        if (keys.consumeAlt()) mod = mod or KeyHandler.KEYMOD_ALT
        v.handleKeyCode(keyCode, mod)
    }
    fun control(letter: Char) = withView { v ->
        v.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD, letter.code, true, keys.consumeAlt())
    }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).horizontalScroll(rememberScrollState()).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToolbarKey("ESC") { special(KeyEvent.KEYCODE_ESCAPE) }
        ToolbarKey("TAB") { special(KeyEvent.KEYCODE_TAB) }
        ToolbarKey("CTRL", active = keys.ctrl) { keys.ctrl = !keys.ctrl }
        ToolbarKey("ALT", active = keys.alt) { keys.alt = !keys.alt }
        ToolbarKey("^C") { control('c') }
        ToolbarKey("^D") { control('d') }
        ToolbarKey("^Z") { control('z') }
        ToolbarKey("↑") { special(KeyEvent.KEYCODE_DPAD_UP) }
        ToolbarKey("↓") { special(KeyEvent.KEYCODE_DPAD_DOWN) }
        ToolbarKey("←") { special(KeyEvent.KEYCODE_DPAD_LEFT) }
        ToolbarKey("→") { special(KeyEvent.KEYCODE_DPAD_RIGHT) }
    }
}

@Composable
private fun ToolbarKey(label: String, active: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.height(38.dp).clip(RoundedCornerShape(6.dp))
            .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (active) Color.White else MaterialTheme.colorScheme.onSurface)
    }
}
