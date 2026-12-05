package app.inkloom.document

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.FileDescriptor

/**
 * Encodes frames as an MP4 (H.264) at a fixed rate. Frames are given as I420 YUV of [width] ×
 * [height] with explicit timestamps, so timing is exact whatever the device's encoder. Used by
 * animation export and timelapse export.
 */
object H264VideoWriter {
    private const val STALL_NANOS = 20_000_000_000L

    /** Writes [frameCount] frames, asking [frame] for each one's I420 planes in order; [audio] is muxed in as the sound and closed. */
    fun write(width: Int, height: Int, fps: Int, frameCount: Int, output: FileDescriptor, frame: (Int) -> ByteArray,
              onProgress: (Int, Int) -> Unit = { _, _ -> }, audio: AudioMix.AacStream? = null) {
        try { encode(width, height, fps, frameCount, output, frame, onProgress, audio) } finally { audio?.close() }
    }

    private fun encode(width: Int, height: Int, fps: Int, frameCount: Int, output: FileDescriptor, frame: (Int) -> ByteArray,
                       onProgress: (Int, Int) -> Unit, audio: AudioMix.AacStream?) {
        require(frameCount > 0) { "The video has no frames" }
        require(width % 2 == 0 && height % 2 == 0 && fps > 0) { "Invalid video size or rate" }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        // Plain planar or semi-planar YUV in a byte buffer works on every encoder; flexible images are the fallback.
        val offered = codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).colorFormats.toSet()
        @Suppress("DEPRECATION") val colorFormat = listOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar).firstOrNull { it in offered }
            ?: MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
            setInteger(MediaFormat.KEY_BIT_RATE, (width * height * fps / 4).coerceIn(500_000, 20_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val muxer = MediaMuxer(output, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val session = Session(codec, muxer, audio)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            var index = 0
            while (index <= frameCount) {
                session.stalled()
                val input = codec.dequeueInputBuffer(10_000)
                if (input >= 0) {
                    session.progressed()
                    val pts = index * 1_000_000L / fps
                    if (index == frameCount) codec.queueInputBuffer(input, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    else {
                        fill(codec, input, colorFormat, frame(index), width, height)
                        codec.queueInputBuffer(input, 0, width * height * 3 / 2, pts, 0)
                        onProgress(index + 1, frameCount)
                    }
                    index++
                }
                session.drain(endOfStream = false)
            }
            session.drain(endOfStream = true)
            session.finishSound()
            check(session.muxing) { "The video encoder produced no output" }
        } finally {
            runCatching { codec.stop() }; codec.release()
            if (session.muxing) runCatching { muxer.stop() }
            muxer.release()
        }
    }

    private fun fill(codec: MediaCodec, index: Int, colorFormat: Int, yuv: ByteArray, width: Int, height: Int) {
        @Suppress("DEPRECATION")
        when (colorFormat) {
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar -> requireNotNull(codec.getInputBuffer(index)).apply { clear(); put(yuv) }
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar -> requireNotNull(codec.getInputBuffer(index)).apply { clear(); put(VideoFrames.nv12(yuv, width, height)) }
            else -> VideoFrames.fill(requireNotNull(codec.getInputImage(index)) { "The video encoder gave no input image" }, yuv, width, height)
        }
    }

    /** The encoder's output side: moves encoded samples into the muxer. */
    private class Session(private val codec: MediaCodec, private val muxer: MediaMuxer, private val audio: AudioMix.AacStream?) {
        private val info = MediaCodec.BufferInfo()
        private var track = -1
        private var sound = -1
        private var finished = false
        var muxing = false
            private set
        // An encoder that stops answering must fail the export, never hang it.
        private var lastProgress = System.nanoTime()

        fun progressed() { lastProgress = System.nanoTime() }

        fun stalled() = check(System.nanoTime() - lastProgress < STALL_NANOS) { "The video encoder stopped responding" }

        fun drain(endOfStream: Boolean) {
            while (!finished) {
                stalled()
                val index = codec.dequeueOutputBuffer(info, 10_000)
                if (index >= 0 || index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) progressed()
                when {
                    index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        check(!muxing); track = muxer.addTrack(codec.outputFormat)
                        if (audio != null) sound = muxer.addTrack(audio.format)
                        muxer.start(); muxing = true
                    }
                    index >= 0 -> write(index)
                }
            }
        }

        /** The rest of the sound, once the picture is done. */
        fun finishSound() = writeSound(Long.MAX_VALUE)

        private fun writeSound(untilUs: Long) {
            if (audio == null || sound < 0) return
            audio.writeUntil(untilUs) { buffer, sample -> muxer.writeSampleData(sound, buffer, sample) }
        }

        private fun write(index: Int) {
            val buffer = requireNotNull(codec.getOutputBuffer(index))
            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
            if (info.size > 0 && muxing) {
                buffer.position(info.offset); buffer.limit(info.offset + info.size)
                muxer.writeSampleData(track, buffer, info)
                // The sound is encoded alongside, up to the picture's time, so the two stay interleaved.
                writeSound(info.presentationTimeUs)
            }
            codec.releaseOutputBuffer(index, false)
            // The end of the stream can come out during any drain, not only the last.
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finished = true
        }
    }
}
