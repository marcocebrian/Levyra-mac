package com.luc4n3x.levyra.desktop.app.ui.player

import com.luc4n3x.levyra.desktop.player.AudioOutputDevice
import java.util.Locale

internal fun audioDeviceDetails(device: AudioOutputDevice, airPlayLabel: String = "AirPlay"): String = buildList {
    if (device.airPlay) add(airPlayLabel)
    device.currentSampleRateHz.takeIf { it > 0 }?.let { add(formatAudioSampleRate(it)) }
    device.bitDepth.takeIf { it > 0 }?.let { depth ->
        add("$depth-bit ${if (device.floatFormat) "float" else "integer"}")
    }
}.joinToString(" · ")

internal fun formatAudioSampleRate(rateHz: Int): String {
    if (rateHz <= 0) return ""
    val value = String.format(Locale.ROOT, "%.2f", rateHz / 1000.0)
        .trimEnd('0')
        .trimEnd('.')
    return "$value kHz"
}
