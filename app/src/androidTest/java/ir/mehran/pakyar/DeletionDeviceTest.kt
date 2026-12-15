package ir.mehran.pakyar

import android.content.ContentValues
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
                put(MediaStore.MediaColumns.DISPLAY_NAME, "pakyar-test-${System.nanoTime()}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            }))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(byteArrayOf(1,2,3)) }
            val file = requireNotNull(resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)).use {
                assertTrue(it.moveToFirst())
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
            assertEquals(false, repo.exists(file))
            assertFalse(repo.unchanged(file))
        } finally {
            resolver.delete(uri, null, null)
        }
    }
}
