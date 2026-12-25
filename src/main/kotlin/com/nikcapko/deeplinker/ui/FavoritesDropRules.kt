package com.nikcapko.deeplinker.ui

import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.model.FavoriteNode
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.TreePath

internal data class FavoritesDropTarget(
    val parent: DefaultMutableTreeNode,
    val index: Int,
)

/**
 * Правила перетаскивания в избранном:
 * папки живут только в корне и не вкладываются друг в друга,
 * ссылки можно переставлять в корне и переносить в папки,
 * в корне папки всегда остаются выше ссылок.
 */
internal object FavoritesDropRules {

    fun resolve(
        source: DefaultMutableTreeNode,
        root: DefaultMutableTreeNode,
        dropPath: TreePath?,
        childIndex: Int,
    ): FavoritesDropTarget? {
        if (source === root || source.userObject !is FavoriteNode || !root.isNodeDescendant(source)) return null
        val sourceParent = source.parent as? DefaultMutableTreeNode ?: return null
        val sourceIsFolder = source.userObject is FavoriteFolder

        val parent: DefaultMutableTreeNode
        val requestedIndex: Int
        if (childIndex >= 0) {
            parent = (dropPath?.lastPathComponent as? DefaultMutableTreeNode) ?: return null
            if (parent !== root && parent.userObject !is FavoriteFolder) return null
            requestedIndex = childIndex
        } else {
            val target = dropPath?.lastPathComponent as? DefaultMutableTreeNode ?: root
            when (target.userObject) {
                is FavoriteFolder -> {
                    if (sourceIsFolder) return null
                    parent = target
                    requestedIndex = target.childCount
                }

                is FavoriteLink -> return null

                else -> {
                    if (target !== root) return null
                    parent = root
                    requestedIndex = root.childCount
                }
            }
        }

        if (sourceIsFolder && parent !== root) return null
        if (parent.userObject is FavoriteLink) return null
        if (source === parent || source.isNodeDescendant(parent)) return null

        val sameParent = sourceParent === parent
        val oldIndex = sourceParent.getIndex(source)
        val remainingCount = parent.childCount - if (sameParent) 1 else 0
        var index = requestedIndex
        if (sameParent && oldIndex < index) index--
        index = index.coerceIn(0, remainingCount)
        if (sameParent && index == oldIndex) return null

        if (parent === root) {
            val folderCount = (0 until parent.childCount)
                .map { parent.getChildAt(it) as DefaultMutableTreeNode }
                .filter { it !== source }
                .count { it.userObject is FavoriteFolder }
            index = if (sourceIsFolder) {
                index.coerceIn(0, folderCount)
            } else {
                index.coerceIn(folderCount, remainingCount)
            }
            if (sameParent && index == oldIndex) return null
        }

        return FavoritesDropTarget(parent, index)
    }
}
