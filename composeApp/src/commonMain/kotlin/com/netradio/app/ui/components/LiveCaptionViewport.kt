package com.netradio.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netradio.app.dictionary.Dictionary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A fixed-height window onto the live caption block.
 *
 * The window height is chosen by the caller: four rows in the now-playing sheet, almost the
 * whole screen in the fullscreen view. Text wraps and starts at the top; once the block is
 * taller than the window it is pinned to the bottom, so the newest lines stay visible and older
 * rows are clipped at the top. Because the window itself never changes height, captions cannot
 * push the rest of the UI around.
 *
 * With [manualScroll] the reader can drag the text away from the newest line. Auto-follow then
 * stops: the viewport is anchored to the line under the reader's eyes, so new sentences neither
 * scroll the page nor move the line being read. A "jump to latest" button appears while the
 * view is away from the bottom and snaps back to the live edge.
 */
@Composable
fun LiveCaptionViewport(
    lines: List<TappableLine>,
    style: TextStyle,
    color: Color,
    viewportHeight: Dp,
    dictionary: Dictionary,
    emptyText: String,
    modifier: Modifier = Modifier,
    manualScroll: Boolean = false,
    scrollToLatestLabel: String = "",
) {
    var parentOrigin by remember { mutableStateOf(Offset.Zero) }
    var selection by remember { mutableStateOf<TappedWord?>(null) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }

    // Distance above the newest line, in pixels. 0 means "follow live"; anything larger means
    // the reader scrolled into the history and auto-follow is paused.
    val scrollOffset = remember { mutableFloatStateOf(0f) }
    val maxScrollOffset = remember { mutableFloatStateOf(0f) }
    var userScrollGeneration by remember { mutableIntStateOf(0) }

    // The line at the top of the window when the reader scrolled away. New sentences and
    // history trimming change the block height, so the scroll offset alone cannot keep the page
    // still; this anchor says which line must stay under the reader.
    var anchorLineId by remember { mutableStateOf<Long?>(null) }
    var anchorLineTop by remember { mutableFloatStateOf(0f) }
    var anchorContentHeight by remember { mutableFloatStateOf(0f) }

    // Round the window down to whole caption rows. Clipping a block at an arbitrary pixel
    // height would slice the top line in half; at a row boundary the hidden text always ends
    // cleanly between two lines.
    val rowHeight = with(LocalDensity.current) {
        val lineHeight = style.lineHeight
        (if (lineHeight != TextUnit.Unspecified) lineHeight else 20.sp).toDp()
    }
    val rows = (viewportHeight / rowHeight).toInt().coerceAtLeast(1)
    val windowHeight = rowHeight * rows
    val windowHeightPx = with(LocalDensity.current) { windowHeight.roundToPx() }.toFloat()
    val contentHeightPx = textLayout?.size?.height ?: 0
    val maxOffset = (contentHeightPx - windowHeightPx).coerceAtLeast(0f)
    val starts = remember(lines) { captionLineStarts(lines) }

    // Remember which line is at the top whenever a drag (or fling) moves the page. The lambda
    // is wrapped in a State so the scroll state created below always sees the latest layout.
    val captureAnchor = rememberUpdatedState<(Float) -> Unit> { offset ->
        val anchor = captionAnchorAt(
            layout = textLayout,
            lines = lines,
            starts = starts,
            maxOffset = maxOffset,
            offset = offset,
        )
        if (anchor == null) {
            anchorLineId = null
        } else {
            anchorLineId = anchor.lineId
            anchorLineTop = anchor.lineTop
            anchorContentHeight = anchor.contentHeight
        }
    }

    val scrollState = rememberScrollableState { delta ->
        val before = scrollOffset.floatValue
        val after = (before + delta).coerceIn(0f, maxScrollOffset.floatValue)
        scrollOffset.floatValue = after
        val consumed = after - before
        if (consumed != 0f) {
            userScrollGeneration++
            captureAnchor.value(after)
        }
        consumed
    }
    val scope = rememberCoroutineScope()

    SideEffect {
        maxScrollOffset.floatValue = maxOffset
        scrollOffset.floatValue = scrollOffset.floatValue.coerceIn(0f, maxOffset)
    }

    // A tapped line can fall out of the retained history; close its card with it. The trailing
    // hypothesis being rewritten is *not* a reason to close: that line is still here.
    LaunchedEffect(lines) {
        if (lines.isEmpty()) {
            // The placeholder has no measurable text: drop any history offset with the history.
            scrollOffset.floatValue = 0f
            anchorLineId = null
            textLayout = null
            return@LaunchedEffect
        }
        val current = selection ?: return@LaunchedEffect
        if (lines.none { it.id == current.lineId }) selection = null
    }

    // Only a real gesture closes the word card; content arriving underneath a reader who is
    // already scrolled must not dismiss it.
    LaunchedEffect(userScrollGeneration) {
        if (userScrollGeneration > 0) selection = null
    }

    // Keep the anchored line where it is when the block is re-laid out (new sentence, rewritten
    // hypothesis, or the oldest line being trimmed). This is what "auto-follow is paused" means
    // in practice.
    LaunchedEffect(textLayout) {
        val layout = textLayout ?: return@LaunchedEffect
        val anchorId = anchorLineId ?: return@LaunchedEffect
        if (scrollOffset.floatValue <= 0f) return@LaunchedEffect
        val index = lines.indexOfFirst { it.id == anchorId }
        if (index < 0) {
            // The anchor row was trimmed away: pin to the oldest surviving row instead.
            scrollOffset.floatValue = maxOffset
            anchorLineId = lines.firstOrNull()?.id
            anchorLineTop = 0f
            anchorContentHeight = layout.size.height.toFloat()
            selection = null
            return@LaunchedEffect
        }
        val text = layout.layoutInput.text
        val start = starts.getOrNull(index) ?: return@LaunchedEffect
        if (text.isEmpty()) return@LaunchedEffect
        val newTop = layout.getLineTop(
            layout.getLineForOffset(start.coerceIn(0, text.length - 1)),
        )
        // Keep the anchored line at the same screen position. Growth below the anchor pushes
        // the block up; trimming above it shifts the block down. Both are compensated here.
        val height = layout.size.height.toFloat()
        val shift = (height - anchorContentHeight) - (newTop - anchorLineTop)
        if (shift != 0f) {
            scrollOffset.floatValue = (scrollOffset.floatValue + shift).coerceIn(0f, maxOffset)
            anchorLineTop = newTop
            anchorContentHeight = height
        }
        if (scrollOffset.floatValue <= 0f) anchorLineId = null
    }

    fun jumpToLatest() {
        scope.launch {
            // Take over from a running fling, then snap to the live edge in one go.
            scrollState.scroll { scrollBy(-scrollOffset.floatValue) }
        }
    }

    val scrolling = if (manualScroll) {
        Modifier.scrollable(
            state = scrollState,
            orientation = Orientation.Vertical,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(windowHeight)
            .then(scrolling)
            .onGloballyPositioned { coordinates -> parentOrigin = coordinates.localToWindow(Offset.Zero) },
    ) {
        if (lines.isEmpty()) {
            Text(
                text = emptyText,
                style = style,
                color = color.copy(alpha = color.alpha * 0.6f),
                modifier = Modifier.align(Alignment.TopStart),
            )
        } else {
            Layout(
                content = {
                    TappableWordsText(
                        lines = lines,
                        color = color,
                        highlight = selection,
                        onWordTap = { tapped -> selection = tapped },
                        style = style,
                        onLayoutResult = { result -> textLayout = result },
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(windowHeight)
                    .clipToBounds(),
            ) { measurables, constraints ->
                val content = measurables.first().measure(
                    constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity),
                )
                // Top-aligned while the block fits; once it overflows, pin the bottom so the
                // newest lines stay visible and the oldest rows are clipped away. The scroll
                // offset then pulls older rows back into the window.
                val baseY = (constraints.maxHeight - content.height).coerceAtMost(0)
                val y = baseY + scrollOffset.floatValue.roundToInt()
                layout(constraints.maxWidth, constraints.maxHeight) {
                    content.place(0, y)
                }
            }
        }

        val current = selection
        if (current != null) {
            WordPopup(
                selection = current,
                parentOrigin = parentOrigin,
                dictionary = dictionary,
                onDismiss = { selection = null },
            )
        }

        AnimatedVisibility(
            visible = manualScroll && scrollOffset.floatValue > 0f,
            enter = fadeIn() + slideInVertically { height -> height / 2 },
            exit = fadeOut() + slideOutVertically { height -> height / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
        ) {
            FilledTonalButton(
                onClick = ::jumpToLatest,
                shape = RoundedCornerShape(percent = 50),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = scrollToLatestLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/** The line to keep under the reader: its stable id and its top inside the text block. */
private data class CaptionAnchor(
    val lineId: Long,
    val lineTop: Float,
    val contentHeight: Float,
)

/** Find which line sits at the top edge of the window for a given scroll offset. */
private fun captionAnchorAt(
    layout: TextLayoutResult?,
    lines: List<TappableLine>,
    starts: List<Int>,
    maxOffset: Float,
    offset: Float,
): CaptionAnchor? {
    if (layout == null || offset <= 0f) return null
    val text = layout.layoutInput.text
    if (text.isEmpty()) return null
    val top = (maxOffset - offset).coerceIn(0f, (layout.size.height - 1).toFloat().coerceAtLeast(0f))
    val charOffset = layout.getOffsetForPosition(Offset(0f, top))
    val index = starts.indexOfLast { it <= charOffset }.coerceAtLeast(0)
    val line = lines.getOrNull(index) ?: return null
    val start = starts.getOrNull(index) ?: return null
    val textLine = layout.getLineForOffset(start.coerceIn(0, text.length - 1))
    return CaptionAnchor(
        lineId = line.id,
        lineTop = layout.getLineTop(textLine),
        contentHeight = layout.size.height.toFloat(),
    )
}

/** Character offset where each line starts in the joined text (lines are separated by "\n"). */
private fun captionLineStarts(lines: List<TappableLine>): List<Int> {
    var offset = 0
    return lines.map { line ->
        val start = offset
        offset += line.text.length + 1
        start
    }
}
