package com.nook.chat.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface ImageStore {
    /** Copies, rotates and downscales a picked/captured image into app storage. Returns its path. */
    suspend fun import(uriString: String): String

    /** JPEG bytes ready to hand to the model. */
    suspend fun readForModel(path: String): ByteArray

    suspend fun delete(paths: List<String>)
}

/**
 * Stores photos as ≤768 px JPEGs. Gemma 3n's vision encoder works at 768 px or
 * below, so anything larger only costs decode time and memory. LiteRT-LM decodes
 * the bytes with stb_image, which reads baseline JPEG.
 *
 * The source is copied to a temp file first, then decoded from that file:
 * - Photo-picker and cloud URIs are read exactly once (some can't be reopened).
 * - EXIF orientation can be read reliably.
 * - Large camera photos are never held in memory twice.
 */
class FileImageStore(
    private val context: Context,
    private val maxDimension: Int = 768,
    private val jpegQuality: Int = 85,
) : ImageStore {

    private val dir: File get() = File(context.filesDir, "images").apply { mkdirs() }

    override suspend fun import(uriString: String): String = withContext(Dispatchers.IO) {
        val temp = File(context.cacheDir, "import-${UUID.randomUUID()}.tmp")
        try {
            val input = context.contentResolver.openInputStream(Uri.parse(uriString))
                ?: throw IOException("No input stream for $uriString")
            input.use { source -> FileOutputStream(temp).use { source.copyTo(it) } }
            if (temp.length() == 0L) throw IOException("Image is empty: $uriString")

            val bitmap = decodeScaled(temp)
            val out = File(dir, "${UUID.randomUUID()}.jpg")
            val written = FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, it) }
            bitmap.recycle()
            if (!written) {
                out.delete()
                throw IOException("Could not encode $uriString as JPEG")
            }
            out.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Importing $uriString failed", e)
            throw e
        } finally {
            temp.delete()
        }
    }

    override suspend fun readForModel(path: String): ByteArray = withContext(Dispatchers.IO) {
        File(path).readBytes()
    }

    override suspend fun delete(paths: List<String>) = withContext(Dispatchers.IO) {
        paths.forEach { File(it).delete() }
    }

    /** Decodes [file] downscaled to [maxDimension] with EXIF orientation applied. */
    private fun decodeScaled(file: File): Bitmap =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeWithImageDecoder(file) else decodeLegacy(file)

    /** API 28+: handles JPEG, PNG, WebP, HEIF/HEIC and applies EXIF rotation itself. */
    private fun decodeWithImageDecoder(file: File): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // hardware bitmaps can't be re-encoded reliably
            val width = info.size.width
            val height = info.size.height
            val longest = max(width, height)
            if (longest > maxDimension) {
                val ratio = maxDimension.toFloat() / longest
                decoder.setTargetSize(max(1, (width * ratio).roundToInt()), max(1, (height * ratio).roundToInt()))
            }
        }

    /** API 26–27: BitmapFactory with power-of-two sampling, then exact scaling and EXIF rotation. */
    private fun decodeLegacy(file: File): Bitmap {
        // With inJustDecodeBounds the decoder intentionally returns null and only fills outWidth/outHeight.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported image format")

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IOException("Could not decode image")

        val orientation = runCatching {
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val scaled = decoded.scaleDown(maxDimension)
        if (scaled !== decoded) decoded.recycle()
        val rotated = scaled.rotate(orientation)
        if (rotated !== scaled) scaled.recycle()
        return rotated
    }

    private fun Bitmap.scaleDown(limit: Int): Bitmap {
        val longest = max(width, height)
        if (longest <= limit) return this
        val ratio = limit.toFloat() / longest
        return Bitmap.createScaledBitmap(this, max(1, (width * ratio).roundToInt()), max(1, (height * ratio).roundToInt()), true)
    }

    private fun Bitmap.rotate(orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return this
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }

    private companion object {
        const val TAG = "FileImageStore"
    }
}
