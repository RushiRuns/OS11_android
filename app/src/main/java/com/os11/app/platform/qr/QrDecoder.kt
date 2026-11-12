package com.os11.app.platform.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.ChecksumException
import com.google.zxing.DecodeHintType
import com.google.zxing.FormatException
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Reads a QR code from one camera frame, on the device, with ZXing core (ADR-A08: no Google SDK). The input is the
 * luminance (Y) plane of the frame, which is all a QR code needs.
 */
object QrDecoder {
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")

    /**
     * @param luminance the Y plane, [rowStride] bytes per row (at least [width])
     * @return the text of the first QR code found, or null when the frame holds none. A code printed light on dark is
     *   read too: a dark-theme screen shows it that way.
     */
    fun decode(luminance: ByteArray, width: Int, height: Int, rowStride: Int = width): String? {
        require(rowStride >= width && luminance.size >= rowStride * (height - 1) + width) { "frame too small" }
        val source = PlanarYUVLuminanceSource(luminance, rowStride, height, 0, 0, width, height, false)
        return read(BinaryBitmap(HybridBinarizer(source))) ?: read(BinaryBitmap(HybridBinarizer(source.invert())))
    }

    private fun read(bitmap: BinaryBitmap): String? = try {
        QRCodeReader().decode(bitmap, hints).text
    } catch (_: NotFoundException) {
        null
    } catch (_: ChecksumException) {
        null
    } catch (_: FormatException) {
        null
    }
}
