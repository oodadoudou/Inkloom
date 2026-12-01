package app.inkloom.color

/** The ICC profile a page's exported RGB pixels are in, for files to embed. */
internal object OutputProfiles {
    /** [settings] with Preferences' RGB profile as the output profile where the page sets none (CSP's Color conversion). */
    fun withDefaults(settings: PageColorManagement): PageColorManagement =
        if (settings.outputProfile == null && settings.outputSpace == RgbOutputSpace.SRGB)
            ColorDefaults.rgbProfile?.let { settings.copy(outputProfile = it) } ?: settings
        else settings

    /** The output profile, or Display P3's; null when the pixels are plain sRGB. */
    fun rgb(settings: PageColorManagement): ByteArray? =
        settings.outputProfile?.let(IccColorPipeline::profile)
            ?: if (settings.outputSpace == RgbOutputSpace.DISPLAY_P3) NativeColorManagement.builtinProfile(2) else null
}
