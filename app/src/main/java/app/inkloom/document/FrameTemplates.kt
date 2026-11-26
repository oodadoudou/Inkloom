package app.inkloom.document

import java.util.UUID

/**
 * Frame-only templates (CSP's frame border materials): a frame folder's frames, kept as page
 * fractions, placed on any page as a new frame folder scaled to that page.
 */
object FrameTemplates {
    /** A material holding the frames of the frame folder [folder] on a page [pageWidth] wide. */
    fun register(name: String, folder: InkLayer, pageWidth: Float): Material {
        val border = requireNotNull(folder.frame) { "Choose a frame border folder" }
        return Material(name = name, kind = MaterialKind.FRAMES, frames = border, framesPageWidth = pageWidth)
    }

    /** The template's frames for a page [pageWidth] wide: new frame IDs, the line width scaled with the page. */
    fun placed(material: Material, pageWidth: Float, nextId: () -> String = { UUID.randomUUID().toString() }): FrameBorder {
        val border = requireNotNull(material.frames) { "This material has no frames" }
        val scale = if (material.framesPageWidth > 0f && pageWidth > 0f) pageWidth / material.framesPageWidth else 1f
        return border.copy(frames = border.frames.map { it.copy(id = nextId()) }, lineWidth = (border.lineWidth * scale).coerceIn(.1f, 200f))
    }
}
