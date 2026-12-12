package com.netradio.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.netradio.app.asr.DesktopSubtitleEngine
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.KeyValueStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.data.createRadioHttpClient
import com.netradio.app.player.DesktopAudioPlayer
import io.ktor.client.engine.cio.CIO
import java.util.prefs.Preferences

fun main() = application {
    val container = remember { createDesktopContainer() }
    val windowState = rememberWindowState(size = DpSize(480.dp, 920.dp))

    Window(
        onCloseRequest = {
            container.close()
            exitApplication()
        },
        title = "NetRadio",
        state = windowState,
    ) {
        // Subtitles are for reading while you listen. A minimized window is the desktop
        // equivalent of Android's background state, so stop decoding (and drop the PCM) then.
        LaunchedEffect(windowState.isMinimized) {
            container.store.setUiVisible(!windowState.isMinimized)
        }
        App(container)
    }
}

private fun createDesktopContainer(): AppContainer {
    val settings = PreferencesKeyValueStore()
    return AppContainer(
        repository = RadioRepository(createRadioHttpClient(CIO.create())),
        favorites = FavoritesStore(settings),
        player = DesktopAudioPlayer(),
        // Desktop tees its decoded PCM into the same feed the Android engine consumes; only
        // the sherpa-onnx API adapter and the model directory are platform-specific.
        subtitles = DesktopSubtitleEngine(),
        settings = settings,
    )
}

class PreferencesKeyValueStore(
    private val preferences: Preferences = Preferences.userRoot().node("com/netradio/app"),
) : KeyValueStore {

    override fun getString(key: String): String? = preferences.get(key, null)

    override fun putString(key: String, value: String) {
        preferences.put(key, value)
        runCatching { preferences.flush() }
    }

    override fun remove(key: String) {
        preferences.remove(key)
        runCatching { preferences.flush() }
    }
}
