package com.netradio.app

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.netradio.app.ui.AboutDialog
import com.netradio.app.ui.components.MiniPlayer
import com.netradio.app.ui.screens.FavoritesScreen
import com.netradio.app.ui.screens.HomeScreen
import com.netradio.app.ui.screens.SearchScreen
import com.netradio.app.ui.sheets.CountryPickerSheet
import com.netradio.app.ui.sheets.FullscreenSubtitlesDialog
import com.netradio.app.ui.sheets.NowPlayingSheet
import com.netradio.app.ui.theme.NetRadioTheme

private enum class AppTab(val label: String) {
    Discover("发现"),
    Search("搜索"),
    Favorites("收藏"),
}

@Composable
fun App(container: AppContainer) {
    NetRadioTheme {
        val store = container.store
        val homeState by store.home.collectAsState()
        val searchState by store.search.collectAsState()
        val favorites by store.favorites.collectAsState()
        val playback by store.playback.collectAsState()
        val subtitles by store.subtitles.collectAsState()

        var tab by remember { mutableStateOf(AppTab.Discover) }
        var showNowPlaying by remember { mutableStateOf(false) }
        var showFullscreenSubtitles by remember { mutableStateOf(false) }
        var showCountryPicker by remember { mutableStateOf(false) }
        var showAbout by remember { mutableStateOf(false) }

        LaunchedEffect(playback.station?.stationuuid) {
            if (playback.station == null) {
                showNowPlaying = false
            }
            // The reader belongs to the station that was playing when it was opened.
            showFullscreenSubtitles = false
        }

        val background = MaterialTheme.colorScheme.background
        val primary = MaterialTheme.colorScheme.primary
        val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background),
        ) {
            Scaffold(
                modifier = Modifier.imePadding(),
                containerColor = background,
                bottomBar = {
                    // Opaque behind the translucent mini player, otherwise list items
                    // bleed through the bar and the UI looks broken.
                    Column(modifier = Modifier.background(background)) {
                        if (playback.station != null) {
                            MiniPlayer(
                                playback = playback,
                                subtitleText = subtitles.lines.lastOrNull()?.text,
                                onOpen = { showNowPlaying = true },
                                onTogglePlayPause = { store.togglePlayPause() },
                                onStop = { store.stopPlayback() },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        )
                        NavigationBar(
                            containerColor = background,
                            tonalElevation = 0.dp,
                        ) {
                            NavigationBarItem(
                                selected = tab == AppTab.Discover,
                                onClick = { tab = AppTab.Discover },
                                icon = {
                                    Icon(Icons.Rounded.Home, contentDescription = null)
                                },
                                label = { Text(AppTab.Discover.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = primary,
                                    selectedTextColor = primary,
                                    indicatorColor = primary.copy(alpha = 0.12f),
                                    unselectedIconColor = onSurfaceVariant,
                                    unselectedTextColor = onSurfaceVariant,
                                ),
                            )
                            NavigationBarItem(
                                selected = tab == AppTab.Search,
                                onClick = { tab = AppTab.Search },
                                icon = {
                                    Icon(Icons.Rounded.Search, contentDescription = null)
                                },
                                label = { Text(AppTab.Search.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = primary,
                                    selectedTextColor = primary,
                                    indicatorColor = primary.copy(alpha = 0.12f),
                                    unselectedIconColor = onSurfaceVariant,
                                    unselectedTextColor = onSurfaceVariant,
                                ),
                            )
                            NavigationBarItem(
                                selected = tab == AppTab.Favorites,
                                onClick = { tab = AppTab.Favorites },
                                icon = {
                                    Icon(
                                        imageVector = if (tab == AppTab.Favorites) {
                                            Icons.Rounded.Favorite
                                        } else {
                                            Icons.Rounded.FavoriteBorder
                                        },
                                        contentDescription = null,
                                    )
                                },
                                label = { Text(AppTab.Favorites.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = primary,
                                    selectedTextColor = primary,
                                    indicatorColor = primary.copy(alpha = 0.12f),
                                    unselectedIconColor = onSurfaceVariant,
                                    unselectedTextColor = onSurfaceVariant,
                                ),
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Crossfade(
                    targetState = tab,
                    label = "tab-crossfade",
                ) { currentTab ->
                    when (currentTab) {
                        AppTab.Discover -> HomeScreen(
                            state = homeState,
                            playback = playback,
                            contentPadding = innerPadding,
                            onRefresh = { store.refreshHome() },
                            onAbout = { showAbout = true },
                            onOpenSearch = { tab = AppTab.Search },
                            onSelectTag = { store.selectTag(it) },
                            onOpenCountryPicker = { showCountryPicker = true },
                            onToggleStation = { store.toggleStation(it) },
                            onSurpriseMe = { store.surpriseMe() },
                        )

                        AppTab.Search -> SearchScreen(
                            state = searchState,
                            playback = playback,
                            contentPadding = innerPadding,
                            onQueryChange = { store.setQuery(it) },
                            onSearchSubmit = { store.retrySearch() },
                            onRetry = { store.retrySearch() },
                            onSuggestionClick = { store.setQuery(it) },
                            onToggleStation = { store.toggleStation(it) },
                        )

                        AppTab.Favorites -> FavoritesScreen(
                            favorites = favorites,
                            playback = playback,
                            contentPadding = innerPadding,
                            onToggleStation = { store.toggleStation(it) },
                            onRemoveFavorite = { store.removeFavorite(it.stationuuid) },
                            onGoDiscover = { tab = AppTab.Discover },
                        )
                    }
                }
            }

            if (showNowPlaying && playback.station != null) {
                NowPlayingSheet(
                    playback = playback,
                    isFavorite = favorites.any { it.stationuuid == playback.station?.stationuuid },
                    subtitles = subtitles,
                    dictionary = store.dictionary,
                    onDismiss = { showNowPlaying = false },
                    onToggleFavorite = {
                        playback.station?.let { store.toggleFavorite(it) }
                    },
                    onTogglePlayPause = { store.togglePlayPause() },
                    onStop = { store.stopPlayback() },
                    onRetry = {
                        playback.station?.let { store.toggleStation(it) }
                    },
                    onToggleSubtitles = { store.toggleSubtitles() },
                    onInstallSubtitleModel = { store.installSubtitleModel() },
                    onExpandSubtitles = { showFullscreenSubtitles = true },
                )
            }

            if (showFullscreenSubtitles && playback.station != null) {
                FullscreenSubtitlesDialog(
                    subtitles = subtitles,
                    dictionary = store.dictionary,
                    stationName = playback.station?.displayName.orEmpty(),
                    onDismiss = { showFullscreenSubtitles = false },
                )
            }

            if (showCountryPicker) {
                CountryPickerSheet(
                    countries = homeState.countries,
                    selected = homeState.selectedCountry,
                    onDismiss = { showCountryPicker = false },
                    onSelect = { country ->
                        showCountryPicker = false
                        store.selectCountry(country)
                    },
                )
            }

            if (showAbout) {
                AboutDialog(onDismiss = { showAbout = false })
            }
        }
    }
}
