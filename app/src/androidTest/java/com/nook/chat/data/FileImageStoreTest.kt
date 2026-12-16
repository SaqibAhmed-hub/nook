package com.nook.chat.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nook.chat.data.image.FileImageStore
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** Regression tests for "Couldn't open that photo". */
@RunWith(AndroidJUnit4::class)
class FileImageStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = FileImageStore(context)

    private fun writeImage(name: String, width: Int, height: Int, format: Bitmap.CompressFormat): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(31, 92, 80)) }
        val file = File(context.cacheDir, name)
        file.outputStream().use { bitmap.compress(format, 90, it) }
        bitmap.recycle()
        return Uri.fromFile(file)
    }

    @Test
    fun largeJpegIsImportedAndDownscaled() = runTest {
        val path = store.import(writeImage("big.jpg", 4000, 3000, Bitmap.CompressFormat.JPEG).toString())

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        assertEquals(768, max(bounds.outWidth, bounds.outHeight))
        assertEquals(4f / 3f, bounds.outWidth.toFloat() / bounds.outHeight, 0.01f)
        assertTrue(store.readForModel(path).isNotEmpty())
    }

    @Test
    fun smallPngIsImportedWithoutUpscaling() = runTest {
        val path = store.import(writeImage("small.png", 300, 200, Bitmap.CompressFormat.PNG).toString())
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        assertEquals(300, bounds.outWidth)
        assertEquals(200, bounds.outHeight)
    }

    @Test
    fun nonImageFails() = runTest {
        val file = File(context.cacheDir, "not-an-image.jpg").apply { writeText("hello") }
        try {
            store.import(Uri.fromFile(file).toString())
            fail("Expected import to fail")
        } catch (expected: Exception) {
            // The ViewModel turns this into "Couldn't open that photo."
        }
    }

    @Test
    fun deleteRemovesStoredFile() = runTest {
        val path = store.import(writeImage("del.jpg", 100, 100, Bitmap.CompressFormat.JPEG).toString())
        store.delete(listOf(path))
        assertTrue(!File(path).exists())
    }
}
