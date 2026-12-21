/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 * Adapted from ARUL G's Windows display wake effect in MetrolistGroup/Metrolist#6372.
 */

package com.metrolist.desktop.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.metrolist.desktop.state.app.UiState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.LocalVisualWorkActive
import com.metrolist.shared.ui.navigation.LocalContentObscured
import com.metrolist.shared.utils.OsUtil
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext

// Video and lyrics may both be visible, and panels overlap during transitions.
private var visibleSurfaces by mutableIntStateOf(0)

@Composable
internal fun Modifier.trackVisiblePlayback(active: Boolean): Modifier {
    if (!OsUtil.isWindows || !active || LocalContentObscured.current || !Settings.shared.keepScreenOnDuringLyricsAndVideo) return this
    var visible by remember { mutableStateOf(false) }
    if (visible) {
        DisposableEffect(Unit) {
            visibleSurfaces++
            onDispose { visibleSurfaces-- }
        }
    }
    return onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
}

private fun needsDisplay(): Boolean =
    Settings.shared.keepScreenOnDuringLyricsAndVideo && PlayerState.isPlaying && PlayerState.currentTrack != null &&
        visibleSurfaces > 0 && !UiState.showSettings && !UiState.isRefreshingApp

@Composable
internal fun DesktopWindowScope.DisplayWakeLockEffect() {
    if (!OsUtil.isWindows || !Settings.shared.keepScreenOnDuringLyricsAndVideo) return
    val window = awtWindow ?: return
    val windowVisible = LocalVisualWorkActive.current
    LaunchedEffect(window, windowVisible) {
        // Windows owns the request per thread. Keep acquisition and cleanup on the same event thread.
        withContext(Dispatchers.Swing) {
            var held = false

            fun update(required: Boolean) {
                if (required == held) return
                val flags = if (required) WinBase.ES_CONTINUOUS or WinBase.ES_DISPLAY_REQUIRED else WinBase.ES_CONTINUOUS
                if (Kernel32.INSTANCE.SetThreadExecutionState(flags) != 0) held = required
            }

            try {
                combine(windowVisible, snapshotFlow { needsDisplay() }) { shown, needed -> shown && needed }
                    .distinctUntilChanged()
                    .collectLatest { active ->
                        if (active && window.isDisplayable) {
                            windowUncovered(window).collect { update(it) }
                        } else {
                            update(false)
                        }
                    }
            } finally {
                update(false)
            }
        }
    }
}
