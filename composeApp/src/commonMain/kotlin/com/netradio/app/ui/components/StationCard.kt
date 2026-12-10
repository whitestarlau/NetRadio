package com.netradio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netradio.app.data.Station
import com.netradio.app.i18n.LocalStrings
import com.netradio.app.player.PlaybackState

enum class StationCardAction {
    Play,
    RemoveFavorite,
}

@Composable
fun StationCard(
    station: Station,
    playback: PlaybackState,
    modifier: Modifier = Modifier,
    action: StationCardAction = StationCardAction.Play,
    onClick: () -> Unit,
    onAction: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val isCurrent = playback.station?.stationuuid == station.stationuuid
    val isPlaying = isCurrent && playback.isPlaying
    val isBuffering = isCurrent && playback.isBuffering
    val currentError = if (isCurrent) playback.error else null
    // The trailing button defaults to the card behaviour, but the favorites list needs
    // "tap row = play" while "tap heart = remove".
    val actionClick = onAction ?: onClick

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isCurrent) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StationArtwork(station = station, size = 56.dp, cornerRadius = 16.dp)
            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = station.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isPlaying) {
                        Spacer(modifier = Modifier.width(6.dp))
                        EqualizerBars(color = MaterialTheme.colorScheme.primary)
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = currentError?.let(strings::playbackError)
                        ?: station.metaLine.ifBlank { strings.networkRadio },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (currentError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (station.qualityLabel.isNotBlank()) {
                        InfoPill(station.qualityLabel)
                    }
                    if (station.isHls) {
                        InfoPill("HLS")
                    }
                    if (isBuffering) {
                        InfoPill(strings.buffering, emphasized = true)
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (action == StationCardAction.RemoveFavorite) {
                Surface(
                    onClick = actionClick,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = strings.removeFavorite,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else {
                val background = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                }
                val foreground = if (isCurrent) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.primary
                }
                Surface(
                    onClick = actionClick,
                    shape = CircleShape,
                    color = background,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                        when {
                            isBuffering -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = foreground,
                                strokeWidth = 2.dp,
                            )
                            isPlaying -> Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = strings.pause,
                                tint = foreground,
                                modifier = Modifier.size(22.dp),
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = strings.play,
                                tint = foreground,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
