package com.luc4n3x.levyra.desktop.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import com.luc4n3x.levyra.desktop.app.state.PlaybackUiState
import com.luc4n3x.levyra.desktop.app.ui.i18n.LevyraStrings

@Composable
internal fun FrameWindowScope.MacMenuBar(
    strings: LevyraStrings,
    playback: PlaybackUiState,
    playerAvailable: Boolean,
    miniPlayerVisible: Boolean,
    onShow: () -> Unit,
    onSettings: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onNowPlaying: () -> Unit,
    onToggleMiniPlayer: () -> Unit,
    onToggleFullscreen: () -> Unit
) {
    MenuBar {
        Menu(strings.navNowPlaying) {
            Item(
                if (playback.isPlaying) strings.playbackPause else strings.playbackPlay,
                enabled = playerAvailable,
                onClick = onPlayPause
            )
            Item(strings.playbackPrevious, enabled = playerAvailable, onClick = onPrevious)
            Item(strings.playbackNext, enabled = playerAvailable, onClick = onNext)
            Separator()
            Item(strings.navNowPlaying, enabled = playerAvailable, onClick = onNowPlaying)
            Item(
                if (miniPlayerVisible) strings.close else strings.miniPlayer,
                enabled = playerAvailable,
                onClick = onToggleMiniPlayer
            )
        }
        Menu(strings.navLibrary) {
            Item(strings.navHome, onClick = onShow)
            Item(strings.navSettings, onClick = onSettings)
        }
        Menu("View") {
            Item("Toggle Full Screen", onClick = onToggleFullscreen)
        }
    }
}
