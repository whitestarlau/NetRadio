package com.netradio.app.data

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope

/**
 * Reads the public Radio Browser directory. No API key, no registration, no disk cache:
 * every call goes to the network and tries the three community mirrors in order.
 */
class RadioRepository(private val client: HttpClient) {

    /**
     * `countrycodeexact` is silently ignored by the community API (it answers with a
     * worldwide list), so country filtering always goes through `countrycode`.
     */
    suspend fun popular(
        limit: Int = 60,
        tag: String? = null,
        countryCode: String? = null,
    ): List<Station> = fetchStations(
        limit = limit,
        tag = tag,
        countryCode = countryCode,
        order = "clickcount",
        reverse = true,
    )

    /**
     * Sends the name and the tag query in parallel; one success is enough.
     * Results are merged, de-duplicated by station id and sorted by popularity.
     */
    suspend fun search(query: String, limit: Int = 60): List<Station> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()

        return supervisorScope {
            val byName = async { attempt { fetchStations(limit = limit, name = keyword) } }
            val byTag = async { attempt { fetchStations(limit = limit, tag = keyword) } }

            val nameResult = byName.await()
            val tagResult = byTag.await()

            val successes = listOfNotNull(nameResult.getOrNull(), tagResult.getOrNull())
            if (successes.isEmpty()) {
                throw nameResult.exceptionOrNull()
                    ?: tagResult.exceptionOrNull()
                    ?: IllegalStateException("搜索失败")
            }

            successes
                .flatten()
                .distinctBy { it.stationuuid }
                .sortedByDescending { it.clickcount }
                .take(limit)
        }
    }

    suspend fun randomStation(): Station? {
        val stations = withMirrors { base ->
            val response: List<Station> = client.get("$base/json/stations/search") {
                parameter("order", "random")
                parameter("limit", 20)
                parameter("hidebroken", true)
            }.body()
            sanitize(response, limit = 20)
        }
        return stations.randomOrNull()
    }

    suspend fun countries(): List<Country> = withMirrors { base ->
        val response: List<Country> = client.get("$base/json/countries").body()
        response
            .filter { it.code.length == 2 && it.stationcount > 0 }
            .distinctBy { it.code.uppercase() }
            .sortedByDescending { it.stationcount }
    }

    private suspend fun fetchStations(
        limit: Int,
        name: String? = null,
        tag: String? = null,
        countryCode: String? = null,
        order: String = "clickcount",
        reverse: Boolean = true,
    ): List<Station> = withMirrors { base ->
        val response: List<Station> = client.get("$base/json/stations/search") {
            parameter("limit", limit)
            parameter("order", order)
            parameter("reverse", reverse)
            parameter("hidebroken", true)
            if (!tag.isNullOrBlank()) parameter("tag", tag)
            if (!countryCode.isNullOrBlank()) parameter("countrycode", countryCode)
            if (!name.isNullOrBlank()) parameter("name", name)
        }.body()
        sanitize(response, limit)
    }

    private fun sanitize(stations: List<Station>, limit: Int): List<Station> = stations
        .asSequence()
        .filter { it.stationuuid.isNotBlank() && it.name.isNotBlank() }
        .filter { it.streamUrl.startsWith("http", ignoreCase = true) }
        .filter { it.lastCheckOk != 0 }
        .distinctBy { it.stationuuid }
        .take(limit)
        .toList()

    private suspend fun <T> withMirrors(block: suspend (base: String) -> T): T {
        var lastError: Throwable? = null
        for (base in MIRRORS) {
            try {
                return block(base)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                lastError = failure
            }
        }
        throw lastError ?: IllegalStateException("所有 Radio Browser 镜像均不可用")
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Throwable) {
        Result.failure(failure)
    }

    private companion object {
        val MIRRORS = listOf(
            "https://de1.api.radio-browser.info",
            "https://de2.api.radio-browser.info",
            "https://all.api.radio-browser.info",
        )
    }
}
