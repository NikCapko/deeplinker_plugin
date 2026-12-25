package com.nikcapko.deeplinker.model

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.StringReader
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.xml.sax.InputSource

/**
 * Хранение данных проекта в стандартном XML-компоненте `.idea/deeplinks.xml`.
 * Импорт и экспорт при этом остаются в JSON версии 2.
 */
object DeeplinkXml {
    private const val COMPONENT_NAME = "Deeplinker"
    private const val HISTORY_COMPONENT_NAME = "DeeplinkerHistory"
    private const val STATES_COMPONENT_NAME = "DeeplinkerFolderStates"

    fun encode(data: DeeplinkData): String {
        val document = newDocument()
        val component = document.component(COMPONENT_NAME)

        val favorites = document.createElement("favorites")
        component.appendChild(favorites)
        data.favorites.forEach { node -> favorites.appendChild(nodeToElement(document, node)) }

        return serialize(document)
    }

    fun decode(text: String): DeeplinkData {
        val component = componentOf(text, COMPONENT_NAME) ?: return DeeplinkData()

        // История из старого формата deeplinks.xml читается как запасной вариант.
        val history = mutableListOf<String>()
        component.childElements("history").firstOrNull()?.childElements("deeplink")?.forEach { element ->
            val value = element.getAttribute("value").trim()
            if (value.isNotEmpty()) history.add(value)
        }

        val favorites = mutableListOf<FavoriteNode>()
        component.childElements("favorites").firstOrNull()?.let { favoritesElement ->
            favoritesElement.childElements().forEach { element ->
                parseNode(element)?.let { favorites.add(it) }
            }
        }

        // Поддержка старого формата с состоянием папок внутри deeplinks.xml.
        val states = mutableMapOf<String, Boolean>()
        component.childElements("folderStates").firstOrNull()?.childElements("folder")?.forEach { element ->
            val name = element.getAttribute("name")
            if (name.isNotEmpty()) {
                states[name] = element.getAttribute("expanded").trim().lowercase() != "false"
            }
        }
        if (states.isNotEmpty()) applyFolderStates(favorites, states)

        return DeeplinkData(version = 2, history = history, favorites = favorites)
    }

    fun encodeHistory(history: List<String>): String {
        val document = newDocument()
        val component = document.component(HISTORY_COMPONENT_NAME)
        history.forEach { link ->
            component.appendChild(document.createElement("deeplink").apply {
                setAttribute("value", link)
            })
        }
        return serialize(document)
    }

    fun decodeHistory(text: String): MutableList<String> {
        val component = componentOf(text, HISTORY_COMPONENT_NAME) ?: return mutableListOf()
        val history = mutableListOf<String>()
        component.childElements("deeplink").forEach { element ->
            val value = element.getAttribute("value").trim()
            if (value.isNotEmpty()) history.add(value)
        }
        return history
    }

    fun encodeFolderStates(favorites: List<FavoriteNode>): String {
        val document = newDocument()
        val component = document.component(STATES_COMPONENT_NAME)
        collectFolderStates(favorites).forEach { (name, expanded) ->
            component.appendChild(document.createElement("folder").apply {
                setAttribute("name", name)
                setAttribute("expanded", expanded.toString())
            })
        }
        return serialize(document)
    }

    fun decodeFolderStates(text: String): Map<String, Boolean> {
        val component = componentOf(text, STATES_COMPONENT_NAME) ?: return emptyMap()
        val states = linkedMapOf<String, Boolean>()
        component.childElements("folder").forEach { element ->
            val name = element.getAttribute("name")
            if (name.isNotEmpty()) {
                states[name] = element.getAttribute("expanded").trim().lowercase() != "false"
            }
        }
        return states
    }

    internal fun applyFolderStates(nodes: List<FavoriteNode>, states: Map<String, Boolean>) {
        nodes.forEach { node ->
            if (node is FavoriteFolder) {
                states[node.name]?.let { node.expanded = it }
                applyFolderStates(node.children, states)
            }
        }
    }

    private fun newDocument(): Document {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val project = document.createElement("project").apply {
            setAttribute("version", "4")
        }
        document.appendChild(project)
        return document
    }

    private fun Document.component(name: String): Element {
        val project = documentElement
        val component = createElement("component").apply {
            setAttribute("name", name)
        }
        project.appendChild(component)
        return component
    }

    private fun componentOf(text: String, name: String): Element? {
        val document = parse(text)
        val project = document.documentElement ?: throw IllegalArgumentException("Пустой XML")
        return if (project.tagName == "component" && project.getAttribute("name") == name) {
            project
        } else {
            project.childElements("component").firstOrNull { it.getAttribute("name") == name }
        }
    }

    private fun serialize(document: Document): String {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(document), StreamResult(writer))
        return writer.toString()
            .replaceFirst(" standalone=\"no\"", "")
            .trimEnd() + "\n"
    }

    private fun nodeToElement(document: Document, node: FavoriteNode): Element = when (node) {
        is FavoriteLink -> document.createElement("link").apply {
            setAttribute("name", node.name)
            setAttribute("deeplink", node.deeplink)
        }

        is FavoriteFolder -> document.createElement("folder").apply {
            setAttribute("name", node.name)
            node.children.forEach { child -> appendChild(nodeToElement(document, child)) }
        }
    }

    private fun collectFolderStates(nodes: List<FavoriteNode>): Map<String, Boolean> {
        val result = linkedMapOf<String, Boolean>()
        fun visit(list: List<FavoriteNode>) {
            list.forEach { node ->
                if (node is FavoriteFolder) {
                    result[node.name] = node.expanded
                    visit(node.children)
                }
            }
        }
        visit(nodes)
        return result
    }

    private fun parseNode(element: Element): FavoriteNode? = when (element.tagName) {
        "folder" -> {
            val name = element.getAttribute("name").trim().ifEmpty { "Без названия" }
            val expanded = when (element.getAttribute("expanded").trim().lowercase()) {
                "false" -> false
                else -> true
            }
            val children = mutableListOf<FavoriteNode>()
            element.childElements("link").forEach { linkElement ->
                parseLink(linkElement)?.let { children.add(it) }
            }
            FavoriteFolder(name, expanded, children)
        }

        "link" -> parseLink(element)

        else -> null
    }

    private fun parseLink(element: Element): FavoriteLink? {
        val deeplink = element.getAttribute("deeplink").trim()
        if (deeplink.isEmpty()) return null
        val name = element.getAttribute("name").trim().ifEmpty { deeplink }
        return FavoriteLink(name, deeplink)
    }

    private fun parse(text: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        return try {
            factory.newDocumentBuilder().parse(InputSource(StringReader(text)))
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный XML: ${e.message}", e)
        }
    }

    private fun Element.childElements(): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            if (node.nodeType == Node.ELEMENT_NODE) result.add(node as Element)
        }
        return result
    }

    private fun Element.childElements(tagName: String): List<Element> =
        childElements().filter { it.tagName == tagName }
}
