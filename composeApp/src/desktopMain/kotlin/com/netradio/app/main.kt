package com.netradio.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.loadImageBitmap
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
import java.awt.Taskbar
import java.util.prefs.Preferences
import javax.imageio.ImageIO

/**
 * Running from source (`./gradlew run`, and therefore `scripts/run-desktop.sh`) starts a bare
 * JVM instead of the packaged bundle, so the OS has no idea what this app is: macOS titles
 * the Dock tile "java" and fills it with the Java cup, Windows and Linux fall back to the
 * default JVM icon on the window and taskbar. The installers get their identity from the
 * bundle/executable; this borrows the same artwork for the developer run.
 *
 * A real process name (Activity Monitor / Task Manager) can only come from the packaged
 * application -- `./gradlew :composeApp:createDistributable` then open `NetRadio.app`.
 */
private object DesktopIdentity {
    private const val APP_NAME = "NetRadio"
    private const val ICON_RESOURCE = "netradio-icon.png"

    private val iconBytes: ByteArray? by lazy {
        Thread.currentThread().contextClassLoader
            ?.getResourceAsStream(ICON_RESOURCE)
            ?.use { it.readBytes() }
    }

    /** macOS latches the application name the first time AWT is touched: the menu bar title,
     *  About/Quit items and the Dock menu all read it, and it is too late once a window exists. */
    fun registerName() {
        System.setProperty("apple.awt.application.name", APP_NAME)
    }

    /** Dock tile on macOS, taskbar button on Windows and Linux. */
    fun installTaskbarIcon() {
        val bytes = iconBytes ?: return
        runCatching {
            if (!Taskbar.isTaskbarSupported()) return@runCatching
            val taskbar = Taskbar.getTaskbar()
            if (!taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) return@runCatching
            ImageIO.read(bytes.inputStream())?.let(taskbar::setIconImage)
        }
    }

    /** Per-window icon, which Windows and Linux draw on the title bar and taskbar. */
    fun windowIcon(): Painter? = iconBytes?.let { bytes ->
        runCatching { BitmapPainter(loadImageBitmap(bytes.inputStream())) }.getOrNull()
    }
}

fun main() {
    DesktopIdentity.registerName()
    DesktopIdentity.installTaskbarIcon()

    application {
        val container = remember { createDesktopContainer() }
        val windowState = rememberWindowState(size = DpSize(480.dp, 920.dp))
        val icon = remember { DesktopIdentity.windowIcon() }

        Window(
            onCloseRequest = {
                container.close()
                exitApplication()
            },
            title = "NetRadio",
            state = windowState,
            icon = icon,
        ) {
            // Subtitles are for reading while you listen. A minimized window is the desktop
            // equivalent of Android's background state, so stop decoding (and drop the PCM) then.
            LaunchedEffect(windowState.isMinimized) {
                container.store.setUiVisible(!windowState.isMinimized)
            }
            App(container)
        }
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
