package com.nikcapko.deeplinker

import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.model.FavoriteNode
import com.nikcapko.deeplinker.ui.FavoritesFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesFilterTest {

    private val cart = FavoriteLink("Корзина", "app://shop/cart")
    private val profile = FavoriteLink("Профиль", "app://user/profile")
    private val orders = FavoriteLink("Заказы", "app://shop/orders")
    private val shop = FavoriteFolder("Магазин", children = mutableListOf(cart, orders))
    private val account = FavoriteFolder("Аккаунт", children = mutableListOf(profile))
    private val nodes: List<FavoriteNode> = listOf(shop, account)

    @Test
    fun `empty query returns all nodes`() {
        assertEquals(nodes, FavoritesFilter.filter(nodes, ""))
        assertEquals(nodes, FavoritesFilter.filter(nodes, "   "))
    }

    @Test
    fun `link matches by name or deeplink ignoring case`() {
        val byName = FavoritesFilter.filter(listOf(cart, profile), "КОРЗ")
        assertEquals(listOf(cart), byName)
        val byDeeplink = FavoritesFilter.filter(listOf(cart, profile), "USER")
        assertEquals(listOf(profile), byDeeplink)
    }

    @Test
    fun `folder shows only matching links`() {
        val result = FavoritesFilter.filter(nodes, "shop")
        assertEquals(1, result.size)
        val folder = result.single() as FavoriteFolder
        assertEquals("Магазин", folder.name)
        assertEquals(listOf(cart, orders), folder.children)
    }

    @Test
    fun `folder matching by name shows all children`() {
        val result = FavoritesFilter.filter(nodes, "аккаунт")
        val folder = result.single() as FavoriteFolder
        assertEquals(listOf(profile), folder.children)
    }

    @Test
    fun `empty folders hidden when nothing matches`() {
        assertTrue(FavoritesFilter.filter(nodes, "нет-такого").isEmpty())
    }
}
