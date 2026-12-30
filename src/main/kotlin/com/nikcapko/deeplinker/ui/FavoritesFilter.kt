package com.nikcapko.deeplinker.ui

import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.model.FavoriteNode
import com.nikcapko.deeplinker.model.copyDeep

/**
 * Фильтрация избранного по строке поиска (без учёта регистра):
 * ссылка подходит по названию или deeplink, папка — по названию
 * (тогда показываются все её ссылки) или по подходящим ссылкам внутри.
 */
internal object FavoritesFilter {

    fun filter(nodes: List<FavoriteNode>, query: String): List<FavoriteNode> {
        val text = query.trim()
        if (text.isEmpty()) return nodes
        return nodes.mapNotNull { filterNode(it, text) }
    }

    private fun filterNode(node: FavoriteNode, query: String): FavoriteNode? = when (node) {
        is FavoriteLink -> node.takeIf { it.matches(query) }
        is FavoriteFolder -> {
            if (node.name.contains(query, ignoreCase = true)) {
                node.copy(children = node.children.map { it.copyDeep() }.toMutableList())
            } else {
                val children = node.children.mapNotNull { filterNode(it, query) }
                if (children.isEmpty()) null else node.copy(children = children.toMutableList())
            }
        }
    }

    private fun FavoriteLink.matches(query: String): Boolean =
        name.contains(query, ignoreCase = true) || deeplink.contains(query, ignoreCase = true)
}
