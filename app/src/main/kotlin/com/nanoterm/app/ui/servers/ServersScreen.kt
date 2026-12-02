package com.nanoterm.app.ui.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.container
import com.nanoterm.app.ui.components.ConfirmDialog
import com.nanoterm.app.ui.components.EmptyState
import com.nanoterm.app.ui.components.Panel
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.core.model.AuthMethod
import com.nanoterm.core.model.ServerProfile
import kotlinx.coroutines.launch

@Composable
fun ServersScreen(onAdd: () -> Unit, onEdit: (Long) -> Unit, onConnect: (ServerProfile) -> Unit) {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val servers by container.servers.servers.collectAsStateWithLifecycle(emptyList())
    var deleting by remember { mutableStateOf<ServerProfile?>(null) }

    Box(Modifier.fillMaxSize()) {
        if (servers.isEmpty()) {
            EmptyState("No servers yet", "Add a VPS with its address, username and a password or SSH key. Credentials are encrypted with the Android Keystore.") {
                Button(onClick = onAdd) { Text("Add server") }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(servers, key = { it.id }) { s ->
                    ServerRow(s, onConnect = { onConnect(s) }, onEdit = { onEdit(s.id) }, onDelete = { deleting = s })
                }
            }
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add server") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
    deleting?.let { s ->
        ConfirmDialog(
            title = "Delete ${s.name}?",
            text = "The profile and its saved password are removed from this device. Trusted host keys and SSH keys are kept.",
            confirmLabel = "Delete", destructive = true,
            onConfirm = { scope.launch { container.servers.delete(s.id) } },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ServerRow(s: ServerProfile, onConnect: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${s.username}@${s.host}:${s.port}", fontFamily = Mono, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(if (s.authMethod == AuthMethod.PASSWORD) (if (s.passwordSecretId != null) "password saved" else "password asked") else "SSH key")
                        if (s.useTmux) append(" · tmux ${s.tmuxSessionName}")
                    },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onConnect) { Text("Connect") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}
