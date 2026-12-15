package ir.mehran.pakyar

import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class DeletionDeviceTest {
    @Test fun recreateWithoutReplayingDeletion() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.recreate()
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }

    @Test fun validateOnlyOurTemporaryImage() {
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT >= 29)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val repo = StorageRepository(context)
        val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                put(MediaStore.MediaColumns.DISPLAY_NAME, "pakyar-test-${System.nanoTime()}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            }))
        var deleted = false
        try {
            val image = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            requireNotNull(resolver.openOutputStream(uri)).use {
                assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 90, it))
            }
            // Publish before reading metadata, so the scanner has finalized the size.
            assertEquals(1, resolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null))
            val file = requireNotNull(resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)).use {
                assertTrue(it.moveToFirst())
                assertTrue("Missing image size", !it.isNull(1) && it.getLong(1) > 0)
                assertFalse("Missing modification time", it.isNull(2))
                CleanFile(uri.toString(), uri.toString(), it.getString(0), "image/jpeg", it.getLong(1),
                    it.getLong(2)*1000L, "", FileSource.OTHER, FileKind.IMAGE)
            }
            assertTrue(repo.unchanged(file))
            assertFalse(repo.unchanged(file.copy(modified = file.modified + 1000)))
            assertFalse(repo.unchanged(file.copy(bytes = file.bytes + 1)))
            if (Build.VERSION.SDK_INT >= 30) {
                val request = MediaStore.createDeleteRequest(resolver, listOf(uri))
                assertNotNull(request.intentSender)
                assertEquals(true, repo.exists(file))
            }
            assertEquals(1, resolver.delete(uri, null, null))
            deleted = true
            assertEquals(false, repo.exists(file))
            assertFalse(repo.unchanged(file))
        } finally {
            if (!deleted) runCatching { resolver.delete(uri, null, null) }
        }
    }
}
