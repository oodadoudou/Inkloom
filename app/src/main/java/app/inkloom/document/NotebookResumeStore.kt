package app.inkloom.document

import android.content.Context

/** Per-notebook reading position. Page ids survive reorder and degrade safely after deletion. */
class NotebookResumeStore(context: Context) {
    private val preferences=context.getSharedPreferences("inkloom_notebook_resume",Context.MODE_PRIVATE)

    // Opening a notebook need not modify it or change its reading position.
    fun opened(document: InkDocument) {
        if (document.kind.isPicture) return
        val ids = recentIds()
        if (ids.firstOrNull() != document.id) {
            preferences.edit().putString("recent-notebooks", (listOf(document.id) + (ids - document.id))
                .take(32).joinToString(",")).apply()
        }
    }

    private fun recentIds() = preferences.getString("recent-notebooks", null)?.split(',').orEmpty()

    fun latest(documents: List<InkDocument>): InkDocument? {
        val notes = documents.filter { !it.kind.isPicture && it.trashedAt == null && it.archivedAt == null && it.pages.isNotEmpty() }
        return recentIds().firstNotNullOfOrNull { id -> notes.find { it.id == id } } ?: notes.maxByOrNull { it.updatedAt }
    }

    fun restore(document: InkDocument): String? = preferences.getString(document.id,null)
        ?.takeIf { saved -> document.pages.any { it.id==saved } }

    fun remember(documentId: String, pageId: String) {
        // Called after every pen-up; skip the preferences file write when the page did not change.
        if (preferences.getString(documentId,null)==pageId) return
        preferences.edit().putString(documentId,pageId).apply()
    }

    fun forget(documentId: String) { preferences.edit().remove(documentId).apply() }
}
