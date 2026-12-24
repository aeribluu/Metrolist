package com.metrolist.shared.ui.components.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.exit_lyrics_only
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import kotlin.time.TimeSource

@Composable
fun LyricsOnlyLayout(
    insets: WindowInsets,
    onClose: () -> Unit,
    closeButtonModifier: Modifier = Modifier,
    closeIcon: @Composable () -> Unit = { Icon(MetrolistIcons.Outlined.FullscreenExit, stringResource(Res.string.exit_lyrics_only)) },
    content: @Composable (Color, Float) -> Unit,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    val activity = remember { MutableStateFlow(TimeSource.Monotonic.markNow()) }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(activity, accessibility) {
        val timeout =
            accessibility?.calculateRecommendedTimeoutMillis(3000L, containsIcons = true, containsControls = true) ?: 3000L
        while (true) {
            // Check the deadline when it expires instead of restarting a timer for every pointer move.
            val last = activity.value
            val remaining = timeout - last.elapsedNow().inWholeMilliseconds
            if (remaining > 0) {
                delay(remaining)
                continue
            }
            controlsVisible = false
            activity.first { it != last }
            controlsVisible = true
        }
    }

    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(insets)
                    .onPreviewKeyEvent {
                        activity.value = TimeSource.Monotonic.markNow()
                        false
                    }.pointerInput(activity) {
                        awaitPointerEventScope {
                            while (true) {
                                // Let the lyrics receive the same event for scrolling, selection and seeking.
                                awaitPointerEvent(PointerEventPass.Initial)
                                activity.value = TimeSource.Monotonic.markNow()
                            }
                        }
                    }.padding(12.dp),
        ) {
            val scale = minOf(maxWidth / 960.dp, maxHeight / 840.dp).coerceIn(0.85f, 1.35f)
            Box(Modifier.align(Alignment.Center).widthIn(max = 1000.dp * scale).fillMaxSize()) {
                content(MaterialTheme.colorScheme.onSurface, scale)
            }
            AnimatedVisibility(visible = controlsVisible, modifier = Modifier.align(Alignment.TopEnd)) {
                Surface(
                    modifier = closeButtonModifier,
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    IconButton(onClick = onClose) { closeIcon() }
                }
            }
        }
    }
}
