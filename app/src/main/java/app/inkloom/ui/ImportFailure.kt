package app.inkloom.ui

import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** What the import and export dialogs say about a failure: every failure says something, so a dialog always shows. */
internal object ImportFailure {
    /** [error] in the reader's language when the importer gave both wordings, else its own message, else that the file could not be opened. */
    fun opening(error: Throwable, language: UiLanguage): String =
        known(error, language) ?: language.text("This file could not be opened.", "无法打开此文件。")

    /** [error]'s message for a file being written, else that it could not be saved. */
    fun saving(error: Throwable, language: UiLanguage): String =
        known(error, language) ?: language.text("The file could not be saved.", "无法保存此文件。")

    /** Why a brush did not come in, from its import record's [reasons]. */
    fun brush(reasons: Set<String>, language: UiLanguage): String =
        if (reasons.any { EMPTY_STROKE in it }) language.text("its settings leave no paint on the page", "按它的设置画不出颜色")
        else reasons.joinToString()

    private const val EMPTY_STROKE = "EMPTY_"

    private fun known(error: Throwable, language: UiLanguage): String? =
        generateSequence(error) { it.cause }.take(4).filterIsInstance<app.inkloom.document.clip.ClipImportException>().firstOrNull()
            ?.let { language.text(it.english, it.chinese) } ?: error.message?.takeIf(String::isNotBlank)
}
