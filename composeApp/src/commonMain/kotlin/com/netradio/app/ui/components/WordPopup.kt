package com.netradio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.netradio.app.dictionary.Dictionary
import com.netradio.app.dictionary.WordEntry
import com.netradio.app.dictionary.WordForm
import com.netradio.app.i18n.LocalStrings
import kotlin.math.roundToInt

/**
 * The little card that appears next to a tapped subtitle word.
 *
 * Placement is computed in window pixels and clamped into the window, so a word on the last line
 * of the sheet still gets a fully visible card (it flips above the word instead of off-screen).
 * [parentOrigin] is the window position of the layout this popup is declared in: Compose anchors
 * popups to their *parent*, not to the window, so the offset has to be made relative.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun WordPopup(
    selection: TappedWord,
    parentOrigin: Offset,
    dictionary: Dictionary,
    onDismiss: () -> Unit,
) {
    // Tapping "go's past tense" label switches the card to the headword without moving it.
    var shownWord by remember(selection) { mutableStateOf(selection.word) }

    val lookup by produceState<WordLookupState>(WordLookupState.Loading, shownWord) {
        value = WordLookupState.Loading
        value = dictionary.lookup(shownWord)?.let { WordLookupState.Found(it) } ?: WordLookupState.Missing
    }

    val density = LocalDensity.current
    val container = LocalWindowInfo.current.containerSize
    val cardWidth = 292.dp
    val cardWidthPx = with(density) { cardWidth.toPx() }
    val marginPx = with(density) { 10.dp.toPx() }
    // Only used to decide above/below; the card may end up shorter or taller than this.
    val estimatedHeightPx = with(density) { 120.dp.toPx() }

    val maxX = (container.width - cardWidthPx - marginPx).coerceAtLeast(marginPx)
    val visibleX = selection.anchor.left.coerceIn(marginPx, maxX)
    val below = selection.anchor.bottom + marginPx
    val visibleY = if (below + estimatedHeightPx <= container.height - marginPx) {
        below
    } else {
        (selection.anchor.top - estimatedHeightPx - marginPx).coerceAtLeast(marginPx)
    }

    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(
            (visibleX - parentOrigin.x).roundToInt(),
            (visibleY - parentOrigin.y).roundToInt(),
        ),
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            ),
            shadowElevation = 10.dp,
            tonalElevation = 2.dp,
            modifier = Modifier.width(cardWidth),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                when (val state = lookup) {
                    WordLookupState.Loading -> LoadingBody(selection.word)
                    WordLookupState.Missing -> MissingBody(selection.word)
                    is WordLookupState.Found -> FoundBody(
                        entry = state.entry,
                        onLookupBase = { baseForm ->
                            if (baseForm != shownWord) shownWord = baseForm
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FoundBody(entry: WordEntry, onLookupBase: (String) -> Unit) {
    val strings = LocalStrings.current
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = entry.word,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (entry.phonetic.isNotBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "/${entry.phonetic}/",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }

    val baseForm = entry.baseForm
    if (baseForm != null) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = strings.formPhrase(baseForm, entry.formLabel ?: WordForm.INFLECTION),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable { onLookupBase(baseForm) }
                .padding(vertical = 2.dp),
        )
    }

    Spacer(modifier = Modifier.height(6.dp))

    Row(verticalAlignment = Alignment.Top) {
        val partOfSpeech = entry.partOfSpeech
        if (partOfSpeech != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            ) {
                Text(
                    text = partOfSpeech,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = entry.translation,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 8,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(max = 200.dp).widthIn(max = 224.dp),
        )
    }
}

@Composable
private fun LoadingBody(word: String) {
    val strings = LocalStrings.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = word,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.width(10.dp))
        CircularProgressIndicator(
            modifier = Modifier.size(14.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = strings.lookingUp,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MissingBody(word: String) {
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = word,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = strings.wordNotInDictionary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = strings.wordHintNames,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

private sealed interface WordLookupState {
    data object Loading : WordLookupState
    data object Missing : WordLookupState
    data class Found(val entry: WordEntry) : WordLookupState
}
