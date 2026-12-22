package org.vorkinn.devi.devices

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ScreenshotResultTest {

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

    @Test
    fun aPictureIsSentAsBase64() {
        val json = Json.encodeToString<ScreenshotResult>(ScreenshotResult.Taken(png))

        assertEquals("iVBORw==", Json.parseToJsonElement(json).jsonObject["png"]?.jsonPrimitive?.content)
    }

    @Test
    fun aPictureArrivesAsItWasSent() {
        val json = Json.encodeToString<ScreenshotResult>(ScreenshotResult.Taken(png))

        assertContentEquals(png, assertIs<ScreenshotResult.Taken>(Json.decodeFromString<ScreenshotResult>(json)).png)
    }
}
