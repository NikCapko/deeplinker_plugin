package com.nikcapko.deeplinker

import com.nikcapko.deeplinker.model.DeeplinkData
import com.nikcapko.deeplinker.model.DeeplinkXml
import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeeplinkXmlTest {

    @Test
    fun `encode and decode roundtrip`() {
        val original = DeeplinkData(
            favorites = mutableListOf(
                FavoriteFolder(
                    name = "Папка",
                    children = mutableListOf(
                        FavoriteLink("Ссылка", "myapp://open/«x»"),
                        FavoriteLink("С амперсандом", "myapp://a?b=1&c=2"),
                    ),
                ),
                FavoriteLink("Корень", "myapp://root"),
            ),
        )

        val encoded = DeeplinkXml.encode(original)
        assertTrue(encoded.contains("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"))
        assertTrue(encoded.contains("<project version=\"4\">"))
        assertTrue(encoded.contains("<component name=\"Deeplinker\">"))
        val favorites = encoded.substringAfter("<favorites>").substringBefore("</favorites>")
        assertTrue(favorites.contains("<folder name=\"Папка\">"))
        assertFalse(favorites.contains("expanded"))
        assertFalse(encoded.contains("folderStates"))
        assertFalse(encoded.contains("<history>"))
        assertEquals(original, DeeplinkXml.decode(encoded))
    }

    @Test
    fun `history is encoded and decoded separately`() {
        val original = listOf("myapp://open?name=Тест&id=1", "myapp://second")
        val encoded = DeeplinkXml.encodeHistory(original)

        assertTrue(encoded.contains("<component name=\"DeeplinkerHistory\">"))
        assertTrue(encoded.contains("myapp://open?name=Тест&amp;id=1"))
        assertEquals(original, DeeplinkXml.decodeHistory(encoded))
    }

    @Test
    fun `folder states are encoded and decoded separately and override legacy attribute`() {
        val original = DeeplinkData(
            favorites = mutableListOf(
                FavoriteFolder(
                    name = "Первая",
                    expanded = false,
                    children = mutableListOf(FavoriteLink("Ссылка", "app://one")),
                ),
                FavoriteFolder(name = "Вторая", expanded = true),
            ),
        )

        val encodedStates = DeeplinkXml.encodeFolderStates(original.favorites)
        assertTrue(encodedStates.contains("<component name=\"DeeplinkerFolderStates\">"))
        assertEquals(
            mapOf("Первая" to false, "Вторая" to true),
            DeeplinkXml.decodeFolderStates(encodedStates),
        )

        val legacyData = DeeplinkXml.decode(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="Deeplinker">
                <favorites>
                  <folder name="Первая" expanded="true">
                    <link name="Ссылка" deeplink="app://one" />
                  </folder>
                  <folder name="Вторая" expanded="true" />
                </favorites>
                <folderStates>
                  <folder name="Первая" expanded="false" />
                </folderStates>
              </component>
            </project>
            """.trimIndent(),
        )

        assertFalse((legacyData.favorites[0] as FavoriteFolder).expanded)
        assertTrue((legacyData.favorites[1] as FavoriteFolder).expanded)
    }

    @Test
    fun `decode skips invalid entries and applies defaults`() {
        val data = DeeplinkXml.decode(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="Deeplinker">
                <history>
                  <deeplink value="app://one" />
                  <deeplink value="  " />
                  <other value="ignored" />
                </history>
                <favorites>
                  <folder name="Работа">
                    <link name="Профиль" deeplink="app://profile" />
                    <link deeplink="app://no-name" />
                    <link name="Пустая" deeplink="  " />
                    <folder name="вложенная" />
                  </folder>
                  <folder>
                    <link name="Ссылка" deeplink="app://link" />
                  </folder>
                  <link name="Корзина" deeplink="app://cart" />
                  <link name="Без ссылки" />
                  <unknown />
                </favorites>
              </component>
            </project>
            """.trimIndent(),
        )

        assertEquals(listOf("app://one"), data.history)
        assertEquals(3, data.favorites.size)
        val work = data.favorites[0] as FavoriteFolder
        assertEquals("Работа", work.name)
        assertTrue(work.expanded)
        assertEquals(
            listOf(
                FavoriteLink("Профиль", "app://profile"),
                FavoriteLink("app://no-name", "app://no-name"),
                FavoriteFolder("вложенная"),
            ),
            work.children,
        )
        val unnamed = data.favorites[1] as FavoriteFolder
        assertEquals("Без названия", unnamed.name)
        assertTrue(unnamed.expanded)
        assertEquals(FavoriteLink("Корзина", "app://cart"), data.favorites[2])
    }

    @Test
    fun `invalid xml throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            DeeplinkXml.decode("<project><broken")
        }
    }

    @Test
    fun `missing component returns empty data`() {
        val data = DeeplinkXml.decode("""<project version="4"><component name="Other" /></project>""")
        assertTrue(data.history.isEmpty())
        assertTrue(data.favorites.isEmpty())
    }
}
