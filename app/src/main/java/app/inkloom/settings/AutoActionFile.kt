package app.inkloom.settings

import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * CSP's auto action set file (`.laf`), read from the default sets CSP ships: a tree of named values.
 * Each object or array opens with its type name; strings (0x06) and blobs (0x07) carry a length of
 * their length, numbers and switches (0x11, 0x13, 0x14, 0x15) one length byte, and objects (0x49) and
 * arrays (0x48) a 4-byte size. The root object has no type byte or size.
 */
object AutoActionFile {
    sealed interface Value
    data class Bytes(val type: Int, val bytes: ByteArray) : Value {
        override fun equals(other: Any?) = other is Bytes && other.type == type && other.bytes.contentEquals(bytes)
        override fun hashCode() = type * 31 + bytes.contentHashCode()
    }
    data class Text(val text: String) : Value
    data class Node(val typeName: String, val fields: List<Pair<String, Value>> = emptyList(), val items: List<Value>? = null) : Value {
        operator fun get(key: String): Value? = fields.firstOrNull { it.first == key }?.second
    }

    private const val STRING = 0x06
    private const val BLOB = 0x07
    private const val BOOL = 0x11
    private const val INT = 0x13
    private const val ARRAY = 0x48
    private const val OBJECT = 0x49

    /** CSP Paint's application id, as every shipped set carries it. */
    const val APPLICATION_UUID = "742DEA58-ED6B-4402-BC11-20DFC6D08040"
    const val FILE_EXTENSION = "laf"
    const val MAX_FILE_BYTES = 2 * 1024 * 1024

    /** Whether [bytes] start like a `.laf` file. */
    fun looksLike(bytes: ByteArray): Boolean = bytes.size > 12 && bytes[0].toInt() == 1 && bytes[1].toInt() == 1 &&
        String(bytes, 4, 8, Charsets.US_ASCII) == "typename"

    fun decode(bytes: ByteArray): Node = Reader(bytes).node(array = false, end = bytes.size)

    fun encode(root: Node): ByteArray = ByteArrayOutputStream().also { writeNode(it, root) }.toByteArray()

    private class Reader(val d: ByteArray) {
        var p = 0
        fun byte(): Int { require(p < d.size) { "The .laf file ends early." }; return d[p++].toInt() and 0xff }
        fun number(n: Int): Long { require(n in 0..8 && p + n <= d.size) { "The .laf file is damaged." }; var v = 0L; repeat(n) { v = (v shl 8) or byte().toLong() }; return v }
        fun counted(): Int = number(byte()).toInt().also { require(it >= 0 && p + 0 <= d.size) { "The .laf file is damaged." } }
        fun raw(n: Int): ByteArray { require(n >= 0 && p + n <= d.size) { "The .laf file is damaged." }; return d.copyOfRange(p, p + n).also { p += n } }
        fun name(): String = String(raw(counted()), Charsets.UTF_8)

        fun node(array: Boolean, end: Int): Node {
            val header = counted()
            var typeName = ""
            val extra = mutableListOf<Pair<String, Value>>()
            repeat(header) { val key = name(); val value = value(); if (key == "typename" && value is Text) typeName = value.text else extra += key to value }
            val count = counted()
            return if (array) Node(typeName, extra, List(count) { value() })
            else Node(typeName, extra + List(count) { name() to value() })
        }

        fun value(): Value = when (val type = byte()) {
            STRING -> Text(String(raw(counted()), Charsets.UTF_8))
            BLOB -> Bytes(type, raw(counted()))
            ARRAY, OBJECT -> {
                val size = number(4).toInt()
                val end = p + size
                require(size >= 0 && end <= d.size) { "The .laf file is damaged." }
                node(type == ARRAY, end).also { require(p == end) { "The .laf file is damaged." } }
            }
            else -> Bytes(type, raw(byte()))
        }
    }

    private fun lengthOf(n: Int): ByteArray = when {
        n == 0 -> byteArrayOf(0)
        n < 0x100 -> byteArrayOf(1, n.toByte())
        n < 0x10000 -> byteArrayOf(2, (n shr 8).toByte(), n.toByte())
        else -> byteArrayOf(4, (n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
    }

    private fun writeName(out: ByteArrayOutputStream, name: String) = name.toByteArray(Charsets.UTF_8).let { out.write(lengthOf(it.size)); out.write(it) }

    private fun writeNode(out: ByteArrayOutputStream, node: Node) {
        out.write(lengthOf(1)); writeName(out, "typename"); writeValue(out, Text(node.typeName))
        if (node.items != null) {
            out.write(lengthOf(node.items.size)); node.items.forEach { writeValue(out, it) }
        } else {
            out.write(lengthOf(node.fields.size)); node.fields.forEach { (key, value) -> writeName(out, key); writeValue(out, value) }
        }
    }

    private fun writeValue(out: ByteArrayOutputStream, value: Value) {
        when (value) {
            is Text -> { out.write(STRING); writeName(out, value.text) }
            is Bytes -> { out.write(value.type); if (value.type == BLOB) out.write(lengthOf(value.bytes.size)) else out.write(value.bytes.size); out.write(value.bytes) }
            is Node -> {
                val body = ByteArrayOutputStream().also { writeNode(it, value) }.toByteArray()
                out.write(if (value.items != null) ARRAY else OBJECT)
                out.write(byteArrayOf((body.size shr 24).toByte(), (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()))
                out.write(body)
            }
        }
    }

    private fun flag(on: Boolean) = Bytes(BOOL, byteArrayOf(if (on) 1 else 0))
    private fun Value?.on(): Boolean = (this as? Bytes)?.bytes?.any { it.toInt() != 0 } == true

    /** CSP's action kinds read in the shipped sets, and the Inkloom commands that do the same. */
    val KINDS: Map<String, String> = mapOf(
        "layeractionrasternew" to ShortcutAction.NEW_LAYER.name,
        "layeractionrasterdetailnew" to ShortcutAction.NEW_LAYER.name,
        "layeractioncopy" to CommandCatalog.DUPLICATE_LAYER,
        "layeractionchangebelowclip" to CommandCatalog.CLIP_LAYER,
        "layeractionselectlowerlayer" to ShortcutAction.SELECT_LAYER_BELOW.name,
        "layeractionselectupperlayer" to ShortcutAction.SELECT_LAYER_ABOVE.name,
        "layeractionmergelowerlayer" to ShortcutAction.MERGE_LAYER_DOWN.name,
        "layeractiondelete" to CommandCatalog.DELETE_LAYER,
        "layeractionchangedraftlayer" to CommandCatalog.DRAFT_LAYER,
        "layeractionsetuselayercolor" to CommandCatalog.LAYER_COLOR,
        "layeractionfoldernewandinsert" to CommandCatalog.GROUP_LAYERS,
        "selectactiondeselect" to ShortcutAction.DESELECT.name,
        "selectactionexpand" to CommandCatalog.EXPAND_SELECTION,
        "selectactionreduce" to CommandCatalog.SHRINK_SELECTION,
        "editactionpaint" to CommandCatalog.FILL_SELECTION,
        "editactioncut" to ShortcutAction.CUT_SELECTION.name,
        "editactionpaste" to ShortcutAction.PASTE_SELECTION.name,
    )
    private val COMMANDS: Map<String, String> = KINDS.entries.groupBy({ it.value }, { it.key }).mapValues { it.value.first() }

    /** A step Inkloom has no command for keeps CSP's kind, so it plays as nothing and goes back out unchanged. */
    const val FOREIGN_PREFIX = "ext:"
    /** A step's CSP parameters, kept in its recorded settings so they go back out unchanged. */
    private const val PARAMETERS_PREFIX = "laf:"

    /** The set [root] holds as Inkloom auto actions, with the set's name. */
    fun actions(root: Node, newId: () -> String = { UUID.randomUUID().toString() }): Pair<String, List<AutoAction>> {
        require(root.typeName == "typeActionSet") { "Not an auto action set file." }
        val name = (root["actionSetName"] as? Text)?.text.orEmpty()
        val list = (root["actionArray"] as? Node)?.items.orEmpty().filterIsInstance<Node>().map { action ->
            val items = (action["actionItemArray"] as? Node)?.items.orEmpty().filterIsInstance<Node>()
            val steps = items.map { item -> (item["actionItemKind"] as? Text)?.text.orEmpty().let { kind -> KINDS[kind] ?: FOREIGN_PREFIX + kind } }
            AutoAction(newId(), (action["actionName"] as? Text)?.text.orEmpty().take(AutoActions.MAX_NAME_LENGTH), steps,
                skipped = items.indices.filter { !items[it]["actionItemEnable"].on() }.toSet(),
                settings = items.withIndex().mapNotNull { (i, item) -> (item["actionItemParameter"] as? Node)?.let { i to PARAMETERS_PREFIX + hex(encode(it)) } }.toMap(),
                asking = items.indices.filter { items[it]["actionItemShowSettings"].on() }.toSet())
        }
        require(list.isNotEmpty()) { "The auto action set is empty." }
        return name to list
    }

    /** [actions] as CSP's set file named [name]. */
    fun of(name: String, actions: List<AutoAction>, newUuid: () -> String = { UUID.randomUUID().toString() }): Node = Node("typeActionSet", listOf(
        "applicationUuid" to Text(APPLICATION_UUID),
        "actionArray" to Node("", items = actions.map { action ->
            Node("typeAction", listOf(
                "actionOpenArray" to flag(false),
                "actionName" to Text(action.name),
                "actionItemArray" to Node("", items = action.steps.mapIndexed { i, step ->
                    val parameters = action.settings[i]?.takeIf { it.startsWith(PARAMETERS_PREFIX) }?.let { runCatching { decode(unhex(it.removePrefix(PARAMETERS_PREFIX))) }.getOrNull() }
                    Node("typeActionItem", listOf(
                        "actionItemOpenParameter" to flag(false),
                        "actionItemShowSettings" to flag(i in action.asking),
                        "actionItemEnable" to flag(i !in action.skipped),
                        "actionItemParameter" to (parameters ?: Node("")),
                        "actionItemKind" to Text(if (step.startsWith(FOREIGN_PREFIX)) step.removePrefix(FOREIGN_PREFIX) else COMMANDS[step] ?: step)))
                }),
                "actionUuid" to Text(newUuid())))
        }),
        "actionSetName" to Text(name)))

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun unhex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
