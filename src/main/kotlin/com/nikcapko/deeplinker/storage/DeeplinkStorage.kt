package com.nikcapko.deeplinker.storage

import com.intellij.openapi.application.PathManager
import com.intellij.openapi.project.Project
import com.nikcapko.deeplinker.model.DeeplinkData
import com.nikcapko.deeplinker.model.DeeplinkJson
import com.nikcapko.deeplinker.model.DeeplinkXml
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Хранилище проекта: избранное в `.idea/deeplinks.xml`, история в
 * `.idea/deeplinksHistory.xml`, состояние папок в `.idea/deeplinksState.xml`.
 * Перед записью сохраняется `.bak`, запись атомарная.
 */
class DeeplinkStorage(
    val file: Path,
    val historyFile: Path = defaultSibling(file, "History"),
    val stateFile: Path = defaultSibling(file, "State"),
) {

    fun load(): DeeplinkData {
        val data = if (Files.exists(file)) {
            try {
                val text = Files.readString(file, StandardCharsets.UTF_8)
                DeeplinkXml.decode(text)
            } catch (_: Exception) {
                DeeplinkData()
            }
        } else {
            DeeplinkData()
        }
        if (Files.exists(historyFile)) {
            try {
                val history = DeeplinkXml.decodeHistory(Files.readString(historyFile, StandardCharsets.UTF_8))
                data.history.clear()
                data.history.addAll(history)
            } catch (_: Exception) {
                // Повреждённый файл истории не должен ломать загрузку остальных данных.
            }
        }
        if (Files.exists(stateFile)) {
            try {
                val states = DeeplinkXml.decodeFolderStates(Files.readString(stateFile, StandardCharsets.UTF_8))
                if (states.isNotEmpty()) DeeplinkXml.applyFolderStates(data.favorites, states)
            } catch (_: Exception) {
                // Повреждённый файл состояния не должен ломать загрузку избранного.
            }
        }
        return data
    }

    fun save(data: DeeplinkData) {
        writeAtomically(file, DeeplinkXml.encode(data))
        writeAtomically(historyFile, DeeplinkXml.encodeHistory(data.history))
        writeAtomically(stateFile, DeeplinkXml.encodeFolderStates(data.favorites))
    }

    private fun writeAtomically(target: Path, content: String) {
        val parent = target.toAbsolutePath().parent
        Files.createDirectories(parent)
        if (Files.exists(target)) {
            val existing = runCatching { Files.readString(target, StandardCharsets.UTF_8) }.getOrNull()
            if (existing == content) return
            Files.copy(target, target.resolveSibling(target.fileName.toString() + ".bak"), StandardCopyOption.REPLACE_EXISTING)
        }
        val tmp = Files.createTempFile(parent, target.fileName.toString(), ".tmp")
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8)
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    fun export(data: DeeplinkData, target: Path) {
        target.toAbsolutePath().parent?.let { Files.createDirectories(it) }
        Files.writeString(target, DeeplinkJson.encode(data), StandardCharsets.UTF_8)
    }

    fun import(source: Path): DeeplinkData =
        DeeplinkJson.decodeImport(Files.readString(source, StandardCharsets.UTF_8))

    companion object {
        fun projectFile(project: Project): Path {
            val basePath = project.basePath
            return if (basePath != null) {
                Path.of(basePath, ".idea", "deeplinks.xml")
            } else {
                Path.of(PathManager.getConfigPath(), "deeplinker", "deeplinks.xml")
            }
        }

        fun projectHistoryFile(project: Project): Path {
            val basePath = project.basePath
            return if (basePath != null) {
                Path.of(basePath, ".idea", "deeplinksHistory.xml")
            } else {
                Path.of(PathManager.getConfigPath(), "deeplinker", "deeplinksHistory.xml")
            }
        }

        fun projectStateFile(project: Project): Path {
            val basePath = project.basePath
            return if (basePath != null) {
                Path.of(basePath, ".idea", "deeplinksState.xml")
            } else {
                Path.of(PathManager.getConfigPath(), "deeplinker", "deeplinksState.xml")
            }
        }

        private fun defaultSibling(file: Path, suffix: String): Path {
            val name = file.fileName.toString()
            val base = if (name.endsWith(".xml")) name.removeSuffix(".xml") else name
            return file.resolveSibling("${base}${suffix}.xml")
        }
    }
}
