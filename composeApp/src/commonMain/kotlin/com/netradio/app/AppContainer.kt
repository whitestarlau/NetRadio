package com.netradio.app

import com.netradio.app.asr.SubtitleEngine
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.KeyValueStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.player.AudioPlayer
import com.netradio.app.presentation.RadioStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Manual dependency container shared by every platform entry point.
 *
 * [subtitles] is deliberately an interface: Android and desktop both run sherpa-onnx on the
 * tee'd PCM (different artifacts, shared session loop), while iOS is expected to use a
 * completely different recognizer (Apple Speech or a rewritten AVAudioEngine pipeline).
 */
class AppContainer(
    val repository: RadioRepository,
    val favorites: FavoritesStore,
    val player: AudioPlayer,
    val subtitles: SubtitleEngine,
    val settings: KeyValueStore,
) {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val store: RadioStore by lazy {
        RadioStore(
            repository = repository,
            favoritesStore = favorites,
            player = player,
            subtitleEngine = subtitles,
            settings = settings,
            scope = scope,
        )
    }

    fun close() {
        runCatching { player.release() }
        runCatching { subtitles.release() }
        scope.cancel()
    }
}
