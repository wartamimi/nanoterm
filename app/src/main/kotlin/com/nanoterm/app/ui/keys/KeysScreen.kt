package com.nanoterm.app.ui.keys

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.container
import com.nanoterm.app.ui.components.ConfirmDialog
import com.nanoterm.app.ui.components.Panel
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.core.database.SshKeyEntity
import com.nanoterm.ssh.SshKeyAlgorithm
import com.nanoterm.ssh.SshKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun KeysScreen() {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    val keys by container.database.sshKeys().observeAll().collectAsStateWithLifecycle(emptyList())
    var generating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SshKeyEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("public key", text))
        message = "Public key copied. Add it to ~/.ssh/authorized_keys on the server."
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("SSH keys", style = MaterialTheme.typography.titleLarge)
            Text(
                "Private keys never leave this device. They are stored encrypted with a key held by the Android Keystore.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { generating = true }) { Text("Generate key") }
                OutlinedButton(onClick = { importing = true }) { Text("Import key") }
            }
            message?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        }
        items(keys, key = { it.id }) { k ->
            Panel {
                Text(k.name, style = MaterialTheme.typography.titleMedium)
                Text("${k.keyType}${if (k.passphraseProtected) " · passphrase" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(k.fingerprint, fontFamily = Mono, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { copy(k.publicKeyLine) }) { Text("Copy public key") }
                    TextButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, k.publicKeyLine)
                        context.startActivity(Intent.createChooser(send, "Share public key").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Share") }
                    TextButton(onClick = { deleting = k }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    if (generating) GenerateDialog(onDismiss = { generating = false }) { name, alg ->
        scope.launch {
            withContext(Dispatchers.Default) {
                val key = SshKeys.generate(alg, "$name@nanoterm")
                val pem = key.privateKeyPem.toByteArray()
                val secretId = container.secretStore.putBytes(pem)
                pem.fill(0)
                container.database.sshKeys().insert(
                    SshKeyEntity(name = name, keyType = key.publicKeyLine.substringBefore(' '), publicKeyLine = key.publicKeyLine,
                        fingerprint = key.fingerprintSha256, privateKeySecretId = secretId, passphraseSecretId = null, passphraseProtected = false)
                )
            }
            generating = false
            message = "Key \"$name\" generated. Copy its public key to your server."
        }
    }
    if (importing) ImportDialog(onDismiss = { importing = false }) { name, text, passphrase, setError ->
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching { SshKeys.inspect(text, passphrase.takeIf { it.isNotEmpty() }) }
            }
            result.onFailure { setError("Could not read this key: ${it.message ?: it.javaClass.simpleName}. Check the format and passphrase.") }
            result.onSuccess { info ->
                withContext(Dispatchers.IO) {
                    val pem = text.toByteArray()
                    val secretId = container.secretStore.putBytes(pem)
                    pem.fill(0)
                    val passId = if (passphrase.isNotEmpty()) container.secretStore.put(passphrase) else null
                    container.database.sshKeys().insert(
                        SshKeyEntity(name = name, keyType = info.keyType, publicKeyLine = info.publicKeyLine, fingerprint = info.fingerprintSha256,
                            privateKeySecretId = secretId, passphraseSecretId = passId, passphraseProtected = passphrase.isNotEmpty())
                    )
                }
                passphrase.fill('\u0000')
                importing = false
                message = "Key \"$name\" imported."
            }
        }
    }
    deleting?.let { k ->
        ConfirmDialog(
            title = "Delete ${k.name}?",
            text = "The private key is erased from this device. Servers that use it will need another key.",
            confirmLabel = "Delete", destructive = true,
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    container.secretStore.delete(k.privateKeySecretId)
                    k.passphraseSecretId?.let { container.secretStore.delete(it) }
                    container.database.sshKeys().delete(k)
                }
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun GenerateDialog(onDismiss: () -> Unit, onGenerate: (String, SshKeyAlgorithm) -> Unit) {
    var name by remember { mutableStateOf("phone") }
    var alg by remember { mutableStateOf(SshKeyAlgorithm.ED25519) }
    var working by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Generate SSH key") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                SshKeyAlgorithm.entries.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = alg == a, onClick = { alg = a })
                        Text(a.displayName + if (a == SshKeyAlgorithm.ED25519) " (recommended)" else " (older servers)")
                    }
                }
                if (working) CircularProgressIndicator()
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && !working, onClick = { working = true; onGenerate(name.trim(), alg) }) { Text("Generate") } },
        dismissButton = { TextButton(enabled = !working, onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ImportDialog(onDismiss: () -> Unit, onImport: (String, String, CharArray, (String) -> Unit) -> Unit) {
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import private key") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(
                    text, { text = it; error = null }, label = { Text("Paste private key") },
                    placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp), textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                )
                OutlinedTextField(
                    passphrase, { passphrase = it; error = null }, label = { Text("Passphrase (if any)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && text.isNotBlank(), onClick = {
                onImport(name.trim(), text.trim() + "\n", passphrase.toCharArray()) { error = it }
            }) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
