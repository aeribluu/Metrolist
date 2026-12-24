package com.metrolist.desktop.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.desktop.state.app.UiState
import com.metrolist.desktop.state.playback.ListenTogetherState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.desktop.ui.layouts.PaneResizeState
import com.metrolist.desktop.ui.layouts.ResizeHandleWidth
import com.metrolist.desktop.ui.layouts.paneMinimum
import com.metrolist.desktop.ui.layouts.panePreview
import com.metrolist.desktop.ui.layouts.paneViewport
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.exit_lyrics_only
import com.metrolist.shared.generated.resources.lyrics_only
import com.metrolist.shared.generated.resources.not_playing
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.ArtistSubtitle
import com.metrolist.shared.ui.components.PlayerControlColors
import com.metrolist.shared.ui.components.lyrics.LyricsOnlyLayout
import com.metrolist.shared.ui.components.playbackMarquee
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
private fun Modifier.revealLyricsButton(touch: Boolean = false): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val opacity by animateFloatAsState(if (hovered || focused || touch) 1f else 0f, tween(150))
    return hoverable(interaction).onFocusChanged { focused = it.hasFocus }.graphicsLayer { alpha = opacity }
}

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
    IconButton(onClick = UiState::openLyricsOnly, modifier = modifier.size(36.dp).revealLyricsButton()) {
        LyricsOnlyIcon(expanded = false, tint = tint)
    }
}

@Composable
private fun LyricsPlaybackBar(modifier: Modifier = Modifier) {
    PlayerControlColors {
        val colors = MaterialTheme.colorScheme
        val track = PlayerState.currentTrack
        Surface(modifier = modifier, color = colors.surfaceContainer) {
            Column {
                StandardPlayerProgress(colors)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            track?.title ?: stringResource(Res.string.not_playing),
                            modifier = Modifier.playbackMarquee(),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ArtistSubtitle(track?.artists.orEmpty(), onArtistClick = null, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (!ListenTogetherState.isListenTogetherGuest()) PlaybackControls(colors)
                    Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) {
                        MiniplayerVolume(colors.onSurfaceVariant, SliderDefaults.colors(), Modifier.widthIn(max = 180.dp))
                    }
                }
            }
        }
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
        var showBar by remember { mutableStateOf(false) }
        var barHeight by remember { mutableIntStateOf(0) }
        var touch by remember { mutableStateOf(false) }
        var pressed by remember { mutableStateOf(false) }
        if (touch && showBar && !pressed) {
            val accessibility = LocalAccessibilityManager.current
            LaunchedEffect(accessibility) {
                delay(accessibility?.calculateRecommendedTimeoutMillis(3000L, containsIcons = true, containsControls = true) ?: 3000L)
                showBar = false
            }
        }
        Box(Modifier.fillMaxHeight().width(width)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .panePreview(resize.dragging, resize.closingEnd, start = resize)
                    .paneViewport(if (split) paneMinimum(space) else space)
                    .pointerInput(Unit) {
                        val edge = 24.dp.toPx()
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pointer = event.changes.firstOrNull() ?: continue
                                touch = pointer.type == PointerType.Touch
                                pressed = touch && pointer.pressed
                                val fromBottom = size.height - pointer.position.y
                                if (touch && event.type == PointerEventType.Press && !showBar && fromBottom in 0f..edge) {
                                    // A tap to reveal the bar must not seek to the lyric behind it.
                                    pointer.consume()
                                    showBar = true
                                }
                                // Keep the seek and volume sliders mounted until the drag ends.
                                if (pointer.pressed || (touch && event.type == PointerEventType.Exit)) continue
                                val threshold = if (showBar) maxOf(edge, barHeight.toFloat()) else edge
                                showBar =
                                    event.type != PointerEventType.Exit && pointer.position.x in 0f..size.width.toFloat() &&
                                    fromBottom in 0f..threshold
                            }
                        }
                    },
            ) {
                LyricsOnlyLayout(
                    insets = insets,
                    onClose = close,
                    closeButtonModifier = Modifier.revealLyricsButton(touch),
                    closeIcon = { LyricsOnlyIcon(expanded = true) },
                ) { color, _ ->
                    DesktopLyricsContent(textColor = color, textSizeMultiplier = textMultiplier, lyricsOnly = true)
                }
                AnimatedVisibility(
                    visible = showBar && !resize.resizing,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(tween(180)) { it },
                    exit = slideOutVertically(tween(150)) { it },
                ) {
                    LyricsPlaybackBar(Modifier.onSizeChanged { barHeight = it.height })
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
