package com.nikcapko.deeplinker.model

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/** Чтение и запись JSON версии 2. */
object DeeplinkJson {
    private val gson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create()

    fun decode(text: String): DeeplinkData {
        val root = try {
            JsonParser.parseString(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный JSON: ${e.message}", e)
        }
        if (!root.isJsonObject) {
            throw IllegalArgumentException("Ожидался JSON-объект")
        }
        return fromObject(root.asJsonObject)
    }

    /** Импорт требует наличия поля favorites. */
    fun decodeImport(text: String): DeeplinkData {
        val root = try {
            JsonParser.parseString(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный JSON: ${e.message}", e)
        }
        if (!root.isJsonObject || !root.asJsonObject.has("favorites")) {
            throw IllegalArgumentException("Некорректный формат файла")
        }
        return fromObject(root.asJsonObject)
    }

    fun encode(data: DeeplinkData): String = gson.toJson(toObject(data))

    private fun fromObject(obj: JsonObject): DeeplinkData {
        val version = obj.get("version")
        if (version == null || !version.isJsonPrimitive || !version.asJsonPrimitive.isNumber || version.asInt != 2) {
            throw IllegalArgumentException("Поддерживается только версия 2")
        }
        val history = mutableListOf<String>()
        obj.getAsJsonArray("history")?.forEach { element ->
            val item = element.asStringOrNull()
            if (item != null && item.isNotBlank()) {
                history.add(item)
            }
        }
        val favorites = mutableListOf<FavoriteNode>()
        obj.getAsJsonArray("favorites")?.forEach { element ->
            val node = parseNode(element)
            if (node != null) {
                favorites.add(node)
            }
        }
        return DeeplinkData(version = 2, history = history, favorites = favorites)
    }

    private fun parseNode(element: JsonElement): FavoriteNode? {
        if (!element.isJsonObject) return null
        val obj = element.asJsonObject
        return when (obj.get("type")?.asStringOrNull()) {
            "folder" -> {
                val name = obj.get("name")?.asStringOrNull()?.trim().orEmpty().ifEmpty { "Без названия" }
                val expanded = when (val value = obj.get("expanded")) {
                    is JsonPrimitive -> value.takeIf { it.isBoolean }?.asBoolean ?: true
                    else -> true
                }
                val children = mutableListOf<FavoriteNode>()
                obj.getAsJsonArray("children")?.forEach { childElement ->
                    val link = parseNode(childElement) as? FavoriteLink ?: return@forEach
                    children.add(link)
                }
                FavoriteFolder(name, expanded, children)
            }

            "link" -> {
                val deeplink = obj.get("deeplink")?.asStringOrNull()?.trim().orEmpty()
                if (deeplink.isEmpty()) return null
                val name = obj.get("name")?.asStringOrNull()?.trim().orEmpty().ifEmpty { deeplink }
                FavoriteLink(name, deeplink)
            }

            else -> null
        }
    }

    private fun toObject(data: DeeplinkData): JsonObject {
        val root = JsonObject()
        root.addProperty("version", 2)
        val history = JsonArray()
        data.history.forEach { history.add(it) }
        root.add("history", history)
        val favorites = JsonArray()
        data.favorites.forEach { favorites.add(nodeToObject(it)) }
        root.add("favorites", favorites)
        return root
    }

    private fun nodeToObject(node: FavoriteNode): JsonObject = when (node) {
        is FavoriteLink -> JsonObject().apply {
            addProperty("type", "link")
            addProperty("name", node.name)
            addProperty("deeplink", node.deeplink)
        }

        is FavoriteFolder -> JsonObject().apply {
            addProperty("type", "folder")
            addProperty("name", node.name)
            addProperty("expanded", node.expanded)
            add("children", JsonArray().apply {
                node.children.forEach { add(nodeToObject(it)) }
            })
        }
    }

    private fun JsonElement.asStringOrNull(): String? {
        if (!isJsonPrimitive) return null
        val primitive = asJsonPrimitive
        return if (primitive.isString) primitive.asString else null
    }

    private fun JsonObject.getAsJsonArray(name: String): JsonArray? {
        val element = get(name) ?: return null
        return if (element.isJsonArray) element.asJsonArray else null
    }
}
