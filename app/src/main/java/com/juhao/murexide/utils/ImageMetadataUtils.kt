package com.juhao.murexide.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt
import android.webkit.MimeTypeMap

data class ImageMetadata(
    val width: Int?,
    val height: Int?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val dateTime: String?,
    val make: String?,
    val model: String?,
    val exposureTime: String?,
    val fNumber: String?,
    val iso: String?,
    val focalLength: String?,
    val orientation: Int?,
    val flash: String?,
    val whiteBalance: String?,
    val latitude: Double?,
    val longitude: Double?,
    val displayName: String? = null
)

data class ClearedImage(
    val uri: Uri,
    val file: File
)

suspend fun readMediaMetadata(context: Context, uri: Uri): ImageMetadata =
    withContext(Dispatchers.IO) {
        ImageMetadataUtils.read(context, uri)
    }

suspend fun stripImageMetadata(context: Context, uri: Uri): Uri =
    withContext(Dispatchers.IO) {
        ImageMetadataUtils.createExifFreeCopy(context, uri).uri
    }

suspend fun rotateImage(context: Context, uri: Uri, degrees: Float): Uri =
    withContext(Dispatchers.IO) {
        ImageMetadataUtils.createRotatedCopy(context, uri, degrees)
    }

suspend fun flipImage(context: Context, uri: Uri): Uri =
    withContext(Dispatchers.IO) {
        ImageMetadataUtils.createFlippedCopy(context, uri)
    }

suspend fun cropImage(context: Context, uri: Uri, aspectWidth: Int, aspectHeight: Int): Uri =
    withContext(Dispatchers.IO) {
        ImageMetadataUtils.createCroppedCopy(context, uri, aspectWidth, aspectHeight)
    }

suspend fun cropImage(context: Context, uri: Uri, aspectRatio: Float): Uri =
    withContext(Dispatchers.IO) {
        ImageMetadataUtils.createCroppedCopy(context, uri, aspectRatio)
    }

suspend fun cropImage(
    context: Context,
    uri: Uri,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float
): Uri = withContext(Dispatchers.IO) {
    ImageMetadataUtils.createCroppedCopy(context, uri, left, top, right, bottom)
}

data class BrushStroke(
    val points: List<Pair<Float, Float>>,
    val colorArgb: Int = android.graphics.Color.RED,
    val widthFraction: Float = 0.012f,
    val shape: String = "画笔",
    val filled: Boolean = false
)

data class ImageTextMark(
    val text: String,
    val x: Float,
    val y: Float,
    val colorArgb: Int = android.graphics.Color.RED,
    val sizeFraction: Float = 0.06f,
    val rotation: Float = 0f,
    val id: Long = System.nanoTime()
)

suspend fun applyBrush(
    context: Context,
    uri: Uri,
    strokes: List<BrushStroke>
): Uri = withContext(Dispatchers.IO) {
    ImageMetadataUtils.createBrushedCopy(context, uri, strokes)
}

suspend fun applyTextMarks(
    context: Context,
    uri: Uri,
    texts: List<ImageTextMark>
): Uri = withContext(Dispatchers.IO) {
    ImageMetadataUtils.createTextCopy(context, uri, texts)
}

suspend fun decodeEditorBitmap(context: Context, uri: Uri): Bitmap =
    withContext(Dispatchers.IO) { ImageMetadataUtils.decodeOriented(context, uri) }

suspend fun rotateEditorBitmap(bitmap: Bitmap, degrees: Float): Bitmap =
    withContext(Dispatchers.Default) { ImageMetadataUtils.rotateBitmap(bitmap, degrees) }

suspend fun flipEditorBitmap(bitmap: Bitmap): Bitmap =
    withContext(Dispatchers.Default) { ImageMetadataUtils.flipBitmap(bitmap) }

suspend fun cropEditorBitmap(
    bitmap: Bitmap,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float
): Bitmap = withContext(Dispatchers.Default) {
    ImageMetadataUtils.cropBitmap(bitmap, left, top, right, bottom)
}

suspend fun renderEditorImage(
    context: Context,
    bitmap: Bitmap,
    strokes: List<BrushStroke>,
    texts: List<ImageTextMark>
): Uri = withContext(Dispatchers.IO) {
    ImageMetadataUtils.renderEditorPng(context, bitmap, strokes, texts)
}

object ImageMetadataUtils {
    fun decodeOriented(context: Context, uri: Uri): Bitmap {
        val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: throw IOException("Unable to decode image")
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val oriented = if (orientation == ExifInterface.ORIENTATION_NORMAL) decoded else orient(decoded, orientation)
        return oriented.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun rotateBitmap(bitmap: Bitmap, degrees: Float): Bitmap {
        val normalized = ((degrees.roundToInt() % 360) + 360) % 360
        return when (normalized) {
            90 -> rotatePixels(bitmap, 1)
            180 -> rotatePixels(bitmap, 2)
            270 -> rotatePixels(bitmap, 3)
            0 -> bitmap.copy(Bitmap.Config.ARGB_8888, false)
            else -> Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { setRotate(degrees) }, true)
        }
    }

    fun flipBitmap(bitmap: Bitmap): Bitmap {
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val source = IntArray(bitmap.width)
        val target = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(source, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (x in 0 until bitmap.width) target[bitmap.width - 1 - x] = source[x]
            output.setPixels(target, 0, bitmap.width, 0, y, bitmap.width, 1)
        }
        return output
    }

    fun cropBitmap(bitmap: Bitmap, left: Float, top: Float, right: Float, bottom: Float): Bitmap {
        val l = (left.coerceIn(0f, 0.98f) * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
        val t = (top.coerceIn(0f, 0.98f) * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
        val r = (right.coerceIn(left + 0.01f, 1f) * bitmap.width).roundToInt().coerceIn(l + 1, bitmap.width)
        val b = (bottom.coerceIn(top + 0.01f, 1f) * bitmap.height).roundToInt().coerceIn(t + 1, bitmap.height)
        return Bitmap.createBitmap(bitmap, l, t, r - l, b - t)
    }

    fun renderEditorPng(
        context: Context,
        bitmap: Bitmap,
        strokes: List<BrushStroke>,
        texts: List<ImageTextMark>
    ): Uri {
        val outputBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(outputBitmap)
        strokes.forEach { stroke ->
            val width = (outputBitmap.width.coerceAtLeast(outputBitmap.height) * stroke.widthFraction).coerceAtLeast(3f)
            when (stroke.shape) {
                "马赛克" -> drawMosaicStroke(canvas, outputBitmap, stroke.points, width * 2f)
                else -> drawInkStroke(canvas, outputBitmap.width, outputBitmap.height, stroke, width)
            }
        }
        drawTexts(canvas, outputBitmap.width, outputBitmap.height, texts)
        val output = File.createTempFile("image_edit_", ".png", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                if (!outputBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IOException("Unable to encode image")
                }
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            outputBitmap.recycle()
        }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            output
        )
    }

    private fun drawTexts(canvas: Canvas, width: Int, height: Int, texts: List<ImageTextMark>) {
        val baseSize = width.coerceAtLeast(height).toFloat()
        texts.forEach { mark ->
            if (mark.text.isNotBlank()) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mark.colorArgb
                    textSize = (baseSize * mark.sizeFraction).coerceAtLeast(12f)
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                    setShadowLayer(4f, 0f, 2f, android.graphics.Color.argb(120, 0, 0, 0))
                }
                canvas.save()
                canvas.rotate(mark.rotation, mark.x.coerceIn(0f, 1f) * width, mark.y.coerceIn(0f, 1f) * height)
                canvas.drawText(mark.text, mark.x.coerceIn(0f, 1f) * width, mark.y.coerceIn(0f, 1f) * height, paint)
                canvas.restore()
            }
        }
    }

    fun read(context: Context, uri: Uri): ImageMetadata {
        val resolver = context.contentResolver
        val queriedInfo = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = nameIndex.takeIf { it >= 0 && !cursor.isNull(it) }
                        ?.let(cursor::getString)
                        ?.takeIf { it.isNotBlank() }
                    val bytes = sizeIndex.takeIf { it >= 0 && !cursor.isNull(it) }
                        ?.let(cursor::getLong)
                        ?.takeIf { it >= 0 }
                    name to bytes
                } else null
            }
        }.getOrNull()
        val displayName = queriedInfo?.first
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        val size = queriedInfo?.second
            ?: runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { length -> length >= 0 } } }.getOrNull()
        val mimeType = detectMimeType(context, uri)
            ?: displayName?.substringAfterLast('.', "")
                ?.takeIf { it.isNotBlank() }
                ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase(Locale.ROOT)) }
        val (width, height) = runCatching { resolver.openInputStream(uri)?.use { input ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(input, null, options)
            options.outWidth.takeIf { it > 0 } to options.outHeight.takeIf { it > 0 }
        } ?: (null to null) }.getOrDefault(null to null)

        val exif = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it) }
        }.getOrNull()
        val gps = runCatching { exif?.latLong }.getOrNull()
        return ImageMetadata(
            width = width,
            height = height,
            mimeType = mimeType?.takeIf { it.isNotBlank() },
            sizeBytes = size,
            dateTime = exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif?.getAttribute(ExifInterface.TAG_DATETIME),
            make = exif?.getAttribute(ExifInterface.TAG_MAKE),
            model = exif?.getAttribute(ExifInterface.TAG_MODEL),
            exposureTime = exif?.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
            fNumber = exif?.getAttribute(ExifInterface.TAG_F_NUMBER),
            iso = exif?.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                ?: exif?.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS),
            focalLength = exif?.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
            orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)
                ?.takeIf { it != 0 },
            flash = exif?.getAttribute(ExifInterface.TAG_FLASH),
            whiteBalance = exif?.getAttribute(ExifInterface.TAG_WHITE_BALANCE),
            latitude = gps?.getOrNull(0),
            longitude = gps?.getOrNull(1),
            displayName = displayName
        )
    }

    @Throws(IOException::class)
    fun createExifFreeCopy(context: Context, uri: Uri): ClearedImage {
        val mimeType = detectMimeType(context, uri)?.lowercase(Locale.ROOT)
        val format = when (mimeType) {
            "image/jpeg", "image/jpg" -> Bitmap.CompressFormat.JPEG
            "image/png" -> Bitmap.CompressFormat.PNG
            "image/webp" -> Bitmap.CompressFormat.WEBP
            else -> Bitmap.CompressFormat.PNG
        }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: throw IOException("Unable to decode image")

        val outputBitmap = try {
            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL) ?: ExifInterface.ORIENTATION_NORMAL
            orient(bitmap, orientation)
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }

        val extension = when (format) {
            Bitmap.CompressFormat.JPEG -> "jpg"
            Bitmap.CompressFormat.PNG -> "png"
            else -> "webp"
        }
        val output = File.createTempFile("image_without_exif_", ".$extension", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 95
                if (!outputBitmap.compress(format, quality, stream)) {
                    throw IOException("Unable to encode image")
                }
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            if (outputBitmap !== bitmap) outputBitmap.recycle()
            bitmap.recycle()
        }
        return ClearedImage(Uri.fromFile(output), output)
    }

    @Throws(IOException::class)
    fun createRotatedCopy(context: Context, uri: Uri, degrees: Float): Uri {
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: throw IOException("Unable to decode image")
        val oriented = try {
            val orientation = context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            orient(bitmap, orientation)
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
        val normalized = ((degrees.roundToInt() % 360) + 360) % 360
        val source = if (oriented.config == Bitmap.Config.ARGB_8888) oriented else oriented.copy(Bitmap.Config.ARGB_8888, false)
        val rotated = try {
            when (normalized) {
                90 -> rotatePixels(source, 1)
                180 -> rotatePixels(source, 2)
                270 -> rotatePixels(source, 3)
                0 -> source
                else -> Bitmap.createBitmap(
                    source,
                    0,
                    0,
                    source.width,
                    source.height,
                    Matrix().apply { setRotate(degrees) },
                    true
                )
            }
        } catch (error: Throwable) {
            if (source !== oriented) source.recycle()
            if (oriented !== bitmap) oriented.recycle()
            bitmap.recycle()
            throw error
        }
        val output = File.createTempFile("image_rotated_", ".png", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                if (!rotated.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IOException("Unable to encode image")
                }
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            if (rotated !== source) rotated.recycle()
            if (source !== oriented) source.recycle()
            if (oriented !== bitmap) oriented.recycle()
            bitmap.recycle()
        }
        return Uri.fromFile(output)
    }

    private fun rotatePixels(bitmap: Bitmap, clockwiseQuarterTurns: Int): Bitmap {
        val turns = ((clockwiseQuarterTurns % 4) + 4) % 4
        if (turns == 0) return bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val outputWidth = if (turns % 2 == 0) bitmap.width else bitmap.height
        val outputHeight = if (turns % 2 == 0) bitmap.height else bitmap.width
        val output = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
        val sourcePixels = IntArray(bitmap.width * bitmap.height)
        val outputPixels = IntArray(outputWidth * outputHeight)
        bitmap.getPixels(sourcePixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val (destX, destY) = when (turns) {
                    1 -> bitmap.height - 1 - y to x
                    2 -> bitmap.width - 1 - x to bitmap.height - 1 - y
                    else -> y to bitmap.width - 1 - x
                }
                outputPixels[destY * outputWidth + destX] = sourcePixels[y * bitmap.width + x]
            }
        }
        output.setPixels(outputPixels, 0, outputWidth, 0, 0, outputWidth, outputHeight)
        return output
    }

    @Throws(IOException::class)
    fun createFlippedCopy(context: Context, uri: Uri): Uri {
        val format = Bitmap.CompressFormat.PNG
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: throw IOException("Unable to decode image")
        val flipped = try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { setScale(-1f, 1f) }, false)
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
        val extension = when (format) {
            Bitmap.CompressFormat.PNG -> "png"
            Bitmap.CompressFormat.WEBP -> "webp"
            else -> "jpg"
        }
        val output = File.createTempFile("image_flipped_", ".$extension", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 95
                if (!flipped.compress(format, quality, stream)) throw IOException("Unable to encode image")
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            if (flipped !== bitmap) flipped.recycle()
            bitmap.recycle()
        }
        return Uri.fromFile(output)
    }

    @Throws(IOException::class)
    fun createCroppedCopy(context: Context, uri: Uri, aspectWidth: Int, aspectHeight: Int): Uri {
        require(aspectWidth > 0 && aspectHeight > 0)
        val format = Bitmap.CompressFormat.PNG
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: throw IOException("Unable to decode image")
        val oriented = try {
            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
            orient(bitmap, orientation)
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
        val sourceRatio = oriented.width.toDouble() / oriented.height
        val targetRatio = aspectWidth.toDouble() / aspectHeight
        val cropWidth: Int
        val cropHeight: Int
        if (sourceRatio > targetRatio) {
            cropHeight = oriented.height
            cropWidth = (cropHeight * targetRatio).toInt().coerceIn(1, oriented.width)
        } else {
            cropWidth = oriented.width
            cropHeight = (cropWidth / targetRatio).toInt().coerceIn(1, oriented.height)
        }
        val cropped = try {
            Bitmap.createBitmap(oriented, (oriented.width - cropWidth) / 2, (oriented.height - cropHeight) / 2, cropWidth, cropHeight)
        } catch (error: Throwable) {
            if (oriented !== bitmap) oriented.recycle()
            bitmap.recycle()
            throw error
        }
        val extension = when (format) {
            Bitmap.CompressFormat.PNG -> "png"
            Bitmap.CompressFormat.WEBP -> "webp"
            else -> "jpg"
        }
        val output = File.createTempFile("image_cropped_", ".$extension", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 95
                if (!cropped.compress(format, quality, stream)) throw IOException("Unable to encode image")
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            if (cropped !== oriented) cropped.recycle()
            if (oriented !== bitmap) oriented.recycle()
            bitmap.recycle()
        }
        return Uri.fromFile(output)
    }

    @Throws(IOException::class)
    fun createCroppedCopy(context: Context, uri: Uri, aspectRatio: Float): Uri {
        require(aspectRatio > 0f) { "Invalid crop ratio" }
        val format = Bitmap.CompressFormat.PNG
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: throw IOException("Unable to decode image")
        val sourceRatio = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        val cropWidth: Int
        val cropHeight: Int
        if (sourceRatio > aspectRatio) {
            cropHeight = bitmap.height
            cropWidth = (cropHeight * aspectRatio).toInt().coerceIn(1, bitmap.width)
        } else {
            cropWidth = bitmap.width
            cropHeight = (cropWidth / aspectRatio).toInt().coerceIn(1, bitmap.height)
        }
        val left = ((bitmap.width - cropWidth) / 2).coerceAtLeast(0)
        val top = ((bitmap.height - cropHeight) / 2).coerceAtLeast(0)
        val cropped = try {
            Bitmap.createBitmap(bitmap, left, top, cropWidth, cropHeight)
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
        val extension = when (format) {
            Bitmap.CompressFormat.PNG -> "png"
            Bitmap.CompressFormat.WEBP -> "webp"
            else -> "jpg"
        }
        val output = File.createTempFile("image_cropped_", ".$extension", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 95
                if (!cropped.compress(format, quality, stream)) throw IOException("Unable to encode image")
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            if (cropped !== bitmap) cropped.recycle()
            bitmap.recycle()
        }
        return Uri.fromFile(output)
    }

    @Throws(IOException::class)
    fun createCroppedCopy(
        context: Context,
        uri: Uri,
        leftFraction: Float,
        topFraction: Float,
        rightFraction: Float,
        bottomFraction: Float
    ): Uri {
        val left = leftFraction.coerceIn(0f, 0.98f)
        val top = topFraction.coerceIn(0f, 0.98f)
        val right = rightFraction.coerceIn(left + 0.01f, 1f)
        val bottom = bottomFraction.coerceIn(top + 0.01f, 1f)
        val format = Bitmap.CompressFormat.PNG
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)?.copy(Bitmap.Config.ARGB_8888, true)
        }
            ?: throw IOException("Unable to decode image")
        val oriented = try {
            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
            orient(bitmap, orientation)
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
        val cropLeft = (oriented.width * left).toInt().coerceIn(0, oriented.width - 1)
        val cropTop = (oriented.height * top).toInt().coerceIn(0, oriented.height - 1)
        val cropRight = (oriented.width * right).toInt().coerceIn(cropLeft + 1, oriented.width)
        val cropBottom = (oriented.height * bottom).toInt().coerceIn(cropTop + 1, oriented.height)
        val cropped = try {
            Bitmap.createBitmap(oriented, cropLeft, cropTop, cropRight - cropLeft, cropBottom - cropTop)
        } catch (error: Throwable) {
            if (oriented !== bitmap) oriented.recycle()
            bitmap.recycle()
            throw error
        }
        val extension = when (format) {
            Bitmap.CompressFormat.PNG -> "png"
            Bitmap.CompressFormat.WEBP -> "webp"
            else -> "jpg"
        }
        val output = File.createTempFile("image_cropped_free_", ".$extension", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 95
                if (!cropped.compress(format, quality, stream)) throw IOException("Unable to encode image")
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            if (cropped !== oriented) cropped.recycle()
            if (oriented !== bitmap) oriented.recycle()
            bitmap.recycle()
        }
        return Uri.fromFile(output)
    }

    @Throws(IOException::class)
    fun createBrushedCopy(
        context: Context,
        uri: Uri,
        strokes: List<BrushStroke>
    ): Uri {
        val format = Bitmap.CompressFormat.PNG
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)?.copy(Bitmap.Config.ARGB_8888, true)
        }
            ?: throw IOException("Unable to decode image")
        val canvas = Canvas(bitmap)
        val original = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        strokes.forEach { stroke ->
            val width = (bitmap.width.coerceAtLeast(bitmap.height) * stroke.widthFraction).coerceAtLeast(3f)
            when (stroke.shape) {
                "橡皮擦" -> restoreOriginalInStroke(canvas, original, bitmap.width, bitmap.height, stroke.points, width * 1.4f)
                "马赛克" -> drawMosaicStroke(canvas, bitmap, stroke.points, width * 2f)
                else -> drawInkStroke(canvas, bitmap.width, bitmap.height, stroke, width)
            }
        }
        original.recycle()
        val extension = "png"
        val output = File.createTempFile("image_brush_", ".$extension", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IOException("Unable to encode image")
                }
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            bitmap.recycle()
        }
        return Uri.fromFile(output)
    }

    private fun drawInkStroke(
        canvas: Canvas,
        imageWidth: Int,
        imageHeight: Int,
        stroke: BrushStroke,
        width: Float
    ) {
        val isHighlighter = stroke.shape == "高亮"
        val inkColor = if (isHighlighter) {
            (stroke.colorArgb and 0x00FFFFFF) or (0x70 shl 24)
        } else {
            stroke.colorArgb
        }
        val inkWidth = if (isHighlighter) width * 1.8f else width
        val fillShape = stroke.filled && (stroke.shape == "矩形" || stroke.shape == "圆形")
        if (stroke.points.size == 1) {
            val point = stroke.points.first()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColor
                style = Paint.Style.FILL
            }
            canvas.drawCircle(
                point.first.coerceIn(0f, 1f) * imageWidth,
                point.second.coerceIn(0f, 1f) * imageHeight,
                (inkWidth / 2f).coerceAtLeast(1.5f),
                paint
            )
        } else if (stroke.points.size >= 2) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColor
                style = if (fillShape) Paint.Style.FILL else Paint.Style.STROKE
                if (!fillShape) {
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = inkWidth
                }
                alpha = if (isHighlighter) 112 else 255
            }
            val path = android.graphics.Path()
            stroke.points.forEachIndexed { index, point ->
                val x = point.first.coerceIn(0f, 1f) * imageWidth
                val y = point.second.coerceIn(0f, 1f) * imageHeight
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (stroke.shape == "矩形" || stroke.shape == "圆形") path.close()
            canvas.drawPath(path, paint)
        }
    }

    private fun drawMosaicStroke(
        canvas: Canvas,
        bitmap: Bitmap,
        points: List<Pair<Float, Float>>,
        brushWidth: Float
    ) {
        if (points.isEmpty()) return
        val blockSize = maxOf(8, (brushWidth / 3f).roundToInt())
        val source = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val visited = HashSet<Long>()
        val radius = brushWidth / 2f
        points.forEach { point ->
            val cx = point.first.coerceIn(0f, 1f) * bitmap.width
            val cy = point.second.coerceIn(0f, 1f) * bitmap.height
            val startX = (((cx - radius).coerceAtLeast(0f)) / blockSize).toInt() * blockSize
            val endX = (((cx + radius).coerceAtMost(bitmap.width - 1f)) / blockSize).toInt() * blockSize
            val startY = (((cy - radius).coerceAtLeast(0f)) / blockSize).toInt() * blockSize
            val endY = (((cy + radius).coerceAtMost(bitmap.height - 1f)) / blockSize).toInt() * blockSize
            var y = startY
            while (y <= endY) {
                var x = startX
                while (x <= endX) {
                    val centerX = x + blockSize / 2f
                    val centerY = y + blockSize / 2f
                    if (kotlin.math.hypot((centerX - cx).toDouble(), (centerY - cy).toDouble()) <= radius + blockSize * .72f) {
                        val key = (x.toLong() shl 32) xor y.toLong()
                        if (visited.add(key)) {
                            val sampleX = centerX.toInt().coerceIn(0, bitmap.width - 1)
                            val sampleY = centerY.toInt().coerceIn(0, bitmap.height - 1)
                            paint.color = source.getPixel(sampleX, sampleY)
                            canvas.drawRect(
                                x.toFloat(),
                                y.toFloat(),
                                (x + blockSize).coerceAtMost(bitmap.width).toFloat(),
                                (y + blockSize).coerceAtMost(bitmap.height).toFloat(),
                                paint
                            )
                        }
                    }
                    x += blockSize
                }
                y += blockSize
            }
        }
        source.recycle()
    }

    private fun restoreOriginalInStroke(
        canvas: Canvas,
        original: Bitmap,
        imageWidth: Int,
        imageHeight: Int,
        points: List<Pair<Float, Float>>,
        width: Float
    ) {
        if (points.isEmpty()) return
        val mask = Bitmap.createBitmap(imageWidth, imageHeight, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(mask)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = width
        }
        if (points.size == 1) {
            val point = points.first()
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.FILL
            }
            maskCanvas.drawCircle(point.first * imageWidth, point.second * imageHeight, width / 2f, dotPaint)
        } else {
            val path = android.graphics.Path()
            points.forEachIndexed { index, point ->
                val x = point.first * imageWidth
                val y = point.second * imageHeight
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            maskCanvas.drawPath(path, maskPaint)
        }
        val restored = Bitmap.createBitmap(imageWidth, imageHeight, Bitmap.Config.ARGB_8888)
        val restoreCanvas = Canvas(restored)
        restoreCanvas.drawBitmap(original, 0f, 0f, null)
        val srcIn = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
        restoreCanvas.drawBitmap(mask, 0f, 0f, srcIn)
        canvas.drawBitmap(restored, 0f, 0f, null)
        mask.recycle()
        restored.recycle()
    }

    @Throws(IOException::class)
    fun createTextCopy(
        context: Context,
        uri: Uri,
        texts: List<ImageTextMark>
    ): Uri {
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)?.copy(Bitmap.Config.ARGB_8888, true)
        } ?: throw IOException("Unable to decode image")
        val canvas = Canvas(bitmap)
        val baseSize = bitmap.width.coerceAtLeast(bitmap.height).toFloat()
        texts.forEach { mark ->
            if (mark.text.isNotBlank()) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mark.colorArgb
                    textSize = (baseSize * mark.sizeFraction).coerceAtLeast(12f)
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                    setShadowLayer(4f, 0f, 2f, android.graphics.Color.argb(120, 0, 0, 0))
                }
                canvas.save()
                canvas.rotate(mark.rotation, mark.x.coerceIn(0f, 1f) * bitmap.width, mark.y.coerceIn(0f, 1f) * bitmap.height)
                canvas.drawText(mark.text, mark.x.coerceIn(0f, 1f) * bitmap.width, mark.y.coerceIn(0f, 1f) * bitmap.height, paint)
                canvas.restore()
            }
        }
        val output = File.createTempFile("image_text_", ".png", context.cacheDir)
        try {
            output.outputStream().buffered().use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException("Unable to encode image")
            }
        } catch (error: Throwable) {
            output.delete()
            throw error
        } finally {
            bitmap.recycle()
        }
        return Uri.fromFile(output)
    }

    private fun detectMimeType(context: Context, uri: Uri): String? {
        return context.contentResolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.', ""))
    }

    private fun orient(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    setRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    setRotate(-90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
                else -> return bitmap
            }
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
