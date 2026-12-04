package app.inkloom.color

/**
 * CSP's Preferences > Color conversion: the RGB and CMYK profiles used where a canvas sets none
 * (CMYK export, opening CMYK files without a profile, embedding on export) and the rendering intent.
 * The editor sets these from AppSettings; paths are imported ICC assets.
 */
internal object ColorDefaults {
    @Volatile var rgbProfile: String? = null
    @Volatile var cmykProfile: String? = null
    @Volatile var intent: ColorRenderingIntent = ColorRenderingIntent.RELATIVE
    /** Default profile when saving: Preferences' RGB profile (true, CSP's default) or the document's own (false). */
    @Volatile var savesWithPreferencesProfile: Boolean = true

    fun rgbBytes(): ByteArray? = rgbProfile?.let { runCatching { IccColorPipeline.profile(it) }.getOrNull() }
    fun cmykBytes(): ByteArray? = cmykProfile?.let { runCatching { IccColorPipeline.profile(it) }.getOrNull() }

    /** RGB pixels for CMYK [inks] through [profile], or the default CMYK profile; null when there is neither. */
    fun cmykToRgb(inks: ByteArray, profile: ByteArray?): ByteArray? {
        val source = profile?.takeIf { runCatching { NativeColorManagement.profileKind(it) == 2 }.getOrDefault(false) } ?: cmykBytes() ?: return null
        return NativeColorManagement.cmykToRgb(source, intent.code, inks)
    }
}
