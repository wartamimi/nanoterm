package com.nanoterm.app.ui.keys

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.container
import com.nanoterm.app.ui.components.ConfirmDialog
import com.nanoterm.app.ui.components.Panel
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.core.database.KnownHostEntity
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun KnownHostsScreen() {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val hosts by container.database.knownHosts().observeAll().collectAsStateWithLifecycle(emptyList())
    var forgetting by remember { mutableStateOf<KnownHostEntity?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Known hosts", style = MaterialTheme.typography.titleLarge)
            Text(
                "Host keys you trusted. NanoTerm refuses to connect if a server's key changes. Remove a key here only if you know why it changed (for example, the server was reinstalled).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (hosts.isEmpty()) { Spacer(Modifier.height(16.dp)); Text("No trusted hosts yet.") }
        }
        items(hosts, key = { it.id }) { h ->
            Panel {
                Text("${h.host}:${h.port}", style = MaterialTheme.typography.titleMedium)
                Text(h.keyType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(h.fingerprint, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
                Text("Trusted ${DateFormat.getDateTimeInstance().format(Date(h.addedAt))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { forgetting = h }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    forgetting?.let { h ->
        ConfirmDialog(
            title = "Remove trusted key for ${h.host}?",
            text = "The next connection will show the server's key as unknown and ask you to verify its fingerprint again.",
            confirmLabel = "Remove", destructive = true,
            onConfirm = { scope.launch { container.database.knownHosts().delete(h) } },
            onDismiss = { forgetting = null },
        )
    }
}
