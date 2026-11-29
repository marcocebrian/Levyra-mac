package com.luc4n3x.levyra.desktop.player

import com.luc4n3x.levyra.desktop.core.extractor.ExtractorHttp
import com.luc4n3x.levyra.desktop.core.localmusic.matchesMediaUrl
import com.luc4n3x.levyra.desktop.core.localmusic.resolveLocalFile
import com.luc4n3x.levyra.desktop.core.model.DesktopSettings
import com.luc4n3x.levyra.desktop.core.stream.YoutubeStreamIdentity
import java.net.URI
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter

internal data class YoutubePlaybackHttpOptions(
    val userAgent: String,
    val referrer: String?
)

internal fun youtubePlaybackHttpOptions(url: String): YoutubePlaybackHttpOptions? {
    val identity = YoutubeStreamIdentity.forUrl(url) ?: return null
    return YoutubePlaybackHttpOptions(identity.userAgent, identity.referrer)
}

private val youtubeRequestNumber = AtomicLong(1L)

internal fun youtubePlaybackUrl(url: String): String {
    val uri = runCatching { URI(url) }.getOrNull() ?: return url
    val host = uri.host.orEmpty().lowercase(Locale.ROOT)
    val path = uri.path.orEmpty().lowercase(Locale.ROOT)
    if (!host.endsWith("googlevideo.com") || !path.contains("videoplayback")) return url
    if (path.endsWith(".m3u8") || path.endsWith(".mpd")) return url
    if (Regex("(?:^|[?&])sq=", RegexOption.IGNORE_CASE).containsMatchIn(url)) return url
    if (Regex("(?:^|[?&])rn=", RegexOption.IGNORE_CASE).containsMatchIn(url)) return url

    val fragmentIndex = url.indexOf('#')
    val base = if (fragmentIndex >= 0) url.substring(0, fragmentIndex) else url
    val fragment = if (fragmentIndex >= 0) url.substring(fragmentIndex) else ""
    val separator = if ('?' in base) '&' else '?'
    return "$base${separator}rn=${youtubeRequestNumber.getAndIncrement()}$fragment"
}

internal fun shouldBridgeYoutubePlayback(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host.orEmpty().lowercase(Locale.ROOT)
    val googleVideo = host == "googlevideo.com" || host.endsWith(".googlevideo.com")
    return uri.scheme.equals("https", ignoreCase = true) &&
        uri.userInfo == null &&
        (uri.port == -1 || uri.port == 443) &&
        googleVideo
}

internal class MediaReplacementGuard {
    private val replacing = AtomicBoolean(false)

    fun begin() {
        replacing.set(true)
    }

    fun opened() {
        replacing.set(false)
    }

    fun shouldSuppressTerminalEvent(): Boolean = replacing.get()
}

class VlcAudioPlayer private constructor(
    private val sharedFactory: SharedMediaPlayerFactory,
    val nativePath: String
) : AudioPlayer {

    private val mediaPlayer: MediaPlayer = sharedFactory.factory.mediaPlayers().newMediaPlayer()
    private val released = AtomicBoolean(false)
    private val replacementGuard = MediaReplacementGuard()
    private val bridgeLock = Any()
    private val outputLock = Any()
    private val pendingAutoRateStart = AtomicBoolean(false)
    private val eventFlow = MutableSharedFlow<PlayerEvent>(
        replay = 0,
        extraBufferCapacity = 128
    )

    private var lastPublishedTimeMs: Long = Long.MIN_VALUE
    private var lastTimePublishNanos: Long = 0L

    @Volatile
    private var loadedUrl: String = ""

    @Volatile
    private var requestedPaused: Boolean = false

    @Volatile
    private var playbackStarted: Boolean = false

    @Volatile
    private var activeBridgeUrl: String = ""

    @Volatile
    private var streamBridge: YoutubeLocalStreamBridge? = null

    @Volatile
    private var selectedOutputConfiguration = AudioOutputConfiguration()

    @Volatile
    private var appliedOutputConfiguration: AudioOutputConfiguration? = null

    @Volatile
    private var macAudioDevices: List<MacAudioDevice> = emptyList()

    @Volatile
    private var exclusiveDeviceUid: String? = null

    @Volatile
    private var sourceSampleRateHz: Int = 0

    @Volatile
    private var companionPlayer: Boolean = false

    @Volatile
    private var outputStatus = AudioOutputStatus()

    override val events: SharedFlow<PlayerEvent> = eventFlow.asSharedFlow()

    init {
        mediaPlayer.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun opening(mediaPlayer: MediaPlayer) {
                if (
                    replacementGuard.shouldSuppressTerminalEvent() &&
                    !eventTargetsLoadedMedia(mediaPlayer, allowUnknownMrl = false)
                ) return
                replacementGuard.opened()
                emit(PlayerEvent.Opening)
            }

            override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) {
                if (shouldIgnoreReplacementEvent(mediaPlayer)) return
                emit(PlayerEvent.Buffering(newCache))
            }

            override fun playing(mediaPlayer: MediaPlayer) {
                if (shouldIgnoreReplacementEvent(mediaPlayer)) return
                replacementGuard.opened()
                requestedPaused = false
                playbackStarted = true
                matchSourceSampleRate(mediaPlayer, applyRate = !pendingAutoRateStart.get())
                emit(PlayerEvent.Playing)
            }

            override fun paused(mediaPlayer: MediaPlayer) {
                if (shouldIgnoreReplacementEvent(mediaPlayer)) return
                if (pendingAutoRateStart.get()) return
                matchSourceSampleRate(mediaPlayer, applyRate = false)
                requestedPaused = true
                emit(PlayerEvent.Paused)
            }

            override fun stopped(mediaPlayer: MediaPlayer) {
                if (replacementGuard.shouldSuppressTerminalEvent()) return
                emit(PlayerEvent.Stopped)
            }

            override fun finished(mediaPlayer: MediaPlayer) {
                if (shouldIgnoreTerminalEvent(mediaPlayer)) return
                val finishedUrl = loadedUrl
                val failure = streamBridge?.failureReason(finishedUrl)
                loadedUrl = ""
                requestedPaused = false
                playbackStarted = false
                closeBridgeSession(finishedUrl)
                releaseAndRestoreExclusiveOutput()
                emit(if (failure == null) PlayerEvent.Finished else PlayerEvent.Failed(failure))
            }

            override fun error(mediaPlayer: MediaPlayer) {
                if (shouldIgnoreTerminalEvent(mediaPlayer)) return
                val failedUrl = loadedUrl
                val reason = streamBridge?.failureReason(failedUrl)
                    ?: if (playbackStarted || streamBridge?.didOpenUpstream(failedUrl) == true) {
                        "VLC_DEMUX_FAILED"
                    } else {
                        "VLC_OPEN_FAILED"
                    }
                loadedUrl = ""
                requestedPaused = false
                playbackStarted = false
                closeBridgeSession(failedUrl)
                releaseAndRestoreExclusiveOutput()
                emit(PlayerEvent.Failed(reason))
            }

            override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) {
                if (shouldIgnoreReplacementEvent(mediaPlayer)) return
                publishTimeChanged(newTime.coerceAtLeast(0L))
            }

            override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) {
                if (shouldIgnoreReplacementEvent(mediaPlayer)) return
                emit(PlayerEvent.LengthChanged(newLength.coerceAtLeast(0L)))
            }
        })
    }

    override fun play(url: String, startAtMs: Long) {
        if (released.get()) return
        beginMediaReplacement()
        val playbackUrl = playbackLocation(url) ?: return
        loadedUrl = playbackUrl
        requestedPaused = false
        playbackStarted = false
        resetTimeThrottle(startAtMs)
        pushOutputDevice()
        val started = startMedia(playbackUrl, startAtMs, startPaused = false)
        if (!started) {
            loadedUrl = ""
            closeBridgeSession(playbackUrl)
            emit(PlayerEvent.Failed("VLC_OPEN_FAILED"))
        }
    }

    override fun prepare(url: String, startAtMs: Long): Boolean {
        if (released.get()) return false
        beginMediaReplacement()
        val playbackUrl = playbackLocation(url) ?: return false
        loadedUrl = playbackUrl
        requestedPaused = true
        playbackStarted = false
        resetTimeThrottle(startAtMs)
        pushOutputDevice()
        val started = startMedia(playbackUrl, startAtMs, startPaused = true)
        if (!started) {
            loadedUrl = ""
            requestedPaused = false
            closeBridgeSession(playbackUrl)
        }
        return started
    }

    override fun startPrepared(): Boolean {
        if (released.get()) return false
        if (companionPlayer && selectedOutputConfiguration.sampleRateHz == 0 && sourceSampleRateHz > 0) {
            applySourceSampleRate(sourceSampleRateHz)
        }
        matchSourceSampleRate(mediaPlayer, applyRate = false)
        val started = runCatching {
            mediaPlayer.controls().start()
        }.getOrDefault(false)
        if (started) {
            requestedPaused = false
        } else {
            val failedUrl = loadedUrl
            loadedUrl = ""
            requestedPaused = false
            playbackStarted = false
            closeBridgeSession(failedUrl)
        }
        return started
    }

    override fun createCompanion(): AudioPlayer? {
        if (released.get()) return null
        val retained = sharedFactory.retain() ?: return null
        return runCatching {
            VlcAudioPlayer(retained, nativePath).also { companion ->
                companion.companionPlayer = true
                companion.applyOutputConfiguration(selectedOutputConfiguration)
            }
        }.getOrElse {
            retained.release()
            null
        }
    }

    private fun mediaOptions(url: String, startAtMs: Long): Array<String> = buildList {
        if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
            val youtube = youtubePlaybackHttpOptions(url)
            add(":http-user-agent=${youtube?.userAgent ?: ExtractorHttp.DESKTOP_USER_AGENT}")
            youtube?.referrer?.let { add(":http-referrer=$it") }
            if (youtube != null || url == activeBridgeUrl) {
                add(":http-reconnect")
            }
        }
        add(":no-video")
        if (startAtMs > 0L) {
            add(":start-time=%.3f".format(Locale.ROOT, startAtMs / 1000.0))
        }
    }.toTypedArray()

    override fun resume() {
        if (released.get()) return
        requestedPaused = false
        matchSourceSampleRate(mediaPlayer, applyRate = false)
        mediaPlayer.controls().setPause(false)
    }

    override fun pause() {
        if (released.get()) return
        requestedPaused = true
        mediaPlayer.controls().setPause(true)
    }

    override fun stop() {
        if (released.get()) return
        val stoppedUrl = loadedUrl
        loadedUrl = ""
        requestedPaused = false
        playbackStarted = false
        val releaseUid = exclusiveDeviceUid
        val restoreRate = releaseExclusiveOutput()
        settleExclusiveRelease(restoreRate)
        mediaPlayer.controls().stop()
        restoreExclusiveSampleRate(releaseUid, restoreRate)
        closeBridgeSession(stoppedUrl)
    }

    override fun seekTo(positionMs: Long) {
        if (released.get()) return
        if (!mediaPlayer.status().isSeekable) return
        resetTimeThrottle(positionMs)
        mediaPlayer.controls().setTime(positionMs.coerceAtLeast(0L))
    }

    override fun setVolume(volume: Int) {
        if (released.get()) return
        mediaPlayer.audio().setVolume(volume.coerceIn(0, 100))
    }

    override fun setMuted(muted: Boolean) {
        if (released.get()) return
        mediaPlayer.audio().setMute(muted)
    }

    override fun applyEqualizer(enabled: Boolean, preamp: Float, amps: List<Float>) {
        if (released.get()) return
        if (!enabled) {
            runCatching { mediaPlayer.audio().setEqualizer(null) }
            return
        }
        runCatching {
            val equalizer = sharedFactory.factory.equalizer().newEqualizer()
            equalizer.setPreamp(preamp)
            val bandCount = equalizer.bandCount()
            for (band in 0 until bandCount) {
                equalizer.setAmp(band, amps.getOrElse(band) { 0f })
            }
            mediaPlayer.audio().setEqualizer(equalizer)
        }
    }

    override fun outputDevices(): List<AudioOutputDevice> {
        if (released.get()) return emptyList()
        val nativeDevices = refreshMacAudioDevices()
        val vlcDevices = runCatching {
            sharedFactory.factory.audio().audioOutputs().flatMap { output ->
                output.devices.map { device ->
                    AudioOutputDevice.create(
                        outputName = output.name.orEmpty(),
                        deviceId = device.deviceId.orEmpty(),
                        label = device.longName.orEmpty().ifBlank { output.description.orEmpty() }
                    )
                }
            }
        }.getOrDefault(emptyList())
        if (nativeDevices.isEmpty()) return AudioOutputDevice.sanitize(vlcDevices)
        val enriched = vlcDevices.map { device ->
            val native = nativeDevices.firstOrNull { it.uid == device.deviceId }
                ?: nativeDevices.firstOrNull { it.name.equals(device.label, ignoreCase = true) }
                ?: nativeDevices.firstOrNull { it.label.equals(device.label, ignoreCase = true) }
            if (native == null) device else device.withMacAudioDevice(native)
        }
        val knownIds = enriched.mapTo(HashSet()) { it.coreAudioUid }
        val missing = nativeDevices.filterNot { it.uid in knownIds }.map { native ->
            AudioOutputDevice.create(
                outputName = "auhal",
                deviceId = native.uid,
                label = native.label
            ).withMacAudioDevice(native)
        }
        return AudioOutputDevice.sanitize(enriched + missing)
    }

    override fun applyOutputDevice(deviceId: String) {
        applyOutputConfiguration(selectedOutputConfiguration.copy(deviceId = deviceId))
    }

    override fun applyOutputConfiguration(configuration: AudioOutputConfiguration) {
        if (released.get()) return
        val normalized = configuration.copy(
            deviceId = configuration.deviceId.trim(),
            sampleRateHz = DesktopSettings.normalizeAudioOutputSampleRate(configuration.sampleRateHz)
        )
        if (selectedOutputConfiguration == normalized && appliedOutputConfiguration == normalized) return
        selectedOutputConfiguration = normalized
        if (loadedUrl.isBlank()) {
            pushOutputDevice()
            return
        }
        restartLoadedMediaForOutputChange()
    }

    override fun currentOutputStatus(): AudioOutputStatus = outputStatus

    override fun setSpeed(speed: Float): Boolean {
        if (released.get()) return false
        return runCatching {
            mediaPlayer.controls().setRate(DesktopSettings.normalizeSpeed(speed))
        }.getOrDefault(false)
    }

    override fun positionMs(): Long = if (released.get()) 0L else mediaPlayer.status().time().coerceAtLeast(0L)

    override fun durationMs(): Long = if (released.get()) 0L else mediaPlayer.status().length().coerceAtLeast(0L)

    override fun isPlaying(): Boolean = !released.get() && mediaPlayer.status().isPlaying

    override fun close() {
        if (!released.compareAndSet(false, true)) return
        replacementGuard.begin()
        val closingUrl = loadedUrl
        loadedUrl = ""
        closeBridgeSession(closingUrl)
        pendingAutoRateStart.set(false)
        val releaseUid = exclusiveDeviceUid
        val restoreRate = releaseExclusiveOutput(updateStatus = false)
        settleExclusiveRelease(restoreRate)
        runCatching { mediaPlayer.controls().stop() }
        restoreExclusiveSampleRate(releaseUid, restoreRate)
        runCatching { mediaPlayer.release() }
        val closingBridge = synchronized(bridgeLock) {
            streamBridge.also { streamBridge = null }
        }
        runCatching { closingBridge?.close() }
        sharedFactory.release()
    }

    private fun restartLoadedMediaForOutputChange() {
        val url = loadedUrl
        if (url.isBlank() || released.get()) {
            pushOutputDevice()
            return
        }
        val resumeAtMs = positionMs()
        val resumePaused = requestedPaused
        replacementGuard.begin()
        playbackStarted = false
        val releaseUid = exclusiveDeviceUid
        val restoreRate = releaseExclusiveOutput(updateStatus = false)
        settleExclusiveRelease(restoreRate)
        runCatching { mediaPlayer.controls().stop() }
        restoreExclusiveSampleRate(releaseUid, restoreRate)
        pushOutputDevice()
        resetTimeThrottle(resumeAtMs)
        val restarted = startMedia(url, resumeAtMs, startPaused = resumePaused)
        if (!restarted) {
            loadedUrl = ""
            requestedPaused = false
            playbackStarted = false
            closeBridgeSession(url)
            emit(PlayerEvent.Failed("Impossibile riaprire l'uscita audio selezionata"))
        }
    }

    private fun publishTimeChanged(positionMs: Long) {
        val now = System.nanoTime()
        val elapsedMs = if (lastTimePublishNanos == 0L) {
            Long.MAX_VALUE
        } else {
            (now - lastTimePublishNanos) / NANOS_PER_MILLISECOND
        }
        val jumped = lastPublishedTimeMs == Long.MIN_VALUE ||
            abs(positionMs - lastPublishedTimeMs) >= FORCE_TIME_EVENT_DELTA_MS

        if (!jumped && elapsedMs < TIME_EVENT_INTERVAL_MS) return

        lastPublishedTimeMs = positionMs
        lastTimePublishNanos = now
        emit(PlayerEvent.TimeChanged(positionMs))
    }

    private fun startMedia(url: String, startAtMs: Long, startPaused: Boolean): Boolean {
        val autoRate = shouldAutoMatchSourceRate()
        pendingAutoRateStart.set(autoRate)
        val options = mediaOptions(url, startAtMs)
        val started = runCatching {
            if (startPaused || autoRate) {
                mediaPlayer.media().startPaused(url, *options)
            } else {
                mediaPlayer.media().play(url, *options)
            }
        }.getOrDefault(false)
        if (!started) {
            pendingAutoRateStart.set(false)
            releaseAndRestoreExclusiveOutput()
            return false
        }
        if (autoRate) {
            for (attempt in 0 until AUTO_RATE_RETRY_COUNT) {
                if (matchSourceSampleRate(mediaPlayer, applyRate = !(companionPlayer && startPaused))) break
                Thread.sleep(AUTO_RATE_RETRY_DELAY_MS)
            }
            pendingAutoRateStart.set(false)
            if (!startPaused) {
                requestedPaused = false
                runCatching { mediaPlayer.controls().start() }
            } else {
                requestedPaused = true
            }
        }
        return true
    }

    private fun shouldAutoMatchSourceRate(): Boolean =
        exclusiveDeviceUid != null && selectedOutputConfiguration.sampleRateHz == 0

    private fun matchSourceSampleRate(player: MediaPlayer, applyRate: Boolean = true): Boolean {
        val uid = exclusiveDeviceUid ?: return true
        val sourceRate = runCatching {
            player.media().info().audioTracks().firstOrNull()?.rate() ?: 0
        }.getOrDefault(0)
        if (sourceRate <= 0) return selectedOutputConfiguration.sampleRateHz > 0
        sourceSampleRateHz = sourceRate
        if (applyRate && selectedOutputConfiguration.sampleRateHz == 0 && !applySourceSampleRate(sourceRate)) {
            return true
        }
        publishOutputStatus(
            exclusiveActive = true,
            deviceSampleRateHz = MacExclusiveOutputLease.currentSampleRate(uid),
            fallback = AudioOutputFallback.NONE
        )
        return true
    }

    private fun applySourceSampleRate(sourceRate: Int): Boolean {
        val uid = exclusiveDeviceUid ?: return false
        val device = macAudioDevices.firstOrNull { it.uid == uid }
        if (device == null || sourceRate !in device.sampleRatesHz) {
            fallbackFromExclusiveOutput(AudioOutputFallback.SAMPLE_RATE_UNSUPPORTED)
            return false
        }
        val status = MacExclusiveOutputLease.setSampleRate(uid, sourceRate)
        if (status != 0) {
            fallbackFromExclusiveOutput(AudioOutputFallback.SAMPLE_RATE_UNSUPPORTED)
            return false
        }
        return true
    }

    private fun fallbackFromExclusiveOutput(reason: AudioOutputFallback) {
        releaseAndRestoreExclusiveOutput(updateStatus = false)
        publishOutputStatus(
            exclusiveActive = false,
            deviceSampleRateHz = 0,
            fallback = reason
        )
    }

    private fun pushOutputDevice() {
        if (released.get()) return
        synchronized(outputLock) {
            if (released.get()) return
            val configuration = selectedOutputConfiguration
            val selection = AudioOutputDevice.fromPersistedId(configuration.deviceId)
            val nativeDevices = refreshMacAudioDevices()
            var native = nativeDevices.firstOrNull { it.uid == selection.deviceId }
                ?: nativeDevices.firstOrNull { it.name.equals(selection.label, ignoreCase = true) }
            if (native == null && configuration.deviceId.isNotBlank()) {
                val uid = outputDevices().firstOrNull { it.id == configuration.deviceId }?.coreAudioUid
                native = nativeDevices.firstOrNull { it.uid == uid }
            }
            val vlcDeviceId = when {
                native != null && native.objectId > 0 -> native.objectId.toString()
                selection.deviceId.isEmpty() && MacAudioOutput.isAvailable -> MAC_SYSTEM_OUTPUT_DEVICE_ID
                else -> selection.deviceId
            }
            runCatching {
                mediaPlayer.audio().setOutputDevice(
                    selection.outputName.ifEmpty { null },
                    vlcDeviceId.ifEmpty { null }
                )
            }
            if (MacAudioOutput.isAvailable && vlcDeviceId.isNotEmpty()) {
                runCatching { mediaPlayer.audio().setOutputDevice(null, vlcDeviceId) }
            }
            val desiredUid = native?.takeIf { !it.builtInSpeaker }?.uid.takeIf { configuration.exclusive }
            if (exclusiveDeviceUid != null && exclusiveDeviceUid != desiredUid) {
                val previousUid = exclusiveDeviceUid
                val restoreRate = releaseExclusiveOutput(updateStatus = false)
                restoreExclusiveSampleRate(previousUid, restoreRate)
            }
            var active = false
            var deviceRate = 0
            var fallback = AudioOutputFallback.NONE
            if (configuration.exclusive) {
                when {
                    native == null -> fallback = if (MacAudioOutput.isAvailable) {
                        AudioOutputFallback.DEVICE_NOT_FOUND
                    } else {
                        AudioOutputFallback.NATIVE_UNAVAILABLE
                    }

                    native.builtInSpeaker -> fallback = AudioOutputFallback.EXCLUSIVE_UNSUPPORTED

                    exclusiveDeviceUid == native.uid && MacExclusiveOutputLease.isLeased(native.uid) -> {
                        val status = if (configuration.sampleRateHz > 0) {
                            MacExclusiveOutputLease.setSampleRate(native.uid, configuration.sampleRateHz)
                        } else {
                            0
                        }
                        if (status == 0) {
                            active = true
                            deviceRate = MacExclusiveOutputLease.currentSampleRate(native.uid)
                        } else {
                            fallback = AudioOutputFallback.SAMPLE_RATE_UNSUPPORTED
                            releaseExclusiveOutput(updateStatus = false)
                        }
                    }

                    else -> {
                        val status = MacExclusiveOutputLease.acquire(native, configuration.sampleRateHz)
                        if (status == 0) {
                            exclusiveDeviceUid = native.uid
                            active = true
                            deviceRate = MacExclusiveOutputLease.currentSampleRate(native.uid)
                        } else {
                            fallback = AudioOutputFallback.EXCLUSIVE_UNSUPPORTED
                        }
                    }
                }
            }
            appliedOutputConfiguration = configuration
            publishOutputStatus(active, deviceRate, fallback)
        }
    }

    private fun refreshMacAudioDevices(): List<MacAudioDevice> {
        val devices = MacAudioOutput.devices()
        macAudioDevices = devices
        return devices
    }

    private fun publishOutputStatus(
        exclusiveActive: Boolean,
        deviceSampleRateHz: Int,
        fallback: AudioOutputFallback
    ) {
        val status = AudioOutputStatus(
            configuration = selectedOutputConfiguration,
            exclusiveActive = exclusiveActive,
            deviceSampleRateHz = deviceSampleRateHz,
            sourceSampleRateHz = sourceSampleRateHz,
            fallback = fallback
        )
        if (outputStatus == status) return
        outputStatus = status
        emit(PlayerEvent.OutputConfigured(status))
    }

    private fun releaseExclusiveOutput(updateStatus: Boolean = true): Int {
        val uid = synchronized(outputLock) { exclusiveDeviceUid.also { exclusiveDeviceUid = null } } ?: return 0
        val restoreRate = MacExclusiveOutputLease.deactivate(uid)
        if (updateStatus) {
            publishOutputStatus(
                exclusiveActive = false,
                deviceSampleRateHz = 0,
                fallback = AudioOutputFallback.NONE
            )
        }
        return restoreRate
    }

    private fun releaseAndRestoreExclusiveOutput(updateStatus: Boolean = true) {
        val uid = exclusiveDeviceUid
        val restoreRate = releaseExclusiveOutput(updateStatus)
        restoreExclusiveSampleRate(uid, restoreRate)
    }

    private fun restoreExclusiveSampleRate(uid: String?, sampleRateHz: Int) {
        if (uid != null && sampleRateHz > 0) {
            MacAudioOutput.restoreSampleRate(uid, sampleRateHz)
        }
    }

    private fun settleExclusiveRelease(sampleRateHz: Int) {
        if (sampleRateHz > 0) Thread.sleep(EXCLUSIVE_RELEASE_SETTLE_MS)
    }

    private fun resetTimeThrottle(positionMs: Long) {
        lastPublishedTimeMs = positionMs.coerceAtLeast(0L)
        lastTimePublishNanos = 0L
    }

    private fun emit(event: PlayerEvent) {
        eventFlow.tryEmit(event)
    }

    private fun playbackLocation(url: String): String? {
        if (!shouldBridgeYoutubePlayback(url)) {
            val localFile = resolveLocalFile(url)
            if (localFile != null) {
                return localFile.toUri().toASCIIString()
            }
            return youtubePlaybackUrl(url)
        }
        return runCatching {
            bridge().openSession(url).also { activeBridgeUrl = it }
        }.getOrElse {
            emit(PlayerEvent.Failed("BRIDGE_UPSTREAM_FAILED"))
            null
        }
    }

    private fun beginMediaReplacement() {
        pendingAutoRateStart.set(false)
        sourceSampleRateHz = 0
        val previousUrl = loadedUrl
        val previousBridgeUrl = activeBridgeUrl
        if (previousUrl.isNotBlank()) {
            replacementGuard.begin()
            loadedUrl = ""
            requestedPaused = false
            playbackStarted = false
            val releaseUid = exclusiveDeviceUid
            val restoreRate = releaseExclusiveOutput(updateStatus = false)
            settleExclusiveRelease(restoreRate)
            runCatching { mediaPlayer.controls().stop() }
            runCatching { mediaPlayer.media().reset() }
            restoreExclusiveSampleRate(releaseUid, restoreRate)
            closeBridgeSession(previousUrl)
        }
        if (previousBridgeUrl != previousUrl) closeBridgeSession(previousBridgeUrl)
    }

    private fun shouldIgnoreTerminalEvent(eventPlayer: MediaPlayer): Boolean {
        if (released.get() || loadedUrl.isBlank()) return true
        if (eventTargetsLoadedMedia(eventPlayer)) return false
        return replacementGuard.shouldSuppressTerminalEvent()
    }

    private fun shouldIgnoreReplacementEvent(eventPlayer: MediaPlayer): Boolean =
        loadedUrl.isBlank() || replacementGuard.shouldSuppressTerminalEvent() &&
            !eventTargetsLoadedMedia(eventPlayer, allowUnknownMrl = false)

    private fun eventTargetsLoadedMedia(
        eventPlayer: MediaPlayer,
        allowUnknownMrl: Boolean = true
    ): Boolean {
        val expectedUrl = loadedUrl
        if (expectedUrl.isBlank()) return false
        val currentUrl = runCatching { eventPlayer.media().info().mrl().orEmpty() }.getOrDefault("")
        if (currentUrl.isBlank()) return allowUnknownMrl
        if (currentUrl == expectedUrl) return true
        return matchesMediaUrl(currentUrl, expectedUrl)
    }

    private fun bridge(): YoutubeLocalStreamBridge = synchronized(bridgeLock) {
        check(!released.get()) { "Player already closed" }
        streamBridge ?: YoutubeLocalStreamBridge(onStreamFailure = { localUrl, reason ->
            if (!released.get() && loadedUrl == localUrl) {
                loadedUrl = ""
                playbackStarted = false
                emit(PlayerEvent.Failed(reason))
            }
        }).also { streamBridge = it }
    }

    private fun closeBridgeSession(localUrl: String) {
        if (localUrl.isBlank()) return
        synchronized(bridgeLock) {
            streamBridge?.closeSession(localUrl)
            if (activeBridgeUrl == localUrl) activeBridgeUrl = ""
        }
    }

    private class SharedMediaPlayerFactory private constructor(
        val factory: MediaPlayerFactory
    ) {
        private val references = AtomicInteger(1)
        private val factoryReleased = AtomicBoolean(false)

        fun retain(): SharedMediaPlayerFactory? {
            while (true) {
                val current = references.get()
                if (current <= 0) return null
                if (references.compareAndSet(current, current + 1)) return this
            }
        }

        fun release() {
            val remaining = references.decrementAndGet()
            if (remaining == 0 && factoryReleased.compareAndSet(false, true)) {
                runCatching { factory.release() }
            }
        }

        companion object {
            fun create(factory: MediaPlayerFactory): SharedMediaPlayerFactory = SharedMediaPlayerFactory(factory)
        }
    }

    companion object {
        private const val TIME_EVENT_INTERVAL_MS = 200L
        private const val FORCE_TIME_EVENT_DELTA_MS = 1_000L
        private const val NANOS_PER_MILLISECOND = 1_000_000L
        private const val EXCLUSIVE_RELEASE_SETTLE_MS = 250L
        private const val AUTO_RATE_RETRY_COUNT = 80
        private const val MAC_SYSTEM_OUTPUT_DEVICE_ID = "0"
        private const val AUTO_RATE_RETRY_DELAY_MS = 50L

        private val FACTORY_ARGUMENTS = arrayOf(
            "--intf=dummy",
            "--no-video",
            "--no-metadata-network-access",
            "--no-sub-autodetect-file",
            "--network-caching=3000",
            "--quiet"
        )

        fun create(preferredDirectory: String = "", bundledDirectory: Path? = null): VlcAudioPlayer {
            val discovery = VlcNativeLocator.discover(preferredDirectory, bundledDirectory)
            if (!discovery.available) {
                throw AudioPlayerUnavailableException(
                    buildString {
                        append("Runtime VLC non trovato. Installa VLC a 64 bit oppure indica la cartella in Impostazioni.")
                        if (discovery.searchedDirectories.isNotEmpty()) {
                            append(" Percorsi verificati: ")
                            append(discovery.searchedDirectories.joinToString(", "))
                        }
                    }
                )
            }
            val factory = try {
                MediaPlayerFactory(*VlcNativeLocator.factoryArguments(FACTORY_ARGUMENTS, discovery.pluginsDirectory))
            } catch (error: Throwable) {
                throw AudioPlayerUnavailableException(
                    "Impossibile inizializzare libvlc da ${discovery.path}: ${error.message.orEmpty()}",
                    error
                )
            }
            val sharedFactory = SharedMediaPlayerFactory.create(factory)
            return try {
                VlcAudioPlayer(sharedFactory, discovery.path)
            } catch (error: Throwable) {
                sharedFactory.release()
                throw AudioPlayerUnavailableException(
                    "Impossibile creare il player libvlc da ${discovery.path}: ${error.message.orEmpty()}",
                    error
                )
            }
        }
    }
}
