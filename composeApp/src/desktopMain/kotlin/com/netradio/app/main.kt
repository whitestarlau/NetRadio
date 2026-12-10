package com.netradio.app

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.netradio.app.asr.UnsupportedSubtitleEngine
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.KeyValueStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.data.createRadioHttpClient
import com.netradio.app.player.DesktopAudioPlayer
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

private fun createDesktopContainer(): AppContainer {
    val settings = PreferencesKeyValueStore()
    return AppContainer(
        repository = RadioRepository(createRadioHttpClient(CIO.create())),
        favorites = FavoritesStore(settings),
        player = DesktopAudioPlayer(),
        // Desktop already has decoded PCM in hand; wiring the sherpa-onnx engine here is the
        // planned next step. Until then the UI honestly reports that subtitles are missing.
        subtitles = UnsupportedSubtitleEngine(
            reasonZh = "桌面端字幕还在接入中",
            reasonEn = "Desktop subtitles are still in progress",
        ),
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
