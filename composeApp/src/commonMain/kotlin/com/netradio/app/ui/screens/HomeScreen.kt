package com.netradio.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netradio.app.data.Station
import com.netradio.app.i18n.LocalStrings
import com.netradio.app.player.PlaybackState
import com.netradio.app.presentation.HomeUiState
import com.netradio.app.ui.countryLabel
import com.netradio.app.ui.components.ErrorState
import com.netradio.app.ui.components.MessageBanner
import com.netradio.app.ui.components.SectionHeader
import com.netradio.app.ui.components.StationCard
import com.netradio.app.ui.components.StationSkeletonCard

private val GENRE_TAGS = listOf<String?>(
    null,
    "jazz",
    "classical",
    "rock",
    "pop",
    "electronic",
    "news",
    "ambient",
    "hip hop",
    "oldies",
    "talk",
)

@Composable
fun HomeScreen(
    state: HomeUiState,
    playback: PlaybackState,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onAbout: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectTag: (String?) -> Unit,
    onOpenCountryPicker: () -> Unit,
    onToggleStation: (Station) -> Unit,
    onSurpriseMe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val popularSubtitle = state.selectedCountry?.let { country ->
        strings.countryPopularity(countryLabel(country, strings))
    } ?: strings.globalPopularity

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
        item(key = "header") {
            HomeHeader(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                onAbout = onAbout,
            )
        }

        item(key = "searchEntry") {
            SearchEntry(onClick = onOpenSearch)
        }

        item(key = "hero") {
            HeroCard(onSurpriseMe = onSurpriseMe)
        }

        item(key = "genreHeader") {
            SectionHeader(
                title = strings.exploreByGenre,
                subtitle = strings.exploreByGenreSubtitle,
            )
        }

        item(key = "genreChips") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(GENRE_TAGS, key = { it ?: "all" }) { tag ->
                    val selected = state.selectedTag == tag
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectTag(tag) },
                        label = { Text(strings.genreName(tag)) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }
        }

        item(key = "popularHeader") {
            SectionHeader(
                title = strings.popularStations,
                subtitle = popularSubtitle,
                trailing = {
                    AssistChip(
                        onClick = onOpenCountryPicker,
                        label = { Text(countryLabel(state.selectedCountry, strings)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = AssistChipDefaults.assistChipColors(
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            leadingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                },
            )
        }

        when {
            state.isLoading -> {
                items(count = 6, key = { "skeleton-$it" }) {
                    StationSkeletonCard()
                }
            }

            state.hasError && state.stations.isEmpty() -> {
                item(key = "error") {
                    ErrorState(
                        title = strings.homeErrorTitle,
                        message = strings.homeLoadError,
                        actionLabel = strings.reload,
                        onAction = onRefresh,
                    )
                }
            }

            state.stations.isEmpty() -> {
                item(key = "empty") {
                    ErrorState(
                        title = strings.homeEmptyTitle,
                        message = strings.homeEmptyMessage,
                    )
                }
            }

            else -> {
                if (state.hasError) {
                    item(key = "banner") {
                        MessageBanner(
                            message = strings.homeLoadError,
                            actionLabel = strings.retry,
                            onAction = onRefresh,
                        )
                    }
                }
                items(state.stations, key = { it.stationuuid }) { station ->
                    StationCard(
                        station = station,
                        playback = playback,
                        onClick = { onToggleStation(station) },
                    )
                }
            }
        }

        item(key = "footer") {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                Text(
                    text = strings.footerData,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = strings.footerVersion,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun HomeHeader(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onAbout: () -> Unit,
) {
    val strings = LocalStrings.current
    Row(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "NETRADIO",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.4.sp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = strings.discoverTitle,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = strings.discoverSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.Top) {
            IconButton(onClick = onRefresh) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = strings.refresh,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onAbout) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = strings.about,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SearchEntry(onClick: () -> Unit) {
    val strings = LocalStrings.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = strings.searchEntry,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun HeroCard(onSurpriseMe: () -> Unit) {
    val strings = LocalStrings.current
    val heroShape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(heroShape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color(0xFF101B33),
                        Color(0xFF2A1B45),
                        Color(0xFF4A1F32),
                    ),
                ),
            ),
    ) {
        Box(
            modifier = Modifier
                .size(190.dp)
                .offset(x = 214.dp, y = (-74).dp)
                .background(Color(0xFFFF7A59).copy(alpha = 0.33f), CircleShape),
        )
        Box(
            modifier = Modifier
                .size(170.dp)
                .offset(x = (-62).dp, y = 112.dp)
                .background(Color(0xFF00D1B2).copy(alpha = 0.22f), CircleShape),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFB86C)),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "LIVE FROM EVERYWHERE",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                        color = Color.White,
                    )
                }
            }

            Column {
                Text(
                    text = strings.heroTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    lineHeight = 33.sp,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onSurpriseMe,
                        shape = RoundedCornerShape(50),
                        color = Color(0xFFFFB86C),
                        modifier = Modifier.height(38.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                tint = Color(0xFF22150A),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.surpriseMe,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFF22150A),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = strings.heroBadge,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
            }
        }
    }
}
