package dev.payton.betterblue.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.payton.betterblue.ui.theme.ExpressiveMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TooltipIconButton(
    tooltip: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            modifier = modifier
                .minimumInteractiveComponentSize()
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand),
        ) {
            Icon(imageVector = icon, contentDescription = tooltip)
        }
    }
}

@Composable
fun TouchTargetFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = leadingIcon,
        interactionSource = interactionSource,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .pointerHoverIcon(PointerIcon.Hand),
    )
}

@Composable
fun FocusAwareTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    onTextFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailingIcon,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .onFocusChanged { onTextFocusChanged(it.isFocused) }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Tab) {
                    focusManager.moveFocus(
                        if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next,
                    )
                    true
                } else {
                    false
                }
            },
    )
}

/**
 * Visible, draggable vertical scrollbar for a [ScrollState].
 */
@Composable
fun VerticalScrollStateBar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxScroll by remember(scrollState) { derivedStateOf { scrollState.maxValue } }
    if (maxScroll <= 0) return

    val currentScroll by rememberUpdatedState(scrollState.value)
    val currentMax by rememberUpdatedState(maxScroll)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(12.dp)
            .padding(vertical = 4.dp, horizontal = 2.dp),
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }
        if (trackHeightPx <= 0f) return@BoxWithConstraints

        val viewportRatio = (trackHeightPx / (trackHeightPx + currentMax)).coerceIn(0.14f, 0.85f)
        val thumbHeightPx = (trackHeightPx * viewportRatio).coerceAtLeast(with(density) { 28.dp.toPx() })
        val availablePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val progress = (currentScroll.toFloat() / currentMax.toFloat()).coerceIn(0f, 1f)
        val thumbOffsetY = (availablePx * progress).roundToInt()
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
                .hoverable(interaction)
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaScroll = (dragAmount / availablePx) * currentMax
                        scope.launch {
                            scrollState.scrollTo(
                                (currentScroll + deltaScroll.roundToInt()).coerceIn(0, currentMax),
                            )
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, thumbOffsetY) }
                    .fillMaxWidth()
                    .height(with(density) { thumbHeightPx.toDp() })
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(
                            alpha = if (hovered) 0.72f else 0.42f,
                        ),
                    ),
            )
        }
    }
}

/**
 * Visible, draggable vertical scrollbar for a [LazyListState].
 */
@Composable
fun VerticalLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutInfo by remember(listState) { derivedStateOf { listState.layoutInfo } }
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo.size
    if (totalItems <= visibleItems || totalItems <= 0) return

    val currentTotal by rememberUpdatedState(totalItems)
    val currentVisible by rememberUpdatedState(visibleItems)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(12.dp)
            .padding(vertical = 4.dp, horizontal = 2.dp),
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }
        if (trackHeightPx <= 0f) return@BoxWithConstraints

        val thumbRatio = (currentVisible.toFloat() / currentTotal.toFloat()).coerceIn(0.14f, 0.85f)
        val thumbHeightPx = (trackHeightPx * thumbRatio).coerceAtLeast(with(density) { 28.dp.toPx() })
        val availablePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val maxFirst = (currentTotal - currentVisible).coerceAtLeast(1)
        val progress = (listState.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
        val thumbOffsetY = (availablePx * progress).roundToInt()

        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
                .hoverable(interaction)
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val fraction = (change.position.y / trackHeightPx).coerceIn(0f, 1f)
                        val targetIdx = (fraction * (currentTotal - 1)).roundToInt().coerceIn(0, currentTotal - 1)
                        scope.launch { listState.scrollToItem(targetIdx) }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, thumbOffsetY) }
                    .fillMaxWidth()
                    .height(with(density) { thumbHeightPx.toDp() })
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(
                            alpha = if (hovered) 0.72f else 0.42f,
                        ),
                    ),
            )
        }
    }
}

/**
 * Clamped split-pane drag divider using [rememberUpdatedState] inside [pointerInput].
 */
@Composable
fun DraggableSplitDivider(
    onDragDeltaPx: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnDrag by rememberUpdatedState(onDragDeltaPx)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(12.dp)
            .fillMaxHeight()
            .testTag("split_pane_divider")
            .semantics { contentDescription = "Resize panes" }
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    latestOnDrag(dragAmount)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .width(if (hovered) 4.dp else 2.dp)
                .height(48.dp)
                .clip(CircleShape)
                .background(
                    if (hovered) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
        )
    }
}

/**
 * Adaptive bounded dialog that handles immediate Escape key dismissal and interactive
 * predictive back gestures (smooth scale, directional nudge, fade, and spring-back on cancel).
 */
@Composable
fun AdaptiveDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val dialogFocus = remember { FocusRequester() }
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val scope = rememberCoroutineScope()
        val backProgress = remember { Animatable(0f) }
        var swipeDirection by remember { mutableFloatStateOf(1f) }

        PredictiveBackHandler { progressFlow ->
            try {
                progressFlow.collect { event ->
                    swipeDirection = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    backProgress.snapTo(event.progress.coerceIn(0f, 1f))
                }
                latestOnDismiss()
            } catch (_: CancellationException) {
                scope.launch {
                    backProgress.animateTo(0f, animationSpec = ExpressiveMotion.fastSpatial())
                }
            }
        }

        LaunchedEffect(Unit) {
            runCatching { dialogFocus.requestFocus() }
        }
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val progress = backProgress.value
                    if (progress > 0f) {
                        val eased = FastOutSlowInEasing.transform(progress.coerceIn(0f, 1f))
                        val scale = 1f - (0.12f * eased)
                        scaleX = scale
                        scaleY = scale
                        translationX = swipeDirection * 24.dp.toPx() * eased
                        translationY = 12.dp.toPx() * eased
                        alpha = 1f - (0.18f * eased)
                        transformOrigin = TransformOrigin(
                            pivotFractionX = if (swipeDirection > 0f) 0.65f else 0.35f,
                            pivotFractionY = 0.5f,
                        )
                    }
                }
                .focusRequester(dialogFocus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        latestOnDismiss()
                        true
                    } else {
                        false
                    }
                },
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(16.dp))
                content()
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.weight(1f))
                    actions()
                }
            }
        }
    }
}

@Composable
fun PaneContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier,
    ) {
        content()
    }
}
