package com.nanoterm.app.ui.home

import android.os.Build
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.container
import com.nanoterm.app.ui.components.ActionTile
import com.nanoterm.app.ui.components.Monogram
import com.nanoterm.app.ui.components.Panel
import com.nanoterm.app.ui.components.Pill
import com.nanoterm.app.ui.components.SectionLabel
import com.nanoterm.app.ui.components.StatTile
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.app.ui.theme.NtColors
import com.nanoterm.core.model.ServerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(
    onOpenTerminal: () -> Unit,
    onServers: () -> Unit,
    onConnect: (ServerProfile) -> Unit,
    onKeys: () -> Unit,
    onAddServer: () -> Unit,
    onKnownHosts: () -> Unit,
) {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    val sessions by container.sessions.sessions.collectAsStateWithLifecycle()
    val servers by container.servers.servers.collectAsStateWithLifecycle(emptyList())
    val serverRows by container.database.servers().observeAll().collectAsStateWithLifecycle(emptyList())
    val keys by container.database.sshKeys().observeAll().collectAsStateWithLifecycle(emptyList())
    val recent by container.database.terminalSessions().observeRecent(5).collectAsStateWithLifecycle(emptyList())
    var storage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        // Cheap one-shot measurement; nothing runs in the background.
        storage = withContext(Dispatchers.IO) {
            val appBytes = dirSize(context.filesDir) + dirSize(context.cacheDir)
            val stat = StatFs(context.filesDir.absolutePath)
            "App data ${Formatter.formatShortFileSize(context, appBytes)} · Free ${Formatter.formatShortFileSize(context, stat.availableBytes)}"
        }
    }
    val newLocal: () -> Unit = { scope.launch { container.sessions.newLocalSession(); onOpenTerminal() } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Hero
        Row(verticalAlignment = Alignment.CenterVertically) {
            Monogram(">_", size = 36.dp, accent = true)
            Spacer(Modifier.width(10.dp))
            Text("NanoTerm", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.weight(1f))
            Pill(
                if (sessions.isEmpty()) "Idle" else "${sessions.size} live",
                dot = if (sessions.isEmpty()) NtColors.TextMuted else NtColors.Success,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Terminal + VPS", accent = true)
            Text(
                buildAnnotatedString {
                    append("Your Linux. Your VPS. ")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("Anywhere.") }
                },
                style = MaterialTheme.typography.displaySmall,
            )
            Text(
                "A real shell on this phone and real SSH to your servers. No root, no server agent.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = newLocal) { Text("New terminal") }
                OutlinedButton(onClick = if (servers.isEmpty()) onAddServer else onServers) { Text(if (servers.isEmpty()) "Add a server" else "Connect VPS") }
            }
        }

        // Counters
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(sessions.size.toString(), "open sessions", Modifier.weight(1f))
            StatTile(servers.size.toString(), "servers", Modifier.weight(1f))
            StatTile(keys.size.toString(), "SSH keys", Modifier.weight(1f))
        }

        // Last server, styled like a connection card
        val last = serverRows.filter { it.lastConnectedAt != null }.maxByOrNull { it.lastConnectedAt!! }
        if (last != null) {
            val live = sessions.any { it.server?.id == last.id }
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Monogram(last.name, size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(last.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${last.username}@${last.host}:${last.port}", fontFamily = Mono, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Pill(if (live) "Session open" else "Last used", dot = if (live) NtColors.Success else NtColors.TextMuted)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last.lastConnectedAt!!)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                    servers.firstOrNull { it.id == last.id }?.let { p ->
                        Button(onClick = { if (live) onOpenTerminal() else onConnect(p) }) { Text(if (live) "Open" else "Connect") }
                    }
                }
            }
        }

        // Action grid
        SectionLabel("Quick actions")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("Local terminal", "Shell on this device", "Lt", Modifier.weight(1f), accent = true, onClick = newLocal)
                ActionTile("Connect VPS", "SSH to a saved server", "Vp", Modifier.weight(1f), onClick = onServers)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("SSH keys", "Generate or import", "Ke", Modifier.weight(1f), onClick = onKeys)
                ActionTile("Known hosts", "Trusted fingerprints", "Kh", Modifier.weight(1f), onClick = onKnownHosts)
            }
        }

        // Runtime + recent
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Local runtime", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Pill("Ready", dot = NtColors.Success)
            }
            Spacer(Modifier.height(6.dp))
            Text("Android shell (/system/bin/sh) with toybox", style = MaterialTheme.typography.bodyMedium)
            Text("Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT} · ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}",
                fontFamily = Mono, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("BusyBox, packages and Linux distros: not installed yet (Phase 5)", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            storage?.let { Spacer(Modifier.height(6.dp)); Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        if (recent.isNotEmpty()) {
            Panel {
                Text("Recent sessions", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                recent.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Monogram(r.name, size = 28.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(r.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Pill(
                            (if (r.endedAt == null) "open · " else "") + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(r.lastActivityAt)),
                            dot = if (r.endedAt == null) NtColors.Success else null,
                        )
                    }
                }
            }
        }
    }
}

private fun dirSize(dir: File): Long = dir.walkTopDown().onFail { _, _ -> }.filter { it.isFile }.sumOf { it.length() }
