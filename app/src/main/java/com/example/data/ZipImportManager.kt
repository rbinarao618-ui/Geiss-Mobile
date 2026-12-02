package com.example.data

import android.content.Context
import android.net.Uri
import com.example.audio.AudioTrackItem
import com.example.audio.GeissAudioPlayer
import com.example.geiss.engine.MilkPreset
import com.example.geiss.engine.MilkPresetParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

data class ZipImportProgress(
    val archiveName: String,
    val currentEntryName: String,
    val processedCount: Int,
    val presetsFound: Int,
    val tracksFound: Int,
    val isFinished: Boolean = false
)

/**
 * Streams a `.zip` archive in the background and unpacks entries 1 by 1 sequentially.
 * Supports `.milk` presets and local audio files (`.mp3`, `.wav`, `.flac`, `.ogg`, `.m4a`, `.aac`, `.opus`).
 */
object ZipImportManager {

    private val audioExtensions = setOf("mp3", "wav", "flac", "ogg", "m4a", "aac", "opus")

    suspend fun unpackZipOneByOne(
        context: Context,
        zipUri: Uri,
        archiveName: String,
        onProgress: (ZipImportProgress) -> Unit,
        onPresetUnpacked: suspend (MilkPreset) -> Unit,
        onTrackUnpacked: suspend (AudioTrackItem) -> Unit
    ) = withContext(Dispatchers.IO) {
        val batchDir = File(context.filesDir, "imported_zips/${UUID.randomUUID()}").apply {
            mkdirs()
        }
        val canonicalRoot = batchDir.canonicalPath + File.separator

        var processed = 0
        var presetsFound = 0
        var tracksFound = 0

        val stream = context.contentResolver.openInputStream(zipUri)
            ?: error("Unable to open ZIP archive")

        stream.use { rawIn ->
            ZipInputStream(rawIn.buffered(16 * 1024)).use { zis ->
                val copyBuf = ByteArray(16 * 1024)
                var entry = zis.nextEntry
                while (entry != null) {
                    currentCoroutineContext().ensureActive()

                    if (!entry.isDirectory) {
                        val rawName = entry.name.substringAfterLast('/').trim()
                        val ext = rawName.substringAfterLast('.', "").lowercase()

                        if (rawName.isNotEmpty() && !rawName.startsWith("._") && (ext == "milk" || ext in audioExtensions)) {
                            processed++
                            onProgress(
                                ZipImportProgress(
                                    archiveName = archiveName,
                                    currentEntryName = rawName,
                                    processedCount = processed,
                                    presetsFound = presetsFound,
                                    tracksFound = tracksFound
                                )
                            )

                            if (ext == "milk") {
                                val textOut = ByteArrayOutputStream(8192)
                                var read = zis.read(copyBuf)
                                while (read > 0) {
                                    textOut.write(copyBuf, 0, read)
                                    read = zis.read(copyBuf)
                                }
                                val rawText = textOut.toString(Charsets.UTF_8.name())
                                val presetName = rawName.substringBeforeLast('.')
                                val parsed = runCatching {
                                    MilkPresetParser.parse(
                                        rawText = rawText,
                                        id = "zip_${UUID.randomUUID()}",
                                        name = presetName,
                                        author = archiveName,
                                        category = "ZIP Archive",
                                        isUserImported = true
                                    )
                                }.getOrNull()

                                if (parsed != null) {
                                    presetsFound++
                                    onPresetUnpacked(parsed)
                                }
                            } else {
                                // Safely unpack audio file 1-by-1 to internal storage (Zip Slip protected)
                                val safeFileName = "${processed}_${rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
                                val outFile = File(batchDir, safeFileName)
                                if (outFile.canonicalPath.startsWith(canonicalRoot)) {
                                    FileOutputStream(outFile).use { fos ->
                                        var read = zis.read(copyBuf)
                                        while (read > 0) {
                                            fos.write(copyBuf, 0, read)
                                            read = zis.read(copyBuf)
                                        }
                                    }
                                    val trackUri = Uri.fromFile(outFile)
                                    val fallbackTitle = rawName.substringBeforeLast('.')
                                    val track = GeissAudioPlayer.extractMetadata(context, trackUri, fallbackTitle)
                                    tracksFound++
                                    onTrackUnpacked(track)
                                }
                            }
                        }
                    }

                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        onProgress(
            ZipImportProgress(
                archiveName = archiveName,
                currentEntryName = "Complete",
                processedCount = processed,
                presetsFound = presetsFound,
                tracksFound = tracksFound,
                isFinished = true
            )
        )
    }
}
