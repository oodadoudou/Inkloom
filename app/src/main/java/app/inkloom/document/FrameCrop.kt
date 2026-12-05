package app.inkloom.document

/**
 * Frames are kept in whole-page fractions; the canvas and the frame tools work in the visible
 * (cropped) page. These map frames and single fractions between the two.
 */
object FrameCrop {
    fun projectX(x: Float, crop: PageCrop): Float = PageCropTransform.normalized(crop).let { c -> (x - c.left) / (c.right - c.left) }
    fun projectY(y: Float, crop: PageCrop): Float = PageCropTransform.normalized(crop).let { c -> (y - c.top) / (c.bottom - c.top) }
    fun unprojectX(x: Float, crop: PageCrop): Float = PageCropTransform.normalized(crop).let { c -> c.left + x * (c.right - c.left) }
    fun unprojectY(y: Float, crop: PageCrop): Float = PageCropTransform.normalized(crop).let { c -> c.top + y * (c.bottom - c.top) }

    fun project(frames: List<ComicFrame>, crop: PageCrop): List<ComicFrame> = mapped(frames, crop, ::projectX, ::projectY)

    fun unproject(frames: List<ComicFrame>, crop: PageCrop): List<ComicFrame> = mapped(frames, crop, ::unprojectX, ::unprojectY)

    private fun mapped(frames: List<ComicFrame>, crop: PageCrop, mx: (Float, PageCrop) -> Float, my: (Float, PageCrop) -> Float): List<ComicFrame> {
        if (PageCropTransform.normalized(crop) == PageCrop()) return frames
        return frames.map { f -> f.copy(points = f.points.mapIndexed { i, v -> if (i % 2 == 0) mx(v, crop) else my(v, crop) }) }
    }
}
