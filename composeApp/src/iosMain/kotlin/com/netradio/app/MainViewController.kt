package com.netradio.app

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.netradio.app.asr.UnsupportedSubtitleEngine
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.KeyValueStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.data.createRadioHttpClient
import com.netradio.app.player.IosAudioPlayer
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSUserDefaults

fun MainViewController() = ComposeUIViewController {
    val container = remember { createIosContainer() }
    App(container)
}

private fun createIosContainer(): AppContainer {
    val settings = IosKeyValueStore()
    return AppContainer(
        repository = RadioRepository(createRadioHttpClient(Darwin.create())),
        favorites = FavoritesStore(settings),
        player = IosAudioPlayer(),
        // AVPlayer exposes no PCM, so iOS needs its own pipeline (see docs/asr-research.md).
        subtitles = UnsupportedSubtitleEngine(
            reasonZh = "iOS 字幕尚未接入",
            reasonEn = "Subtitles aren't available on iOS yet",
        ),
        settings = settings,
    )
}

class IosKeyValueStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : KeyValueStore {

    override fun getString(key: String): String? = defaults.stringForKey(key)

    override fun putString(key: String, value: String) {
        defaults.setObject(value, forKey = key)
    }

    override fun remove(key: String) {
        defaults.removeObjectForKey(key)
    }
}
