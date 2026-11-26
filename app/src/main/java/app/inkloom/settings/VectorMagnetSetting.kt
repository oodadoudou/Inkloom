package app.inkloom.settings

/** The vector magnet as the canvas applies it: on or off, its reach from 0 to 1, and whether it pulls whole lines. */
data class VectorMagnetOptions(val enabled: Boolean = false, val strength: Float = .5f, val wholeLine: Boolean = false)

val AppSettings.vectorMagnetOptions: VectorMagnetOptions
    get() = VectorMagnetOptions(vectorMagnet, vectorMagnetStrength.coerceIn(0f, 1f), vectorMagnetWholeLine)
