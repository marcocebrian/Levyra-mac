package com.luc4n3x.levyra.desktop.core.catalog

import com.luc4n3x.levyra.data.YoutubeMusicPlaylistPageParser
import com.luc4n3x.levyra.desktop.core.model.Track
import org.json.JSONArray
import org.json.JSONObject

internal object YoutubeMusicPlaylistPage {
    fun tracks(root: JSONObject): List<Track> {
        val renderers = YoutubeMusicPlaylistPageParser.renderers(root)
        if (renderers.isEmpty()) return emptyList()
        val rows = JSONObject().put("contents", JSONArray().apply {
            renderers.forEach { put(JSONObject().put("musicResponsiveListItemRenderer", it)) }
        })
        return YoutubeMusicArtistPage.tracks(rows, artist = "", videos = false)
    }

    fun continuation(root: JSONObject): String = YoutubeMusicPlaylistPageParser.continuation(root)
}
