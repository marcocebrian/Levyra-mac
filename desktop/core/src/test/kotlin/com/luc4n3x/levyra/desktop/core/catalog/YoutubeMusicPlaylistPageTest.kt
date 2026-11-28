package com.luc4n3x.levyra.desktop.core.catalog

import com.luc4n3x.levyra.data.YoutubeMusicPlaylistPageParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeMusicPlaylistPageTest {
    @Test
    fun editorialMixBrowseRowsBecomePlayableTracks() {
        val root = JSONObject(
            """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicPlaylistShelfRenderer": {
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": {"videoId": "abcdefghijk"},
                                  "flexColumns": [
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Playlist song"}]}}},
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Playlist artist"}, {"text": " • "}, {"text": "Playlist album"}, {"text": " • "}, {"text": "3:45"}]}}}
                                  ],
                                  "thumbnail": {"thumbnails": [{"url": "https://example.test/cover.jpg", "width": 600}]}
                                }
                              }],
                              "continuations": [{"nextContinuationData": {"continuation": "next-page"}}]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
            """.trimIndent()
        )

        val renderers = YoutubeMusicPlaylistPageParser.renderers(root)
        assertEquals(1, renderers.size)
        val tracks = YoutubeMusicPlaylistPage.tracks(root)

        assertEquals(1, tracks.size)
        assertEquals("abcdefghijk", tracks.single().id)
        assertEquals("Playlist song", tracks.single().title)
        assertEquals("Playlist artist", tracks.single().artist)
        assertEquals(225_000L, tracks.single().durationMs)
        assertEquals("https://example.test/cover.jpg", tracks.single().artworkUrl)
        assertEquals("next-page", YoutubeMusicPlaylistPage.continuation(root))
    }

    @Test
    fun editorialMixIdsUseTheYoutubeMusicLoader() {
        assertTrue(isYoutubeMusicEditorialPlaylistId("RDCLAK5uy_mVJ3RRi_YBfUJnZnQxLAedQQcXHujbUcg"))
        assertTrue(isYoutubeMusicEditorialPlaylistId("VLRDCLAK5uy_mVJ3RRi_YBfUJnZnQxLAedQQcXHujbUcg"))
        assertFalse(isYoutubeMusicEditorialPlaylistId("RDTMAK5uy_lr0LWzGrq6FU9GIxWvFHTRPQD2LHMqlFA"))
        assertFalse(isYoutubeMusicEditorialPlaylistId("PL4fGSI1pDJn6O1LS0XSdF3RyO0Rq_LDeI"))
    }
}
