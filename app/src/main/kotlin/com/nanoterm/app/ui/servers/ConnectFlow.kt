package com.nanoterm.app.ui.servers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.nanoterm.app.AppContainer
import com.nanoterm.app.container
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.core.model.AuthMethod
import com.nanoterm.core.model.ServerProfile
import com.nanoterm.ssh.PresentedHostKey
import com.nanoterm.ssh.SshAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface AuthResolution {
    class Ready(val auth: SshAuth) : AuthResolution
    data object NeedPassword : AuthResolution
    class Error(val message: String) : AuthResolution
}

private suspend fun resolveAuth(container: AppContainer, profile: ServerProfile): AuthResolution = withContext(Dispatchers.IO) {
    when (profile.authMethod) {
        AuthMethod.PASSWORD -> profile.passwordSecretId?.let { container.secretStore.get(it) }
            ?.let { AuthResolution.Ready(SshAuth.Password(it)) } ?: AuthResolution.NeedPassword
        AuthMethod.PRIVATE_KEY -> {
            val key = profile.keyId?.let { container.database.sshKeys().get(it) }
                ?: return@withContext AuthResolution.Error("The private key for this server no longer exists. Edit the server and choose a key.")
            val pem = container.secretStore.getBytes(key.privateKeySecretId)
                ?: return@withContext AuthResolution.Error("The stored private key could not be read.")
            val passphrase = key.passphraseSecretId?.let { container.secretStore.get(it) }
            val text = String(pem, Charsets.UTF_8).also { pem.fill(0) }
            AuthResolution.Ready(SshAuth.PrivateKey(text, passphrase))
        }
    }
}

/**
 * Resolves credentials for [profile] (asking for a password if none is saved), then opens an SSH
 * terminal session. Shows nothing when it can proceed without input.
 */
@Composable
fun ConnectFlow(profile: ServerProfile, onStarted: () -> Unit, onFinished: () -> Unit) {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var needPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(profile) {
        when (val r = resolveAuth(container, profile)) {
            is AuthResolution.Ready -> {
                container.sessions.newSshSession(profile, r.auth)
                onStarted(); onFinished()
            }
            AuthResolution.NeedPassword -> needPassword = true
            is AuthResolution.Error -> error = r.message
        }
    }

    if (needPassword) {
        var password by remember { mutableStateOf("") }
        var savePassword by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onFinished,
            title = { Text("Password for ${profile.username}@${profile.host}") },
            text = {
                Column {
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        label = { Text("Password") },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = savePassword, onCheckedChange = { savePassword = it })
                        Text("Save (encrypted with Android Keystore)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = password.isNotEmpty(), onClick = {
                    val chars = password.toCharArray()
                    password = ""
                    scope.launch {
                        if (savePassword) withContext(Dispatchers.IO) { container.servers.save(profile, chars.copyOf()) }
                        val saved = if (savePassword) container.servers.get(profile.id) ?: profile else profile
                        container.sessions.newSshSession(saved, SshAuth.Password(chars))
                        onStarted(); onFinished()
                    }
                }) { Text("Connect") }
            },
            dismissButton = { TextButton(onClick = onFinished) { Text("Cancel") } },
        )
    }
    error?.let {
        AlertDialog(
            onDismissRequest = onFinished,
            title = { Text("Cannot connect") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = onFinished) { Text("OK") } },
        )
    }
}

/** Asks the user to trust a host key seen for the first time. Shows the SHA-256 fingerprint. */
@Composable
fun HostKeyDialog(key: PresentedHostKey, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text("Unknown host") },
        text = {
            Column {
                Text("The authenticity of ${key.host}:${key.port} can't be established yet. Compare this fingerprint with the one on the server (ssh-keygen -lf /etc/ssh/ssh_host_${key.keyType.removePrefix("ssh-").substringBefore('-')}_key.pub).")
                Spacer(Modifier.height(12.dp))
                Text(key.keyType, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
                Text(key.fingerprintSha256, fontFamily = Mono, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text("Trust and connect") } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text("Cancel") } },
    )
}
