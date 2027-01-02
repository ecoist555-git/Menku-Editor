package com.personal.menkueditor

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs

class AudioDeckEngine(private val context: Context) {

    private class AudioSlot(val player: ExoPlayer) {
        var clipId: String? = null
        var sourceUri: String? = null
    }

    private val slots = List(3) {
        AudioSlot(
            ExoPlayer.Builder(context).build().apply {
                playWhenReady = false
            }
        )
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val waveformExecutor = Executors.newSingleThreadExecutor()
    private val peakCache = ConcurrentHashMap<String, List<Float>>()
    private val pendingUris = ConcurrentHashMap.newKeySet<String>()

    fun getCachedPeaks(uriString: String): List<Float>? = peakCache[uriString]

    fun requestWaveformPeaks(
        uriString: String,
        bucketCount: Int = 64,
        onReady: (String, List<Float>) -> Unit
    ) {
        if (uriString.isEmpty()) return
        peakCache[uriString]?.let { cached ->
            onReady(uriString, cached)
            return
        }
        if (!pendingUris.add(uriString)) return

        waveformExecutor.execute {
            val peaks = extractSparsePeaks(uriString, bucketCount)
            peakCache[uriString] = peaks
            pendingUris.remove(uriString)
            mainHandler.post {
                onReady(uriString, peaks)
            }
        }
    }

    fun syncAudio(
        activeAudioClips: List<Clip>,
        mutedTrackIds: Set<String>,
        playheadMs: Long,
        isPlaying: Boolean
    ) {
        val playable = activeAudioClips
            .filter { !it.isMuted && it.trackId !in mutedTrackIds && it.sourceUri.isNotEmpty() && it.volume > 0f }
            .take(slots.size)

        val activeIds = playable.map { it.id }.toSet()

        // Pause slots whose clip is no longer active
        for (slot in slots) {
            if (slot.clipId != null && slot.clipId !in activeIds) {
                if (slot.player.isPlaying || slot.player.playWhenReady) {
                    slot.player.pause()
                }
                slot.clipId = null
            }
        }

        // Assign & sync active audio clips
        for (clip in playable) {
            val slot = slots.find { it.clipId == clip.id }
                ?: slots.find { it.sourceUri == clip.sourceUri && it.clipId == null }
                ?: slots.find { it.clipId == null }
                ?: continue

            val wasDifferentClip = slot.clipId != clip.id
            slot.clipId = clip.id

            if (slot.sourceUri != clip.sourceUri) {
                slot.sourceUri = clip.sourceUri
                slot.player.setMediaItem(MediaItem.fromUri(Uri.parse(clip.sourceUri)))
                slot.player.prepare()
            }

            slot.player.volume = clip.volume.coerceIn(0f, 1f)
            val targetPosMs = ((playheadMs - clip.timelineStartMs) + clip.sourceStartMs).coerceAtLeast(0L)

            if (isPlaying) {
                val drift = abs(slot.player.currentPosition - targetPosMs)
                if (wasDifferentClip || !slot.player.playWhenReady || drift > 180L) {
                    slot.player.seekTo(targetPosMs)
                    slot.player.play()
                }
            } else {
                if (slot.player.isPlaying || slot.player.playWhenReady) {
                    slot.player.pause()
                }
                val drift = abs(slot.player.currentPosition - targetPosMs)
                if (wasDifferentClip || drift > 160L) {
                    slot.player.seekTo(targetPosMs)
                }
            }
        }
    }

    fun release() {
        waveformExecutor.shutdownNow()
        slots.forEach { it.player.release() }
    }

    private fun extractSparsePeaks(uriString: String, bucketCount: Int): List<Float> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(context, Uri.parse(uriString), null)
            var audioTrackIdx = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    audioFormat = fmt
                    break
                }
            }

            if (audioTrackIdx < 0 || audioFormat == null) {
                return List(bucketCount) { 0.06f }
            }

            extractor.selectTrack(audioTrackIdx)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return List(bucketCount) { 0.1f }
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(100_000L)
            } else {
                5_000_000L
            }

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(audioFormat, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            val rawPeaks = FloatArray(bucketCount)
            var globalMax = 0.05f

            for (b in 0 until bucketCount) {
                val targetUs = (durationUs * b) / bucketCount
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                var bucketPeak = 0f
                var tries = 0
                var sawOutput = false

                while (!sawOutput && tries < 10) {
                    tries++
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 1) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val step = (shortBuf.remaining() / 24).coerceAtLeast(1)
                            var idx = 0
                            while (idx < shortBuf.remaining()) {
                                val amp = abs(shortBuf.get(idx).toInt()) / 32768f
                                if (amp > bucketPeak) bucketPeak = amp
                                idx += step
                            }
                            sawOutput = true
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && tries > 6) {
                        break
                    }
                }

                rawPeaks[b] = bucketPeak
                if (bucketPeak > globalMax) globalMax = bucketPeak
            }

            rawPeaks.map { (it / globalMax).coerceIn(0.08f, 1.0f) }
        } catch (_: Exception) {
            List(bucketCount) { 0.25f }
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
