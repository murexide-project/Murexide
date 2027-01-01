package com.juhao.murexide.data

import androidx.a2ui.model.protocol.A2uiClientEventMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

private const val MAX_A2UI_CONTENT_LENGTH = 1_048_576
private const val MAX_A2UI_MESSAGES = 256
private const val A2UI_VERSION = "1.0"
private const val A2UI_CATALOG = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
private const val A2UI_RUNTIME_VERSION = "v0.9"
private const val A2UI_RUNTIME_CATALOG = "https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json"
private const val A2UI_USER_MESSAGE_KEY = "__murexide_a2ui_user_message"
private val a2uiOperations = setOf(
    "createSurface", "updateComponents", "updateDataModel", "deleteSurface",
    "callRendererFunction", "agentFunctionResponse"
)
private val a2uiFunctionReturnTypes = mapOf(
    "required" to "boolean", "regex" to "boolean", "length" to "boolean",
    "numeric" to "boolean", "email" to "boolean", "and" to "boolean",
    "or" to "boolean", "not" to "boolean", "formatString" to "string",
    "formatNumber" to "string", "formatCurrency" to "string",
    "formatDate" to "string", "pluralize" to "string", "openUrl" to "void"
)

internal fun parseA2uiMessages(content: String): List<String> {
    require(content.length <= MAX_A2UI_CONTENT_LENGTH) { "A2UI 消息过大" }
    var text = content.trim().removePrefix("\uFEFF").trim()
    if (text.startsWith("```")) {
        val start = text.indexOf('\n')
        require(start >= 0 && text.endsWith("```")) { "A2UI 代码块不完整" }
        text = text.substring(start + 1, text.length - 3).trim()
    }
    require(text.isNotEmpty()) { "A2UI 消息为空" }
    val document = runCatching { Json.parseToJsonElement(text) }.getOrNull()
    val elements = when (document) {
        is JsonArray -> document.toList()
        is JsonObject -> {
            if (document.keys.none { it in a2uiOperations } && document["messages"] is JsonArray) {
                (document.getValue("messages") as JsonArray).toList()
            } else {
                listOf(document)
            }
        }
        null -> text.lineSequence().filter { it.isNotBlank() }.map {
            Json.parseToJsonElement(it)
        }.take(MAX_A2UI_MESSAGES + 1).toList()
        else -> throw IllegalArgumentException("A2UI 消息必须是 JSON 对象或数组")
    }
    require(elements.isNotEmpty() && elements.size <= MAX_A2UI_MESSAGES) {
        "A2UI 消息数量无效"
    }
    return elements.flatMap { element ->
        require(element is JsonObject) { "A2UI 消息必须是 JSON 对象" }
        require(element.keys.count { it in a2uiOperations } == 1) { "A2UI 消息操作无效" }
        val version = (element["version"] as? JsonPrimitive)?.content
        require(
            version == null || version in setOf("1.0", "v1.0", "0.9", "v0.9", "0.9.1", "v0.9.1")
        ) {
            "暂不支持此 A2UI 协议版本，请使用 1.0"
        }
        val operation = element.keys.single { it in a2uiOperations }
        val payload = element[operation] as? JsonObject
            ?: throw IllegalArgumentException("A2UI $operation 数据必须是 JSON 对象")
        if (operation == "callRendererFunction" || operation == "agentFunctionResponse") {
            return@flatMap listOf(element.toString())
        }
        val surfaceId = payload["surfaceId"]
        require(surfaceId is JsonPrimitive && surfaceId.isString && surfaceId.content.isNotBlank()) {
            "A2UI surfaceId 无效"
        }
        when (operation) {
            "createSurface" -> buildList {
                val catalogId = payload["catalogId"] ?: JsonPrimitive(A2UI_CATALOG)
                add(a2uiRuntimeMessage(operation, JsonObject(
                    payload.filterKeys { it !in setOf("components", "dataModel", "metadata") } +
                        ("catalogId" to catalogId.toA2uiRuntimeCatalog())
                )))
                payload["dataModel"]?.let { model ->
                    require(model is JsonObject) { "A2UI 初始数据模型必须是 JSON 对象" }
                    add(a2uiRuntimeMessage("updateDataModel", buildJsonObject {
                        put("surfaceId", surfaceId)
                        put("path", "/")
                        put("value", model)
                    }))
                }
                payload["components"]?.let { components ->
                    add(a2uiRuntimeMessage("updateComponents", buildJsonObject {
                        put("surfaceId", surfaceId)
                        put("components", components.toA2uiRuntimeComponents())
                    }))
                }
            }
            "updateComponents" -> listOf(a2uiRuntimeMessage(operation, JsonObject(
                payload + ("components" to (payload["components"]
                    ?: throw IllegalArgumentException("A2UI 缺少组件列表")).toA2uiRuntimeComponents())
            )))
            "updateDataModel" -> {
                require("value" in payload) { "A2UI 数据模型更新缺少 value" }
                val normalizedPayload = if ("path" in payload) {
                    payload
                } else {
                    JsonObject(payload + ("path" to JsonPrimitive("/")))
                }
                listOf(a2uiRuntimeMessage(operation, normalizedPayload))
            }
            else -> listOf(a2uiRuntimeMessage(operation, payload))
        }
    }
}

private fun JsonElement.toA2uiRuntimeCatalog(): JsonElement =
    if (this == JsonPrimitive(A2UI_CATALOG)) JsonPrimitive(A2UI_RUNTIME_CATALOG) else this

private fun a2uiRuntimeMessage(operation: String, payload: JsonObject): String =
    buildJsonObject {
        put("version", A2UI_RUNTIME_VERSION)
        put(operation, payload)
    }.toString()

private fun JsonElement.toA2uiRuntimeComponents(): JsonArray {
    require(this is JsonArray && isNotEmpty()) { "A2UI 组件列表无效" }
    return JsonArray(map { component ->
        require(component is JsonObject) { "A2UI 组件必须是 JSON 对象" }
        val flattened = flattenLegacyComponentObject(component)
        JsonObject(flattened.filterKeys { it != "@metadata" }).toA2uiRuntimeValue()
    })
}

private fun flattenLegacyComponentObject(component: JsonObject): JsonObject {
    val compField = component["component"]
    if (compField is JsonObject && compField.size == 1) {
        val (typeName, propsElement) = compField.entries.single()
        val props = propsElement as? JsonObject ?: JsonObject(emptyMap())
        val merged = LinkedHashMap<String, JsonElement>()
        component.forEach { (k, v) ->
            if (k != "component") merged[k] = v
        }
        merged["component"] = JsonPrimitive(typeName)
        props.forEach { (k, v) -> merged[k] = v }
        return JsonObject(merged)
    }
    return component
}

private fun JsonElement.toA2uiRuntimeValue(): JsonElement = when (this) {
    is JsonArray -> JsonArray(map { it.toA2uiRuntimeValue() })
    is JsonObject -> {
        if (size == 1) {
            this["literalString"]?.let { return it }
            this["literalNumber"]?.let { return it }
            this["literalBoolean"]?.let { return it }
            this["explicitList"]?.let { if (it is JsonArray) return it.toA2uiRuntimeValue() }
        }
        val function = this["@call"] ?: this["call"]
        val returnType = if ("@call" in this || ("call" in this && "returnType" !in this)) {
            function?.let {
                a2uiFunctionReturnTypes[(it as? JsonPrimitive)?.content] ?: "any"
            }
        } else {
            null
        }
        val converted = entries.associate { (key, value) ->
            val runtimeKey = when (key) {
                "@path" -> "path"
                "@call" -> "call"
                "@accessibility" -> "accessibility"
                "@checks" -> "checks"
                "@catalogId" -> "catalogId"
                else -> key
            }
            runtimeKey to when (runtimeKey) {
                "catalogId" -> value.toA2uiRuntimeCatalog()
                "action" -> value.toA2uiRuntimeAction()
                else -> value.toA2uiRuntimeValue()
            }
        }.toMutableMap()
        if ("usageHint" in converted && "variant" !in converted) {
            converted.remove("usageHint")?.let { converted["variant"] = it }
        }
        if (returnType != null && "returnType" !in converted) {
            converted["returnType"] = JsonPrimitive(returnType)
        }
        converted["event"]?.let { rawEvent ->
            if (rawEvent is JsonObject) {
                converted["event"] = rawEvent.normalizeA2uiEvent()
            }
        }
        JsonObject(converted)
    }
    else -> this
}

private fun JsonElement.toA2uiRuntimeAction(): JsonElement {
    val converted = toA2uiRuntimeValue()
    if (converted !is JsonObject) return converted
    if ("event" in converted || "functionCall" in converted) {
        return converted
    }
    if ("call" in converted) {
        val callName = (converted["call"] as? JsonPrimitive)?.content
        val normalizedCall = if ("returnType" in converted) {
            converted
        } else {
            val inferred = a2uiFunctionReturnTypes[callName] ?: "any"
            JsonObject(converted + ("returnType" to JsonPrimitive(inferred)))
        }
        return buildJsonObject {
            put("functionCall", normalizedCall)
        }
    }
    if ("name" in converted) {
        return buildJsonObject {
            put("event", converted.normalizeA2uiEvent())
        }
    }
    return converted
}

private fun JsonObject.normalizeA2uiEvent(): JsonObject {
    val userMessage = this["userMessage"] ?: return this
    val context = this["context"] as? JsonObject ?: JsonObject(emptyMap())
    require(A2UI_USER_MESSAGE_KEY !in context) { "A2UI 事件上下文使用了保留字段" }
    return JsonObject(
        filterKeys { it != "userMessage" } +
            ("context" to JsonObject(context + (A2UI_USER_MESSAGE_KEY to userMessage)))
    )
}

internal fun A2uiClientEventMessage.toMessageButton(): MessageButton {
    val timestampText = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(timestamp))
    val actionMessage = buildJsonObject {
        put("version", A2UI_VERSION)
        put("action", buildJsonObject {
            put("name", type)
            put("surfaceId", surfaceId)
            put("sourceComponentId", componentId)
            put("timestamp", timestampText)
            put("context", context.filterKeys { it != A2UI_USER_MESSAGE_KEY }.toA2uiJson())
            (context[A2UI_USER_MESSAGE_KEY] as? String)?.let { put("userMessage", it) }
        })
    }
    return actionMessage.toA2uiMessageButton(type, clientDataModel?.surfaces?.toA2uiJson())
}

internal fun JsonObject.toA2uiMessageButton(
    label: String,
    surfaces: JsonElement? = null
): MessageButton {
    val message = this
    val payload = buildJsonObject {
        put("kind", "message")
        put("role", "user")
        put("messageId", UUID.randomUUID().toString())
        put("parts", JsonArray(listOf(buildJsonObject {
            put("kind", "data")
            put("data", JsonArray(listOf(message)))
            put("metadata", buildJsonObject { put("mimeType", "application/a2ui+json") })
        })))
        surfaces?.let { model ->
            put("metadata", buildJsonObject {
                put("a2uiClientDataModel", buildJsonObject {
                    put("version", A2UI_VERSION)
                    put("surfaces", model)
                })
            })
        }
    }
    return MessageButton(
        text = label,
        actionType = MessageButton.ACTION_REPORT,
        value = payload.toString()
    )
}

private fun Any?.toA2uiJson(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is String -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is Map<*, *> -> JsonObject(entries.associate { (key, value) ->
        require(key is String) { "A2UI 数据键必须为字符串" }
        key to value.toA2uiJson()
    })
    is List<*> -> JsonArray(map { it.toA2uiJson() })
    else -> throw IllegalArgumentException("A2UI 数据类型无效")
}
