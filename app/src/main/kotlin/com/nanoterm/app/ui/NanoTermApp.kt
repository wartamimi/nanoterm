package com.nanoterm.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.sp
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nanoterm.app.R
import com.nanoterm.app.container
import com.nanoterm.app.ui.components.NtIcons
import com.nanoterm.app.ui.files.FilesScreen
import com.nanoterm.app.ui.home.HomeScreen
import com.nanoterm.app.ui.keys.KeysScreen
import com.nanoterm.app.ui.keys.KnownHostsScreen
import com.nanoterm.app.ui.servers.ConnectFlow
import com.nanoterm.app.ui.servers.HostKeyDialog
import com.nanoterm.app.ui.servers.ServerEditScreen
import com.nanoterm.app.ui.servers.ServersScreen
import com.nanoterm.app.ui.settings.SettingsScreen
import com.nanoterm.app.ui.terminal.TerminalScreen
import com.nanoterm.app.ui.theme.Mono
import com.nanoterm.core.model.ServerProfile

private data class Destination(val route: String, val label: String, val icon: ImageVector)

private object Routes {
    const val HOME = "home"
    const val TERMINAL = "terminal"
    const val SERVERS = "servers"
    const val FILES = "files"
    const val SETTINGS = "settings"
    const val SERVER_EDIT = "server_edit?id={id}"
    const val KEYS = "keys"
    const val KNOWN_HOSTS = "known_hosts"
    const val LICENSES = "licenses"
    fun serverEdit(id: Long?) = if (id == null) "server_edit" else "server_edit?id=$id"
}

private val destinations = listOf(
    Destination(Routes.HOME, "Home", Icons.Filled.Home),
    Destination(Routes.TERMINAL, "Terminal", NtIcons.Terminal),
    Destination(Routes.SERVERS, "Servers", NtIcons.Servers),
    Destination(Routes.FILES, "Files", NtIcons.Folder),
    Destination(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

@Composable
fun NanoTermApp(startRoute: String? = null, startLocalSession: Boolean = false) {
    val context = LocalContext.current
    val container = context.container
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    var connectTarget by remember { mutableStateOf<ServerProfile?>(null) }
    val hostKeyRequest by container.hostKeyBroker.pending.collectAsStateWithLifecycle()
    val sessions by container.sessions.sessions.collectAsStateWithLifecycle()

    // Android 13+: the ongoing-session notification needs permission. Ask once, when it first matters.
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(sessions.isNotEmpty()) {
        if (sessions.isNotEmpty() && !askedNotifications && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        if (startLocalSession) container.sessions.newLocalSession()
        if (startRoute != null && destinations.any { it.route == startRoute }) nav.navigateTop(startRoute)
    }

    Scaffold(
        bottomBar = {
            if (destinations.any { it.route == route } || route == null) BottomBar(nav, route)
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            NavHost(nav, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenTerminal = { nav.navigateTop(Routes.TERMINAL) },
                        onServers = { nav.navigateTop(Routes.SERVERS) },
                        onConnect = { connectTarget = it },
                        onKeys = { nav.navigate(Routes.KEYS) },
                        onAddServer = { nav.navigate(Routes.serverEdit(null)) },
                        onKnownHosts = { nav.navigate(Routes.KNOWN_HOSTS) },
                    )
                }
                composable(Routes.TERMINAL) {
                    TerminalScreen(onConnectServer = { nav.navigateTop(Routes.SERVERS) }, onReconnect = { connectTarget = it })
                }
                composable(Routes.SERVERS) {
                    ServersScreen(
                        onAdd = { nav.navigate(Routes.serverEdit(null)) },
                        onEdit = { nav.navigate(Routes.serverEdit(it)) },
                        onConnect = { connectTarget = it },
                    )
                }
                composable(Routes.FILES) { FilesScreen() }
                composable(Routes.SETTINGS) {
                    SettingsScreen(onKeys = { nav.navigate(Routes.KEYS) }, onKnownHosts = { nav.navigate(Routes.KNOWN_HOSTS) }, onLicenses = { nav.navigate(Routes.LICENSES) })
                }
                composable(Routes.SERVER_EDIT, arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true })) { entry ->
                    ServerEditScreen(
                        serverId = entry.arguments?.getString("id")?.toLongOrNull(),
                        onDone = { nav.popBackStack() },
                        onManageKeys = { nav.navigate(Routes.KEYS) },
                    )
                }
                composable(Routes.KEYS) { KeysScreen() }
                composable(Routes.KNOWN_HOSTS) { KnownHostsScreen() }
                composable(Routes.LICENSES) { LicensesScreen() }
            }
        }
    }

    connectTarget?.let { target ->
        ConnectFlow(target, onStarted = { nav.navigateTop(Routes.TERMINAL) }, onFinished = { connectTarget = null })
    }
    hostKeyRequest?.let { req -> HostKeyDialog(req.key) { req.respond(it) } }
}

private fun NavHostController.navigateTop(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun BottomBar(nav: NavHostController, current: String?) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
        destinations.forEach { d ->
            NavigationBarItem(
                selected = current == d.route,
                onClick = { nav.navigateTop(d.route) },
                icon = { Icon(d.icon, contentDescription = d.label) },
                label = { Text(d.label, maxLines = 1, softWrap = false, fontSize = 11.sp, letterSpacing = 0.sp) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
            )
        }
    }
}

@Composable
private fun LicensesScreen() {
    val context = LocalContext.current
    val text = remember { context.resources.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() } }
    Text(
        text,
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        fontFamily = Mono,
        style = MaterialTheme.typography.bodySmall,
    )
}
