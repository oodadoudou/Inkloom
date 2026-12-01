package app.inkloom.color

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * CSP's colour profile preview for the colour palettes: with a CMYK proof profile under preview,
 * the colour wheel shows colours as they print and the CMYK sliders read and set inks through
 * the profile. Set by the editor from the page's colour management.
 */
internal object ColorPreviewProof {
    var active: ProfileCmyk? by mutableStateOf(null)
        private set

    fun set(settings: PageColorManagement?) {
        val profile = settings?.takeIf { it.softProof }?.proofProfile
        if (profile == active?.path && settings?.intent == active?.intent) return
        active?.close()
        active = profile?.let { path -> runCatching { ProfileCmyk(path, settings.intent) }.getOrNull() }
        ColorSliders.cmykConversion = active
    }

    /** [argb] as the preview shows it; unchanged without a CMYK preview. */
    fun proof(argb: Int): Int = active?.proof(argb) ?: argb
}

/** RGB to inks and back through one CMYK profile; recent colours are cached. */
internal class ProfileCmyk(val path: String, val intent: ColorRenderingIntent) : CmykConversion, AutoCloseable {
    private val profile = IccColorPipeline.profile(path).also { require(NativeColorManagement.profileKind(it) == 2) { "Not a CMYK profile" } }
    private val toInks = IccTransform(sourceBuiltin = 0, destination = profile, intent = intent.code, cmyk = true)
    private val inks = LinkedHashMap<Int, ByteArray>(64, .75f, true)
    private val shown = LinkedHashMap<Int, Int>(64, .75f, true)

    private fun inkBytes(argb: Int): ByteArray = synchronized(this) {
        inks.getOrPut(argb and 0xFFFFFF) {
            val input = floatArrayOf((argb shr 16 and 255) / 255f, (argb shr 8 and 255) / 255f, (argb and 255) / 255f, 1f)
            ByteArray(4).also { toInks.cmyk(input, it) }
        }.also { if (inks.size > CACHE) inks.remove(inks.keys.first()) }
    }

    override fun toCmyk(argb: Int): Cmyk = inkBytes(argb).let { b -> Cmyk((b[0].toInt() and 255) / 255f, (b[1].toInt() and 255) / 255f, (b[2].toInt() and 255) / 255f, (b[3].toInt() and 255) / 255f) }

    override fun fromCmyk(cmyk: Cmyk, alpha: Int): Int {
        fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f + .5f).toInt().toByte()
        val rgb = NativeColorManagement.cmykToRgb(profile, intent.code, byteArrayOf(byte(cmyk.cyan), byte(cmyk.magenta), byte(cmyk.yellow), byte(cmyk.black)))
        return (alpha shl 24) or ((rgb[0].toInt() and 255) shl 16) or ((rgb[1].toInt() and 255) shl 8) or (rgb[2].toInt() and 255)
    }

    /** The colour as printed through the profile. */
    fun proof(argb: Int): Int = synchronized(this) {
        shown.getOrPut(argb and 0xFFFFFF) {
            val b = inkBytes(argb)
            val rgb = NativeColorManagement.cmykToRgb(profile, intent.code, b)
            ((rgb[0].toInt() and 255) shl 16) or ((rgb[1].toInt() and 255) shl 8) or (rgb[2].toInt() and 255)
        }.also { if (shown.size > CACHE) shown.remove(shown.keys.first()) } or (argb and -0x1000000)
    }

    override fun close() = toInks.close()

    private companion object { const val CACHE = 512 }
}
