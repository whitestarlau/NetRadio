package com.netradio.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Persists the favorite list as one JSON document in a [KeyValueStore].
 *
 * Writes are best effort: a failing store must never crash playback or browsing.
 */
class FavoritesStore(private val store: KeyValueStore) {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val _favorites = MutableStateFlow(load())
    val favorites: StateFlow<List<Station>> = _favorites.asStateFlow()

    fun toggle(station: Station) {
        if (station.stationuuid.isBlank()) return
        val current = _favorites.value
        val next = if (current.any { it.stationuuid == station.stationuuid }) {
            current.filterNot { it.stationuuid == station.stationuuid }
        } else {
            (listOf(station) + current).take(MAX_FAVORITES)
        }
        update(next)
    }

    fun remove(stationId: String) {
        if (stationId.isBlank()) return
        val next = _favorites.value.filterNot { it.stationuuid == stationId }
        update(next)
    }

    fun isFavorite(id: String): Boolean = _favorites.value.any { it.stationuuid == id }

    private fun update(next: List<Station>) {
        _favorites.value = next
        runCatching { store.putString(KEY, json.encodeToString(serializer, next)) }
    }

    private fun load(): List<Station> = runCatching {
        val raw = store.getString(KEY)
        if (raw.isNullOrBlank()) return emptyList()
        json.decodeFromString(serializer, raw)
            .filter { it.stationuuid.isNotBlank() }
            .distinctBy { it.stationuuid }
            .take(MAX_FAVORITES)
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY = "netradio.favorites.v1"
        const val MAX_FAVORITES = 200
        val serializer = ListSerializer(Station.serializer())
    }
}
