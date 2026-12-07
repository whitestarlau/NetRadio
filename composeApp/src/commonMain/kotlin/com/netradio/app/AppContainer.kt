package com.netradio.app

import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.player.AudioPlayer
import com.netradio.app.presentation.RadioStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Manual dependency container shared by every platform entry point.
 */
class AppContainer(
    val repository: RadioRepository,
    val favorites: FavoritesStore,
    val player: AudioPlayer,
) {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val store: RadioStore by lazy {
        RadioStore(
            repository = repository,
            favoritesStore = favorites,
            player = player,
            scope = scope,
        )
    }

    fun close() {
        runCatching { player.release() }
        scope.cancel()
    }
}
