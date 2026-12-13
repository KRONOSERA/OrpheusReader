package eu.kanade.domain.source.interactor

internal fun sourceRanks(ids: List<Long>): Map<Long, Int> =
    ids.distinct().withIndex().associate { it.value to it.index }

/** Preserve ranks of temporarily uninstalled extensions, including after a backup restore. */
internal fun mergeSiteOrder(saved: List<Long>, visible: List<Long>): List<Long> {
    val next = visible.distinct()
    val present = next.toHashSet()
    val remaining = next.iterator()
    return buildList {
        saved.distinct().forEach { id -> add(if (id in present) remaining.next() else id) }
        remaining.forEach { add(it) }
    }
}

internal fun moveSite(order: List<Long>, from: Long, to: Long): List<Long> {
    val start = order.indexOf(from)
    val end = order.indexOf(to)
    if (start < 0 || end < 0 || start == end) return order
    return order.toMutableList().apply { add(end, removeAt(start)) }
}
