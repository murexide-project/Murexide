package com.juhao.murexide.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.InvertedLuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.EnumMap

data class QrScanResult(
    val rawText: String,
    val navigableUrl: String?
)

object QrCodeDecoder {

    private const val MAX_SCAN_DIMENSION = 1600
    private const val FALLBACK_SCAN_DIMENSION = 720

    private val decodeHints: Map<DecodeHintType, Any> = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.TRY_HARDER, true)
        put(DecodeHintType.CHARACTER_SET, "UTF-8")
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
    }

    private val urlPattern = Regex(
        """(?i)(?:https?://|yunhu://|mailto:|tel:|weixin://|alipays://|mqqwpa://|tg://)[^\s"'<>]+"""
    )

    private val bareDomainPattern = Regex(
        """(?i)^(?:www\.)?[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z]{2,})+(?:/[^\s]*)?$"""
    )

    suspend fun decodeFromBitmap(bitmap: Bitmap): List<QrScanResult> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext emptyList()
        }
        val softwareBitmap = ensureSoftwareBitmap(bitmap) ?: return@withContext emptyList()
        val createdCopy = softwareBitmap !== bitmap
        try {
            val primary = scaleDownIfNeeded(softwareBitmap, MAX_SCAN_DIMENSION)
            try {
                val results = decodeScaledBitmap(primary)
                if (results.isNotEmpty()) {
                    return@withContext results
                }
                if (primary.width > FALLBACK_SCAN_DIMENSION || primary.height > FALLBACK_SCAN_DIMENSION) {
                    val smaller = scaleDownIfNeeded(primary, FALLBACK_SCAN_DIMENSION)
                    try {
                        return@withContext decodeScaledBitmap(smaller)
                    } finally {
                        if (smaller !== primary) smaller.recycle()
                    }
                }
                emptyList()
            } finally {
                if (primary !== softwareBitmap) primary.recycle()
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            if (createdCopy && !softwareBitmap.isRecycled) {
                softwareBitmap.recycle()
            }
        }
    }

    suspend fun decodeFromUrl(context: Context, url: String): List<QrScanResult> = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext emptyList()
        try {
            val request = Request.Builder()
                .url(url)
                .apply {
                    if (url.contains("jwznb.com")) {
                        header("Referer", "https://myapp.jwznb.com")
                        header("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
                    }
                }
                .build()
            val bytes = NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                response.body.bytes()
            }
            if (bytes.isEmpty()) return@withContext emptyList()

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
            val maxDim = maxOf(boundsOptions.outWidth, boundsOptions.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > MAX_SCAN_DIMENSION * 2) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                ?: return@withContext emptyList()
            try {
                decodeFromBitmap(bitmap)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun extractNavigableUrl(rawText: String): String? {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return null

        if (UrlSchemeHandler.isYunhuScheme(trimmed)) {
            return trimmed
        }
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return trimmed.substringBefore('\n').substringBefore(' ').trim()
        }
        if (lower.startsWith("mailto:") || lower.startsWith("tel:")) {
            return trimmed.substringBefore('\n').trim()
        }
        if (bareDomainPattern.matches(trimmed)) {
            return "https://$trimmed"
        }
        val embedded = urlPattern.find(trimmed)?.value?.trimEnd('.', ',', ')', ']', '}', ';', '。', '，', '）')
        return embedded?.takeIf { it.isNotBlank() }
    }

    private fun decodeScaledBitmap(bitmap: Bitmap): List<QrScanResult> {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val source = RGBLuminanceSource(width, height, pixels)
        val invertedSource = InvertedLuminanceSource(source)

        val candidates = listOf(
            BinaryBitmap(HybridBinarizer(source)),
            BinaryBitmap(GlobalHistogramBinarizer(source)),
            BinaryBitmap(HybridBinarizer(invertedSource)),
            BinaryBitmap(GlobalHistogramBinarizer(invertedSource))
        )

        val found = LinkedHashSet<String>()
        val multiReader = QRCodeMultiReader()
        val singleReader = MultiFormatReader().apply { setHints(decodeHints) }

        for (binaryBitmap in candidates) {
            val multiResults = runCatching { multiReader.decodeMultiple(binaryBitmap, decodeHints) }.getOrNull()
            if (!multiResults.isNullOrEmpty()) {
                multiResults.mapNotNull { it.text?.trim()?.takeIf(String::isNotBlank) }.forEach { found.add(it) }
                if (found.isNotEmpty()) break
            }
            val singleResult = runCatching { singleReader.decodeWithState(binaryBitmap) }.getOrNull()
            singleReader.reset()
            val text = singleResult?.text?.trim()
            if (!text.isNullOrBlank()) {
                found.add(text)
                break
            }
        }

        return found.map { text ->
            QrScanResult(
                rawText = text,
                navigableUrl = extractNavigableUrl(text)
            )
        }
    }

    private fun ensureSoftwareBitmap(bitmap: Bitmap): Bitmap? {
        val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        if (!isHardware && bitmap.config == Bitmap.Config.ARGB_8888) {
            return bitmap
        }
        return runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val longest = maxOf(width, height)
        if (longest <= maxDimension) return bitmap
        val ratio = maxDimension.toFloat() / longest.toFloat()
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
