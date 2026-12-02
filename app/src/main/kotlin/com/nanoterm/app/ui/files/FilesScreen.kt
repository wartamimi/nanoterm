package com.nanoterm.app.ui.files

import androidx.compose.runtime.Composable
import com.nanoterm.app.ui.components.EmptyState

/**
 * Phase 4 delivers the local file manager and the SFTP browser. The SFTP engine
 * (com.nanoterm.ssh.SftpSession: list, upload with atomic replace, resumable download, rename,
 * delete, chmod) is implemented and tested; the screen is not built yet, so it says so rather
 * than showing controls that do nothing.
 */
@Composable
fun FilesScreen() {
    EmptyState(
        title = "File manager is not built yet",
        body = "Local browsing and SFTP transfers arrive in Phase 4. Until then, use scp or sftp commands in a terminal session.",
    )
}
