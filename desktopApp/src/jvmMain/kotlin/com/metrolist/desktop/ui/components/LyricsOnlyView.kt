package com.metrolist.desktop.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.metrolist.desktop.state.app.UiState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.desktop.ui.layouts.PaneResizeState
import com.metrolist.desktop.ui.layouts.ResizeHandleWidth
import com.metrolist.desktop.ui.layouts.paneMinimum
import com.metrolist.desktop.ui.layouts.panePreview
import com.metrolist.desktop.ui.layouts.paneViewport
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.exit_lyrics_only
import com.metrolist.shared.generated.resources.lyrics_only
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.lyrics.LyricsOnlyLayout
import com.metrolist.shared.ui.icons.MetrolistIcons
import org.jetbrains.compose.resources.stringResource

@Composable
private fun LyricsOnlyIcon(
    expanded: Boolean,
    tint: Color = LocalContentColor.current,
) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        Icon(
            if (expanded) MetrolistIcons.Outlined.FullscreenExit else MetrolistIcons.Outlined.Fullscreen,
            stringResource(if (expanded) Res.string.exit_lyrics_only else Res.string.lyrics_only),
            modifier =
                Modifier.drawWithContent {
                    clipRect(left = size.width / 2, bottom = size.height / 2, clipOp = ClipOp.Difference) {
                        this@drawWithContent.drawContent()
                    }
                },
            tint = tint,
        )
        Icon(MetrolistIcons.Outlined.MusicNote, null, Modifier.align(AbsoluteAlignment.TopRight).size(14.dp), tint)
    }
}

@Composable
internal fun ExpandLyricsButton(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = UiState::openLyricsOnly, modifier = modifier.size(36.dp)) {
        LyricsOnlyIcon(expanded = false, tint = tint)
    }
}

@Composable
internal fun LyricsOnlyView(
    toggleWindowFullscreen: () -> Unit,
    resize: PaneResizeState,
) {
    val close: () -> Unit = { UiState.closeLyricsOnly(toggleWindowFullscreen) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        val expanded = PlayerState.isExpanded && !UiState.showVideoFullscreen
        val queueWidth =
            if (expanded && UiState.showPersistentPlayerDrawer) {
                expandedQueueWidth().takeIf { canShowQueueWithLyrics(maxWidth, it) } ?: 0.dp
            } else {
                0.dp
            }
        val playerWidth = maxWidth - queueWidth
        val wide = expanded && isWideExpandedPlayer(playerWidth)
        val split = wide && UiState.showLyricsDrawer && !UiState.showPersistentPlayerDrawer
        val textMultiplier =
            when {
                !expanded -> {
                    1f
                }

                !wide -> {
                    STACKED_LYRICS_TEXT_MULTIPLIER
                }

                else -> {
                    val insets = expandedPlayerInsets()
                    val caption = with(LocalDensity.current) { insets.getTop(this).toDp() }
                    val paneWidth = expandedLyricsWidth(playerWidth - ResizeHandleWidth)
                    wideLyricsTextMultiplier(fullscreenPlayerScale(paneWidth, maxHeight - caption))
                }
            }
        val handle = if (split) ResizeHandleWidth else 0.dp
        val space = maxWidth - handle
        val previous = if (split) expandedLyricsWidth(space) else 0.dp
        val width = (resize.width(space, space) + handle).coerceAtLeast(ResizeHandleWidth)
        val insets = if (UiState.lyricsFullscreen) WindowInsets(0) else LocalCaptionBarInsets.current.only(WindowInsetsSides.Top)
        Box(Modifier.fillMaxHeight().width(width)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .panePreview(resize.dragging, resize.closingEnd, start = resize)
                    .paneViewport(if (split) paneMinimum(space) else space),
            ) {
                LyricsOnlyLayout(
                    insets = insets,
                    onClose = close,
                    closeIcon = { LyricsOnlyIcon(expanded = true) },
                ) { color, _ ->
                    DesktopLyricsContent(textColor = color, textSizeMultiplier = textMultiplier, lyricsOnly = true)
                }
            }
            // Leave the native window resize border available in a floating window.
            val frameInset = if (UiState.lyricsFullscreen || UiState.isMaximized) 0.dp else 8.dp
            Box(Modifier.align(Alignment.CenterStart).windowInsetsPadding(insets).padding(start = frameInset)) {
                resize.Handle(
                    width = space,
                    space = space,
                    preferred = previous,
                    onReset = close,
                    restoreOnly = !split,
                ) { target ->
                    if (target < space) {
                        if (split && target == 0.dp) UiState.showLyricsDrawer = false
                        if (split && target > 0.dp && target != previous) Settings.shared.desktopExpandedLyricsRatio = target / space
                        close()
                    }
                }
            }
        }
    }
}
