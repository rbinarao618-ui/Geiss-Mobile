package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.ZipImportManager
import com.example.geiss.engine.MilkPreset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZipImportRobolectricTest {

    @Test
    fun `unpackZipOneByOne extracts milk presets sequentially and reports progress`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val zipFile = File(context.cacheDir, "test_pack.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("presets/first.milk"))
            zos.write("[preset00]\nfDecay=0.97\nper_frame_1=zoom=1.02;\n".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("presets/second.milk"))
            zos.write("[preset00]\nfDecay=0.985\nper_pixel_1=rot=0.02;\n".toByteArray())
            zos.closeEntry()

            // Ignored junk entry
            zos.putNextEntry(ZipEntry("__MACOSX/._junk.milk"))
            zos.write("ignored".toByteArray())
            zos.closeEntry()
        }

        val unpackedPresets = mutableListOf<MilkPreset>()
        val progressEvents = mutableListOf<Int>()

        ZipImportManager.unpackZipOneByOne(
            context = context,
            zipUri = Uri.fromFile(zipFile),
            archiveName = "test_pack.zip",
            onProgress = { progressEvents.add(it.processedCount) },
            onPresetUnpacked = { unpackedPresets.add(it) },
            onTrackUnpacked = { }
        )

        assertEquals(2, unpackedPresets.size)
        assertEquals("first", unpackedPresets[0].name)
        assertEquals("second", unpackedPresets[1].name)
        assertTrue(progressEvents.contains(1))
        assertTrue(progressEvents.contains(2))
    }
}
