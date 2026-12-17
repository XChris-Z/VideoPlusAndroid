package com.example.videoplus

import com.example.videoplus.core.cookies.CookieStoreManager
import com.example.videoplus.core.engine.MediaItemType
import com.example.videoplus.core.engine.fast.MultiMediaExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class MultiMediaAndCookieTest {

    @Test
    fun shortcodeToMediaId_returnsNumericBigIntegerForDg0Cb7FDRl() {
        val mediaId = MultiMediaExtractor.shortcodeToMediaId("Dg_0Cb7FDRl")
        assertTrue(mediaId > BigInteger.ZERO)
        // Valor Base64 exacto en base 64 para "Dg_0Cb7FDRl" (sin overflow de Long)
        assertEquals("4053187055496475749", mediaId.toString())
    }

    @Test
    fun netscapeCookieParser_preservesHttpOnlySessionCookies() {
        val sampleLines = sequenceOf(
            "# Netscape HTTP Cookie File",
            "# Comentario normal que debe ignorarse",
            "#HttpOnly_.instagram.com\tTRUE\t/\tTRUE\t1893456000\tsessionid\t99887766%3Atoken",
            ".instagram.com\tTRUE\t/\tTRUE\t1893456000\tcsrftoken\tcsrf123",
            ".instagram.com\tTRUE\t/\tTRUE\t1893456000\tds_user_id\t424242"
        )

        val cookies = CookieStoreManager.parseNetscapeCookieLines(sampleLines)
        assertEquals("99887766%3Atoken", cookies["sessionid"])
        assertEquals("csrf123", cookies["csrftoken"])
        assertEquals("424242", cookies["ds_user_id"])
    }

    @Test
    fun parseInstagramApiItemsJson_extractsPhotoAndVideoFromCarousel() {
        val sampleJson = """
            {
              "items": [
                {
                  "caption": { "text": "Carrusel de prueba VideoPlus" },
                  "user": { "username": "xchris_z", "full_name": "XChris-Z" },
                  "carousel_media": [
                    {
                      "media_type": 1,
                      "image_versions2": {
                        "candidates": [
                          { "width": 640, "height": 800, "url": "https://cdn.example.com/foto_small.jpg" },
                          { "width": 1080, "height": 1350, "url": "https://cdn.example.com/foto_orig.jpg" }
                        ]
                      }
                    },
                    {
                      "media_type": 2,
                      "video_duration": 15.0,
                      "image_versions2": {
                        "candidates": [
                          { "width": 1080, "height": 1920, "url": "https://cdn.example.com/video_thumb.jpg" }
                        ]
                      },
                      "video_versions": [
                        { "width": 720, "height": 1280, "url": "https://cdn.example.com/video_720.mp4" },
                        { "width": 1080, "height": 1920, "url": "https://cdn.example.com/video_1080.mp4" }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = MultiMediaExtractor.parseInstagramApiItemsJson(
            sourceUrl = "https://www.instagram.com/p/Dg_0Cb7FDRl/",
            rawJson = sampleJson,
            cookieHeader = "sessionid=abc"
        )

        assertNotNull(result)
        val nonNullResult = result!!
        assertEquals("Carrusel de prueba VideoPlus", nonNullResult.title)
        assertEquals("XChris-Z", nonNullResult.author)
        assertEquals(2, nonNullResult.items.size)

        val first = nonNullResult.items[0]
        assertEquals(MediaItemType.IMAGE, first.type)
        assertEquals("https://cdn.example.com/foto_orig.jpg", first.downloadUrl)

        val second = nonNullResult.items[1]
        assertEquals(MediaItemType.VIDEO, second.type)
        assertEquals("https://cdn.example.com/video_1080.mp4", second.downloadUrl)
        assertEquals("https://cdn.example.com/video_thumb.jpg", second.thumbnailUrl)
    }

    @Test
    fun parseInstagramHtmlScripts_recursivelyExtractsCarouselMediaFromDataSjsScript() {
        val sampleHtml = """
            <!doctype html>
            <html>
              <head><title>Instagram</title></head>
              <body>
                <script type="application/json" data-sjs>{"require":[["ScheduledServerJS","handle",null,[{"viewer":{"id":"1"}}]]]}</script>
                <script type="application/json" data-sjs>
                  {
                    "require": [
                      [
                        "RelayPrefetchedStreamCache",
                        "next",
                        [],
                        [
                          {
                            "result": {
                              "data": {
                                "xdt_api__v1__media__shortcode__web_info": {
                                  "items": [
                                    {
                                      "pk": "350001",
                                      "caption": { "text": "Carrusel HTML data-sjs" },
                                      "user": { "username": "xchris_z", "full_name": "XChris-Z" },
                                      "carousel_media": [
                                        {
                                          "pk": "101",
                                          "media_type": 1,
                                          "image_versions2": {
                                            "candidates": [
                                              { "width": 1080, "height": 1350, "url": "https://cdn.example.com/html_foto1.jpg" }
                                            ]
                                          }
                                        },
                                        {
                                          "pk": "102",
                                          "media_type": 2,
                                          "video_duration": 18.0,
                                          "image_versions2": {
                                            "candidates": [
                                              { "width": 1080, "height": 1920, "url": "https://cdn.example.com/html_vid_thumb.jpg" }
                                            ]
                                          },
                                          "video_versions": [
                                            { "width": 1080, "height": 1920, "url": "https://cdn.example.com/html_vid2.mp4" }
                                          ]
                                        }
                                      ]
                                    }
                                  ]
                                }
                              }
                            }
                          }
                        ]
                      ]
                    ]
                  }
                </script>
              </body>
            </html>
        """.trimIndent()

        val result = MultiMediaExtractor.parseInstagramHtmlScripts(
            sourceUrl = "https://www.instagram.com/p/Dg_0Cb7FDRl/",
            html = sampleHtml,
            cookieHeader = "sessionid=abc; csrftoken=xyz"
        )

        assertNotNull(result)
        val nonNull = result!!
        assertEquals("Carrusel HTML data-sjs", nonNull.title)
        assertEquals("XChris-Z", nonNull.author)
        assertEquals(2, nonNull.items.size)
        assertEquals(MediaItemType.IMAGE, nonNull.items[0].type)
        assertEquals("https://cdn.example.com/html_foto1.jpg", nonNull.items[0].downloadUrl)
        assertEquals(MediaItemType.VIDEO, nonNull.items[1].type)
        assertEquals("https://cdn.example.com/html_vid2.mp4", nonNull.items[1].downloadUrl)
    }
}
