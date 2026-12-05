package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.settings.AnimationMenuCatalog
import app.inkloom.settings.AnimationMenuPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationMenuWithoutFolderTest {
    @Test fun playbackSettingsChangeOnAPageWithOnlyAudioAndMovies() {
        var menu = AnimationMenuPreferences()
        var page = InkPage()
        val commands = AnimationCommands({ page }, folderId = { null }, edit = { change -> change(page)?.let { page = it; true } ?: false },
            openTimeline = {}, play = AnimationPlayState(), menu = AnimationMenuAccess({ menu }, { menu = it }))
        assertTrue(commands.run(AnimationMenuCatalog.PLAY_ALL_FRAMES))
        assertTrue(menu.playAllFrames)
        val enabled = page.transport.timelineEnabled
        assertTrue(commands.run(AnimationMenuCatalog.ENABLE_TIMELINE))
        assertTrue(page.transport.timelineEnabled != enabled)
        // Clip edits still need an animation folder.
        assertFalse(commands.run(AnimationMenuCatalog.SPLIT_CLIP))
    }
}
