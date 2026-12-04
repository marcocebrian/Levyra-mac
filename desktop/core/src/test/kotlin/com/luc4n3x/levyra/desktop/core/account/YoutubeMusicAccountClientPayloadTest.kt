package com.luc4n3x.levyra.desktop.core.account

import com.luc4n3x.levyra.data.youtubemusic.YoutubeMusicAccountClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class YoutubeMusicAccountClientPayloadTest {
    private val client = YoutubeMusicAccountClient()

    private fun innerTubeClient(payload: JSONObject): JSONObject =
        payload.getJSONObject("context").getJSONObject("client")

    @Test
    fun signedInBrowseUsesTheConfiguredContentCountry() {
        val payload = client.clientPayload("en", "JP")

        assertEquals("JP", innerTubeClient(payload).getString("gl"))
        assertEquals("en", innerTubeClient(payload).getString("hl"))
    }

    @Test
    fun contentCountryIsNormalizedBeforeItReachesInnerTube() {
        assertEquals("DE", innerTubeClient(client.clientPayload("de", " de ")).getString("gl"))
        assertEquals("GB", innerTubeClient(client.clientPayload("en", "gb")).getString("gl"))
    }

    @Test
    fun missingContentCountryFallsBackToTheClientDefault() {
        assertEquals("US", innerTubeClient(client.clientPayload("en", "")).getString("gl"))
        assertEquals("US", innerTubeClient(client.clientPayload("en", "  ")).getString("gl"))
    }
}
