package com.nanoterm.app.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Non-secret preferences only. Secrets go through SecretStore (Keystore-encrypted). */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val terminalFontSizeSp: Int = 13,
    val scrollbackRows: Int = 5000,
    val showKeyboardToolbar: Boolean = true,
    val keepScreenOnInTerminal: Boolean = false,
    val defaultSshPort: Int = 22,
    val connectTimeoutSeconds: Int = 15,
    val keepAliveSeconds: Int = 30,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme_mode")
        val fontSize = intPreferencesKey("terminal_font_size_sp")
        val scrollback = intPreferencesKey("scrollback_rows")
        val toolbar = booleanPreferencesKey("keyboard_toolbar")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val sshPort = intPreferencesKey("default_ssh_port")
        val timeout = intPreferencesKey("connect_timeout_s")
        val keepAlive = intPreferencesKey("keepalive_s")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p -> p.toSettings() }

    private fun Preferences.toSettings() = AppSettings(
        themeMode = this[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
        terminalFontSizeSp = this[Keys.fontSize] ?: 13,
        scrollbackRows = this[Keys.scrollback] ?: 5000,
        showKeyboardToolbar = this[Keys.toolbar] ?: true,
        keepScreenOnInTerminal = this[Keys.keepScreenOn] ?: false,
        defaultSshPort = this[Keys.sshPort] ?: 22,
        connectTimeoutSeconds = this[Keys.timeout] ?: 15,
        keepAliveSeconds = this[Keys.keepAlive] ?: 30,
    )

    suspend fun setTheme(mode: ThemeMode) = context.dataStore.edit { it[Keys.theme] = mode.name }
    suspend fun setFontSize(sp: Int) = context.dataStore.edit { it[Keys.fontSize] = sp.coerceIn(MIN_FONT, MAX_FONT) }
    suspend fun setScrollback(rows: Int) = context.dataStore.edit { it[Keys.scrollback] = rows.coerceIn(100, 50_000) }
    suspend fun setKeyboardToolbar(show: Boolean) = context.dataStore.edit { it[Keys.toolbar] = show }
    suspend fun setKeepScreenOn(on: Boolean) = context.dataStore.edit { it[Keys.keepScreenOn] = on }
    suspend fun setDefaultSshPort(port: Int) = context.dataStore.edit { it[Keys.sshPort] = port.coerceIn(1, 65535) }
    suspend fun setConnectTimeout(s: Int) = context.dataStore.edit { it[Keys.timeout] = s.coerceIn(1, 300) }
    suspend fun setKeepAlive(s: Int) = context.dataStore.edit { it[Keys.keepAlive] = s.coerceIn(0, 3600) }

    companion object {
        const val MIN_FONT = 6
        const val MAX_FONT = 32
    }
}
