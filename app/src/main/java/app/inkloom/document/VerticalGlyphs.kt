package app.inkloom.document

/** How a character stands in a vertical column (after UAX #50, as CSP sets Japanese text). */
enum class VerticalForm {
    /** Ideographs and kana stand upright. */
    UPRIGHT,
    /** Latin text, brackets, dashes and the long vowel mark turn 90° clockwise. */
    SIDEWAYS,
    /** 、。，． move from the lower left to the upper right of their cell. */
    CORNER,
    /** Small kana move a little up and right. */
    SMALL,
}

/** Character classes for vertical writing and Japanese line breaking (kinsoku). */
object VerticalGlyphs {
    private val sideways: Set<Int> = (
        "（）「」『』【】〔〕〈〉《》［］｛｝〖〗〘〙〚〛｟｠()[]{}<>＜＞" +
            "ー～〜…‥—―‐–−＝＿｜：；“”‘’"
        ).codePoints().toArray().toSet()
    private val corner: Set<Int> = "、。，．､｡".codePoints().toArray().toSet()
    private val small: Set<Int> = "ぁぃぅぇぉっゃゅょゎゕゖァィゥェォッャュョヮヵヶㇰㇱㇲㇳㇴㇵㇶㇷㇸㇹㇺㇻㇼㇽㇾㇿ".codePoints().toArray().toSet()

    /** Characters that may not begin a line. */
    val noLineStart: Set<Int> = (
        "、。，．,.)]}）」』】〕〉》］｝〗〙〛!?！？‼⁇⁈⁉ー～〜…‥・:;：；ゝゞヽヾ々" +
            "ぁぃぅぇぉっゃゅょゎゕゖァィゥェォッャュョヮヵヶ%％'\"’”"
        ).codePoints().toArray().toSet()

    /** Characters that may not end a line. */
    val noLineEnd: Set<Int> = "([{（「『【〔〈《［｛〖〘〚‘“".codePoints().toArray().toSet()

    fun form(codePoint: Int): VerticalForm = when (codePoint) {
        in corner -> VerticalForm.CORNER
        in small -> VerticalForm.SMALL
        in sideways -> VerticalForm.SIDEWAYS
        else -> if (codePoint < 0x1100) VerticalForm.SIDEWAYS else VerticalForm.UPRIGHT
    }

    /** Ideographic text: lines may break between any two of these characters. */
    fun isIdeographic(codePoint: Int): Boolean = codePoint >= 0x2E80 || codePoint in 0x1100..0x11FF

    /** Short ASCII runs set across the column in one cell (tate-chu-yoko): "12", "!?". */
    fun isAcross(run: String): Boolean = run.length in 1..2 &&
        (run.all { it in '0'..'9' } || run.all { it == '!' || it == '?' })
}
