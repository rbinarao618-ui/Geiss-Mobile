package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.min

/**
 * Unified real-time audio player supporting:
 * 1) Local device audio files (.mp3, .wav, .flac, .ogg, .m4a, .aac) decoded via MediaExtractor + MediaCodec -> AudioTrack
 * 2) Built-in deterministic 44.1 kHz stereo DSP Synth tracks
 * Both paths push 100% real stereo 16-bit PCM buffers directly into `AudioAnalyzer` for zero-permission, zero-latency MilkDrop visuals.
 */
class GeissAudioPlayer(
    private val context: Context,
    val analyzer: AudioAnalyzer
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val synthEngine = SynthEngine()

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    var onTrackCompleted: (() -> Unit)? = null

    private var playbackJob: Job? = null
    @Volatile private var paused = false
    @Volatile private var pendingSeekMs: Long = -1L

    fun loadAndPlay(track: AudioTrackItem, autoPlay: Boolean = true) {
        stopPlaybackInternal()
        analyzer.reset()
        synthEngine.resetFilters()
        paused = !autoPlay
        pendingSeekMs = -1L

        _playbackState.update {
            it.copy(
                currentTrack = track,
                isPlaying = autoPlay,
                positionMs = 0L,
                durationMs = track.durationMs,
                errorMessage = null
            )
        }

        playbackJob = scope.launch {
            val synthProg = track.synthProgram
            if (synthProg != null) {
                runSynthLoop(track, synthProg)
            } else if (track.uriString != null) {
                runMediaCodecLoop(track, Uri.parse(track.uriString))
            }
        }
    }

    fun togglePlayPause() {
        val current = _playbackState.value.currentTrack ?: return
        if (playbackJob == null || playbackJob?.isCompleted == true) {
            loadAndPlay(current, autoPlay = true)
            return
        }
        paused = !paused
        _playbackState.update { it.copy(isPlaying = !paused) }
    }

    fun pause() {
        paused = true
        _playbackState.update { it.copy(isPlaying = false) }
    }

    fun seekTo(positionMs: Long) {
        val dur = _playbackState.value.durationMs
        val clamped = positionMs.coerceIn(0L, dur.coerceAtLeast(1L))
        pendingSeekMs = clamped
        _playbackState.update { it.copy(positionMs = clamped) }
    }

    fun setShuffle(enabled: Boolean) {
        _playbackState.update { it.copy(isShuffle = enabled) }
    }

    fun cycleRepeatMode() {
        _playbackState.update { state ->
            val next = when (state.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            state.copy(repeatMode = next)
        }
    }

    fun release() {
        stopPlaybackInternal()
    }

    private fun stopPlaybackInternal() {
        playbackJob?.cancel()
        playbackJob = null
    }

    private suspend fun CoroutineScope.runSynthLoop(track: AudioTrackItem, program: SynthProgram) {
        val sampleRate = SynthEngine.SAMPLE_RATE
        val minBufBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val audioTrack = createAudioTrack(sampleRate, minBufBytes * 2)
        val chunkFrames = 1024
        val pcmBuffer = ShortArray(chunkFrames * 2)
        val totalSamples = (track.durationMs * sampleRate) / 1000L
        var sampleCursor = 0L
        var lastUiEmitMs = -1000L

        try {
            audioTrack.play()
            while (isActive) {
                val seekReq = pendingSeekMs
                if (seekReq >= 0L) {
                    sampleCursor = (seekReq * sampleRate) / 1000L
                    pendingSeekMs = -1L
                    lastUiEmitMs = -1000L
                }

                if (paused) {
                    if (audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack.pause()
                    }
                    delay(30)
                    continue
                } else {
                    if (audioTrack.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack.play()
                    }
                }

                if (sampleCursor >= totalSamples) {
                    _playbackState.update { it.copy(positionMs = track.durationMs) }
                    onTrackCompleted?.invoke()
                    break
                }

                val remaining = (totalSamples - sampleCursor).toInt()
                val frames = min(chunkFrames, remaining)
                synthEngine.renderStereoPcm16(pcmBuffer, frames, sampleCursor, program)
                analyzer.pushPcm16Stereo(pcmBuffer, frames * 2)
                audioTrack.write(pcmBuffer, 0, frames * 2)

                sampleCursor += frames
                val posMs = (sampleCursor * 1000L) / sampleRate
                if (posMs - lastUiEmitMs >= 250L) {
                    lastUiEmitMs = posMs
                    _playbackState.update { it.copy(positionMs = posMs) }
                }
            }
        } finally {
            runCatching {
                audioTrack.stop()
                audioTrack.release()
            }
        }
    }

    private suspend fun CoroutineScope.runMediaCodecLoop(track: AudioTrackItem, uri: Uri) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var audioTrack: AudioTrack? = null

        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                _playbackState.update {
                    it.copy(isPlaying = false, errorMessage = "No audio stream found in selected file.")
                }
                return
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION) / 1000L
            } else {
                track.durationMs
            }
            _playbackState.update { it.copy(durationMs = durationMs) }

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            audioTrack = createAudioTrack(sampleRate, 16384)
            audioTrack.play()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastUiEmitMs = -1000L

            while (isActive && !outputDone) {
                val seekReq = pendingSeekMs
                if (seekReq >= 0L) {
                    extractor.seekTo(seekReq * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    codec.flush()
                    inputDone = false
                    pendingSeekMs = -1L
                    lastUiEmitMs = -1000L
                }

                if (paused) {
                    if (audioTrack?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack.pause()
                    }
                    delay(30)
                    continue
                } else {
                    if (audioTrack?.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack?.play()
                    }
                }

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val pts = extractor.sampleTime
                            codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        runCatching {
                            audioTrack?.stop()
                            audioTrack?.release()
                        }
                        audioTrack = createAudioTrack(sampleRate, 16384)
                        audioTrack.play()
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val rawShorts = ShortArray(shortBuf.remaining())
                            shortBuf.get(rawShorts)

                            val stereoShorts = if (channelCount == 1) {
                                ShortArray(rawShorts.size * 2).also { st ->
                                    for (k in rawShorts.indices) {
                                        st[k * 2] = rawShorts[k]
                                        st[k * 2 + 1] = rawShorts[k]
                                    }
                                }
                            } else if (channelCount > 2) {
                                val frames = rawShorts.size / channelCount
                                ShortArray(frames * 2).also { st ->
                                    for (k in 0 until frames) {
                                        st[k * 2] = rawShorts[k * channelCount]
                                        st[k * 2 + 1] = rawShorts[k * channelCount + 1]
                                    }
                                }
                            } else {
                                rawShorts
                            }

                            analyzer.pushPcm16Stereo(stereoShorts, stereoShorts.size)
                            audioTrack?.write(stereoShorts, 0, stereoShorts.size)

                            val posMs = (bufferInfo.presentationTimeUs / 1000L).coerceIn(0L, durationMs)
                            if (posMs - lastUiEmitMs >= 250L) {
                                lastUiEmitMs = posMs
                                _playbackState.update { it.copy(positionMs = posMs) }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (outputDone && isActive) {
                _playbackState.update { it.copy(positionMs = durationMs) }
                onTrackCompleted?.invoke()
            }
        } catch (e: Exception) {
            if (isActive) {
                _playbackState.update {
                    it.copy(
                        isPlaying = false,
                        errorMessage = "Could not decode audio: ${e.localizedMessage ?: "Unsupported format"}"
                    )
                }
            }
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
            runCatching { audioTrack?.stop(); audioTrack?.release() }
        }
    }

    private fun createAudioTrack(sampleRate: Int, bufferBytes: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, bufferBytes))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    companion object {
        fun extractMetadata(context: Context, uri: Uri, fallbackName: String): AudioTrackItem {
            val mmr = MediaMetadataRetriever()
            var title = fallbackName
            var artist = "Local Library"
            var album = "Device Audio"
            var durationMs = 180_000L
            var artBytes: ByteArray? = null

            try {
                mmr.setDataSource(context, uri)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let {
                    title = it
                }
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let {
                    artist = it
                }
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let {
                    album = it
                }
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                    if (it > 0) durationMs = it
                }
                artBytes = mmr.embeddedPicture
            } catch (_: Exception) {
                // Fallback to filename metadata
            } finally {
                runCatching { mmr.release() }
            }

            return AudioTrackItem(
                id = "local_${UUID.randomUUID()}",
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                uriString = uri.toString(),
                embeddedArtBytes = artBytes
            )
        }
    }
}
