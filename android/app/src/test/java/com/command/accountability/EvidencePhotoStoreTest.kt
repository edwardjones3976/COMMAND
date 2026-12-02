package com.command.accountability

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EvidencePhotoStoreTest {
    @Test
    fun `savePickedPhoto copies selected image into app-private evidence_photos directory`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = File(context.cacheDir, "picked-sample.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3))
        }
        val relPath = EvidencePhotoStore.savePickedPhoto(context, Uri.fromFile(source))
        assertNotNull(relPath)
        assertTrue(relPath!!.startsWith("${EvidencePhotoStore.DIRECTORY_NAME}/"))
        val saved = File(context.filesDir, relPath)
        assertTrue(saved.isFile)
        assertTrue(saved.length() > 0L)
    }
}
