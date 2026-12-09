package com.netradio.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.netradio.app.dictionary.Dictionary

/**
 * A fixed-height window onto the live caption block.
 *
 * The window height is chosen by the caller: four rows in the now-playing sheet, almost the
 * whole screen in the fullscreen view. Text wraps and starts at the top; once the block is
 * taller than the window it is pinned to the bottom, so the newest lines stay visible and older
 * rows are clipped at the top. Because the window itself never changes height, captions cannot
 * push the rest of the UI around.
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
) {
    var parentOrigin by remember { mutableStateOf(Offset.Zero) }
    var selection by remember { mutableStateOf<TappedWord?>(null) }

    // Round the window down to whole caption rows. Clipping a block at an arbitrary pixel
    // height would slice the top line in half; at a row boundary the hidden text always ends
    // cleanly between two lines.
    val rowHeight = with(LocalDensity.current) {
        val lineHeight = style.lineHeight
        (if (lineHeight != TextUnit.Unspecified) lineHeight else 20.sp).toDp()
    }
    val rows = (viewportHeight / rowHeight).toInt().coerceAtLeast(1)
    val windowHeight = rowHeight * rows

    // A tapped line can fall out of the retained history; close its card with it. The trailing
    // hypothesis being rewritten is *not* a reason to close: that line is still here.
    LaunchedEffect(lines) {
        val current = selection ?: return@LaunchedEffect
        if (lines.none { it.id == current.lineId }) selection = null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(windowHeight)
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
                // newest lines stay visible and the oldest rows are clipped away.
                val y = (constraints.maxHeight - content.height).coerceAtMost(0)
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
    }
}
