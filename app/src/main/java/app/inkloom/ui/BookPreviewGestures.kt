package app.inkloom.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import app.inkloom.document.BookBinding
import app.inkloom.document.BookPageDrag
import kotlin.math.abs

/**
 * The 3D book's touches: one finger from a page's outer edge drags that page over; one finger
 * elsewhere turns the book; two fingers turn and zoom it. Taps are left to the tap detector.
 */
internal suspend fun PointerInputScope.bookGestures(
    binding: BookBinding, target: () -> Int, leafCount: Int,
    orbit: (pan: Offset, zoom: Float) -> Unit,
    drag: (base: Int, direction: Int, progress: Float) -> Unit,
    release: (Int) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    val width = size.width.toFloat()
    val base = target()
    val direction = BookPageDrag.direction(binding, down.position.x, width).takeIf { base + it in 0..leafCount } ?: 0
    val fromRight = down.position.x > width / 2f
    var turning = false
    var moved = false
    var progress = 0f
    while (true) {
        val event = awaitPointerEvent()
        val pressed = event.changes.filter { it.pressed }
        if (pressed.isEmpty()) break
        if (pressed.size >= 2) {
            // A second finger takes over: the page falls back and the fingers move the book.
            if (turning) { turning = false; drag(base, direction, 0f); release(base) }
            moved = true
            orbit(event.calculatePan(), event.calculateZoom())
            event.changes.forEach { it.consume() }
            continue
        }
        val change = pressed.first()
        val travel = change.position - down.position
        if (!moved && travel.getDistance() < viewConfiguration.touchSlop) continue
        if (!moved) turning = direction != 0 && abs(travel.x) > abs(travel.y)
        moved = true
        if (turning) {
            progress = BookPageDrag.progress(travel.x, fromRight, width)
            drag(base, direction, progress)
        } else orbit(change.positionChange(), 1f)
        change.consume()
    }
    if (turning) release(BookPageDrag.landed(base, direction, progress))
}
