package com.nikcapko.deeplinker

import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.ui.FavoritesDropRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.TreePath

class FavoritesDropRulesTest {

    private fun root() = DefaultMutableTreeNode("Избранное")
    private fun folder(name: String) = DefaultMutableTreeNode(FavoriteFolder(name))
    private fun link(name: String) = DefaultMutableTreeNode(FavoriteLink(name, "app://$name"))

    @Test
    fun `link can be moved into folder`() {
        val root = root()
        val work = folder("Работа").also { root.add(it) }
        val cart = link("Корзина").also { root.add(it) }

        val target = FavoritesDropRules.resolve(
            source = cart,
            root = root,
            dropPath = TreePath(work.path),
            childIndex = -1,
        )

        assertEquals(work, target?.parent)
        assertEquals(0, target?.index)
    }

    @Test
    fun `link can be moved back from folder to root after folders`() {
        val root = root()
        val work = folder("Работа").also { root.add(it) }
        val profile = link("Профиль").also { work.add(it) }
        val cart = link("Корзина").also { root.add(it) }

        val target = FavoritesDropRules.resolve(
            source = profile,
            root = root,
            dropPath = TreePath(root.path),
            childIndex = 0,
        )

        assertEquals(root, target?.parent)
        // Папки корня остаются выше ссылок: ссылка встаёт в начало блока ссылок.
        assertEquals(1, target?.index)
        assertEquals(cart, root.getChildAt(1) as DefaultMutableTreeNode)
    }

    @Test
    fun `folders reorder in root and can be dropped into folder`() {
        val root = root()
        val first = folder("Первая").also { root.add(it) }
        val second = folder("Вторая").also { root.add(it) }
        val cart = link("Корзина").also { root.add(it) }

        val target = FavoritesDropRules.resolve(
            source = first,
            root = root,
            dropPath = TreePath(root.path),
            childIndex = 2,
        )
        assertEquals(root, target?.parent)
        assertEquals(1, target?.index)

        val intoFolder = FavoritesDropRules.resolve(
            source = first,
            root = root,
            dropPath = TreePath(second.path),
            childIndex = -1,
        )
        assertEquals(second, intoFolder?.parent)
        assertEquals(0, intoFolder?.index)

        val ontoLink = FavoritesDropRules.resolve(
            source = first,
            root = root,
            dropPath = TreePath(cart.path),
            childIndex = -1,
        )
        assertNull(ontoLink)
    }

    @Test
    fun `folders inside folder stay above links`() {
        val root = root()
        val parent = folder("Родитель").also { root.add(it) }
        val childFolder = folder("Дочерняя").also { parent.add(it) }
        val parentLink = link("Ссылка").also { parent.add(it) }
        val other = folder("Другая").also { root.add(it) }

        val target = FavoritesDropRules.resolve(
            source = other,
            root = root,
            dropPath = TreePath(parent.path),
            childIndex = 2,
        )

        assertEquals(parent, target?.parent)
        assertEquals(1, target?.index)
        assertEquals(childFolder, parent.getChildAt(0) as DefaultMutableTreeNode)
        assertEquals(parentLink, parent.getChildAt(1) as DefaultMutableTreeNode)
    }

    @Test
    fun `folder cannot be dropped into itself or its descendant`() {
        val root = root()
        val parent = folder("Родитель").also { root.add(it) }
        val child = folder("Дочерняя").also { parent.add(it) }

        val intoSelf = FavoritesDropRules.resolve(
            source = parent,
            root = root,
            dropPath = TreePath(parent.path),
            childIndex = -1,
        )
        assertNull(intoSelf)

        val intoDescendant = FavoritesDropRules.resolve(
            source = parent,
            root = root,
            dropPath = TreePath(child.path),
            childIndex = -1,
        )
        assertNull(intoDescendant)
    }

    @Test
    fun `link cannot be dropped onto another link and no-op moves are ignored`() {
        val root = root()
        val work = folder("Работа").also { root.add(it) }
        val first = link("Первая").also { work.add(it) }
        val second = link("Вторая").also { work.add(it) }

        val ontoLink = FavoritesDropRules.resolve(
            source = first,
            root = root,
            dropPath = TreePath(second.path),
            childIndex = -1,
        )
        assertNull(ontoLink)

        val noOp = FavoritesDropRules.resolve(
            source = first,
            root = root,
            dropPath = TreePath(work.path),
            childIndex = 0,
        )
        assertNull(noOp)
    }

    @Test
    fun `links reorder inside folder`() {
        val root = root()
        val work = folder("Работа").also { root.add(it) }
        val first = link("Первая").also { work.add(it) }
        val second = link("Вторая").also { work.add(it) }

        val target = FavoritesDropRules.resolve(
            source = second,
            root = root,
            dropPath = TreePath(work.path),
            childIndex = 0,
        )

        assertEquals(work, target?.parent)
        assertEquals(0, target?.index)
        assertEquals(first, work.getChildAt(0) as DefaultMutableTreeNode)
    }
}
