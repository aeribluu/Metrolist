/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalFoundationApi::class)

package com.metrolist.desktop.ui.layouts

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.rememberNavigationMotion
import com.metrolist.shared.utils.OsUtil
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.awt.Cursor
import kotlin.math.abs

internal val ResizeHandleWidth = 12.dp
internal val MinimumPlayerPaneWidth = 280.dp
internal val PaneCornerRadius = 16.dp
private val SnapRange = 48.dp

internal fun paneMinimum(space: Dp): Dp = (space / 4).coerceAtLeast(MinimumPlayerPaneWidth).coerceAtMost(space / 2)

@Composable
internal fun Modifier.panePreview(
    dragging: Boolean,
    closing: Boolean,
    start: PaneResizeState? = null,
    end: PaneResizeState? = null,
    radius: Dp = 0.dp,
): Modifier {
    if (!dragging && start == null && end == null) return this
    val colors = MaterialTheme.colorScheme
    val outlined =
        if (start != null || end != null) {
            drawWithContent {
                drawContent()
                if (start != null) drawPaneEdge(start, true, radius, colors.primary)
                if (end != null) drawPaneEdge(end, false, radius, colors.primary)
            }
        } else {
            this
        }
    if (!dragging) return outlined
    val shape = if (radius > 0.dp) RoundedCornerShape(radius) else RectangleShape
    val frosted = if (OsUtil.isLinux) outlined.clip(shape) else outlined.blur(28.dp, BlurredEdgeTreatment(shape))
    val tint = if (closing) colors.primary.copy(alpha = 0.28f) else colors.surface.copy(alpha = 0.18f)
    return frosted.drawWithContent {
        drawContent()
        drawRect(tint)
    }
}

// Clip the stroke to the facing side so it follows the pane's corners without framing the entire panel.
private fun DrawScope.drawPaneEdge(
    divider: PaneResizeState,
    start: Boolean,
    radius: Dp,
    color: Color,
) {
    val width = divider.outlineWidth.toPx()
    if (width <= 0f || size.minDimension <= width) return
    val left = start == (layoutDirection == LayoutDirection.Ltr)
    val corner = radius.toPx().coerceAtMost(size.minDimension / 2)
    val extent = maxOf(corner, width)
    val inset = width / 2
    clipRect(left = if (left) 0f else size.width - extent, right = if (left) extent else size.width) {
        drawRoundRect(
            color = color.copy(alpha = if (divider.dragging) 0.85f else 0.62f),
            topLeft = Offset(inset, inset),
            size = Size(size.width - width, size.height - width),
            cornerRadius = CornerRadius((corner - inset).coerceAtLeast(0f)),
            style = Stroke(width),
        )
    }
}

// Keep controls at a usable size while the divider reveals or hides the pane.
internal fun Modifier.paneViewport(
    minimum: Dp,
    overlayWidth: Dp = 0.dp,
): Modifier =
    then(if (overlayWidth > 0.dp) Modifier else Modifier.clipToBounds()).layout { measurable, constraints ->
        val viewport = constraints.maxWidth
        if (viewport == 0) {
            layout(0, constraints.maxHeight) {}
        } else {
            val minWidth = minimum.roundToPx()
            val width = maxOf(viewport, minWidth, overlayWidth.roundToPx())
            val pane = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
            layout(viewport, pane.height) {
                if (viewport < minWidth) {
                    pane.placeRelativeWithLayer(0, 0) { alpha = 0.4f + 0.6f * viewport / minWidth }
                } else {
                    pane.placeRelative(0, 0)
                }
            }
        }
    }

internal class PaneResizeState(
    private val columnMinimum: Dp = 0.dp,
) {
    private enum class Preview { RESIZE, CLOSE_START, CLOSE_END }

    private fun minimum(space: Dp) = maxOf(columnMinimum, paneMinimum(space)).coerceAtMost(space / 2)

    private var drag by mutableStateOf<Dp?>(null)
    private var pull by mutableFloatStateOf(1f)
    private var settling: Job? = null
    private var preview by mutableStateOf<Preview?>(null)
    var outlineWidth by mutableStateOf(0.dp)
        private set
    val resizing get() = drag != null
    val dragging get() = preview != null
    val closingStart get() = preview == Preview.CLOSE_START
    val closingEnd get() = preview == Preview.CLOSE_END

    // Keep the pointer position independent of the spring so the preview never changes the release decision.
    fun width(
        preferred: Dp,
        space: Dp,
    ): Dp {
        val raw = drag?.coerceIn(0.dp, space) ?: return preferred
        val minimum = minimum(space)
        val edge = minOf(raw, space - raw)
        val halfway = minimum / 2
        val range = minOf(halfway, SnapRange)
        val distance = abs((edge - halfway).value).dp
        if (distance >= range || settling?.isActive == true) return raw
        val tension = 1f - distance / range
        val shown = edge + range * (pull * tension * tension / 3f)
        return if (raw < minimum) shown else space - shown
    }

    @Composable
    fun Handle(
        width: Dp,
        space: Dp,
        preferred: Dp,
        onReset: () -> Unit,
        restoreOnly: Boolean = false,
        foldedQueue: Boolean = false,
        onSettle: (Dp) -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        val minimum = minimum(space)
        val motionEnabled = rememberNavigationMotion().enabled
        val position = drag ?: width
        val edge = minOf(position, space - position)
        val wouldCollapse = edge < minimum / 2
        LaunchedEffect(wouldCollapse, motionEnabled) {
            val target = if (wouldCollapse) -1f else 1f
            if (drag == null || !motionEnabled || settling?.isActive == true) {
                pull = target
            } else {
                animate(pull, target, animationSpec = spring(dampingRatio = 0.85f, stiffness = 900f)) { value, _ -> pull = value }
            }
        }
        DisposableEffect(this, space) {
            onDispose {
                settling?.cancel()
                settling = null
                drag = null
                preview = null
                outlineWidth = 0.dp
            }
        }

        fun settle(target: Dp) {
            val from = this.width(width, space)
            settling?.cancel()
            settling =
                scope.launch {
                    if (motionEnabled && from != target) {
                        animate(
                            initialValue = from.value,
                            targetValue = target.value,
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
                        ) { value, _ -> drag = value.dp }
                    }
                    onSettle(target)
                    drag = null
                }
        }

        val pressure =
            if (drag != null && minimum > 0.dp && motionEnabled) {
                (2f * (1f - edge / minimum)).coerceIn(0f, 1f) * pull
            } else {
                0f
            }
        val interactionSource = remember { MutableInteractionSource() }
        val hovered by interactionSource.collectIsHoveredAsState()
        val pressed by interactionSource.collectIsPressedAsState()
        val visibility by animateFloatAsState(if (dragging || hovered || pressed) 1f else 0f, tween(110))
        SideEffect { outlineWidth = (if (dragging) (2.25f + pressure).dp else 1.5.dp) * visibility }
        PaneDivider(
            interactionSource = interactionSource,
            dots = if (dragging) 0f else visibility,
            foldedQueue = foldedQueue,
            onDrag = { delta ->
                settling?.cancel()
                settling = null
                val position = ((drag ?: width) + delta).coerceIn(0.dp, space)
                drag = position
                preview =
                    when {
                        space - position < minimum / 2 -> Preview.CLOSE_START
                        restoreOnly || position < minimum / 2 -> Preview.CLOSE_END
                        else -> Preview.RESIZE
                    }
            },
            onStop = {
                val target =
                    when (preview) {
                        Preview.CLOSE_START -> space
                        Preview.CLOSE_END -> if (restoreOnly) preferred else 0.dp
                        Preview.RESIZE -> drag?.coerceIn(minimum, space - minimum)
                        null -> null
                    }
                preview = null
                if (target != null) settle(target)
            },
            onReset = {
                if (width == space || width == 0.dp) settle(preferred) else onReset()
            },
        )
    }
}

@Composable
private fun PaneDivider(
    interactionSource: MutableInteractionSource,
    dots: Float,
    foldedQueue: Boolean,
    onDrag: (Dp) -> Unit,
    onStop: () -> Unit,
    onReset: () -> Unit,
) {
    val resizeCursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)) }
    val density = LocalDensity.current
    val dragState = rememberDraggableState { onDrag(with(density) { it.toDp() }) }

    Box(
        modifier =
            Modifier
                .fillMaxHeight()
                .width(if (foldedQueue) ResizeHandleWidth * 2 else ResizeHandleWidth)
                .pointerHoverIcon(resizeCursor)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onDoubleClick = onReset,
                    onClick = {},
                ).draggable(
                    orientation = Orientation.Horizontal,
                    interactionSource = interactionSource,
                    state = dragState,
                    onDragStopped = { onStop() },
                    reverseDirection = LocalLayoutDirection.current == LayoutDirection.Ltr,
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (foldedQueue) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(vertical = 8.dp)
                    .fillMaxHeight()
                    .width(6.dp)
                    .shadow(4.dp, RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
        if (dots > 0f) {
            Icon(
                MetrolistIcons.Outlined.MoreVert,
                null,
                Modifier.requiredSize(20.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = dots),
            )
        }
    }
}
