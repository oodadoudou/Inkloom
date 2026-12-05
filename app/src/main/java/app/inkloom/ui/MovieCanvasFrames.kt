package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.inkloom.document.AnimationClock
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.MediaTracks
import app.inkloom.document.MovieFrames
import app.inkloom.document.PageElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [page] as the canvas shows it at timeline [frame]: each movie layer's picture is its frame there,
 * hidden outside its clip. Frames already decoded show at once; others are decoded off the main
 * thread while the frame shown before stays up. Pages without movies come back unchanged.
 */
@Composable
internal fun rememberMovieFramePage(page: InkPage, frame: Int, assets: DocumentAssetService): InkPage {
    if (MediaTracks.movies(page).isEmpty()) return page
    val times = remember(page.elements, page.layers, frame) { MediaTracks.movieTimes(page, frame, AnimationClock.frameRate(page, AnimationClock.WHOLE_PAGE)) }
    var decoded by remember { mutableStateOf<Triple<InkPage, Map<String, Long>, InkPage>?>(null) }
    val shownBefore = decoded?.third?.elements?.filterIsInstance<PageElement.Image>()?.associate { it.id to it.assetPath }.orEmpty()
    val directory = assets.mediaCacheDirectory
    val quick = remember(page, times, shownBefore) {
        MovieFrames.staged(page, times) { movie, ms ->
            MovieFrames.cachedFrame(directory, movie.assetPath, ms)
        }.let { staged ->
            // Uncached frames keep the picture shown before until theirs is decoded.
            staged.copy(elements = staged.elements.map { element ->
                if (element is PageElement.Image && element.movie != null && element.assetPath == page.elements.firstOrNull { it.id == element.id }?.let { (it as PageElement.Image).assetPath })
                    shownBefore[element.id]?.let { element.copy(assetPath = it) } ?: element
                else element
            })
        }
    }
    LaunchedEffect(page, times) {
        val full = withContext(Dispatchers.IO) { MovieFrames.staged(page, times) { movie, ms -> MovieFrames.frameFile(directory, movie.assetPath, ms) } }
        decoded = Triple(page, times, full)
    }
    return decoded?.takeIf { it.first === page && it.second == times }?.third ?: quick
}
