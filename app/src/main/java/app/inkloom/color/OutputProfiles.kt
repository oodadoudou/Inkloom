package app.inkloom.color

/** The ICC profile a page's exported RGB pixels are in, for files to embed. */
internal object OutputProfiles {
    /** The output profile, or Display P3's; null when the pixels are plain sRGB. */
    fun rgb(settings: PageColorManagement): ByteArray? =
        settings.outputProfile?.let(IccColorPipeline::profile)
            ?: if (settings.outputSpace == RgbOutputSpace.DISPLAY_P3) NativeColorManagement.builtinProfile(2) else null
}
