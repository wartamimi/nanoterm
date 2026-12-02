package com.nanoterm.app.ui.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.container
import com.nanoterm.app.settings.AppSettings
import com.nanoterm.app.ui.components.SectionLabel
import com.nanoterm.core.model.AuthMethod
import com.nanoterm.core.model.ServerProfile
import com.nanoterm.core.model.ServerProfileValidator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerEditScreen(serverId: Long?, onDone: () -> Unit, onManageKeys: () -> Unit) {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val keys by container.database.sshKeys().observeAll().collectAsStateWithLifecycle(emptyList())

    var loaded by remember { mutableStateOf(serverId == null) }
    var original by remember { mutableStateOf<ServerProfile?>(null) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("22") }
    var username by remember { mutableStateOf("") }
    var auth by remember { mutableStateOf(AuthMethod.PASSWORD) }
    var password by remember { mutableStateOf("") }
    var clearPassword by remember { mutableStateOf(false) }
    var keyId by remember { mutableStateOf<Long?>(null) }
    var directory by remember { mutableStateOf("") }
    var timeout by remember { mutableStateOf("15") }
    var keepAlive by remember { mutableStateOf("30") }
    var useTmux by remember { mutableStateOf(false) }
    var tmuxName by remember { mutableStateOf("nanoterm") }
    var notes by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    LaunchedEffect(serverId) {
        if (serverId == null) {
            val s: AppSettings = container.settings.settings.first()
            port = s.defaultSshPort.toString(); timeout = s.connectTimeoutSeconds.toString(); keepAlive = s.keepAliveSeconds.toString()
        } else {
            container.servers.get(serverId)?.let { p ->
                original = p
                name = p.name; host = p.host; port = p.port.toString(); username = p.username; auth = p.authMethod
                keyId = p.keyId; directory = p.defaultDirectory.orEmpty(); timeout = p.connectTimeoutSeconds.toString()
                keepAlive = p.keepAliveSeconds.toString(); useTmux = p.useTmux; tmuxName = p.tmuxSessionName; notes = p.notes
            }
            loaded = true
        }
    }
    if (!loaded) return

    fun build() = ServerProfile(
        id = original?.id ?: 0, name = name.trim(), host = host.trim(), port = port.toIntOrNull() ?: -1, username = username.trim(),
        authMethod = auth, passwordSecretId = original?.passwordSecretId, keyId = if (auth == AuthMethod.PRIVATE_KEY) keyId else null,
        defaultDirectory = directory.trim().ifEmpty { null }, connectTimeoutSeconds = timeout.toIntOrNull() ?: -1,
        keepAliveSeconds = keepAlive.toIntOrNull() ?: -1, useTmux = useTmux, tmuxSessionName = tmuxName.trim(), notes = notes,
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (serverId == null) "Add server" else "Edit server", style = MaterialTheme.typography.titleLarge)
        Field("Name", name, { name = it }, errors["name"], placeholder = "Production")
        Field("Host", host, { host = it }, errors["host"], placeholder = "203.0.113.10 or vps.example.com", keyboard = KeyboardType.Uri)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("Username", username, { username = it }, errors["username"], Modifier.weight(2f), placeholder = "ubuntu")
            Field("Port", port, { port = it.filter(Char::isDigit) }, errors["port"], Modifier.weight(1f), keyboard = KeyboardType.Number)
        }

        SectionLabel("Authentication", Modifier.padding(top = 8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AuthMethod.entries.forEachIndexed { i, m ->
                SegmentedButton(selected = auth == m, onClick = { auth = m }, shape = SegmentedButtonDefaults.itemShape(i, AuthMethod.entries.size)) {
                    Text(if (m == AuthMethod.PASSWORD) "Password" else "SSH key")
                }
            }
        }
        if (auth == AuthMethod.PASSWORD) {
            OutlinedTextField(
                value = password, onValueChange = { password = it; clearPassword = false },
                label = { Text(if (original?.passwordSecretId != null) "New password (leave blank to keep)" else "Password (optional)") },
                supportingText = { Text("Leave empty to be asked on every connect. Saved passwords are encrypted with the Android Keystore.") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
            )
            if (original?.passwordSecretId != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = clearPassword, onCheckedChange = { clearPassword = it; if (it) password = "" })
                    Text("  Forget the saved password", style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            var expanded by remember { mutableStateOf(false) }
            val selected = keys.firstOrNull { it.id == keyId }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                OutlinedTextField(
                    value = selected?.let { "${it.name} (${it.keyType})" } ?: "", onValueChange = {}, readOnly = true,
                    label = { Text("Private key") }, isError = errors["key"] != null,
                    supportingText = { Text(errors["key"] ?: selected?.fingerprint ?: if (keys.isEmpty()) "No keys yet. Generate or import one first." else "") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    keys.forEach { k -> DropdownMenuItem(text = { Text("${k.name} · ${k.keyType}") }, onClick = { keyId = k.id; expanded = false }) }
                }
            }
            OutlinedButton(onClick = onManageKeys) { Text("Manage SSH keys") }
        }

        SectionLabel("Session", Modifier.padding(top = 8.dp))
        Field("Start directory (optional)", directory, { directory = it }, null, placeholder = "/var/www")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Attach tmux session", style = MaterialTheme.typography.bodyLarge)
                Text("Runs `tmux new -As NAME` so work survives disconnects. Requires tmux on the server.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = useTmux, onCheckedChange = { useTmux = it })
        }
        if (useTmux) Field("tmux session name", tmuxName, { tmuxName = it }, errors["tmux"])
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("Timeout (s)", timeout, { timeout = it.filter(Char::isDigit) }, errors["timeout"], Modifier.weight(1f), keyboard = KeyboardType.Number)
            Field("Keepalive (s)", keepAlive, { keepAlive = it.filter(Char::isDigit) }, errors["keepAlive"], Modifier.weight(1f), keyboard = KeyboardType.Number)
        }
        Field("Notes", notes, { notes = it }, null, singleLine = false)

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDone) { Text("Cancel") }
            Button(onClick = {
                val profile = build()
                val found = ServerProfileValidator.validate(profile)
                errors = found.associate { it.field to it.message }
                if (found.isEmpty()) {
                    val newPassword: CharArray? = when {
                        auth != AuthMethod.PASSWORD -> null
                        clearPassword -> CharArray(0)
                        password.isNotEmpty() -> password.toCharArray()
                        else -> null
                    }
                    password = ""
                    scope.launch {
                        container.servers.save(profile, newPassword)
                        newPassword?.fill('\u0000')
                        onDone()
                    }
                }
            }) { Text("Save") }
        }
    }
}

@Composable
private fun Field(
    label: String, value: String, onChange: (String) -> Unit, error: String?, modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: String? = null, keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, isError = error != null,
        supportingText = error?.let { { Text(it) } }, placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine, keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = modifier,
    )
}
