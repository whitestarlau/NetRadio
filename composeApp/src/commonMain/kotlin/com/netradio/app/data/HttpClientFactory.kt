package com.netradio.app.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

const val RADIO_USER_AGENT: String = "NetRadio/0.1 (Kotlin Multiplatform)"

/**
 * Builds the HTTP client used for the Radio Browser directory.
 *
 * The engine is injected by each platform (OkHttp on Android, CIO on desktop,
 * Darwin on iOS) so no platform-specific code leaks into commonMain.
 */
fun createRadioHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
    expectSuccess = true

    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                coerceInputValues = true
                explicitNulls = false
            },
        )
    }

    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 20_000
    }

    install(DefaultRequest) {
        headers.append(HttpHeaders.UserAgent, RADIO_USER_AGENT)
        headers.append(HttpHeaders.Accept, "application/json")
    }
}
