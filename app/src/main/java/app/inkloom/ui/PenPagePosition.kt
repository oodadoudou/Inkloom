package app.inkloom.ui

/** Where the pen last was over the page (page fractions), for commands that act at the pen: CSP's Set rotation center of ruler. */
internal object PenPagePosition {
    @Volatile var point: Pair<Float, Float>? = null
        private set

    fun update(x: Float, y: Float, width: Int, height: Int) {
        if (width > 0 && height > 0) point = x / width to y / height
    }
}

/** The canvas's first look at a contact: CSP's Tablet only / Gesture only leave a contact off the canvas, and a pen's position is kept. */
internal object CanvasInputGate {
    /** False when [event]'s contact is left off the canvas (decided when it comes down). */
    fun admits(event: android.view.MotionEvent, width: Int, height: Int): Boolean {
        val pen = (0 until event.pointerCount).firstOrNull {
            val type = event.getToolType(it)
            type == android.view.MotionEvent.TOOL_TYPE_STYLUS || type == android.view.MotionEvent.TOOL_TYPE_ERASER
        }
        if (pen != null) PenPagePosition.update(event.getX(pen), event.getY(pen), width, height)
        if (event.actionMasked != android.view.MotionEvent.ACTION_DOWN) return true
        val fingers = (0 until event.pointerCount).all { event.getToolType(it) == android.view.MotionEvent.TOOL_TYPE_FINGER }
        return !ActiveCanvasPreferences.value.tabletInput.ignores(pen = !fingers)
    }
}
