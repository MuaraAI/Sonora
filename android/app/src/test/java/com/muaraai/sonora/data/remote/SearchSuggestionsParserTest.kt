package com.muaraai.sonora.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestionsParserTest {
    @Test
    fun parsesUniqueSuggestionsAndRespectsLimit() {
        val json = """
            {
              "contents": [
                {
                  "searchSuggestionsSectionRenderer": {
                    "contents": [
                      {
                        "searchSuggestionRenderer": {
                          "navigationEndpoint": {
                            "searchEndpoint": { "query": "lofi chill beats" }
                          }
                        }
                      },
                      {
                        "searchSuggestionRenderer": {
                          "suggestion": {
                            "runs": [
                              { "text": "lofi " },
                              { "text": "study music" }
                            ]
                          }
                        }
                      },
                      {
                        "searchSuggestionRenderer": {
                          "navigationEndpoint": {
                            "searchEndpoint": { "query": "lofi chill beats" }
                          }
                        }
                      },
                      {
                        "searchSuggestionRenderer": {
                          "navigationEndpoint": {
                            "searchEndpoint": { "query": "lofi rain" }
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        assertEquals(
            listOf("lofi chill beats", "lofi study music"),
            YouTubeClient.parseSearchSuggestionsJson(json, limit = 2)
        )
    }

    @Test
    fun handlesBlankAndMalformedJsonSafely() {
        assertTrue(YouTubeClient.parseSearchSuggestionsJson("").isEmpty())
        assertTrue(YouTubeClient.parseSearchSuggestionsJson("{not json").isEmpty())
    }
}
