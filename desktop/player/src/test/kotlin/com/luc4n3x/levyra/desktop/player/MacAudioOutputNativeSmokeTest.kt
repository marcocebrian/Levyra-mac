package com.luc4n3x.levyra.desktop.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class MacAudioOutputNativeSmokeTest {
    @Test
    fun exclusivePlaybackMatchesTheSourceRateAndRestoresTheDevice() {
        assumeTrue(
            "Set LEVYRA_NATIVE_SMOKE=1 and LEVYRA_MAC_AUDIO_LIBRARY on macOS",
            "1".equals(System.getenv("LEVYRA_NATIVE_SMOKE")) &&
                System.getenv("LEVYRA_MAC_AUDIO_LIBRARY")?.isNotBlank() == true
        )
        val native = MacAudioOutput.devices().first()
        val originalRate = native.currentSampleRateHz
        val targetRate = native.sampleRatesHz.firstOrNull { it != originalRate } ?: 48_000
        val directory = Files.createDirectories(Path.of("build", "native-smoke"))
        val fixture = Files.createTempFile(directory, "exclusive-", ".wav")
        val dataBytes = targetRate * 2 * 2
        val wave = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        wave.put("RIFF".toByteArray(StandardCharsets.US_ASCII)).putInt(36 + dataBytes)
        wave.put("WAVEfmt ".toByteArray(StandardCharsets.US_ASCII)).putInt(16)
        wave.putShort(1).putShort(1).putInt(targetRate).putInt(targetRate * 2)
        wave.putShort(2).putShort(16)
        wave.put("data".toByteArray(StandardCharsets.US_ASCII)).putInt(dataBytes)
        Files.write(fixture, wave.array())
        val bundled = System.getenv("LEVYRA_VLC_BUNDLE")?.takeIf { it.isNotBlank() }?.let(Path::of)
        val player = VlcAudioPlayer.create("", bundled)
        try {
            val output = player.outputDevices().first { it.coreAudioUid == native.uid }
            player.applyOutputConfiguration(AudioOutputConfiguration(output.id, exclusive = true, sampleRateHz = 0))
            val configured = player.currentOutputStatus()
            player.setMuted(true)
            player.play(fixture.toUri().toASCIIString())
            await { player.isPlaying() }
            val status = player.currentOutputStatus()
            println("Exclusive playback: $status")
            if (configured.exclusiveActive) {
                await { status.sourceSampleRateHz == targetRate || player.currentOutputStatus().sourceSampleRateHz == targetRate }
                val matched = player.currentOutputStatus()
                assertTrue(matched.exclusiveActive)
                assertEquals(targetRate, matched.deviceSampleRateHz)
                assertEquals(targetRate, MacAudioOutput.devices().first { it.uid == native.uid }.currentSampleRateHz)
            } else {
                assertTrue(configured.fallback != AudioOutputFallback.NONE)
                assertFalse(status.exclusiveActive)
            }
            player.stop()
            await { !player.isPlaying() }
            assertEquals(originalRate, MacAudioOutput.devices().first { it.uid == native.uid }.currentSampleRateHz)
            player.play(fixture.toUri().toASCIIString())
            await { player.isPlaying() }
        } finally {
            player.close()
            Files.deleteIfExists(fixture)
        }
        assertEquals(originalRate, MacAudioOutput.devices().first { it.uid == native.uid }.currentSampleRateHz)
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(25L)
        assertTrue("Timed out waiting for exclusive playback", condition())
    }

    @Test
    fun exclusiveDeviceLeaseRestoresTheOriginalSampleRate() {
        assumeTrue(
            "Set LEVYRA_NATIVE_SMOKE=1 and LEVYRA_MAC_AUDIO_LIBRARY on macOS",
            "1".equals(System.getenv("LEVYRA_NATIVE_SMOKE")) &&
                System.getenv("LEVYRA_MAC_AUDIO_LIBRARY")?.isNotBlank() == true
        )
        val device = MacAudioOutput.devices().first()
        val originalRate = device.currentSampleRateHz
        val targetRate = device.sampleRatesHz.firstOrNull { it != originalRate } ?: originalRate
        val status = MacExclusiveOutputLease.acquire(device, targetRate)
        val sharedStatus = if (status == 0) MacExclusiveOutputLease.acquire(device, targetRate) else -1
        try {
            println("Exclusive lease: status=$status shared=$sharedStatus target=$targetRate original=$originalRate")
            if (status == 0) {
                assertEquals(0, sharedStatus)
                assertTrue(MacExclusiveOutputLease.isLeased(device.uid))
                assertEquals(targetRate, MacExclusiveOutputLease.currentSampleRate(device.uid))
                assertEquals(targetRate, MacAudioOutput.devices().first { it.uid == device.uid }.currentSampleRateHz)
                MacExclusiveOutputLease.release(device.uid)
                assertTrue(MacExclusiveOutputLease.isLeased(device.uid))
            } else {
                assertFalse(MacExclusiveOutputLease.isLeased(device.uid))
            }
        } finally {
            MacExclusiveOutputLease.release(device.uid)
            if (sharedStatus == 0) MacExclusiveOutputLease.release(device.uid)
        }
        if (status == 0) {
            val restored = MacAudioOutput.devices().first { it.uid == device.uid }
            assertEquals(originalRate, restored.currentSampleRateHz)
        }
    }

    @Test
    fun coreAudioDevicesAreEnumeratedWithStableIdsAndFormats() {
        assumeTrue(
            "Set LEVYRA_NATIVE_SMOKE=1 and LEVYRA_MAC_AUDIO_LIBRARY on macOS",
            "1".equals(System.getenv("LEVYRA_NATIVE_SMOKE")) &&
                System.getenv("LEVYRA_MAC_AUDIO_LIBRARY")?.isNotBlank() == true
        )
        val devices = MacAudioOutput.devices()
        assertTrue("CoreAudio returned no output devices", devices.isNotEmpty())
        assertTrue(devices.all { it.uid.isNotBlank() })
        assertTrue(devices.all { it.name.isNotBlank() })
        assertEquals(devices.size, devices.map { it.uid }.distinct().size)
        assertTrue(devices.all { it.currentSampleRateHz > 0 })
        assertTrue(devices.all { it.sampleRatesHz.isNotEmpty() })
        devices.forEach { println("CoreAudio: ${it.label} | ${it.uid} | ${it.formatLabel} | ${it.sampleRatesHz}") }

        val bundled = System.getenv("LEVYRA_VLC_BUNDLE")?.takeIf { it.isNotBlank() }?.let(Path::of)
        val player = VlcAudioPlayer.create("", bundled)
        try {
            val outputs = player.outputDevices()
            assertTrue(outputs.isNotEmpty())
            outputs.forEach { println("VLC: ${it.label} | ${it.deviceId} | ${it.coreAudioUid}") }
            assertTrue(outputs.any { it.coreAudioUid.isNotBlank() })
        } finally {
            player.close()
        }
        assertFalse(MacAudioOutput.devices().isEmpty())
    }
}
