package app.inkloom.document

import kotlin.math.abs

/** A sound's loudness for drawing its waveform: the peak of each [BUCKET_MS] of the source, 0..1. */
object AudioPeaks {
    const val BUCKET_MS = 20L
    private const val SLICE_MS = 20_000L
    private val cache = object : LinkedHashMap<String, FloatArray>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?) = size > 12
    }

    @Synchronized fun cached(path: String): FloatArray? = cache[path]

    /** Decodes [path] in slices (so a long sound never sits in memory whole) and keeps the peaks. */
    fun of(path: String, sourceMs: Long): FloatArray {
        cached(path)?.let { return it }
        val out = FloatArray(((sourceMs + BUCKET_MS - 1) / BUCKET_MS).toInt().coerceAtLeast(1))
        var from = 0L
        while (from < sourceMs) {
            val to = minOf(sourceMs, from + SLICE_MS)
            fill(out, (from / BUCKET_MS).toInt(), AudioMix.decode(path, from, to))
            from = to
        }
        synchronized(this) { cache[path] = out }
        return out
    }

    /** Peaks of interleaved stereo [samples] at [AudioMix.RATE] into [out] from bucket [first]. */
    fun fill(out: FloatArray, first: Int, samples: FloatArray) {
        val perBucket = (AudioMix.RATE * BUCKET_MS / 1000L).toInt() * 2
        var i = 0
        while (i < samples.size) {
            val bucket = first + i / perBucket
            if (bucket >= out.size) return
            val v = abs(samples[i])
            if (v > out[bucket]) out[bucket] = v.coerceAtMost(1f)
            i++
        }
    }
}
