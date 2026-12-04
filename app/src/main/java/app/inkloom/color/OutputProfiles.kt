package app.inkloom.color

/** The ICC profile a page's exported RGB pixels are in, for files to embed. */
internal object OutputProfiles {
    /** [settings] as saved and exported, by Preferences > Color conversion > Default profile when saving. */
    fun withDefaults(settings: PageColorManagement): PageColorManagement =
        forSaving(settings, ColorDefaults.rgbProfile, ColorDefaults.savesWithPreferencesProfile)

    /**
     * A canvas with its own output profile (or Display P3) keeps it; one with none takes [preferencesRgb] when
     * [usePreferences] (CSP's "Preferences' RGB profile"), or stays plain sRGB ("Document's profile").
     */
    fun forSaving(settings: PageColorManagement, preferencesRgb: String?, usePreferences: Boolean): PageColorManagement =
        if (usePreferences && settings.outputProfile == null && settings.outputSpace == RgbOutputSpace.SRGB)
            preferencesRgb?.let { settings.copy(outputProfile = it) } ?: settings
        else settings

    /** The output profile, or Display P3's; null when the pixels are plain sRGB. */
    fun rgb(settings: PageColorManagement): ByteArray? =
        settings.outputProfile?.let(IccColorPipeline::profile)
            ?: if (settings.outputSpace == RgbOutputSpace.DISPLAY_P3) NativeColorManagement.builtinProfile(2) else null
}
