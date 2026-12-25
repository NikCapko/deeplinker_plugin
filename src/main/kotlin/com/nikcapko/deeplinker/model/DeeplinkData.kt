package com.nikcapko.deeplinker.model

/** Узел избранного: папка или ссылка. */
sealed interface FavoriteNode {
    val name: String
}

data class FavoriteLink(
    override val name: String,
    val deeplink: String,
) : FavoriteNode

data class FavoriteFolder(
    override val name: String,
    var expanded: Boolean = true,
    val children: MutableList<FavoriteNode> = mutableListOf(),
) : FavoriteNode

/** Данные плагина. История — сначала новые. */
data class DeeplinkData(
    val version: Int = 2,
    val history: MutableList<String> = mutableListOf(),
    val favorites: MutableList<FavoriteNode> = mutableListOf(),
) {
    fun copyDeep(): DeeplinkData = copy(
        history = history.toMutableList(),
        favorites = favorites.map { it.copyDeep() }.toMutableList(),
    )
}

fun FavoriteNode.copyDeep(): FavoriteNode = when (this) {
    is FavoriteLink -> copy()
    is FavoriteFolder -> copy(
        children = children.map { it.copyDeep() }.toMutableList(),
    )
}

/** Результат слияния импортированных данных с текущими. */
data class ImportResult(
    val addedLinks: Int,
    val addedFolders: Int,
    val addedHistory: Int,
)
