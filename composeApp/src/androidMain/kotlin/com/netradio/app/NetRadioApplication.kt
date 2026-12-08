package com.netradio.app

import android.app.Application
import com.netradio.app.asr.AndroidSubtitleEngine
import com.netradio.app.data.AndroidKeyValueStore
import com.netradio.app.data.FavoritesStore
import com.netradio.app.data.RadioRepository
import com.netradio.app.data.createRadioHttpClient
import com.netradio.app.player.AndroidAudioPlayer
import io.ktor.client.engine.okhttp.OkHttp

class NetRadioApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val settings = AndroidKeyValueStore(this)
        container = AppContainer(
            repository = RadioRepository(createRadioHttpClient(OkHttp.create())),
            favorites = FavoritesStore(settings),
            player = AndroidAudioPlayer(this),
            subtitles = AndroidSubtitleEngine(this),
            settings = settings,
        )
    }
}
