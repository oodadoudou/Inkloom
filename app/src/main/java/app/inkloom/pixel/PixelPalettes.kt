package app.inkloom.pixel

/** A named palette and who made it. */
data class NamedPalette(val name: String, val author: String, val colors: List<Int>)

/** Pixel-art palettes (well-known ones published on Lospec) and the plain-text palette formats, ported from 像素. */
object PixelPalettes {
    val BUILT_IN: List<NamedPalette> = listOf(
        hex("PICO-8", "Lexaloffle Games",
            "000000 1d2b53 7e2553 008751 ab5236 5f574f c2c3c7 fff1e8 ff004d ffa300 ffec27 00e436 29adff 83769c ff77a8 ffccaa"),
        hex("Sweetie 16", "GrafxKid",
            "1a1c2c 5d275d b13e53 ef7d57 ffcd75 a7f070 38b764 257179 29366f 3b5dc9 41a6f6 73eff7 f4f4f4 94b0c2 566c86 333c57"),
        hex("Endesga 32", "ENDESGA",
            "be4a2f d77643 ead4aa e4a672 b86f50 733e39 3e2731 a22633 e43b44 f77622 feae34 fee761 63c74d 3e8948 265c42 193c3e " +
                "124e89 0099db 2ce8f5 ffffff c0cbdc 8b9bb4 5a6988 3a4466 262b44 181425 ff0044 68386c b55088 f6757a e8b796 c28569"),
        hex("Resurrect 64", "Kerrie Lake",
            "2e222f 3e3546 625565 966c6c ab947a 694f62 7f708a 9babb2 c7dcd0 ffffff 6e2727 b33831 ea4f36 f57d4a ae2334 e83b3b " +
                "fb6b1d f79617 f9c22b 7a3045 9e4539 cd683d e6904e fbb954 4c3e24 676633 a2a947 d5e04b fbff86 165a4c 239063 1ebc73 " +
                "91db69 cddf6c 313638 374e4a 547e64 92a984 b2ba90 0b5e65 0b8a8f 0eaf9b 30e1b9 8ff8e2 323353 484a77 4d65b4 4d9be6 " +
                "8fd3ff 45293f 6b3e75 905ea9 a884f3 eaaded 753c54 a24b6f cf657f ed8099 831c5d c32454 f04f78 f68181 fca790 fdcbb0"),
        hex("SLSO8", "Luis Miguel Maldonado", "0d2b45 203c56 544e68 8d697a d08159 ffaa5e ffd4a3 ffecd6"),
        hex("Nyx8", "Javier Guerrero", "08141e 0f2a3f 20394f f6d6bd c3a38a 997577 816271 4e495f"),
        hex("Kirokaze Gameboy", "Kirokaze", "332c50 46878f 94e344 e2f3e4"),
    )

    private fun hex(name: String, author: String, values: String) =
        NamedPalette(name, author, values.split(' ').filter { it.isNotBlank() }.map { (0xFF000000 or it.toLong(16)).toInt() })

    /**
     * Colours from a palette file: GIMP .gpl ("R G B name"), JASC .pal, Paint.NET .txt (AARRGGBB)
     * or a plain list of hex colours (.hex). Returns an empty list when nothing is recognised.
     */
    fun parse(text: String): List<Int> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val colors = ArrayList<Int>()
        val isGpl = lines.first().startsWith("GIMP Palette")
        val isJasc = lines.first().startsWith("JASC-PAL")
        lines.forEachIndexed { index, line ->
            val hexLike = Regex("^#?([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$").matches(line)
            if ((line.startsWith("#") && !hexLike) || line.startsWith(";")) return@forEachIndexed
            if (isJasc && index < 3) return@forEachIndexed
            val rgb = Regex("^(\\d{1,3})\\s+(\\d{1,3})\\s+(\\d{1,3})(\\s.*)?$").find(line)
            if ((isGpl || isJasc) && rgb != null) {
                val (r, g, b) = rgb.destructured
                if (listOf(r, g, b).all { it.toInt() <= 255 }) colors += argb(r.toInt(), g.toInt(), b.toInt())
                return@forEachIndexed
            }
            val hex = line.removePrefix("#").removePrefix("0x")
            when {
                Regex("^[0-9a-fA-F]{6}$").matches(hex) -> colors += (0xFF000000 or hex.toLong(16)).toInt()
                Regex("^[0-9a-fA-F]{8}$").matches(hex) -> colors += (hex.toLong(16) or 0xFF000000).toInt()
            }
        }
        return colors.distinct().take(MAX_COLORS)
    }

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    const val MAX_COLORS = 256
}
