package com.openloy.led.store

import com.openloy.led.protocol.Gif89Encoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class StoreRepositoryTest {

    @Test
    fun parseCatalogJson_resolvesRelativeAndAbsoluteUrls() {
        val json = """
            {
              "version": 1,
              "baseUrl": "https://raw.githubusercontent.com/MiguelDLM/orfanik/main/store/",
              "items": [
                {
                  "id": "neon_wave",
                  "title": "Onda Neón",
                  "category": "Neón",
                  "width": 32,
                  "height": 16,
                  "badge": "🌊",
                  "path": "gifs/neon_wave.gif"
                },
                {
                  "id": "ext",
                  "title": "Externo",
                  "category": "Otros",
                  "width": 32,
                  "height": 32,
                  "path": "https://example.com/a.gif"
                }
              ]
            }
        """.trimIndent()

        val items = StoreRepository.parseCatalogJson(json)
        assertEquals(2, items.size)
        assertEquals(
            "https://raw.githubusercontent.com/MiguelDLM/orfanik/main/store/gifs/neon_wave.gif",
            items[0].url
        )
        assertEquals("https://example.com/a.gif", items[1].url)
    }

    @Test
    fun gifDimensions_readsHeaderDimensions() {
        val gif = Gif89Encoder.encode(
            32,
            16,
            listOf(Gif89Encoder.Frame(IntArray(32 * 16), 100)),
            loopForever = true
        )
        val dims = StoreRepository.gifDimensions(gif)
        assertNotNull(dims)
        assertEquals(32 to 16, dims)
    }
}
