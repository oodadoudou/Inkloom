package app.inkloom.settings

import app.inkloom.document.AlignOperation
import app.inkloom.document.AlignReference

/** CSP's Edit > Align/Distribute, in its order: the operations, Align to, and the two switches. */
object AlignCommandCatalog {
    private const val PREFIX = "edit.align."
    const val TEXT_BOUNDS = "${PREFIX}textBounds"
    const val VECTOR_CENTER = "${PREFIX}vectorCenter"

    private fun operationId(operation: AlignOperation) = PREFIX + operation.name.lowercase()
    private fun referenceId(reference: AlignReference) = "${PREFIX}to.${reference.name.lowercase()}"

    private val operationNames: List<Triple<AlignOperation, String, String>> = listOf(
        Triple(AlignOperation.ALIGN_TOP, "Align top", "上对齐"),
        Triple(AlignOperation.ALIGN_CENTER_Y, "Align vertical centre", "垂直居中对齐"),
        Triple(AlignOperation.ALIGN_BOTTOM, "Align bottom", "下对齐"),
        Triple(AlignOperation.ALIGN_LEFT, "Align left", "左对齐"),
        Triple(AlignOperation.ALIGN_CENTER_X, "Align horizontal centre", "水平居中对齐"),
        Triple(AlignOperation.ALIGN_RIGHT, "Align right", "右对齐"),
        Triple(AlignOperation.DISTRIBUTE_TOP, "Distribute top", "上均分"),
        Triple(AlignOperation.DISTRIBUTE_CENTER_Y, "Distribute vertical centres", "垂直中心均分"),
        Triple(AlignOperation.DISTRIBUTE_BOTTOM, "Distribute bottom", "下均分"),
        Triple(AlignOperation.DISTRIBUTE_LEFT, "Distribute left", "左均分"),
        Triple(AlignOperation.DISTRIBUTE_CENTER_X, "Distribute horizontal centres", "水平中心均分"),
        Triple(AlignOperation.DISTRIBUTE_RIGHT, "Distribute right", "右均分"),
        Triple(AlignOperation.SPACE_Y, "Distribute vertical spacing", "垂直间距均分"),
        Triple(AlignOperation.SPACE_X, "Distribute horizontal spacing", "水平间距均分"),
    )

    private val referenceNames: Map<AlignReference, Pair<String, String>> = mapOf(
        AlignReference.TARGETS to ("Alignment target" to "对齐对象"),
        AlignReference.CANVAS to ("Canvas" to "画布"),
        AlignReference.SELECTION to ("Selection area" to "选择范围"),
        AlignReference.GUIDE to ("Guide" to "参考线"),
        AlignReference.AUTO to ("Auto" to "自动"),
    )

    private val operations: Map<String, AlignOperation> = operationNames.associate { operationId(it.first) to it.first }
    private val references: Map<String, AlignReference> = AlignReference.entries.associateBy(::referenceId)

    fun operation(id: String): AlignOperation? = operations[id]
    fun reference(id: String): AlignReference? = references[id]

    val commands: List<CommandSpec> = buildList {
        val e = ShortcutCategory.EDITING
        operationNames.forEach { (operation, en, zh) -> add(CommandSpec(operationId(operation), e, en, zh)) }
        AlignReference.entries.forEach { reference ->
            val (en, zh) = referenceNames.getValue(reference)
            add(CommandSpec(referenceId(reference), e, "Align to: $en", "对齐基准：$zh"))
        }
        add(CommandSpec(TEXT_BOUNDS, e, "Align to text drawing bounds", "对齐到文字描绘范围"))
        add(CommandSpec(VECTOR_CENTER, e, "Align to vector centre line", "对齐到矢量中心线"))
    }
}
