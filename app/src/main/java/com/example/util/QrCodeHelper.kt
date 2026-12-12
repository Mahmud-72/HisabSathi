package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter

data class ScannedShopQr(
    val businessId: String,
    val ownerUid: String,
    val shopName: String,
    val phone: String,
    val qrToken: String
)

object QrCodeHelper {

    fun buildShopQrPayload(
        businessId: String,
        ownerUid: String,
        shopName: String,
        phone: String,
        qrToken: String
    ): String {
        return listOf(
            "HS1",
            Uri.encode(businessId),
            Uri.encode(ownerUid),
            Uri.encode(shopName),
            Uri.encode(phone),
            Uri.encode(qrToken)
        ).joinToString("|")
    }

    fun parseShopQrPayload(raw: String): ScannedShopQr? {
        val parts = raw.trim().split("|")
        if (parts.size < 6 || parts[0] != "HS1") return null
        val bizId = Uri.decode(parts[1]).trim()
        val ownerUid = Uri.decode(parts[2]).trim()
        val shopName = Uri.decode(parts[3]).trim()
        val phone = Uri.decode(parts[4]).trim()
        val token = Uri.decode(parts[5]).trim()
        if (bizId.isEmpty() || ownerUid.isEmpty() || shopName.isEmpty()) return null
        return ScannedShopQr(bizId, ownerUid, shopName, phone, token)
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.parseColor("#122019") else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }
}

class QrImageAnalyzer(
    private val onQrDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)
            val source = PlanarYUVLuminanceSource(
                data,
                plane.rowStride,
                image.height,
                0,
                0,
                image.width,
                image.height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val result = reader.decodeWithState(bitmap)
            onQrDetected(result.text)
        } catch (_: Exception) {
            // Frame did not contain a readable QR code
        } finally {
            reader.reset()
            image.close()
        }
    }
}
