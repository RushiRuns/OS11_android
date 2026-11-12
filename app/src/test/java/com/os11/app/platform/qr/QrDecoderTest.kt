package com.os11.app.platform.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.os11.domain.logic.sync.PairingPayload
import com.os11.domain.logic.sync.PairingPayloadResult
import com.os11.domain.logic.sync.PairingPayloads
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The camera is the only part of scanning that a unit test cannot reach; the decoding of a frame is tested here. */
class QrDecoderTest {
    private class Frame(val luminance: ByteArray, val width: Int, val height: Int, val stride: Int)

    private val pairingText = Json.encodeToString(
        PairingPayload.serializer(),
        PairingPayload(
            1,
            "192.168.1.20",
            7411,
            "ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12",
            "otp-123",
            "desk-1",
            "Krishna's PC",
        ),
    )

    /** Renders [text] the way a screen would show it: [scale] pixels per module, black on white, in a Y plane. */
    private fun render(
        text: String,
        size: Int = 480,
        padding: Int = 0,
        dark: Boolean = false,
        rotate: Boolean = false,
    ): Frame {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 4))
        val stride = size + padding
        val data = ByteArray(stride * size) { 0x7f }
        for (y in 0 until size) {
            for (x in 0 until size) {
                val black = matrix.get(x, y) != dark
                val (px, py) = if (rotate) (size - 1 - y) to x else x to y
                data[py * stride + px] = if (black) 0 else 0xff.toByte()
            }
        }
        return Frame(data, size, size, stride)
    }

    private fun decode(f: Frame) = QrDecoder.decode(f.luminance, f.width, f.height, f.stride)

    @Test
    fun `a pairing code on screen is read back exactly`() {
        assertEquals(pairingText, decode(render(pairingText)))
    }

    @Test
    fun `the text read from a frame is accepted by the pairing parser`() {
        val read = decode(render(pairingText)).orEmpty()
        assertTrue(PairingPayloads.parse(read) is PairingPayloadResult.Valid)
    }

    @Test
    fun `rows padded to a longer stride, as camera frames are, still decode`() {
        assertEquals(pairingText, decode(render(pairingText, padding = 24)))
    }

    @Test
    fun `a code shown light on dark, as a dark theme screen does, is read`() {
        assertEquals(pairingText, decode(render(pairingText, dark = true)))
    }

    @Test
    fun `a code turned a quarter turn is read, as a rotated phone sees it`() {
        assertEquals(pairingText, decode(render(pairingText, rotate = true)))
    }

    @Test
    fun `a frame with no code gives nothing`() {
        val blank = Frame(ByteArray(320 * 240) { 0x80.toByte() }, 320, 240, 320)
        assertNull(decode(blank))
        val noise = java.util.Random(7)
        assertNull(decode(Frame(ByteArray(320 * 240).also { noise.nextBytes(it) }, 320, 240, 320)))
    }

    @Test
    fun `a frame buffer that is too small is rejected`() {
        val failure = runCatching { QrDecoder.decode(ByteArray(10), 100, 100) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }
}
