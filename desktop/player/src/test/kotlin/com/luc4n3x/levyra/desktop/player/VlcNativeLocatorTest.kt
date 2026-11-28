package com.luc4n3x.levyra.desktop.player

import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Test

class VlcNativeLocatorTest {
    @Test
    fun macRuntimeUsesSiblingPluginsAndShare() {
        val (plugins, data) = vlcRuntimeDirectories(Path.of("/Applications/Levyra.app/vlc/lib/libvlc.dylib"))
        assertEquals(Path.of("/Applications/Levyra.app/vlc/plugins"), plugins)
        assertEquals(Path.of("/Applications/Levyra.app/vlc/share"), data)
    }

    @Test
    fun flatRuntimeUsesChildPluginsAndShare() {
        val (plugins, data) = vlcRuntimeDirectories(Path.of("/opt/vlc/libvlc.dylib"))
        assertEquals(Path.of("/opt/vlc/plugins"), plugins)
        assertEquals(Path.of("/opt/vlc/share"), data)
    }
}
