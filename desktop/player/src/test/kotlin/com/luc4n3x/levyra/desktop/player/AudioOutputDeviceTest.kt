package com.luc4n3x.levyra.desktop.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioOutputDeviceTest {
    @Test
    fun sanitizeDropsBlankIdentifiersAndDuplicates() {
        val first = AudioOutputDevice.create("mmdevice", "{0.0.0}", " Speakers ")
        val second = AudioOutputDevice.create("mmdevice", "{0.0.1}", "")
        val sanitized = AudioOutputDevice.sanitize(
            listOf(
                AudioOutputDevice(id = "  ", label = "Ghost", deviceId = ""),
                first,
                first.copy(label = "Speakers duplicate"),
                second
            )
        )

        assertEquals(
            listOf(
                first.copy(label = "Speakers"),
                second.copy(label = "{0.0.1}")
            ),
            sanitized
        )
    }

    @Test
    fun persistedIdRoundTripsOutputModuleAndDevice() {
        val device = AudioOutputDevice.create("mmdevice", "{0.0.0}", "Speakers")
        val restored = AudioOutputDevice.fromPersistedId(device.id)

        assertEquals("mmdevice", restored.outputName)
        assertEquals("{0.0.0}", restored.deviceId)
        assertEquals(device.id, restored.id)
    }

    @Test
    fun legacyRawDeviceIdRemainsUsable() {
        val restored = AudioOutputDevice.fromPersistedId("{0.0.0}")

        assertEquals("", restored.outputName)
        assertEquals("{0.0.0}", restored.deviceId)
    }

    @Test
    fun macAudioMetadataIsPreservedAndNormalized() {
        val device = AudioOutputDevice.create("auhal", "DAC-UID", "External DAC").copy(
            coreAudioUid = " DAC-UID ",
            sampleRatesHz = listOf(96_000, 44_100, 96_000, 48_000, 0),
            currentSampleRateHz = 48_000,
            bitDepth = 24,
            floatFormat = false,
            exclusiveSupported = false,
            airPlay = true
        )
        val sanitized = AudioOutputDevice.sanitize(listOf(device)).single()
        assertEquals("DAC-UID", sanitized.coreAudioUid)
        assertEquals(listOf(44_100, 48_000, 96_000), sanitized.sampleRatesHz)
        assertEquals(48_000, sanitized.currentSampleRateHz)
        assertEquals(24, sanitized.bitDepth)
        assertEquals(false, sanitized.floatFormat)
        assertEquals(false, sanitized.exclusiveSupported)
        assertEquals(true, sanitized.airPlay)
    }

    @Test
    fun airPlayAndBuiltInSpeakersNeverUseExclusiveMode() {
        val airPlay = AudioOutputDevice.create("auhal", "AirPlay-UID", "Living Room").withMacAudioDevice(
            MacAudioDevice(
                uid = "AirPlay-UID",
                name = "Living Room",
                manufacturer = "Apple",
                sampleRatesHz = listOf(44_100, 48_000),
                currentSampleRateHz = 48_000,
                bitDepth = 16,
                floatFormat = false,
                builtInSpeaker = false,
                airPlay = true
            )
        )
        val speaker = AudioOutputDevice.create("auhal", "BuiltInSpeakerDevice", "Speakers").withMacAudioDevice(
            MacAudioDevice(
                uid = "BuiltInSpeakerDevice",
                name = "Speakers",
                manufacturer = "Apple",
                sampleRatesHz = listOf(48_000),
                currentSampleRateHz = 48_000,
                bitDepth = 16,
                floatFormat = false,
                builtInSpeaker = true,
                airPlay = false
            )
        )
        assertTrue(airPlay.airPlay)
        assertFalse(airPlay.exclusiveSupported)
        assertFalse(speaker.exclusiveSupported)
    }

    @Test
    fun nativeOnlyKeepsCoreAudioDevicesAndDropsVirtualOutputs() {
        val native = AudioOutputDevice.create("auhal", "DAC-UID", "External DAC").copy(coreAudioUid = "DAC-UID")
        val airPlay = AudioOutputDevice.create("auhal", "AirPlay-UID", "Living Room").copy(
            coreAudioUid = "AirPlay-UID",
            airPlay = true
        )
        val virtual = AudioOutputDevice.create("adummy", "dummy", "Dummy")
        assertEquals(listOf(native, airPlay), AudioOutputDevice.nativeOnly(listOf(virtual, native, airPlay)))
    }

    @Test
    fun systemDefaultIdentifierIsEmpty() {
        assertEquals("", AudioOutputDevice.SYSTEM_DEFAULT_ID)
    }
}
