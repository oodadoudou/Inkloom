package app.inkloom.document

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * The page's audio tracks mixed into one stereo sound at [RATE] Hz, decoded with Android's
 * MediaExtractor and MediaCodec: for Export animation > Audio (a WAV file) and the sound of the
 * movie export (AAC through [streamAac]).
 */
object AudioMix {
    const val RATE = 44_100
    private const val CHANNELS = 2
    /** How much sound is mixed at a time; the mix streams in pieces this long, so its length is the timeline's. */
    private const val CHUNK_MS = 10_000L
    /** How many stereo samples apart a keyed volume is asked; mixed linearly between. */
    private const val GAIN_STEP = 64
    /** The longest WAV file 32-bit sizes allow, about 6 hours (the timeline itself is far shorter). */
    private const val MAX_WAV_MS = 6L * 60L * 60L * 1000L
    private const val TIMEOUT_US = 10_000L

    /** The length of a sound file in ms. */
    fun durationMs(path: String): Long = extractor(path) { extractor, track ->
        val format = extractor.getTrackFormat(track)
        val duration = format.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }?.getLong(MediaFormat.KEY_DURATION) ?: 0L
        require(duration > 0L) { "This file has no sound to play" }
        // A sound this device has no decoder for would import but stay silent in playback and exports.
        requireNotNull(android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format)) { "This device cannot play this sound" }
        duration / 1000L
    }

    /** Whether the page has a sound to hear. */
    fun audible(page: InkPage): Boolean = page.audioTracks.any(AudioVolumeKeys::heard)

    /** The length in ms of [frames] timeline frames at [frameRate]. */
    fun lengthMs(frameRate: Int, frames: Int): Long = frames.coerceAtLeast(0) * 1000L / frameRate.coerceIn(1, 60)

    /**
     * The tracks of [page] from timeline frame [fromFrame] for [frames] frames at [frameRate], as
     * interleaved stereo samples (-1..1), handed to [consume] in pieces of [CHUNK_MS] in order;
     * silence where no clip plays. Only one piece is held at a time.
     */
    fun stream(page: InkPage, frameRate: Int, fromFrame: Int, frames: Int, consume: (FloatArray) -> Unit) =
        streamClips(page, frameRate, fromFrame, frames, { path -> StreamingClipReader { fromMs -> CodecPcmSource(path, fromMs) } }, consume)

    /** [stream] with [decoder] reading a file's sound anew for each piece: path, from and to ms, and the stereo samples wanted. */
    internal fun stream(page: InkPage, frameRate: Int, fromFrame: Int, frames: Int, decoder: (String, Long, Long, Int) -> FloatArray,
                        consume: (FloatArray) -> Unit) = streamClips(page, frameRate, fromFrame, frames, { pieceByPiece(it, decoder) }, consume)

    /** [stream] with [reader] opening a reader for a clip's file, kept for the clip's pieces until it ends. */
    internal fun streamClips(page: InkPage, frameRate: Int, fromFrame: Int, frames: Int, reader: (String) -> AudioClipReader,
                             consume: (FloatArray) -> Unit) {
        val rate = frameRate.coerceIn(1, 60)
        val totalMs = lengthMs(rate, frames)
        val clips = page.audioTracks.filter(AudioVolumeKeys::heard)
        val open = HashMap<Int, AudioClipReader>()
        try {
            var chunkStart = 0L
            while (chunkStart < totalMs) {
                val chunkEnd = minOf(totalMs, chunkStart + CHUNK_MS)
                consume(piece(clips, rate, fromFrame, chunkStart, chunkEnd, open, reader))
                chunkStart = chunkEnd
            }
        } finally { open.values.forEach { runCatching { it.close() } } }
    }

    /** One piece of [streamClips] from [chunkStart] to [chunkEnd] ms; [open] holds each clip's reader by its index in [clips]. */
    private fun piece(clips: List<AudioClip>, rate: Int, fromFrame: Int, chunkStart: Long, chunkEnd: Long,
                      open: HashMap<Int, AudioClipReader>, reader: (String) -> AudioClipReader): FloatArray {
        // Sample positions from the range's start, so pieces join without a gap or overlap.
        val first = chunkStart * RATE / 1000L
        val out = FloatArray(((chunkEnd * RATE / 1000L) - first).toInt() * CHANNELS)
        clips.forEachIndexed { index, clip ->
            // The clip's part inside this piece, in ms from the range's start and in the source.
            val clipStartMs = (clip.startFrame - fromFrame) * 1000L / rate
            val clipEndMs = clipStartMs + clip.lengthMs
            val fromMs = maxOf(chunkStart, clipStartMs)
            val toMs = minOf(chunkEnd, clipEndMs)
            if (toMs <= fromMs) return@forEachIndexed
            val sourceFrom = clip.inMs + (fromMs - clipStartMs)
            // Counted from the same sample positions as the piece, so the clip fills it to its last sample.
            val offset = ((fromMs * RATE / 1000L) - first).toInt() * CHANNELS
            val wanted = ((toMs * RATE / 1000L) - (fromMs * RATE / 1000L)).toInt()
            val samples = runCatching {
                open.getOrPut(index) { reader(clip.assetPath) }.read(sourceFrom, sourceFrom + (toMs - fromMs), wanted)
            }.onFailure { open.remove(index)?.let { r -> runCatching { r.close() } } }.getOrNull()
            // A clip that ends in this piece gives its decoder back at once.
            if (toMs >= clipEndMs) open.remove(index)?.let { r -> runCatching { r.close() } }
            if (samples == null) return@forEachIndexed
            if (clip.volumeKeys.isEmpty()) add(out, samples, offset, clip.volume.coerceIn(0f, 1f))
            else addKeyed(out, samples, offset) { at -> AudioVolumeKeys.volumeAt(clip, fromFrame + (fromMs + at * 1000.0 / RATE) * rate / 1000.0) }
        }
        return out
    }

    /** The whole of [stream] in one array, for short ranges. */
    fun mix(page: InkPage, frameRate: Int, fromFrame: Int, frames: Int): FloatArray = mix(page, frameRate, fromFrame, frames, ::decode)

    internal fun mix(page: InkPage, frameRate: Int, fromFrame: Int, frames: Int, decoder: (String, Long, Long, Int) -> FloatArray): FloatArray {
        val pieces = ArrayList<FloatArray>()
        stream(page, frameRate, fromFrame, frames, decoder) { pieces += it }
        val out = FloatArray(pieces.sumOf { it.size })
        var at = 0
        pieces.forEach { it.copyInto(out, at); at += it.size }
        return out
    }

    /** Adds [samples] times [volume] into [out] from [offset]. */
    fun add(out: FloatArray, samples: FloatArray, offset: Int, volume: Float) {
        if (offset < 0) return
        val count = minOf(samples.size, out.size - offset)
        for (i in 0 until count) out[offset + i] += samples[i] * volume
    }

    /**
     * Adds [samples] into [out] from [offset], each sample times [gainAt] its stereo sample index,
     * asked once every [GAIN_STEP] samples and mixed linearly between.
     */
    fun addKeyed(out: FloatArray, samples: FloatArray, offset: Int, gainAt: (Int) -> Float) {
        if (offset < 0) return
        val frames = minOf(samples.size, out.size - offset) / CHANNELS
        var at = 0
        var gain = gainAt(0)
        while (at < frames) {
            val end = minOf(frames, at + GAIN_STEP)
            val endGain = gainAt(end)
            for (f in at until end) {
                val g = gain + (endGain - gain) * (f - at) / (end - at)
                for (c in 0 until CHANNELS) { val i = f * CHANNELS + c; out[offset + i] += samples[i] * g }
            }
            at = end; gain = endGain
        }
    }

    /** [samples] as a 16-bit stereo WAV file. */
    fun writeWav(samples: FloatArray, output: OutputStream) {
        output.write(wavHeader(samples.size.toLong() * 2L)); output.write(pcm16(samples))
    }

    /** A 16-bit stereo WAV header for [dataBytes] bytes of samples. */
    fun wavHeader(dataBytes: Long): ByteArray {
        require(dataBytes in 0..(UInt.MAX_VALUE.toLong() - 36L)) { "The sound is too long for a WAV file" }
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt((36L + dataBytes).toInt()); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(CHANNELS.toShort()); putInt(RATE)
            putInt(RATE * CHANNELS * 2); putShort((CHANNELS * 2).toShort()); putShort(16)
            put("data".toByteArray()); putInt(dataBytes.toInt())
        }.array()
    }

    /** [page]'s tracks over [frames] frames from [fromFrame] written as a WAV file, a piece at a time. */
    fun streamWav(page: InkPage, frameRate: Int, fromFrame: Int, frames: Int, output: OutputStream) {
        val totalMs = lengthMs(frameRate, frames)
        require(totalMs <= MAX_WAV_MS) { "The sound is too long for a WAV file" }
        val samples = totalMs * RATE / 1000L * CHANNELS
        output.write(wavHeader(samples * 2L))
        stream(page, frameRate, fromFrame, frames) { output.write(pcm16(it)) }
    }

    /** Samples clipped to 16 bits, little-endian. */
    fun pcm16(samples: FloatArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        samples.forEachIndexed { i, sample ->
            val v = (sample.coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt()
            bytes[2 * i] = (v and 0xFF).toByte(); bytes[2 * i + 1] = (v shr 8 and 0xFF).toByte()
        }
        return bytes
    }

    /** [page]'s tracks over [frames] frames from [fromFrame], encoded as AAC a piece at a time as the muxer asks for it. */
    fun streamAac(page: InkPage, frameRate: Int, fromFrame: Int, frames: Int): AacStream {
        val pieces = java.util.concurrent.LinkedBlockingQueue<Any>(2)
        val end = Any()
        // The mix runs beside the encoder, one piece ahead, so only two pieces are held at once.
        val mixer = Thread {
            try { stream(page, frameRate, fromFrame, frames) { pieces.put(it) }; pieces.put(end) }
            catch (_: InterruptedException) { }
            // Waits for room, so a failure is never dropped while the encoder waits for the next piece.
            catch (failure: Throwable) { runCatching { pieces.put(failure) } }
        }.apply { isDaemon = true; start() }
        return AacStream(onClose = mixer::interrupt) {
            when (val piece = pieces.take()) {
                is FloatArray -> piece
                is Throwable -> throw piece
                else -> null
            }
        }
    }

    /**
     * The samples [next] gives, piece by piece until null, encoded as AAC-LC, 128 kbit/s stereo, and
     * handed to a muxer as it goes: nothing encoded is held beyond the sample being written.
     */
    class AacStream(private val onClose: () -> Unit = {}, private val next: () -> FloatArray?) : java.io.Closeable {
        private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        private val info = MediaCodec.BufferInfo()
        private var pcm = ByteArray(0)
        private var position = 0
        private var written = 0L
        private var exhausted = false
        private var inputDone = false
        private var finished = false
        private var outputFormat: MediaFormat? = null
        private var lastUs = -1L
        private var stalls = 0
        private var closed = false

        /** The encoded sound's format, for the muxer's track; known before any sample is written. */
        val format: MediaFormat = open()

        private fun open(): MediaFormat = try {
            codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, CHANNELS).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            while (outputFormat == null && !finished) step { _, _ -> }
            requireNotNull(outputFormat) { "The audio encoder produced no output" }
        } catch (failure: Throwable) { close(); throw failure }

        /** Hands [sink] the encoded samples up to [timeUs] (and the one just past it), in order. */
        fun writeUntil(timeUs: Long, sink: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) {
            while (!finished && lastUs < timeUs) step(sink)
        }

        /** Hands [sink] every encoded sample still to come. */
        fun finish(sink: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) = writeUntil(Long.MAX_VALUE, sink)

        private fun step(sink: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) {
            if (!inputDone) feed()
            val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outputFormat = codec.outputFormat
                index >= 0 -> {
                    stalls = 0
                    val buffer = requireNotNull(codec.getOutputBuffer(index))
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        buffer.position(info.offset); buffer.limit(info.offset + info.size)
                        sink(buffer, info)
                        lastUs = info.presentationTimeUs
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finished = true
                }
                inputDone -> check(++stalls < STALLS) { "The audio encoder stopped responding" }
            }
        }

        private fun feed() {
            val index = codec.dequeueInputBuffer(TIMEOUT_US)
            if (index < 0) return
            val buffer = requireNotNull(codec.getInputBuffer(index)).apply { clear() }
            while (position >= pcm.size && !exhausted) {
                val piece = next()
                if (piece == null) exhausted = true else { pcm = pcm16(piece); position = 0 }
            }
            val count = minOf(buffer.remaining(), pcm.size - position) / 4 * 4
            val pts = written / 4L * 1_000_000L / RATE
            if (count <= 0) { codec.queueInputBuffer(index, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
            else { buffer.put(pcm, position, count); codec.queueInputBuffer(index, 0, count, pts, 0); position += count; written += count }
        }

        override fun close() {
            if (closed) return
            closed = true
            onClose()
            runCatching { codec.stop() }
            codec.release()
        }
    }

    /** [path]'s sound from [fromMs] to [toMs] as interleaved stereo samples at [RATE] Hz. */
    fun decode(path: String, fromMs: Long, toMs: Long, wanted: Int = ((toMs - fromMs) * RATE / 1000L).toInt()): FloatArray = extractor(path) { extractor, track ->
        val format = extractor.getTrackFormat(track)
        extractor.selectTrack(track)
        extractor.seekTo(fromMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var float = false
        val decoded = FloatArrayBuilder()
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var stalls = 0
            while (true) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val buffer = requireNotNull(codec.getInputBuffer(index))
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0 || extractor.sampleTime > toMs * 1000L) {
                            codec.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true
                        } else { codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> codec.outputFormat.let { out ->
                        rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        float = out.containsKey(MediaFormat.KEY_PCM_ENCODING) && out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    index >= 0 -> {
                        stalls = 0
                        val buffer = requireNotNull(codec.getOutputBuffer(index)).order(ByteOrder.LITTLE_ENDIAN)
                        buffer.position(info.offset); buffer.limit(info.offset + info.size)
                        // Samples before the start (from the sync frame the seek landed on) are skipped.
                        val skip = ((fromMs * 1000L - info.presentationTimeUs).coerceAtLeast(0L) * rate / 1_000_000L).toInt() * channels
                        var n = 0
                        while (buffer.hasRemaining()) {
                            val sample = if (float) buffer.float else buffer.short / 32768f
                            if (n++ >= skip) decoded.add(sample)
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                    inputDone -> check(++stalls < STALLS) { "The audio decoder stopped responding" }
                }
            }
        } finally { runCatching { codec.stop() }; codec.release() }
        resampleStereo(decoded.toArray(), channels, rate, wanted)
    }

    /**
     * Interleaved [source] with [channels] channels at [sourceRate] Hz as [frames] stereo frames at
     * [RATE] Hz: mono is doubled, more channels keep the first two, the rate changes linearly.
     */
    fun resampleStereo(source: FloatArray, channels: Int, sourceRate: Int, frames: Int): FloatArray {
        val c = channels.coerceAtLeast(1)
        val available = source.size / c
        val out = FloatArray(frames * CHANNELS)
        if (available == 0) return out
        val step = sourceRate.toDouble() / RATE
        for (i in 0 until frames) {
            val at = i * step
            val left = at.toInt()
            if (left >= available) break
            val right = minOf(left + 1, available - 1)
            val t = (at - left).toFloat()
            for (channel in 0 until CHANNELS) {
                val from = if (c == 1) 0 else channel
                out[i * CHANNELS + channel] = source[left * c + from] * (1 - t) + source[right * c + from] * t
            }
        }
        return out
    }

    private fun <T> extractor(path: String, read: (MediaExtractor, Int) -> T): T {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalArgumentException("This file has no sound to play")
            return read(extractor, track)
        } finally { extractor.release() }
    }

    private const val STALLS = 2000

    private class FloatArrayBuilder {
        private var data = FloatArray(1 shl 16)
        private var size = 0
        fun add(value: Float) { if (size == data.size) data = data.copyOf(size * 2); data[size++] = value }
        fun toArray(): FloatArray = data.copyOf(size)
    }
}
