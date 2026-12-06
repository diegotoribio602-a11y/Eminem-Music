/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.android.ui.download

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * Eminem Music: downloading must never interrupt listening with a system
 * permission alert. Diego reported that tapping Download while a song was
 * playing brought up an alert he could not identify and the song was
 * skipped. Notification permission is optional for downloads (the download
 * itself and its in-app announcements work without it), so the download
 * starts immediately and no permission dialog is shown from here.
 */
@Composable
fun rememberDownloadPermissionGate(): (() -> Unit) -> Unit =
    remember {
        { action -> action() }
    }
