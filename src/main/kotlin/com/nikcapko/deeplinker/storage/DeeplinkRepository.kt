package com.nikcapko.deeplinker.storage

import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import com.nikcapko.deeplinker.model.DeeplinkData
import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.model.FavoriteNode
import com.nikcapko.deeplinker.model.ImportResult
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList

/**
 * История и избранное текущего проекта.
 * Хранятся в `.idea/deeplinks.xml` проекта.
 */
@Service(Service.Level.PROJECT)
class DeeplinkRepository private constructor(
    private val storageProvider: () -> DeeplinkStorage,
) {
    constructor(project: Project) : this({
        DeeplinkStorage(
            file = DeeplinkStorage.projectFile(project),
            historyFile = DeeplinkStorage.projectHistoryFile(project),
            stateFile = DeeplinkStorage.projectStateFile(project),
        )
    })

    private var storageInstance: DeeplinkStorage? = null
    private var loaded = false
    private var data: DeeplinkData = DeeplinkData()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    private fun storage(): DeeplinkStorage =
        storageInstance ?: storageProvider().also { storageInstance = it }

    @Synchronized
    fun getData(): DeeplinkData {
        ensureLoaded()
        return data
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    @Synchronized
    fun addHistory(deeplink: String) {
        ensureLoaded()
        if (deeplink.isBlank() || data.history.contains(deeplink)) return
        data.history.add(0, deeplink)
        saveAndNotify()
    }

    @Synchronized
    fun clearHistory() {
        ensureLoaded()
        if (data.history.isEmpty()) return
        data.history.clear()
        saveAndNotify()
    }

    @Synchronized
    fun replaceFavorites(favorites: List<FavoriteNode>) {
        ensureLoaded()
        data.favorites.clear()
        data.favorites.addAll(favorites)
        saveAndNotify()
    }

    @Synchronized
    fun exportTo(target: Path) {
        ensureLoaded()
        storage().export(data, target)
    }

    /** Объединяет импорт с текущими данными. */
    @Synchronized
    fun importFrom(source: Path): ImportResult {
        ensureLoaded()
        val imported = storage().import(source)
        val existingLinks = mutableSetOf<Pair<String, String>>()

        fun collectLinks(nodes: List<FavoriteNode>) {
            nodes.forEach { node ->
                when (node) {
                    is FavoriteLink -> existingLinks.add(node.name to node.deeplink)
                    is FavoriteFolder -> collectLinks(node.children)
                }
            }
        }
        collectLinks(data.favorites)

        var addedLinks = 0
        var addedFolders = 0

        fun mergeFolder(targetChildren: MutableList<FavoriteNode>, node: FavoriteFolder): FavoriteFolder {
            val existing = targetChildren.filterIsInstance<FavoriteFolder>().firstOrNull { it.name == node.name }
            val folder = if (existing == null) {
                FavoriteFolder(node.name, node.expanded).also {
                    insertFolder(targetChildren, it)
                    addedFolders++
                }
            } else {
                existing
            }
            node.children.forEach { child ->
                when (child) {
                    is FavoriteLink -> {
                        val key = child.name to child.deeplink
                        if (existingLinks.add(key)) {
                            folder.children.add(child)
                            addedLinks++
                        }
                    }

                    is FavoriteFolder -> mergeFolder(folder.children, child)
                }
            }
            return folder
        }

        imported.favorites.forEach { node ->
            when (node) {
                is FavoriteLink -> {
                    val key = node.name to node.deeplink
                    if (existingLinks.add(key)) {
                        data.favorites.add(node)
                        addedLinks++
                    }
                }

                is FavoriteFolder -> mergeFolder(data.favorites, node)
            }
        }

        var addedHistory = 0
        imported.history.forEach { link ->
            if (link !in data.history) {
                data.history.add(link)
                addedHistory++
            }
        }

        saveAndNotify()
        return ImportResult(addedLinks, addedFolders, addedHistory)
    }

    private fun insertFolder(targetChildren: MutableList<FavoriteNode>, folder: FavoriteFolder) {
        val lastFolderIndex = targetChildren.indexOfLast { it is FavoriteFolder }
        if (lastFolderIndex >= 0) {
            targetChildren.add(lastFolderIndex + 1, folder)
        } else {
            targetChildren.add(0, folder)
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        data = storage().load()
        loaded = true
    }

    private fun saveAndNotify() {
        try {
            storage().save(data)
        } catch (e: Exception) {
            throw IllegalStateException("Не удалось сохранить данные: ${e.message}", e)
        } finally {
            listeners.forEach { it() }
        }
    }

    companion object {
        /** Для unit-тестов: репозиторий с заданным хранилищем. */
        internal fun forStorage(storage: DeeplinkStorage): DeeplinkRepository =
            DeeplinkRepository { storage }

        fun getInstance(project: Project): DeeplinkRepository =
            project.getService(DeeplinkRepository::class.java)
    }
}
