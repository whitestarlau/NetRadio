package com.netradio.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netradio.app.data.Station
import com.netradio.app.i18n.LocalStrings
import com.netradio.app.player.PlaybackState
import com.netradio.app.ui.components.StationCard
import com.netradio.app.ui.components.StationCardAction

@Composable
fun FavoritesScreen(
    favorites: List<Station>,
    playback: PlaybackState,
    contentPadding: PaddingValues,
    onToggleStation: (Station) -> Unit,
    onRemoveFavorite: (Station) -> Unit,
    onGoDiscover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    // Removing a favorite is easy to trigger by accident, so the heart asks for confirmation
    // first instead of dropping the station straight away.
    var pendingRemoval by remember { mutableStateOf<Station?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp + contentPadding.calculateTopPadding(),
            bottom = 28.dp + contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "favorites-header") {
            Column(modifier = Modifier.padding(top = 0.dp)) {
                Text(
                    text = strings.tabFavorites,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = if (favorites.isEmpty()) {
                        strings.favoritesSubtitleEmpty
                    } else {
                        strings.favoritesSubtitleCount(favorites.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (favorites.isEmpty()) {
            item(key = "favorites-empty") {
                EmptyFavorites(onGoDiscover = onGoDiscover)
            }
        } else {
            items(favorites, key = { it.stationuuid }) { station ->
                StationCard(
                    station = station,
                    playback = playback,
                    action = StationCardAction.RemoveFavorite,
                    onClick = { onToggleStation(station) },
                    onAction = { pendingRemoval = station },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    pendingRemoval?.let { station ->
        RemoveFavoriteDialog(
            stationName = station.displayName,
            onConfirm = {
                onRemoveFavorite(station)
                pendingRemoval = null
            },
            onDismiss = { pendingRemoval = null },
        )
    }
}

@Composable
private fun RemoveFavoriteDialog(
    stationName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = strings.removeFavoriteTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Text(
                text = strings.removeFavoriteMessage(stationName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = strings.removeFavorite, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = strings.cancel)
            }
        },
    )
}

@Composable
private fun EmptyFavorites(onGoDiscover: () -> Unit) {
    val strings = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.FavoriteBorder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = strings.favoritesEmptyTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = strings.favoritesEmptyMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(18.dp))
            Button(onClick = onGoDiscover, shape = RoundedCornerShape(50)) {
                Text(strings.goDiscover)
            }
        }
    }
}
