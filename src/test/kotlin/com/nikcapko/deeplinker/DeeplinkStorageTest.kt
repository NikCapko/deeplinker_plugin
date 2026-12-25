package com.nikcapko.deeplinker

import com.nikcapko.deeplinker.model.DeeplinkData
import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.storage.DeeplinkStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class DeeplinkStorageTest {

    @Test
    fun `save creates backup and load returns saved data`() {
        val dir = Files.createTempDirectory("deeplinker-storage")
        val file = dir.resolve("deeplinks.xml")
        val storage = DeeplinkStorage(file)

        storage.save(DeeplinkData(history = mutableListOf("app://one")))
        storage.save(
            DeeplinkData(
                history = mutableListOf("app://two"),
                favorites = mutableListOf(FavoriteLink("Два", "app://two")),
            )
        )

        val historyFile = dir.resolve("deeplinksHistory.xml")
        assertTrue(Files.exists(file.resolveSibling("deeplinks.xml.bak")))
        assertEquals(listOf("app://two"), storage.load().history)
        assertEquals(FavoriteLink("Два", "app://two"), storage.load().favorites.single())

        val savedText = Files.readString(file)
        assertTrue(savedText.contains("<project version=\"4\""))
        assertTrue(savedText.contains("<component name=\"Deeplinker\""))
        assertTrue(!savedText.contains("<history>"))
        assertTrue(Files.exists(historyFile))
        assertTrue(Files.readString(historyFile).contains("<component name=\"DeeplinkerHistory\">"))
        val historyBackup = Files.readString(dir.resolve("deeplinksHistory.xml.bak"))
        assertTrue(historyBackup.contains("app://one"))
    }

    @Test
    fun `folder states are saved to a separate file without touching data file content`() {
        val dir = Files.createTempDirectory("deeplinker-state")
        val file = dir.resolve("deeplinks.xml")
        val storage = DeeplinkStorage(file)
        val folder = FavoriteFolder("Работа", expanded = true, children = mutableListOf(FavoriteLink("Ссылка", "app://one")))

        storage.save(DeeplinkData(favorites = mutableListOf(folder)))
        val dataBefore = Files.readString(file)

        folder.expanded = false
        storage.save(DeeplinkData(favorites = mutableListOf(folder)))

        assertEquals(dataBefore, Files.readString(file))
        assertTrue(!Files.readString(file).contains("expanded"))
        val stateFile = dir.resolve("deeplinksState.xml")
        assertTrue(Files.exists(stateFile))
        val states = Files.readString(stateFile)
        assertTrue(states.contains("<component name=\"DeeplinkerFolderStates\">"))
        assertTrue(states.contains("expanded=\"false\""))

        val loaded = storage.load()
        assertEquals(false, (loaded.favorites.single() as FavoriteFolder).expanded)
    }

    @Test
    fun `corrupted file is treated as empty data`() {
        val dir = Files.createTempDirectory("deeplinker-corrupt")
        val file = dir.resolve("deeplinks.xml")
        Files.writeString(file, "<project><broken")

        val data = DeeplinkStorage(file).load()

        assertTrue(data.history.isEmpty())
        assertTrue(data.favorites.isEmpty())
    }

    @Test
    fun `history change does not rewrite favorites file`() {
        val dir = Files.createTempDirectory("deeplinker-history")
        val file = dir.resolve("deeplinks.xml")
        val storage = DeeplinkStorage(file)
        val data = DeeplinkData(
            history = mutableListOf("app://one"),
            favorites = mutableListOf(FavoriteLink("Один", "app://one")),
        )

        storage.save(data)
        val favoritesBefore = Files.readString(file)
        data.history.add(0, "app://two")
        storage.save(data)

        assertEquals(favoritesBefore, Files.readString(file))
        assertTrue(Files.readString(dir.resolve("deeplinksHistory.xml")).contains("app://two"))
        assertEquals(listOf("app://two", "app://one"), storage.load().history)
    }

    @Test
    fun `export and import roundtrip`() {
        val dir = Files.createTempDirectory("deeplinker-export")
        val storage = DeeplinkStorage(dir.resolve("data.json"))
        val exportFile = dir.resolve("export.json")
        val data = DeeplinkData(
            history = mutableListOf("app://one"),
            favorites = mutableListOf(FavoriteLink("Один", "app://one")),
        )

        storage.export(data, exportFile)

        assertEquals(data, storage.import(exportFile))
    }
}
