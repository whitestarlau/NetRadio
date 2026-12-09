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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netradio.app.asr.SubtitleState
import com.netradio.app.asr.SubtitleStatus
import com.netradio.app.dictionary.Dictionary
import com.netradio.app.player.PlaybackState
import com.netradio.app.ui.components.InfoPill
import com.netradio.app.ui.components.MessageBanner
import com.netradio.app.ui.components.StationArtwork
import com.netradio.app.ui.components.TappedWord
import com.netradio.app.ui.components.TappableLine
import com.netradio.app.ui.components.TappableWordsText
import com.netradio.app.ui.components.WordPopup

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
) {
    val station = playback.station ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val statusText = when {
        playback.error != null -> "播放遇到问题"
        playback.isBuffering -> "正在连接电台…"
        playback.isPlaying -> "正在直播"
        else -> "已暂停"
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
            )

            if (playback.error != null) {
                Spacer(modifier = Modifier.height(16.dp))
                MessageBanner(
                    message = playback.error,
                    actionLabel = "重试",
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
                                contentDescription = if (isFavorite) "取消收藏" else "收藏",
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
                        text = if (isFavorite) "已收藏" else "收藏",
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
                                contentDescription = "暂停",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(34.dp),
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "播放",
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
                                contentDescription = "停止",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Text(
                        text = "停止",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "音频流由电台直接提供 · 数据来自 Radio Browser",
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
    modifier: Modifier = Modifier,
) {
    val enabled = state.enabled
    val hint = when (state.status) {
        SubtitleStatus.OFF -> if (enabled) "播放时自动开始识别" else "在本机识别中英文，音频不会上传"
        SubtitleStatus.NEEDS_MODEL -> "首次使用需要下载识别模型"
        SubtitleStatus.DOWNLOADING ->
            if (state.installingFromBundle) "正在解压预置模型" else "正在下载识别模型"
        SubtitleStatus.LOADING -> "正在加载识别模型…"
        SubtitleStatus.RUNNING -> "正在识别 · 中英双语"
        SubtitleStatus.FAILED -> "字幕暂不可用"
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
                        text = "实时字幕",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                        text = "模型约 168 MB，建议在 Wi-Fi 下下载",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onInstall) { Text("下载") }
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
                            if (state.installingFromBundle) "已解出 $percent%" else "已下载 $percent%"
                        } ?: "正在准备…",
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
                        text = state.error ?: "字幕暂不可用",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onInstall) { Text("重试") }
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
 * The live sentences. Every English word is tappable: a tap opens a small card with the Chinese
 * gloss for that word (offline dictionary, see [com.netradio.app.dictionary.Dictionary]).
 *
 * The card is anchored to where the word was when it was tapped, not to the line: the trailing
 * hypothesis keeps being rewritten, and the sentences rotate, so following the text would make
 * the card jump around or point at a different word.
 */
@Composable
private fun SubtitleLines(state: SubtitleState, dictionary: Dictionary) {
    var parentOrigin by remember { mutableStateOf(Offset.Zero) }
    var selection by remember { mutableStateOf<TappedWord?>(null) }

    // A tapped line can be pushed out of the visible lines; close the card with it.
    // The trailing hypothesis being rewritten is *not* a reason to close: the word the user
    // asked about is still on screen, just inside fresher text.
    LaunchedEffect(state.lines) {
        val current = selection ?: return@LaunchedEffect
        if (state.lines.none { it.id == current.lineId }) selection = null
    }

    val style = MaterialTheme.typography.bodyMedium
    val rowHeight = with(LocalDensity.current) {
        val lineHeight = style.lineHeight
        (if (lineHeight != TextUnit.Unspecified) lineHeight else 20.sp).toDp()
    }
    val viewportHeight = rowHeight * SUBTITLE_VIEWPORT_ROWS
    val tappableLines = remember(state.lines) {
        state.lines.map { line -> TappableLine(line.id, line.text, line.isFinal) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(viewportHeight)
            .onGloballyPositioned { coordinates -> parentOrigin = coordinates.localToWindow(Offset.Zero) },
    ) {
        if (state.lines.isEmpty()) {
            Text(
                text = "等待语音…",
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.TopStart),
            )
        } else {
            Layout(
                content = {
                    TappableWordsText(
                        lines = tappableLines,
                        color = MaterialTheme.colorScheme.onSurface,
                        highlight = selection,
                        onWordTap = { tapped -> selection = tapped },
                        style = style,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(viewportHeight)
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
