package eu.kanade.tachiyomi.ui.home

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NavigationLayoutTest {
    @Test
    fun minimalDefaultsKeepDiscoveryAndOfflineReachable() {
        assertEquals(listOf("library", "offline", "explore", "queue"),
            NavigationLayout.drawer.filter { it.visible }.map { it.id })
        assertEquals(listOf("continue", "recent", "updated"), NavigationLayout.home.filter { it.visible }.map { it.id })
    }

    @Test
    fun dragAndHideSurviveSerialization() {
        val moved = NavigationLayout.move(NavigationLayout.drawer, 1, 0).map { it.copy(visible = it.id == "offline") }
        assertEquals(moved, NavigationLayout.decode(NavigationLayout.encode(moved), NavigationLayout.drawer))
        assertEquals("offline", moved.first().id)
        assertEquals(moved, NavigationLayout.move(moved, -1, moved.size))
    }

    @Test
    fun obsoleteAndDuplicateItemsDoNotRemoveNewOptions() {
        val items = NavigationLayout.decode("!recent,dead,recent,updated", NavigationLayout.home)
        assertEquals(listOf("recent", "updated", "continue", "suggestions"), items.map { it.id })
        assertFalse(items.first().visible)
        assertTrue(items[2].visible)
    }

    @Test
    fun resetOverridesLegacyHiddenShelves() {
        val hidden = setOf("updated")
        assertFalse(NavigationLayout.decode("", NavigationLayout.home, hidden).first { it.id == "updated" }.visible)
        val explicit = NavigationLayout.encode(NavigationLayout.home)
        assertEquals(NavigationLayout.home, NavigationLayout.decode(explicit, NavigationLayout.home, hidden))
    }
}
