package com.netradio.app.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netradio.app.asr.SubtitleState
import com.netradio.app.asr.SubtitleStatus
import com.netradio.app.dictionary.Dictionary
import com.netradio.app.i18n.LocalStrings
import com.netradio.app.player.PlaybackState
import com.netradio.app.ui.components.InfoPill
import com.netradio.app.ui.components.LiveCaptionViewport
import com.netradio.app.ui.components.MessageBanner
import com.netradio.app.ui.components.StationArtwork
import com.netradio.app.ui.components.TappableLine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    playback: PlaybackState,
    isFavorite: Boolean,
    subtitles: SubtitleState,
    dictionary: Dictionary,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onInstallSubtitleModel: () -> Unit,
    onExpandSubtitles: () -> Unit,
) {
    val station = playback.station ?: return
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val statusText = when {
        playback.error != null -> strings.statusPlaybackError
        playback.isBuffering -> strings.statusConnecting
        playback.isPlaying -> strings.statusLive
        else -> strings.statusPaused
    }
    val statusColor = when {
        playback.error != null -> MaterialTheme.colorScheme.error
        playback.isPlaying || playback.isBuffering -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp)
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(210.dp)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                Color.Transparent,
                            ),
                        ),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                StationArtwork(station = station, size = 160.dp, cornerRadius = 38.dp)
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(statusColor, CircleShape),
                )
                Spacer(modifier = Modifier.size(7.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = station.displayName,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )

            val nowPlaying = playback.nowPlaying
            if (!nowPlaying.isNullOrBlank() && nowPlaying != station.displayName) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = nowPlaying,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }

            if (station.metaLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = station.metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (station.codec.isNotBlank()) {
                    InfoPill(station.codec.uppercase())
                }
                if (station.bitrate > 0) {
                    InfoPill("${station.bitrate} kbps")
                }
                InfoPill(if (station.isHls) "HLS" else "LIVE", emphasized = station.isHls)
            }

            Spacer(modifier = Modifier.height(16.dp))

            SubtitlesSection(
                state = subtitles,
                dictionary = dictionary,
                onToggle = onToggleSubtitles,
                onInstall = onInstallSubtitleModel,
                onExpand = onExpandSubtitles,
            )

            if (playback.error != null) {
                Spacer(modifier = Modifier.height(16.dp))
                MessageBanner(
                    message = playback.error?.let(strings::playbackError).orEmpty(),
                    actionLabel = strings.retry,
                    onAction = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        onClick = onToggleFavorite,
                        shape = CircleShape,
                        color = if (isFavorite) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = if (isFavorite) {
                                    Icons.Rounded.Favorite
                                } else {
                                    Icons.Rounded.FavoriteBorder
                                },
                                contentDescription = if (isFavorite) strings.removeFavorite else strings.favorite,
                                tint = if (isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Text(
                        text = if (isFavorite) strings.favorited else strings.favorite,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    onClick = onTogglePlayPause,
                    enabled = playback.supported,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(76.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(76.dp)) {
                        when {
                            playback.isBuffering -> CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 3.dp,
                            )
                            playback.isPlaying -> Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = strings.pause,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(34.dp),
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = strings.play,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        onClick = onStop,
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = strings.stop,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Text(
                        text = strings.stop,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = strings.nowPlayingFooter,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Subtitle switch + live lines. Kept inside the now-playing sheet rather than a separate screen:
 * subtitles are something you glance at while listening, not a destination.
 */
@Composable
private fun SubtitlesSection(
    state: SubtitleState,
    dictionary: Dictionary,
    onToggle: () -> Unit,
    onInstall: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val enabled = state.enabled
    val hint = when (state.status) {
        SubtitleStatus.OFF -> if (enabled) strings.subtitleHintOffEnabled else strings.subtitleHintOffDisabled
        SubtitleStatus.NEEDS_MODEL -> strings.subtitleHintNeedsModel
        SubtitleStatus.DOWNLOADING ->
            if (state.installingFromBundle) strings.subtitleHintUnpacking else strings.subtitleHintDownloading
        SubtitleStatus.LOADING -> strings.subtitleHintLoading
        SubtitleStatus.RUNNING -> strings.subtitleHintRunning
        SubtitleStatus.FAILED -> strings.subtitleHintFailed
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Subtitles,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.liveSubtitles,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (enabled) {
                    IconButton(
                        onClick = onExpand,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = strings.fullscreenSubtitles,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Switch(checked = enabled, onCheckedChange = { onToggle() })
            }

            if (state.status == SubtitleStatus.OFF && state.enabled && state.lines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                SubtitleLines(state, dictionary)
            }

            when (state.status) {
                SubtitleStatus.OFF -> Unit

                SubtitleStatus.NEEDS_MODEL -> Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.subtitleModelSizeHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onInstall) { Text(strings.download) }
                }

                SubtitleStatus.DOWNLOADING -> {
                    val progress = state.downloadProgress
                    Spacer(modifier = Modifier.height(10.dp))
                    if (progress == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        text = progress?.let {
                            val percent = (it * 100).toInt()
                            if (state.installingFromBundle) strings.unpackProgress(percent) else strings.downloadProgress(percent)
                        } ?: strings.preparing,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                SubtitleStatus.LOADING -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                SubtitleStatus.RUNNING -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    SubtitleLines(state, dictionary)
                }

                SubtitleStatus.FAILED -> Column(modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        text = state.error ?: strings.subtitleUnavailable,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onInstall) { Text(strings.retry) }
                }
            }
        }
    }
}

/**
 * How many text rows the live caption area reserves. The area keeps this exact height for as
 * long as subtitles are running, so the sheet does not grow (and shove the artwork and controls
 * upwards) as sentences arrive.
 *
 * Sentences wrap normally. Captions start at the top of the viewport; once the transcript is
 * taller than the viewport, the whole block moves up so the newest text stays visible and the
 * oldest rows are clipped away.
 */
private const val SUBTITLE_VIEWPORT_ROWS = 4

/**
 * The compact card is only four rows tall, so it never needs more than four recent sentences.
 * The state retains a longer history for the fullscreen view; feeding all of it to this small
 * viewport would make Compose re-layout thousands of hidden characters on every partial result.
 */
private const val COMPACT_CAPTION_SENTENCES = 4

/**
 * The live sentences. Every English word is tappable: a tap opens a small card with the Chinese
 * gloss for that word (offline dictionary, see [com.netradio.app.dictionary.Dictionary]).
 *
 * The card is anchored to where the word was when it was tapped, not to the line: the trailing
 * hypothesis keeps being rewritten, and the sentences rotate, so following the text would make
 * the card jump around or point at a different word.
 */
@Composable
private fun SubtitleLines(state: SubtitleState, dictionary: Dictionary) {
    val strings = LocalStrings.current
    val style = MaterialTheme.typography.bodyMedium
    val rowHeight = with(LocalDensity.current) {
        val lineHeight = style.lineHeight
        (if (lineHeight != TextUnit.Unspecified) lineHeight else 20.sp).toDp()
    }
    val viewportHeight = rowHeight * SUBTITLE_VIEWPORT_ROWS
    val lines = remember(state.lines) {
        state.lines
            .takeLast(COMPACT_CAPTION_SENTENCES)
            .map { line -> TappableLine(line.id, line.text, line.isFinal) }
    }

    LiveCaptionViewport(
        lines = lines,
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        viewportHeight = viewportHeight,
        dictionary = dictionary,
        emptyText = strings.waitingForSpeech,
    )
}
