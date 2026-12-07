package com.netradio.app

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.KeyValueStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.data.createRadioHttpClient
import com.netradio.app.player.UnsupportedAudioPlayer
import io.ktor.client.engine.cio.CIO
import java.util.prefs.Preferences

fun main() = application {
    val container = remember { createDesktopContainer() }

    Window(
        onCloseRequest = {
            container.close()
            exitApplication()
        },
        title = "NetRadio",
        state = rememberWindowState(size = DpSize(480.dp, 920.dp)),
    ) {
        App(container)
    }
}

private fun createDesktopContainer(): AppContainer = AppContainer(
    repository = RadioRepository(createRadioHttpClient(CIO.create())),
    favorites = FavoritesStore(PreferencesKeyValueStore()),
    player = UnsupportedAudioPlayer("桌面端音频播放将在后续版本接入"),
)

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
