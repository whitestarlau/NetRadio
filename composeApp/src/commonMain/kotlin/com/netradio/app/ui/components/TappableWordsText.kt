package com.netradio.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle

/**
 * A word the listener tapped: what it says, where it says it, and where on screen it sits
 * (window pixels, so a popup can be placed beside it later even if the sentence changes).
 */
data class TappedWord(
    val word: String,
    val range: IntRange,
    val anchor: Rect,
    /** The line it came from: the now-playing sheet closes the card when that line disappears. */
    val lineId: Long,
    /** The exact text it came from: a rewritten hypothesis must not leave a stale highlight. */
    val sourceText: String,
)

/**
 * One sentence inside the live caption block. The id is stable across rewrites, so a tapped
 * word can be tied to the sentence it came from.
 */
data class TappableLine(
    val id: Long,
    val text: String,
    val isFinal: Boolean,
)

/**
 * The live caption block: one flowing text where every English word can be tapped.
 *
 * Lines are joined with newlines, so Compose wraps each sentence naturally. The caller decides
 * how much of the block is visible; this composable never ellipsizes or drops content.
 *
 * Taps are resolved through [TextLayoutResult.getOffsetForPosition], i.e. Compose's own glyph
 * geometry, so a tap lands on the character under the finger even with proportional fonts.
 * Drags and flings are left to the parent scroll container (the caption viewport in fullscreen,
 * the sheet in the compact card), so scrolling works while words are tappable.
 */
@Composable
fun TappableWordsText(
    lines: List<TappableLine>,
    color: Color,
    highlight: TappedWord?,
    onWordTap: (TappedWord) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    partialAlpha: Float = 0.55f,
    onLayoutResult: (TextLayoutResult) -> Unit = {},
) {
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val highlightText = MaterialTheme.colorScheme.primary

    val text = remember(lines) { lines.joinToString("\n") { it.text } }
    val starts = remember(lines) { lineStarts(lines) }

    // A trailing partial hypothesis replaces the text under our feet, so an out-of-range
    // highlight from the previous text must be dropped rather than crash the layout.
    val highlightRange = remember(lines, highlight) {
        val tapped = highlight ?: return@remember null
        val index = lines.indexOfFirst { it.id == tapped.lineId && it.text == tapped.sourceText }
        if (index < 0) return@remember null
        val lineLength = lines[index].text.length
        if (tapped.range.first !in 0 until lineLength || tapped.range.last !in 0 until lineLength) {
            return@remember null
        }
        val start = starts[index]
        (start + tapped.range.first)..(start + tapped.range.last)
    }

    val annotated = remember(text, lines, highlightRange, color, partialAlpha, highlightColor, highlightText) {
        buildAnnotatedString {
            lines.forEachIndexed { index, line ->
                if (index > 0) append('\n')
                withStyle(
                    SpanStyle(
                        color = color.copy(
                            alpha = color.alpha * if (line.isFinal) 1f else partialAlpha,
                        ),
                    ),
                ) {
                    append(line.text)
                }
            }
            if (highlightRange != null) {
                addStyle(
                    SpanStyle(background = highlightColor, color = highlightText),
                    highlightRange.first,
                    highlightRange.last + 1,
                )
            }
        }
    }

    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var originOnScreen by remember { mutableStateOf(Offset.Zero) }
    val haptics = LocalHapticFeedback.current

    Text(
        text = annotated,
        style = style,
        color = color,
        // Captions scroll rather than truncate: the viewport clips the top when the block grows.
        overflow = TextOverflow.Clip,
        onTextLayout = { result ->
            layoutResult = result
            onLayoutResult(result)
        },
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates -> originOnScreen = coordinates.localToWindow(Offset.Zero) }
            .pointerInput(text, starts) {
                detectTapGestures { position ->
                    val layout = layoutResult ?: return@detectTapGestures
                    if (text.isEmpty()) return@detectTapGestures
                    val tappedRange = wordRangeAt(text, layout.getOffsetForPosition(position))
                        ?: return@detectTapGestures
                    val lineIndex = starts.indexOfLast { it <= tappedRange.first }
                    val line = lines.getOrNull(lineIndex) ?: return@detectTapGestures
                    val start = starts[lineIndex]
                    val localRange = (tappedRange.first - start)..(tappedRange.last - start)
                    if (localRange.first !in line.text.indices || localRange.last !in line.text.indices) {
                        return@detectTapGestures
                    }
                    val anchor = wordBounds(layout, tappedRange, originOnScreen)
                        ?: return@detectTapGestures
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onWordTap(
                        TappedWord(
                            word = text.substring(tappedRange.first, tappedRange.last + 1),
                            range = localRange,
                            anchor = anchor,
                            lineId = line.id,
                            sourceText = line.text,
                        ),
                    )
                }
            },
    )
}

/** Character offset where each line starts in the joined text (lines are separated by "\n"). */
private fun lineStarts(lines: List<TappableLine>): List<Int> {
    var offset = 0
    return lines.map { line ->
        val start = offset
        offset += line.text.length + 1
        start
    }
}

/** Character range of the word around [offset], or null when the tap missed a word. */
private fun wordRangeAt(text: String, offset: Int): IntRange? {
    var index = offset.coerceIn(0, (text.length - 1).coerceAtLeast(0))
    // Tapping the right half of a letter reports the next character, which may be a space.
    if (!text[index].isWordChar() && index > 0 && text[index - 1].isWordChar()) index--
    if (!text[index].isWordChar()) return null

    var start = index
    while (start > 0 && text[start - 1].isWordChar()) start--
    var end = index
    while (end + 1 < text.length && text[end + 1].isWordChar()) end++
    // A hyphen or apostrophe at the edge of the token belongs to the punctuation, not the word.
    while (start < end && !text[start].isAsciiLetter()) start++
    while (end > start && !text[end].isAsciiLetter()) end--
    return start..end
}

/** Screen rectangle of [range], in window pixels. */
private fun wordBounds(layout: TextLayoutResult, range: IntRange, origin: Offset): Rect? {
    if (range.first !in layout.layoutInput.text.indices) return null
    val first = layout.getBoundingBox(range.first)
    val lastIndex = range.last.coerceAtMost(layout.layoutInput.text.length - 1)
    val last = if (lastIndex > range.first) layout.getBoundingBox(lastIndex) else first
    // A word that wrapped onto the next line: keep the first line's box, it is enough to place a popup.
    val left = first.left
    val right = if (last.top == first.top) last.right else first.right
    return Rect(
        left = left + origin.x,
        top = first.top + origin.y,
        right = right + origin.x,
        bottom = first.bottom + origin.y,
    )
}

/**
 * What counts as tappable: ASCII letters plus the apostrophes and hyphens that live inside
 * English words ("don't", "long-term"). Chinese characters are letters but ECDICT is English →
 * Chinese, so a tap on them does nothing instead of opening a card that cannot answer.
 */
private fun Char.isWordChar(): Boolean = isAsciiLetter() || this == '\'' || this == '\u2019' || this == '-'

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
