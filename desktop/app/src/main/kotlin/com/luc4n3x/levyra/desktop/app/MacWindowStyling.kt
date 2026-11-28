package com.luc4n3x.levyra.desktop.app

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Window
import java.nio.file.Files
import java.nio.file.Path

internal object MacWindowStyling {
    private val library: MacWindowLibrary? by lazy {
        val resources = System.getProperty("compose.application.resources.dir").orEmpty()
        if (resources.isBlank()) return@lazy null
        val path = Path.of(resources, "vlc", "native", "libLevyraNowPlaying.dylib")
        if (!Files.isRegularFile(path)) return@lazy null
        runCatching { Native.load(path.toAbsolutePath().toString(), MacWindowLibrary::class.java) }.getOrNull()
    }

    fun apply(window: Window, dark: Boolean) {
        val nativeWindow = Native.getWindowPointer(window)
        if (nativeWindow == null) {
            System.getLogger("Levyra.macOS").log(System.Logger.Level.DEBUG, "Native window handle unavailable")
            return
        }
        runCatching { library?.levyraWindowSetAppearance(nativeWindow, dark) }
            .onFailure { System.getLogger("Levyra.macOS").log(System.Logger.Level.DEBUG, "Window appearance update failed", it) }
    }
}

private interface MacWindowLibrary : Library {
    fun levyraWindowSetAppearance(window: Pointer, dark: Boolean)
}
