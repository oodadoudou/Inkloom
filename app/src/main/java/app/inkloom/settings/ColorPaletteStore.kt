package app.inkloom.settings

object ColorPaletteCodec {
    private const val PALETTE_LIMIT = 32

    fun encode(colors: List<Int>, limit: Int = PALETTE_LIMIT): String = colors.distinct().take(limit).joinToString(",") { it.toUInt().toString(16).padStart(8, '0') }
    fun decode(value: String?, limit: Int = PALETTE_LIMIT): List<Int> = value.orEmpty().split(',').mapNotNull { token -> token.trim().takeIf { it.length == 8 }?.toUIntOrNull(16)?.toInt() }.distinct().take(limit)
}
