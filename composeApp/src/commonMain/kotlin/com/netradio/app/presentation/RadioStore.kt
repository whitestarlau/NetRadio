package com.netradio.app.presentation

import com.netradio.app.data.Country
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.data.Station
import com.netradio.app.player.AudioPlayer
import com.netradio.app.player.PlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val stations: List<Station> = emptyList(),
    val selectedTag: String? = null,
    val selectedCountry: Country? = null,
    val countries: List<Country> = emptyList(),
    val error: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val hasSearched: Boolean = false,
    val results: List<Station> = emptyList(),
    val error: String? = null,
)

/**
 * Single source of truth for the whole UI. Manual wiring, no DI framework.
 */
class RadioStore(
    private val repository: RadioRepository,
    private val favoritesStore: FavoritesStore,
    private val player: AudioPlayer,
    private val scope: CoroutineScope,
) {

    private val _home = MutableStateFlow(HomeUiState())
    val home: StateFlow<HomeUiState> = _home.asStateFlow()

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    val favorites: StateFlow<List<Station>> = favoritesStore.favorites
    val playback: StateFlow<PlaybackState> = player.state

    private var homeJob: Job? = null
    private var searchJob: Job? = null

    init {
        // Countries and the home feed load in parallel; a failing country list is harmless.
        scope.launch { loadCountries() }
        loadHome(keepContent = false)
    }

    fun selectTag(tag: String?) {
        val next = if (_home.value.selectedTag == tag) null else tag
        _home.value = _home.value.copy(selectedTag = next)
        loadHome(keepContent = false)
    }

    fun selectCountry(country: Country?) {
        _home.value = _home.value.copy(selectedCountry = country)
        loadHome(keepContent = false)
    }

    fun refreshHome() {
        loadHome(keepContent = true)
    }

    fun setQuery(value: String) {
        val previous = _search.value
        val keyword = value.trim()

        if (keyword.isEmpty()) {
            searchJob?.cancel()
            searchJob = null
            _search.value = SearchUiState(query = value)
            return
        }

        val keywordChanged = previous.query.trim() != keyword
        _search.value = previous.copy(
            query = value,
            isLoading = true,
            hasSearched = if (keywordChanged) false else previous.hasSearched,
            results = if (keywordChanged) emptyList() else previous.results,
            error = null,
        )

        searchJob?.cancel()
        searchJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            runSearch(keyword)
        }
    }

    fun retrySearch() {
        val keyword = _search.value.query.trim()
        if (keyword.isEmpty()) return
        searchJob?.cancel()
        _search.value = _search.value.copy(isLoading = true, error = null)
        searchJob = scope.launch { runSearch(keyword) }
    }

    fun toggleStation(station: Station) {
        val current = player.state.value.station
        if (current?.stationuuid == station.stationuuid) {
            player.togglePlayPause()
        } else {
            player.toggle(station)
        }
    }

    fun togglePlayPause() = player.togglePlayPause()

    fun stopPlayback() = player.stop()

    fun clearPlayerError() = player.clearError()

    fun toggleFavorite(station: Station) = favoritesStore.toggle(station)

    fun removeFavorite(stationId: String) = favoritesStore.remove(stationId)

    fun isFavorite(stationId: String): Boolean = favoritesStore.isFavorite(stationId)

    fun surpriseMe() {
        scope.launch {
            val station = try {
                repository.randomStation()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                null
            } ?: _home.value.stations.randomOrNull()

            if (station != null) {
                player.toggle(station)
            }
        }
    }

    private fun loadHome(keepContent: Boolean) {
        homeJob?.cancel()

        val current = _home.value
        _home.value = if (keepContent && current.stations.isNotEmpty()) {
            current.copy(isRefreshing = true, isLoading = false, error = null)
        } else {
            current.copy(isLoading = true, isRefreshing = false, stations = emptyList(), error = null)
        }

        val tag = _home.value.selectedTag
        val countryCode = _home.value.selectedCountry?.code?.takeIf { it.isNotBlank() }

        homeJob = scope.launch {
            try {
                val stations = repository.popular(limit = 60, tag = tag, countryCode = countryCode)
                _home.value = _home.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    stations = stations,
                    error = null,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                _home.value = _home.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    error = "无法加载电台，请检查网络后重试",
                )
            }
        }
    }

    private suspend fun loadCountries() {
        val countries = try {
            repository.countries()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            emptyList()
        }
        if (countries.isNotEmpty()) {
            _home.value = _home.value.copy(countries = countries)
        }
    }

    private suspend fun runSearch(keyword: String) {
        try {
            val results = repository.search(keyword)
            if (_search.value.query.trim() != keyword) return
            _search.value = _search.value.copy(
                isLoading = false,
                hasSearched = true,
                results = results,
                error = null,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            if (_search.value.query.trim() != keyword) return
            _search.value = _search.value.copy(
                isLoading = false,
                hasSearched = true,
                results = emptyList(),
                error = "搜索失败，请检查网络后重试",
            )
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 400L
    }
}
