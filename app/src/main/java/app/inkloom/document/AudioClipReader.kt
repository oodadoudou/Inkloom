package app.inkloom.document

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.Closeable
import java.nio.ByteOrder

/** Decoded sound, a piece at a time: interleaved samples (-1..1) with [channels] channels at [rate] Hz. */
internal interface PcmSource : Closeable {
    val rate: Int
    val channels: Int
    /** The next decoded samples, or null at the end; [rate] and [channels] hold for them once returned. */
    fun next(): FloatArray?
}

/** One clip's sound read piece after piece as stereo at [AudioMix.RATE]. */
internal interface AudioClipReader : Closeable {
    /** The source's sound from [fromMs] to [toMs] as [wanted] stereo samples. */
    fun read(fromMs: Long, toMs: Long, wanted: Int): FloatArray
}

/** A reader that asks [decoder] anew for each piece (for short mixes and tests). */
internal fun pieceByPiece(path: String, decoder: (String, Long, Long, Int) -> FloatArray): AudioClipReader = object : AudioClipReader {
    override fun read(fromMs: Long, toMs: Long, wanted: Int) = decoder(path, fromMs, toMs, wanted)
    override fun close() = Unit
}

/**
 * Reads one clip with one decoder kept open while its pieces follow each other, so a compressed
 * sound (MP3, AAC) has no restart at the joins; a piece that does not follow on opens it anew at
 * its start, through [open].
 */
internal class StreamingClipReader(private val open: (Long) -> PcmSource) : AudioClipReader {
    private var source: PcmSource? = null
    private var resampler: ContinuousResampler? = null
    private var nextFromMs = Long.MIN_VALUE

    override fun read(fromMs: Long, toMs: Long, wanted: Int): FloatArray {
        if (resampler == null || fromMs != nextFromMs) {
            close()
            val opened = open(fromMs)
            source = opened
            resampler = ContinuousResampler(opened)
        }
        nextFromMs = toMs
        return requireNotNull(resampler).read(wanted)
    }

    override fun close() {
        source?.close()
        source = null
        resampler = null
    }
}

/**
 * [source] as stereo at [AudioMix.RATE], continuing exactly where the last [read] stopped: mono is
 * doubled, more channels keep the first two, the rate changes linearly.
 */
internal class ContinuousResampler(private val source: PcmSource) {
    private var buffer = FloatArray(0)
    private var bufferFrames = 0
    /** The source frame at buffer[0]. */
    private var baseFrame = 0L
    /** The next output frame to give. */
    private var outFrame = 0L
    private var ended = false

    fun read(frames: Int): FloatArray {
        val out = FloatArray(frames * STEREO)
        if (frames <= 0) return out
        if (bufferFrames == 0 && !ended) pull()
        val step = source.rate.toDouble() / AudioMix.RATE
        val c = source.channels.coerceAtLeast(1)
        for (i in 0 until frames) {
            val at = (outFrame + i) * step
            val left = at.toLong()
            while (!ended && left + 1 >= baseFrame + bufferFrames) pull()
            if (left >= baseFrame + bufferFrames) break
            val l = (left - baseFrame).toInt().coerceAtLeast(0)
            val r = minOf(l + 1, bufferFrames - 1)
            val t = (at - left).toFloat()
            for (channel in 0 until STEREO) {
                val from = if (c == 1) 0 else channel
                out[i * STEREO + channel] = buffer[l * c + from] * (1 - t) + buffer[r * c + from] * t
            }
        }
        outFrame += frames
        drop((outFrame * step).toLong(), c)
        return out
    }

    private fun pull() {
        val chunk = source.next()
        if (chunk == null) { ended = true; return }
        val c = source.channels.coerceAtLeast(1)
        val added = chunk.size / c
        if (added == 0) return
        val needed = (bufferFrames + added) * c
        if (buffer.size < needed) buffer = buffer.copyOf(maxOf(needed, buffer.size * 2))
        chunk.copyInto(buffer, bufferFrames * c, 0, added * c)
        bufferFrames += added
    }

    /** Forgets the frames before [frame], the earliest the next read can use. */
    private fun drop(frame: Long, c: Int) {
        val count = (frame - baseFrame).coerceIn(0L, bufferFrames.toLong()).toInt()
        if (count == 0) return
        buffer.copyInto(buffer, 0, count * c, bufferFrames * c)
        bufferFrames -= count
        baseFrame += count
    }

    private companion object { const val STEREO = 2 }
}

/** [path]'s sound decoded from [fromMs] on with MediaExtractor and MediaCodec. */
internal class CodecPcmSource(path: String, private val fromMs: Long) : PcmSource {
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var float = false
    override var rate: Int = 0
        private set
    override var channels: Int = 0
        private set

    init {
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalArgumentException("This file has no sound to play")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            extractor.seekTo(fromMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            try {
                codec.configure(format, null, null, 0)
                codec.start()
            } catch (e: Exception) { codec.release(); throw e }
        } catch (e: Exception) { extractor.release(); throw e }
    }

    override fun next(): FloatArray? {
        var stalls = 0
        while (!outputDone) {
            if (!inputDone) queueInput()
            val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> codec.outputFormat.let { out ->
                    rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = out.containsKey(MediaFormat.KEY_PCM_ENCODING) && out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
                index >= 0 -> {
                    val samples = take(index)
                    if (samples.isNotEmpty()) return samples
                    stalls = 0
                }
                else -> check(++stalls < STALLS) { "The audio decoder stopped responding" }
            }
        }
        return null
    }

    private fun queueInput() {
        val index = codec.dequeueInputBuffer(TIMEOUT_US)
        if (index < 0) return
        val buffer = requireNotNull(codec.getInputBuffer(index))
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) { codec.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
        else { codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0); extractor.advance() }
    }

    private fun take(index: Int): FloatArray {
        val buffer = requireNotNull(codec.getOutputBuffer(index)).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(info.offset); buffer.limit(info.offset + info.size)
        // Samples before the start (from the sync frame the seek landed on) are skipped.
        val skip = ((fromMs * 1000L - info.presentationTimeUs).coerceAtLeast(0L) * rate / 1_000_000L).toInt() * channels
        val count = info.size / (if (float) 4 else 2)
        val out = FloatArray((count - skip).coerceAtLeast(0))
        var n = 0
        while (buffer.hasRemaining()) {
            val sample = if (float) buffer.float else buffer.short / 32768f
            if (n >= skip && n - skip < out.size) out[n - skip] = sample
            n++
        }
        codec.releaseOutputBuffer(index, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
        return out
    }

    override fun close() {
        runCatching { codec.stop() }
        codec.release()
        extractor.release()
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val STALLS = 2000
    }
}
