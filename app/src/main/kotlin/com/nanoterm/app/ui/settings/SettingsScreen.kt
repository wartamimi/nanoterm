package com.nanoterm.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.BuildConfig
import com.nanoterm.app.container
import com.nanoterm.app.settings.AppSettings
import com.nanoterm.app.settings.SettingsRepository
import com.nanoterm.app.settings.ThemeMode
import com.nanoterm.app.ui.components.ConfirmDialog
import com.nanoterm.app.ui.components.Panel
import com.nanoterm.app.ui.components.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onKeys: () -> Unit, onKnownHosts: () -> Unit, onLicenses: () -> Unit) {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val s by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
    val repo = container.settings
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)

        Panel {
            SectionLabel("Appearance")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(selected = s.themeMode == m, onClick = { scope.launch { repo.setTheme(m) } }, shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) {
                        Text(m.name.lowercase().replaceFirstChar(Char::uppercase))
                    }
                }
            }
        }

        Panel {
            SectionLabel("Terminal")
            Text("Font size: ${s.terminalFontSizeSp} sp")
            Slider(
                value = s.terminalFontSizeSp.toFloat(), valueRange = SettingsRepository.MIN_FONT.toFloat()..SettingsRepository.MAX_FONT.toFloat(),
                steps = SettingsRepository.MAX_FONT - SettingsRepository.MIN_FONT - 1,
                onValueChange = { scope.launch { repo.setFontSize(it.roundToInt()) } },
            )
            Text("Scrollback: ${s.scrollbackRows} lines (applies to new sessions)")
            Slider(value = s.scrollbackRows.toFloat(), valueRange = 1000f..20000f, steps = 18, onValueChange = { scope.launch { repo.setScrollback((it / 1000).roundToInt() * 1000) } })
            ToggleRow("Keyboard toolbar", "ESC, TAB, CTRL, ALT and arrow keys above the keyboard", s.showKeyboardToolbar) { scope.launch { repo.setKeyboardToolbar(it) } }
            ToggleRow("Keep screen on", "While a terminal is visible", s.keepScreenOnInTerminal) { scope.launch { repo.setKeepScreenOn(it) } }
        }

        Panel {
            SectionLabel("SSH defaults (new servers)")
            NumberRow("Default port", s.defaultSshPort, listOf(22, 2222)) { scope.launch { repo.setDefaultSshPort(it) } }
            NumberRow("Connection timeout (s)", s.connectTimeoutSeconds, listOf(10, 15, 30, 60)) { scope.launch { repo.setConnectTimeout(it) } }
            NumberRow("Keepalive (s, 0 = off)", s.keepAliveSeconds, listOf(0, 15, 30, 60)) { scope.launch { repo.setKeepAlive(it) } }
            Text("Host key verification is always strict and cannot be turned off.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Panel {
            SectionLabel("Security")
            LinkRow("SSH keys", onKeys)
            LinkRow("Known hosts", onKnownHosts)
            LinkRow("Clear session history", { confirmClear = true })
        }

        Panel {
            SectionLabel("About")
            Text("NanoTerm ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
            Text("Free software under GPLv3. Terminal emulator based on Termux (terminal-view, terminal-emulator).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinkRow("Open source licenses", onLicenses)
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            title = "Clear session history?",
            text = "Removes the list of recent sessions and commands NanoTerm recorded. Open sessions keep running.",
            confirmLabel = "Clear", destructive = true,
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    container.database.terminalSessions().clear()
                    container.database.commandHistory().clear()
                }
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun NumberRow(title: String, value: Int, options: List<Int>, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("$title: $value", Modifier.weight(1f))
        options.forEach { o -> TextButton(onClick = { onChange(o) }, enabled = o != value) { Text(o.toString()) } }
    }
}

@Composable
private fun LinkRow(title: String, onClick: () -> Unit) {
    Text(title, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), color = MaterialTheme.colorScheme.primary)
}
