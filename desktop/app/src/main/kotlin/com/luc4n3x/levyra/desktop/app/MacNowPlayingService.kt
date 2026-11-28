package com.luc4n3x.levyra.desktop.app

import com.luc4n3x.levyra.desktop.app.state.PlaybackUiState
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.SwingUtilities
import org.json.JSONObject

internal class MacNowPlayingService private constructor(
    private val library: MacNowPlayingLibrary,
    private val onCommand: (String) -> Unit
) {
    private val callback = object : NowPlayingCommandCallback {
        override fun invoke(command: Pointer?) {
            val text = command?.getString(0L).orEmpty()
            SwingUtilities.invokeLater {
                runCatching { onCommand(text) }
                    .onFailure { it.printStackTrace() }
            }
        }
    }

    fun start() {
        runCatching { library.levyraNowPlayingStart(callback) }
            .onFailure { System.getLogger("Levyra.macOS").log(System.Logger.Level.DEBUG, "Now Playing start failed", it) }
    }

    fun update(state: PlaybackUiState) {
        val track = state.current
        val payload = JSONObject().apply {
            put("trackId", track?.id.orEmpty())
            put("title", track?.title.orEmpty())
            put("artist", track?.artist.orEmpty())
            put("album", track?.album.orEmpty())
            put("artworkUrl", track?.artworkUrl.orEmpty())
            put("duration", state.durationMs / 1000.0)
            put("position", state.positionMs / 1000.0)
            put("rate", if (state.isPlaying) state.speed.toDouble() else 0.0)
        }
        runCatching { library.levyraNowPlayingUpdate(payload.toString()) }
            .onFailure { System.getLogger("Levyra.macOS").log(System.Logger.Level.DEBUG, "Now Playing update failed", it) }
    }

    fun close() {
        runCatching { library.levyraNowPlayingStop() }
    }

    companion object {
        fun create(onCommand: (String) -> Unit): MacNowPlayingService? {
            if (!DesktopPlatform.isMac) return null
            val resources = System.getProperty("compose.application.resources.dir").orEmpty()
            if (resources.isBlank()) return null
            val libraryPath = Path.of(resources, "vlc", "native", "libLevyraNowPlaying.dylib")
            if (!Files.isRegularFile(libraryPath)) return null
            return runCatching {
                val library = Native.load(libraryPath.toAbsolutePath().toString(), MacNowPlayingLibrary::class.java)
                MacNowPlayingService(library, onCommand).also { it.start() }
            }.getOrNull()
        }
    }
}

private interface NowPlayingCommandCallback : Callback {
    fun invoke(command: Pointer?)
}

private interface MacNowPlayingLibrary : Library {
    fun levyraNowPlayingStart(callback: Callback)
    fun levyraNowPlayingUpdate(json: String)
    fun levyraNowPlayingStop()
}
