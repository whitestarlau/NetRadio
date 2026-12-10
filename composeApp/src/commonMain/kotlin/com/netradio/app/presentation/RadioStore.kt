package com.netradio.app.presentation

import com.netradio.app.asr.SubtitleEngine
import com.netradio.app.asr.SubtitleState
import com.netradio.app.asr.SubtitleStatus
import com.netradio.app.data.Country
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.KeyValueStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.data.Station
import com.netradio.app.dictionary.Dictionary
import com.netradio.app.i18n.AppLanguage
import com.netradio.app.i18n.AppLocale
import com.netradio.app.i18n.detectSystemLanguage
import com.netradio.app.player.AudioPlayer
import com.netradio.app.player.PlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val stations: List<Station> = emptyList(),
    val selectedTag: String? = null,
    val selectedCountry: Country? = null,
    val countries: List<Country> = emptyList(),
    val hasError: Boolean = false,
)

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val hasSearched: Boolean = false,
    val results: List<Station> = emptyList(),
    val hasError: Boolean = false,
)

/**
 * Single source of truth for the whole UI. Manual wiring, no DI framework.
 */
class RadioStore(
    private val repository: RadioRepository,
    private val favoritesStore: FavoritesStore,
    private val player: AudioPlayer,
    private val subtitleEngine: SubtitleEngine,
    private val settings: KeyValueStore,
    private val scope: CoroutineScope,
    /** Loaded lazily on the first word tap; see dictionary/Dictionary.kt. */
    val dictionary: Dictionary = Dictionary(),
) {

    private val _home = MutableStateFlow(HomeUiState())
    val home: StateFlow<HomeUiState> = _home.asStateFlow()

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    val favorites: StateFlow<List<Station>> = favoritesStore.favorites
    val playback: StateFlow<PlaybackState> = player.state

    private val _language = MutableStateFlow(
        AppLanguage.fromStorage(settings.getString(KEY_LANGUAGE)),
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val subtitlesEnabled = MutableStateFlow(settings.getString(KEY_SUBTITLES) == "1")

    /** Subtitles are a "watch while listening" feature: no point burning battery in background. */
    private val uiVisible = MutableStateFlow(true)

    /**
     * What the UI renders. The engine's own status is "off" whenever the user has not asked
     * for subtitles, so the switch and the engine can never disagree.
     */
    val subtitles: StateFlow<SubtitleState> = combine(subtitlesEnabled, subtitleEngine.state) { enabled, state ->
        state.copy(
            enabled = enabled,
            status = if (enabled) state.status else SubtitleStatus.OFF,
            // Turning subtitles off must not leave the last sentence on the mini player.
            lines = if (enabled) state.lines else emptyList(),
            error = if (enabled) state.error else null,
        )
    }.stateIn(scope, SharingStarted.Eagerly, SubtitleState())

    private var homeJob: Job? = null
    private var searchJob: Job? = null

    init {
        AppLocale.language = _language.value.resolve(detectSystemLanguage())
        // Subtitles follow playback: on while something is actually playing, off otherwise.
        scope.launch {
            combine(player.state, subtitlesEnabled, uiVisible) { playback, enabled, visible ->
                enabled && visible && playback.isPlaying &&
                    playback.station != null && playback.error == null
            }.distinctUntilChanged().collect { shouldRun ->
                if (shouldRun) subtitleEngine.start() else subtitleEngine.stop()
            }
        }
        // A new station must not inherit the previous one's sentence.
        scope.launch {
            player.state.map { it.station?.stationuuid }.distinctUntilChanged().collect {
                subtitleEngine.resetSession()
            }
        }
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
            hasError = false,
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
        _search.value = _search.value.copy(isLoading = true, hasError = false)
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

    fun setLanguage(preference: AppLanguage) {
        _language.value = preference
        AppLocale.language = preference.resolve(detectSystemLanguage())
        runCatching { settings.putString(KEY_LANGUAGE, preference.storageValue) }
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        subtitlesEnabled.value = enabled
        runCatching { settings.putString(KEY_SUBTITLES, if (enabled) "1" else "0") }
    }

    fun toggleSubtitles() = setSubtitlesEnabled(!subtitlesEnabled.value)

    fun installSubtitleModel() = subtitleEngine.installModel()

    /** Called by the platform entry point when the app comes to / leaves the foreground. */
    fun setUiVisible(visible: Boolean) {
        uiVisible.value = visible
    }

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
            current.copy(isRefreshing = true, isLoading = false, hasError = false)
        } else {
            current.copy(isLoading = true, isRefreshing = false, stations = emptyList(), hasError = false)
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
                    hasError = false,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                _home.value = _home.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    hasError = true,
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
                hasError = false,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            if (_search.value.query.trim() != keyword) return
            _search.value = _search.value.copy(
                isLoading = false,
                hasSearched = true,
                results = emptyList(),
                hasError = true,
            )
        }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 400L
        const val KEY_SUBTITLES = "netradio.subtitles.v1"
        const val KEY_LANGUAGE = "netradio.language.v1"
    }
}
