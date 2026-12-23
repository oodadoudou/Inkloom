package app.inkloom.document

import android.content.Context

/** The unreadable notebooks the library no longer mentions; one that turns unreadable later is still announced. */
class UnreadableNoticeStore(context: Context) {
    private val preferences = context.getSharedPreferences("inkloom_unreadable_notice", Context.MODE_PRIVATE)

    fun shouldAnnounce(unreadable: Set<String>): Boolean =
        unreadable.isNotEmpty() && !preferences.getStringSet("muted", null).orEmpty().containsAll(unreadable)

    fun mute(unreadable: Set<String>) { preferences.edit().putStringSet("muted", unreadable).apply() }
}
