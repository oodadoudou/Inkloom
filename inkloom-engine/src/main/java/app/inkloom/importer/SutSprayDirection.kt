package app.inkloom.importer

/** CSP's Spray > Direction of particle, as `BrushRotationEffectorInSpray` stores it (Random is its own bit). */
enum class SutSprayDirection {
    NONE, LINE, WHOLE_SPRAY, TOWARD_CENTER;

    companion object {
        fun decode(flags: Int): SutSprayDirection = when {
            flags and 0x200 != 0 -> TOWARD_CENTER
            flags and 0x100 != 0 -> WHOLE_SPRAY
            flags and 0x0F == 3 -> LINE
            else -> NONE
        }
    }
}
