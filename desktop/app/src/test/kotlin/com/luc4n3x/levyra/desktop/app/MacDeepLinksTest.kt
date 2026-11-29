package com.luc4n3x.levyra.desktop.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MacDeepLinksTest {
    @Test
    fun coldLaunchPayloadWaitsForTheAppModel() = runTest {
        MacDeepLinks.consumePending()
        val payload = "levyra://search?q=levyra"
        MacDeepLinks.dispatch(payload)
        assertEquals(payload, MacDeepLinks.consumePending())
        assertNull(MacDeepLinks.consumePending())
    }

    @Test
    fun runningInstanceReceivesEachPayloadOnce() = runTest {
        val received = mutableListOf<String>()
        val collector = launch { MacDeepLinks.requests.collect { received += it } }
        runCurrent()
        MacDeepLinks.dispatch("levyra://open?url=https%3A%2F%2Fmusic.youtube.com")
        runCurrent()
        assertEquals(1, received.size)
        collector.cancel()
    }
}
