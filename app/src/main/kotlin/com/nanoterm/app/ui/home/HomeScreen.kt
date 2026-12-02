package com.nanoterm.app.ui.home

import android.os.Build
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.container
import com.nanoterm.app.ui.components.Panel
import com.nanoterm.app.ui.components.SectionLabel
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.core.model.ServerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    onOpenTerminal: () -> Unit,
    onServers: () -> Unit,
    onConnect: (ServerProfile) -> Unit,
    onKeys: () -> Unit,
) {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    val sessions by container.sessions.sessions.collectAsStateWithLifecycle()
    val servers by container.servers.servers.collectAsStateWithLifecycle(emptyList())
    val serverRows by container.database.servers().observeAll().collectAsStateWithLifecycle(emptyList())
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            Text("NanoTerm", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Your Linux. Your VPS. Anywhere.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionLabel("Quick actions")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AssistChip(onClick = { scope.launch { container.sessions.newLocalSession(); onOpenTerminal() } }, label = { Text("New local terminal") })
            AssistChip(onClick = onServers, label = { Text("Connect VPS") })
            AssistChip(onClick = onKeys, label = { Text("New SSH key") })
            if (sessions.isNotEmpty()) AssistChip(onClick = onOpenTerminal, label = { Text("Open terminal (${sessions.size})") })
        }

        val last = serverRows.filter { it.lastConnectedAt != null }.maxByOrNull { it.lastConnectedAt!! }
        Panel {
            SectionLabel("Last connected server")
            if (last == null) {
                Text("None yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(last.name, style = MaterialTheme.typography.titleMedium)
                        Text("${last.username}@${last.host}:${last.port}", fontFamily = Mono, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Connected ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last.lastConnectedAt!!))}", style = MaterialTheme.typography.bodySmall)
                    }
                    servers.firstOrNull { it.id == last.id }?.let { p -> AssistChip(onClick = { onConnect(p) }, label = { Text("Connect") }) }
                }
            }
        }

        Panel {
            SectionLabel("Local runtime")
            Text("Android system shell (/system/bin/sh) with toybox utilities", style = MaterialTheme.typography.bodyMedium)
            Text("Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT} · ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}", fontFamily = Mono, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("BusyBox, packages and Linux distributions: not installed (planned, Phase 5)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            storage?.let { Spacer(Modifier.height(6.dp)); Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        Panel {
            SectionLabel("Recent sessions")
            if (recent.isEmpty()) Text("No sessions yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            recent.forEach { r ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(r.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (r.endedAt == null) "open" else "ended") + " · " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(r.lastActivityAt)),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun dirSize(dir: File): Long = dir.walkTopDown().onFail { _, _ -> }.filter { it.isFile }.sumOf { it.length() }
