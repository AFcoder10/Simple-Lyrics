package com.lyrq.player.data.sources

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InnerTubeParserTest {
    @Test
    fun parseDurationMs_handlesMmSsAndHhMmSs() {
        assertEquals(225_000L, InnerTubeClient.parseDurationMs("3:45"))
        assertEquals(3_723_000L, InnerTubeClient.parseDurationMs("1:02:03"))
        assertEquals(0L, InnerTubeClient.parseDurationMs("bad"))
        assertEquals(0L, InnerTubeClient.parseDurationMs(null))
    }

    @Test
    fun selectBestAudioFormat_picksDirectOpusAndSkipsCipheredOrVideo() {
        val formats = JSONArray(
            """
            [
              {"mimeType":"video/mp4; codecs=\"avc1\"","bitrate":1500000,"url":"https://v.test/video"},
              {"mimeType":"audio/webm; codecs=\"opus\"","averageBitrate":160000,"signatureCipher":"s=abc"},
              {"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","averageBitrate":128000,"url":"https://a.test/aac?expire=1999999999"},
              {"mimeType":"audio/webm; codecs=\"opus\"","averageBitrate":155000,"audioSampleRate":"48000","url":"https://a.test/opus?expire=1999999999"}
            ]
            """.trimIndent(),
        )
        val chosen = InnerTubeClient.selectBestAudioFormat(formats)
        assertNotNull(chosen)
        assertEquals("https://a.test/opus?expire=1999999999", chosen!!.url)
        assertEquals("audio/webm", chosen.mimeType)
        assertEquals(155, chosen.bitrateKbps)
        assertEquals(48_000, chosen.sampleRateHz)
        assertEquals("Opus 155", chosen.qualityBadge)
        assertEquals(1_999_999_999_000L, chosen.expiresAtMs)
    }

    @Test
    fun parsePlayerStream_rejectsUnplayableStatus() {
        val json = """{"playabilityStatus":{"status":"LOGIN_REQUIRED"},"streamingData":{"adaptiveFormats":[]}}"""
        assertNull(InnerTubeClient.parsePlayerStream(json))
    }

    @Test
    fun parseSearchResult_extractsSongAndAlbum() {
        val json = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "playlistItemData": { "videoId": "vid123" },
                                    "flexColumns": [
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Starboy"}]}}},
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song • The Weeknd • Starboy • 3:50"}]}}}
                                    ],
                                    "thumbnail": {
                                      "musicThumbnailRenderer": {
                                        "thumbnail": {"thumbnails": [{"url":"https://img/sm.jpg","width":60},{"url":"https://img/lg.jpg","width":544}]}
                                      }
                                    }
                                  }
                                },
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "navigationEndpoint": {
                                      "browseEndpoint": {
                                        "browseId": "MPREb_abc",
                                        "browseEndpointContextSupportedConfigs": {
                                          "browseEndpointContextMusicConfig": {"pageType":"MUSIC_PAGE_TYPE_ALBUM"}
                                        }
                                      }
                                    },
                                    "flexColumns": [
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Starboy"}]}}},
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Album • The Weeknd • 2016"}]}}}
                                    ]
                                  }
                                }
                              ]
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
        val result = InnerTubeClient.parseSearchResult(json)
        assertEquals(1, result.tracks.size)
        assertEquals("vid123", result.tracks[0].id)
        assertEquals("Starboy", result.tracks[0].title)
        assertEquals("The Weeknd", result.tracks[0].artist)
        assertEquals(230_000L, result.tracks[0].durationMs)
        assertEquals("https://img/lg.jpg", result.tracks[0].artworkUrl)
        assertEquals(1, result.albums.size)
        assertEquals("MPREb_abc", result.albums[0].id)
        assertEquals("2016", result.albums[0].year)
    }

    @Test
    fun parseSearchResult_keepsOnlyOfficialAtvSongsAndDropsVideos() {
        val json = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "playlistItemData": { "videoId": "atv_song" },
                                    "overlay": {
                                      "musicItemThumbnailOverlayRenderer": {
                                        "content": {
                                          "musicPlayButtonRenderer": {
                                            "playNavigationEndpoint": {
                                              "watchEndpoint": {
                                                "videoId": "atv_song",
                                                "watchEndpointMusicSupportedConfigs": {
                                                  "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}
                                                }
                                              }
                                            }
                                          }
                                        }
                                      }
                                    },
                                    "flexColumns": [
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Freaky Friday"}]}}},
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song • Lil Dicky • 3:36"}]}}}
                                    ]
                                  }
                                },
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "playlistItemData": { "videoId": "omv_video" },
                                    "overlay": {
                                      "musicItemThumbnailOverlayRenderer": {
                                        "content": {
                                          "musicPlayButtonRenderer": {
                                            "playNavigationEndpoint": {
                                              "watchEndpoint": {
                                                "videoId": "omv_video",
                                                "watchEndpointMusicSupportedConfigs": {
                                                  "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_OMV"}
                                                }
                                              }
                                            }
                                          }
                                        }
                                      }
                                    },
                                    "flexColumns": [
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Freaky Friday (Official Video)"}]}}},
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Lil Dicky • 4:10"}]}}}
                                    ]
                                  }
                                },
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "playlistItemData": { "videoId": "ugc_junk" },
                                    "overlay": {
                                      "musicItemThumbnailOverlayRenderer": {
                                        "content": {
                                          "musicPlayButtonRenderer": {
                                            "playNavigationEndpoint": {
                                              "watchEndpoint": {
                                                "videoId": "ugc_junk",
                                                "watchEndpointMusicSupportedConfigs": {
                                                  "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_UGC"}
                                                }
                                              }
                                            }
                                          }
                                        }
                                      }
                                    },
                                    "flexColumns": [
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Freaky Friday Lyrics Video"}]}}},
                                      {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Random Channel • 3:40"}]}}}
                                    ]
                                  }
                                }
                              ]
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
        val result = InnerTubeClient.parseSearchResult(json)
        assertEquals(1, result.tracks.size)
        assertEquals("atv_song", result.tracks[0].id)
    }

    @Test
    fun parseRadioTracks_extractsAlbumAndExplicitAndUpgradesThumb() {
        val json = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "contents": [{
                                    "playlistPanelVideoRenderer": {
                                      "videoId": "uzi_20min",
                                      "title": {"runs": [{"text": "20 Min"}]},
                                      "longBylineText": {
                                        "runs": [
                                          {"text": "Lil Uzi Vert", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCartist1", "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ARTIST"}}}}},
                                          {"text": " • "},
                                          {"text": "Luv Is Rage 2 (Deluxe)", "navigationEndpoint": {"browseEndpoint": {"browseId": "MPREb_lir2", "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ALBUM"}}}}},
                                          {"text": " • "},
                                          {"text": "2017"}
                                        ]
                                      },
                                      "lengthText": {"runs": [{"text": "3:40"}]},
                                      "badges": [{"musicInlineBadgeRenderer": {"icon": {"iconType": "MUSIC_EXPLICIT_BADGE"}}}],
                                      "thumbnail": {"thumbnails": [{"url": "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", "width": 120}]}
                                    }
                                  }]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val tracks = InnerTubeClient.parseRadioTracks(json)
        assertEquals(1, tracks.size)
        val t = tracks[0]
        assertEquals("Lil Uzi Vert", t.artist)
        assertEquals("UCartist1", t.artistId)
        assertEquals("Luv Is Rage 2 (Deluxe)", t.album)
        assertEquals("MPREb_lir2", t.albumId)
        assertEquals(true, t.explicit)
        assertEquals("https://lh3.googleusercontent.com/abc=w600-h600-l90-rj", t.artworkUrl)
    }
}
