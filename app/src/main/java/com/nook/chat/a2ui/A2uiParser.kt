package com.nook.chat.a2ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Lenient A2UI parser.
 *
 * Accepts what small models actually produce:
 * - v0.9 messages (`updateComponents`, `createSurface`, `updateDataModel`) with
 *   flat components: `{"id":"t","component":"Text","text":"Hi"}`
 * - v0.8 messages (`surfaceUpdate`, `beginRendering`, `dataModelUpdate`) with
 *   wrapped components: `{"id":"t","component":{"Text":{"text":{"literalString":"Hi"}}}}`
 * - a single message, a JSON array of messages, or one message per line (JSONL)
 *
 * Returns null when nothing renderable is found, so callers can fall back to text.
 */
object A2uiParser {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }
    private const val MAX_DEPTH = 16
    private const val MAX_NODES = 200

    private data class Raw(val type: String, val props: JsonObject)

    fun parse(payload: String): A2uiSurface? {
        val messages = decodeMessages(payload.trim()).ifEmpty { return null }
        val components = LinkedHashMap<String, Raw>()
        var surfaceId = "main"
        var rootHint: String? = null
        val dataModel = mutableMapOf<String, JsonElement>()

        for (message in messages) {
            val obj = message as? JsonObject ?: continue
            (obj["createSurface"] as? JsonObject)?.str("surfaceId")?.let { surfaceId = it }
            (obj["beginRendering"] as? JsonObject)?.let { begin ->
                begin.str("surfaceId")?.let { surfaceId = it }
                begin.str("root")?.let { rootHint = it }
            }
            val update = (obj["updateComponents"] ?: obj["surfaceUpdate"]) as? JsonObject
                ?: obj.takeIf { it["components"] is JsonArray }
            update?.let { u ->
                u.str("surfaceId")?.let { surfaceId = it }
                (u["components"] as? JsonArray)?.forEach { el -> readComponent(el)?.let { (id, raw) -> components[id] = raw } }
            }
            (obj["updateDataModel"] as? JsonObject)?.let { readDataModelV09(it, dataModel) }
            (obj["dataModelUpdate"] as? JsonObject)?.let { readDataModelV08(it, dataModel) }
        }
        if (components.isEmpty()) return null

        val referenced = components.values.flatMap { childIds(it.props) }.toSet()
        val rootId = rootHint?.takeIf { it in components }
            ?: "root".takeIf { it in components }
            ?: components.keys.firstOrNull { it !in referenced }
            ?: return null

        val builder = TreeBuilder(components, dataModel)
        val root = builder.build(rootId, depth = 0, ancestors = emptySet()) ?: return null
        return A2uiSurface(surfaceId, root)
    }

    private fun decodeMessages(text: String): List<JsonElement> {
        runCatching { json.parseToJsonElement(text) }.getOrNull()?.let { el ->
            return if (el is JsonArray) el.toList() else listOf(el)
        }
        // Several messages back to back (JSONL or pretty-printed), possibly with stray text.
        return JsonScanner.allObjects(text).mapNotNull { runCatching { json.parseToJsonElement(it) }.getOrNull() }
    }

    private fun readComponent(element: JsonElement): Pair<String, Raw>? {
        val obj = element as? JsonObject ?: return null
        val id = obj.str("id") ?: return null
        return when (val component = obj["component"]) {
            is JsonPrimitive -> component.contentOrNull?.let { id to Raw(it, obj) }          // v0.9
            is JsonObject -> component.entries.firstOrNull()?.let { (type, props) ->          // v0.8
                id to Raw(type, props as? JsonObject ?: JsonObject(emptyMap()))
            }
            else -> null
        }
    }

    private fun readDataModelV09(obj: JsonObject, model: MutableMap<String, JsonElement>) {
        val path = obj.str("path") ?: "/"
        val value = obj["value"] ?: obj["contents"] ?: return
        flatten(path, value, model)
    }

    private fun readDataModelV08(obj: JsonObject, model: MutableMap<String, JsonElement>) {
        val base = obj.str("path") ?: "/"
        (obj["contents"] as? JsonArray)?.forEach { entry ->
            val e = entry as? JsonObject ?: return@forEach
            val key = e.str("key") ?: return@forEach
            val value = e["valueString"] ?: e["valueNumber"] ?: e["valueBoolean"] ?: return@forEach
            model[joinPath(base, key)] = value
        }
    }

    private fun flatten(path: String, value: JsonElement, model: MutableMap<String, JsonElement>) {
        model[normalizePath(path)] = value
        if (value is JsonObject) value.forEach { (k, v) -> flatten(joinPath(path, k), v, model) }
    }

    private fun joinPath(base: String, key: String) = normalizePath("${base.trimEnd('/')}/$key")
    private fun normalizePath(path: String) = "/" + path.trim('/')

    /** Every component id referenced by [props] (single child and child list). */
    internal fun childIds(props: JsonObject): List<String> =
        listOfNotNull(props.str("child")) + childListIds(props)

    /** Ids in `children`: a plain array (v0.9) or `{"explicitList": [...]}` (v0.8). */
    internal fun childListIds(props: JsonObject): List<String> {
        val ids = mutableListOf<String>()
        when (val children = props["children"]) {
            is JsonArray -> children.mapNotNullTo(ids) { (it as? JsonPrimitive)?.contentOrNull }
            is JsonObject -> (children["explicitList"] as? JsonArray)
                ?.mapNotNullTo(ids) { (it as? JsonPrimitive)?.contentOrNull }
            else -> Unit
        }
        return ids
    }

    private class TreeBuilder(
        private val components: Map<String, Raw>,
        private val dataModel: Map<String, JsonElement>,
    ) {
        private var built = 0

        fun build(id: String, depth: Int, ancestors: Set<String>): A2uiNode? {
            if (depth > MAX_DEPTH || id in ancestors || built >= MAX_NODES) return null
            val raw = components[id] ?: return null
            built++
            val next = ancestors + id
            val props = raw.props
            fun children() = childListIds(props).mapNotNull { build(it, depth + 1, next) }

            return when (raw.type.lowercase()) {
                "text", "heading", "markdown" -> A2uiText(
                    id = id,
                    text = resolveString(props["text"] ?: props["value"]) ?: return null,
                    variant = TextVariant.from(props.str("variant") ?: props.str("usageHint")),
                )
                "column" -> A2uiColumn(id, children())
                "row" -> A2uiRow(id, children())
                "list" -> A2uiList(id, children(), horizontal = props.str("direction").equals("horizontal", true))
                "card" -> A2uiCard(id, props.str("child")?.let { build(it, depth + 1, next) }
                    ?: children().let { if (it.size == 1) it.first() else if (it.isEmpty()) null else A2uiColumn("$id-col", it) })
                "divider" -> A2uiDivider(id)
                "button" -> {
                    val childNode = props.str("child")?.let { build(it, depth + 1, next) }
                    val label = (childNode as? A2uiText)?.text
                        ?: resolveString(props["label"] ?: props["text"])
                        ?: return null
                    A2uiButton(
                        id = id,
                        label = label,
                        action = readAction(id, props["action"]),
                        primary = (props["primary"] as? JsonPrimitive)?.booleanOrNull == true ||
                            props.str("variant").equals("primary", true),
                    )
                }
                else -> when {
                    props["text"] != null -> resolveString(props["text"])?.let { A2uiText(id, it) }
                    props["children"] != null -> A2uiColumn(id, children())
                    else -> null
                }
            }
        }

        private fun readAction(componentId: String, element: JsonElement?): A2uiAction {
            val action = element as? JsonObject ?: return A2uiAction("ask", sourceComponentId = componentId)
            val event = (action["event"] as? JsonObject) ?: action
            val name = event.str("name") ?: action.str("name") ?: "ask"
            val context = mutableMapOf<String, String>()
            when (val ctx = event["context"] ?: action["context"]) {
                is JsonObject -> ctx.forEach { (k, v) -> resolveString(v)?.let { context[k] = it } }
                is JsonArray -> ctx.forEach { item ->                                   // v0.8 list form
                    val o = item as? JsonObject ?: return@forEach
                    val key = o.str("key") ?: return@forEach
                    resolveString(o["value"])?.let { context[key] = it }
                }
                else -> Unit
            }
            return A2uiAction(name, context, componentId)
        }

        /** Handles literal strings, `{"literalString":..}`, `{"literal":..}` and `{"path":..}` bindings. */
        fun resolveString(element: JsonElement?): String? = when (element) {
            null, JsonNull -> null
            is JsonPrimitive -> element.contentOrNull
            is JsonObject -> element.str("literalString")
                ?: element.str("literal")
                ?: (element["literalNumber"] as? JsonPrimitive)?.contentOrNull
                ?: element.str("path")?.let { path -> (dataModel["/" + path.trim('/')] as? JsonPrimitive)?.contentOrNull }
            is JsonArray -> null
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
