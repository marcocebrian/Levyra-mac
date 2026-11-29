package com.luc4n3x.levyra.desktop.player

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.nio.file.Files
import java.nio.file.Path
import org.json.JSONObject

internal data class MacAudioDevice(
    val uid: String,
    val name: String,
    val manufacturer: String,
    val sampleRatesHz: List<Int>,
    val currentSampleRateHz: Int,
    val bitDepth: Int,
    val floatFormat: Boolean,
    val builtInSpeaker: Boolean,
    val airPlay: Boolean,
    val objectId: Int = 0
) {
    val label: String
        get() = listOf(manufacturer, name).filter { it.isNotBlank() }.distinct().joinToString(" ")

    val formatLabel: String
        get() = when {
            bitDepth <= 0 -> "CoreAudio"
            floatFormat -> "$bitDepth-bit float"
            else -> "$bitDepth-bit integer"
        }
}

internal object MacAudioOutput {
    private val library: MacAudioLibrary? by lazy { loadLibrary() }

    val isAvailable: Boolean
        get() = library != null

    fun devices(): List<MacAudioDevice> {
        val native = library ?: return emptyList()
        val found = mutableListOf<MacAudioDevice>()
        val callback = object : AudioDeviceCallback {
            override fun invoke(json: Pointer?) {
                val text = json?.getString(0L).orEmpty()
                if (text.isBlank()) return
                runCatching { parseDevice(JSONObject(text)) }
                    .getOrNull()
                    ?.let(found::add)
            }
        }
        return runCatching {
            native.levyraMacAudioEnumerateDevices(callback)
            found.distinctBy { it.uid }.sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    fun acquire(uid: String, sampleRateHz: Int): Int {
        val native = library ?: return -1
        if (uid.isBlank()) return -1
        return runCatching { native.levyraMacAudioAcquireDevice(uid, sampleRateHz) }.getOrDefault(-1)
    }

    fun setSampleRate(uid: String, sampleRateHz: Int): Int {
        val native = library ?: return -1
        if (uid.isBlank() || sampleRateHz <= 0) return -1
        return runCatching { native.levyraMacAudioSetDeviceSampleRate(uid, sampleRateHz) }.getOrDefault(-1)
    }

    fun release(uid: String, restoreSampleRateHz: Int): Int {
        val native = library ?: return -1
        if (uid.isBlank()) return -1
        return runCatching {
            native.levyraMacAudioReleaseDevice(uid, restoreSampleRateHz)
        }.getOrDefault(-1)
    }

    fun releaseHog(uid: String): Int {
        val native = library ?: return -1
        if (uid.isBlank()) return -1
        return runCatching { native.levyraMacAudioReleaseHog(uid) }.getOrDefault(-1)
    }

    fun restoreSampleRate(uid: String, sampleRateHz: Int): Int {
        val native = library ?: return -1
        if (uid.isBlank() || sampleRateHz <= 0) return -1
        return runCatching {
            native.levyraMacAudioRestoreDeviceSampleRate(uid, sampleRateHz)
        }.getOrDefault(-1)
    }

    private fun parseDevice(json: JSONObject): MacAudioDevice? {
        val uid = json.optString("uid").trim()
        if (uid.isEmpty()) return null
        val rates = json.optJSONArray("sampleRates")?.let { array ->
            (0 until array.length()).mapNotNull { index -> array.optInt(index, 0).takeIf { it > 0 } }
        }.orEmpty().distinct().sorted()
        return MacAudioDevice(
            uid = uid,
            name = json.optString("name").trim(),
            manufacturer = json.optString("manufacturer").trim(),
            sampleRatesHz = rates,
            currentSampleRateHz = json.optInt("currentSampleRate", 0),
            bitDepth = json.optInt("bitDepth", 0),
            floatFormat = json.optBoolean("floatFormat", false),
            builtInSpeaker = json.optBoolean("builtInSpeaker", false),
            airPlay = json.optBoolean("airPlay", false),
            objectId = json.optInt("objectId", 0)
        )
    }

    private fun loadLibrary(): MacAudioLibrary? {
        if (!System.getProperty("os.name", "").startsWith("Mac", ignoreCase = true)) return null
        val configured = System.getenv("LEVYRA_MAC_AUDIO_LIBRARY").orEmpty()
        val path = if (configured.isNotBlank()) {
            Path.of(configured)
        } else {
            val resources = System.getProperty("compose.application.resources.dir").orEmpty()
            if (resources.isBlank()) return null
            Path.of(resources, "vlc", "native", "libLevyraNowPlaying.dylib")
        }
        if (!Files.isRegularFile(path)) return null
        return runCatching { Native.load(path.toAbsolutePath().toString(), MacAudioLibrary::class.java) }.getOrNull()
    }
}

internal object MacExclusiveOutputLease {
    private class Lease(
        val originalSampleRateHz: Int,
        var sampleRateHz: Int,
        var references: Int = 1
    )

    private val leases = mutableMapOf<String, Lease>()

    fun acquire(device: MacAudioDevice, requestedSampleRateHz: Int): Int = synchronized(leases) {
        val rate = requestedSampleRateHz.takeIf { it > 0 }
        leases[device.uid]?.let { existing ->
            if (rate != null && rate != existing.sampleRateHz) {
                val status = MacAudioOutput.setSampleRate(device.uid, rate)
                if (status != 0) return@synchronized status
                existing.sampleRateHz = rate
            }
            existing.references += 1
            return@synchronized 0
        }
        val status = MacAudioOutput.acquire(device.uid, rate ?: 0)
        if (status != 0) {
            if (rate != null) MacAudioOutput.restoreSampleRate(device.uid, device.currentSampleRateHz)
            return@synchronized status
        }
        leases[device.uid] = Lease(
            originalSampleRateHz = device.currentSampleRateHz,
            sampleRateHz = rate ?: device.currentSampleRateHz
        )
        0
    }

    fun setSampleRate(uid: String, sampleRateHz: Int): Int = synchronized(leases) {
        val lease = leases[uid] ?: return@synchronized -1
        if (sampleRateHz <= 0 || sampleRateHz == lease.sampleRateHz) return@synchronized 0
        val status = MacAudioOutput.setSampleRate(uid, sampleRateHz)
        if (status == 0) {
            lease.sampleRateHz = sampleRateHz
        } else {
            MacAudioOutput.restoreSampleRate(uid, lease.sampleRateHz)
        }
        status
    }

    fun currentSampleRate(uid: String): Int = synchronized(leases) { leases[uid]?.sampleRateHz ?: 0 }

    fun isLeased(uid: String): Boolean = synchronized(leases) { leases.containsKey(uid) }

    fun release(uid: String): Int = synchronized(leases) {
        val restoreRate = deactivate(uid)
        if (restoreRate > 0) MacAudioOutput.restoreSampleRate(uid, restoreRate) else 0
    }

    fun deactivate(uid: String): Int = synchronized(leases) {
        val lease = leases[uid] ?: return@synchronized 0
        lease.references -= 1
        if (lease.references > 0) return@synchronized 0
        leases.remove(uid)
        MacAudioOutput.releaseHog(uid)
        lease.originalSampleRateHz
    }
}

private interface AudioDeviceCallback : Callback {
    fun invoke(json: Pointer?)
}

private interface MacAudioLibrary : Library {
    fun levyraMacAudioEnumerateDevices(callback: Callback)
    fun levyraMacAudioAcquireDevice(uid: String, sampleRateHz: Int): Int
    fun levyraMacAudioSetDeviceSampleRate(uid: String, sampleRateHz: Int): Int
    fun levyraMacAudioReleaseDevice(uid: String, restoreSampleRateHz: Int): Int
    fun levyraMacAudioReleaseHog(uid: String): Int
    fun levyraMacAudioRestoreDeviceSampleRate(uid: String, sampleRateHz: Int): Int
}
