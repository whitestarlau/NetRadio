package com.netradio.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.netradio.app.asr.SubtitleState
import com.netradio.app.asr.SubtitleStatus
import com.netradio.app.dictionary.Dictionary
import com.netradio.app.i18n.LocalStrings
import com.netradio.app.ui.components.LiveCaptionViewport
import com.netradio.app.ui.components.TappableLine

/**
 * Fullscreen caption reader.
 *
 * Unlike the four-row card in the now-playing sheet, this window is sized by the screen: the
 * whole body is the caption viewport, so its height decides how many wrapped rows are visible.
 * The text style also grows on wide screens. No ellipsis and no four-line cap; when the history
 * is taller than the window, it scrolls up and keeps the newest text at the bottom.
 */
@Composable
fun FullscreenSubtitlesDialog(
    subtitles: SubtitleState,
    dictionary: Dictionary,
    stationName: String,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val lines = remember(subtitles.lines) {
        subtitles.lines.map { line -> TappableLine(line.id, line.text, line.isFinal) }
    }
    val placeholder = when (subtitles.status) {
        SubtitleStatus.OFF -> if (subtitles.enabled) strings.subtitleOffPlayback else strings.subtitleOffFullscreen
        SubtitleStatus.NEEDS_MODEL -> strings.subtitleHintNeedsModel
        SubtitleStatus.DOWNLOADING ->
            if (subtitles.installingFromBundle) strings.subtitleHintUnpacking else strings.subtitleHintDownloading
        SubtitleStatus.LOADING -> strings.subtitleHintLoading
        SubtitleStatus.RUNNING -> strings.waitingForSpeech
        SubtitleStatus.FAILED -> subtitles.error ?: strings.subtitleUnavailable
    }
    val live = subtitles.status == SubtitleStatus.RUNNING
    val dotColor = if (live) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(dotColor, CircleShape),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.liveSubtitles,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (stationName.isNotBlank()) {
                                Text(
                                    text = stationName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.FullscreenExit,
                                contentDescription = strings.exitFullscreen,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        val style = if (maxWidth >= 600.dp) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.headlineSmall
                        }
                        LiveCaptionViewport(
                            lines = lines,
                            style = style,
                            color = MaterialTheme.colorScheme.onSurface,
                            viewportHeight = maxHeight,
                            dictionary = dictionary,
                            emptyText = placeholder,
                            modifier = Modifier
                                .widthIn(max = 960.dp)
                                .align(Alignment.TopCenter),
                            manualScroll = true,
                            scrollToLatestLabel = strings.subtitleJumpToLatest,
                        )
                    }
                }
            }
        }
    }
}
