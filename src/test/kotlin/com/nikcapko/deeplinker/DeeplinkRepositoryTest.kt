package com.nikcapko.deeplinker

import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.storage.DeeplinkRepository
import com.nikcapko.deeplinker.storage.DeeplinkStorage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class DeeplinkRepositoryTest {

    @Test
    fun `history is prepended without duplicates and changes are persisted`() {
        val dir = Files.createTempDirectory("deeplinker-repo")
        val storage = DeeplinkStorage(dir.resolve("deeplinks.xml"))
        val repository = DeeplinkRepository.forStorage(storage)

        repository.addHistory("app://one")
        repository.addHistory("app://two")
        repository.addHistory("app://one")

        assertEquals(listOf("app://two", "app://one"), repository.getData().history)
        assertEquals(listOf("app://two", "app://one"), DeeplinkRepository.forStorage(storage).getData().history)
    }

    @Test
    fun `import merges folders links and history`() {
        val dir = Files.createTempDirectory("deeplinker-import")
        val storage = DeeplinkStorage(dir.resolve("deeplinks.xml"))
        val repository = DeeplinkRepository.forStorage(storage)
        repository.replaceFavorites(
            listOf(
                FavoriteFolder("Работа", true, mutableListOf(FavoriteLink("Профиль", "app://profile"))),
                FavoriteLink("Корзина", "app://cart"),
            )
        )
        repository.addHistory("app://profile")

        val source = dir.resolve("import.json")
        Files.writeString(
            source,
            """
            {
              "version": 2,
              "history": ["app://profile", "app://new"],
              "favorites": [
                {"type": "folder", "name": "Работа", "children": [
                  {"type": "link", "name": "Профиль", "deeplink": "app://profile"},
                  {"type": "link", "name": "Заказы", "deeplink": "app://orders"}
                ]},
                {"type": "folder", "name": "Новая", "expanded": false, "children": [
                  {"type": "link", "name": "Настройки", "deeplink": "app://settings"}
                ]},
                {"type": "link", "name": "Корзина", "deeplink": "app://cart"},
                {"type": "link", "name": "Домой", "deeplink": "app://home"}
              ]
            }
            """.trimIndent(),
        )

        val result = repository.importFrom(source)

        assertEquals(3, result.addedLinks)
        assertEquals(1, result.addedFolders)
        assertEquals(1, result.addedHistory)

        val data = repository.getData()
        assertEquals(listOf("app://profile", "app://new"), data.history)
        // Папки остаются выше ссылок корня, новая папка — в конце блока папок.
        assertEquals(listOf("Работа", "Новая", "Корзина", "Домой"), data.favorites.map { it.name })
        val work = data.favorites[0] as FavoriteFolder
        assertEquals(listOf("Профиль", "Заказы"), work.children.map { it.name })
        val newFolder = data.favorites[1] as FavoriteFolder
        assertEquals(false, newFolder.expanded)
        assertEquals(listOf("Настройки"), newFolder.children.map { it.name })
    }
}
