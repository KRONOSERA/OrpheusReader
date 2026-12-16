package eu.kanade.tachiyomi.ui.home

internal data class LayoutItem(val id: String, val visible: Boolean = true)

internal object NavigationLayout {
    val drawer = listOf("library", "offline", "explore", "queue").map { LayoutItem(it) } +
        listOf("history", "updates", "sites", "extensions", "local", "smart", "stats", "themes")
            .map { LayoutItem(it, false) }
    val home = listOf(LayoutItem("continue"), LayoutItem("recent"), LayoutItem("updated"), LayoutItem("suggestions", false))

    fun decode(raw: String, defaults: List<LayoutItem>, legacyHidden: Set<String> = emptySet()): List<LayoutItem> {
        val remaining = defaults.associateBy { it.id }.toMutableMap()
        val ordered = raw.split(',').mapNotNull { value ->
            remaining.remove(value.removePrefix("!"))?.copy(visible = !value.startsWith("!"))
        }
        return ordered + remaining.values.map {
            if (raw.isBlank() && it.id in legacyHidden) it.copy(visible = false) else it
        }
    }

    fun encode(items: List<LayoutItem>) = items.joinToString(",") { if (it.visible) it.id else "!" + it.id }

    fun move(items: List<LayoutItem>, from: Int, to: Int): List<LayoutItem> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }
}
