package com.luc4n3x.levyra.desktop.player

import kotlinx.coroutines.flow.SharedFlow

interface AudioPlayer : AutoCloseable {
    val events: SharedFlow<PlayerEvent>

    fun currentOutputStatus(): AudioOutputStatus = AudioOutputStatus()

    fun play(url: String, startAtMs: Long = 0L)

    fun prepare(url: String, startAtMs: Long = 0L): Boolean

    fun startPrepared(): Boolean

    fun createCompanion(): AudioPlayer?

    fun resume()

    fun pause()

    fun stop()

    fun seekTo(positionMs: Long)

    fun setVolume(volume: Int)

    fun setMuted(muted: Boolean)

    fun applyEqualizer(enabled: Boolean, preamp: Float, amps: List<Float>)

    fun outputDevices(): List<AudioOutputDevice>

    fun applyOutputDevice(deviceId: String)

    fun applyOutputConfiguration(configuration: AudioOutputConfiguration) {
        applyOutputDevice(configuration.deviceId)
    }

    fun setSpeed(speed: Float): Boolean

    fun positionMs(): Long

    fun durationMs(): Long

    fun isPlaying(): Boolean
}

data class AudioOutputConfiguration(
    val deviceId: String = AudioOutputDevice.SYSTEM_DEFAULT_ID,
    val exclusive: Boolean = false,
    val sampleRateHz: Int = 0
)

enum class AudioOutputFallback {
    NONE,
    DEVICE_NOT_FOUND,
    NATIVE_UNAVAILABLE,
    EXCLUSIVE_UNSUPPORTED,
    SAMPLE_RATE_UNSUPPORTED
}

data class AudioOutputStatus(
    val configuration: AudioOutputConfiguration = AudioOutputConfiguration(),
    val exclusiveActive: Boolean = false,
    val deviceSampleRateHz: Int = 0,
    val sourceSampleRateHz: Int = 0,
    val fallback: AudioOutputFallback = AudioOutputFallback.NONE
)

class AudioPlayerUnavailableException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)
