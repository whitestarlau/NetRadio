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
 * One line of subtitle text where every English word can be tapped.
 *
 * Taps are resolved through [TextLayoutResult.getOffsetForPosition], i.e. Compose's own glyph
 * geometry, so a tap lands on the character under the finger even with proportional fonts.
 * Drags and flings fall through to the parent scroll container, so the now-playing sheet still
 * scrolls while words are tappable.
 */
@Composable
fun TappableWordsText(
    text: String,
    lineId: Long,
    color: Color,
    highlight: IntRange?,
    onWordTap: (TappedWord) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    maxLines: Int = 3,
) {
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val highlightText = MaterialTheme.colorScheme.primary

    // A trailing partial hypothesis replaces the text under our feet, so an out-of-range
    // highlight from the previous text must be dropped rather than crash the layout.
    val safeHighlight = highlight?.takeIf { !it.isEmpty() && it.first in text.indices && it.last in text.indices }

    val annotated = remember(text, safeHighlight, highlightColor, highlightText) {
        buildAnnotatedString {
            append(text)
            if (safeHighlight != null) {
                addStyle(
                    SpanStyle(background = highlightColor, color = highlightText),
                    safeHighlight.first,
                    safeHighlight.last + 1,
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
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layoutResult = it },
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates -> originOnScreen = coordinates.localToWindow(Offset.Zero) }
            .pointerInput(text) {
                detectTapGestures { position ->
                    val layout = layoutResult ?: return@detectTapGestures
                    if (text.isEmpty()) return@detectTapGestures
                    val range = wordRangeAt(text, layout.getOffsetForPosition(position)) ?: return@detectTapGestures
                    val anchor = wordBounds(layout, range, originOnScreen) ?: return@detectTapGestures
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onWordTap(
                        TappedWord(
                            word = text.substring(range.first, range.last + 1),
                            range = range,
                            anchor = anchor,
                            lineId = lineId,
                            sourceText = text,
                        ),
                    )
                }
            },
    )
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
