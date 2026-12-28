package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StorageHelper
import com.example.domain.model.WatermarkBgRemoveMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LogoBgRemovalTest {

    private lateinit var context: Context
    private lateinit var storageHelper: StorageHelper
    private lateinit var engine: PaperWatermarkEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        storageHelper = StorageHelper(context)
        engine = PaperWatermarkEngine(context, storageHelper)
    }

    private fun createBlueBgLogoBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(30, 100, 220)) // solid blue background
        for (y in 30 until 70) {
            for (x in 30 until 70) {
                bmp.setPixel(x, y, Color.rgb(220, 40, 40)) // red emblem center
            }
        }
        return bmp
    }

    @Test
    fun removeSmartColorBackground_stripsSolidColoredBorderAndKeepsCenter() {
        val src = createBlueBgLogoBitmap()
        val result = engine.removeSmartColorBackgroundAndTrim(src, tolerance = 28)

        assertTrue("Expected trimmed logo to be smaller than 100x100", result.width < 100 && result.height < 100)
        assertEquals(
            "Center emblem pixel must remain opaque",
            255,
            Color.alpha(result.getPixel(result.width / 2, result.height / 2))
        )
        assertEquals(
            "Corner background pixel must be transparent",
            0,
            Color.alpha(result.getPixel(0, 0))
        )
    }

    @Test
    fun importAndReprocess_preservesOriginalAndRestoresNonDestructively() = runTest {
        val tempFile = File(context.cacheDir, "blue_bg_logo_test.png")
        try {
            val bmp = createBlueBgLogoBitmap()
            FileOutputStream(tempFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()

            val imported = engine.importLogoWithMode(
                uri = Uri.fromFile(tempFile),
                mode = WatermarkBgRemoveMode.SOLID_COLOR,
                tolerance = 30
            ).getOrThrow()

            assertTrue(File(imported.processedPath).exists())
            assertTrue(File(imported.originalPath).exists())

            val restored = engine.reprocessExistingLogo(
                originalPath = imported.originalPath,
                fallbackCurrentPath = imported.processedPath,
                mode = WatermarkBgRemoveMode.NONE,
                tolerance = 30
            ).getOrThrow()

            assertTrue(File(restored.processedPath).exists())
            val restoredBmp = android.graphics.BitmapFactory.decodeFile(restored.processedPath)
            assertEquals("Restored original corner must be opaque", 255, Color.alpha(restoredBmp.getPixel(0, 0)))
            restoredBmp.recycle()
        } finally {
            tempFile.delete()
        }
    }
}
