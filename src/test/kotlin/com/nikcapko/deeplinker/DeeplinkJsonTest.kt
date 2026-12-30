package com.nikcapko.deeplinker

import com.nikcapko.deeplinker.model.DeeplinkData
import com.nikcapko.deeplinker.model.DeeplinkJson
import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeeplinkJsonTest {

    @Test
    fun `version 1 is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            DeeplinkJson.decode(
                """
                {
                  "version": 1,
                  "history": ["app://one"],
                  "favorites": [
                    {"name": "Первая", "deeplink": "app://one"}
                  ]
                }
                """.trimIndent()
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            DeeplinkJson.decode("""{"history": ["app://one"], "favorites": []}""")
        }
    }

    @Test
    fun `v2 folders keep valid links, nested folders and expanded state`() {
        val data = DeeplinkJson.decode(
            """
            {
              "version": 2,
              "history": [],
              "favorites": [
                {
                  "type": "folder",
                  "name": "Работа",
                  "expanded": false,
                  "children": [
                    {"type": "link", "name": "Профиль", "deeplink": "app://profile"},
                    {"type": "link", "deeplink": "app://empty-name"},
                    {"type": "folder", "name": "вложенная", "children": []},
                    {"name": "без типа"}
                  ]
                },
                {"type": "folder", "children": []},
                {"type": "link", "name": "Корзина", "deeplink": "app://cart"}
              ]
            }
            """.trimIndent()
        )

        val folder = data.favorites[0] as FavoriteFolder
        assertEquals("Работа", folder.name)
        assertFalse(folder.expanded)
        assertEquals(
            listOf(
                FavoriteLink("Профиль", "app://profile"),
                FavoriteLink("app://empty-name", "app://empty-name"),
                FavoriteFolder("вложенная"),
            ),
            folder.children,
        )
        val unnamed = data.favorites[1] as FavoriteFolder
        assertEquals("Без названия", unnamed.name)
        assertTrue(unnamed.expanded)
        assertEquals(FavoriteLink("Корзина", "app://cart"), data.favorites[2])
    }

    @Test
    fun `encode and decode roundtrip`() {
        val original = DeeplinkData(
            history = mutableListOf("myapp://open?name=Тест&id=1"),
            favorites = mutableListOf(
                FavoriteFolder(
                    name = "Папка",
                    expanded = false,
                    children = mutableListOf(FavoriteLink("Ссылка", "myapp://open/«x»")),
                ),
                FavoriteLink("Корень", "myapp://root"),
            ),
        )

        val encoded = DeeplinkJson.encode(original)
        assertTrue(encoded.contains("myapp://open?name=Тест&id=1"))
        assertEquals(original, DeeplinkJson.decode(encoded))
    }

    @Test
    fun `import requires favorites field and valid json`() {
        assertThrows(IllegalArgumentException::class.java) {
            DeeplinkJson.decodeImport("""{"history": ["app://one"]}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DeeplinkJson.decodeImport("not json")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DeeplinkJson.decodeImport("""{"version": 2, "history": ["app://one"]}""")
        }
        val ok = DeeplinkJson.decodeImport("""{"version": 2, "favorites": []}""")
        assertTrue(ok.favorites.isEmpty())
    }
}
