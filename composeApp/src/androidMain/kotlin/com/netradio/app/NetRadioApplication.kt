package com.netradio.app

import android.app.Application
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
        container = AppContainer(
            repository = RadioRepository(createRadioHttpClient(OkHttp.create())),
            favorites = FavoritesStore(AndroidKeyValueStore(this)),
            player = AndroidAudioPlayer(this),
        )
    }
}
