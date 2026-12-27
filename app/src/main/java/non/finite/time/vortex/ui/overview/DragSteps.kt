package non.finite.time.vortex.ui.overview

import non.finite.time.vortex.core.model.TimerId

/**
 * One step of a drag in the overview (PLAN §22): the order after it, the alarm group the dragged row
 * would land in, and how far the row's place moves — [shift] in the drag's direction, whose items it
 * passes are named by [passes]; none for a step across a group's bottom edge, which moves no row and
 * only puts the edge on the other side of it.
 */
internal data class DragStep(
    val order: List<TimerId>,
    val folder: String?,
    /** The items the row's place moves past: row ids, and a folder's own row as [folderKey]. Empty: no move. */
    val passes: List<TimerId>,
)

/**
 * The next step of [dragged], a row, [down] or up through [order], which holds every row of its kind
 * group in the list's order. [folder] is the group the row would land in now; [folderOf] says the
 * others', which do not change; [open] whether a group is unrolled. Null at the end of the list.
 *
 * A group's members stay together: the row passes a fellow member by trading places; leaves its group
 * across the top, where the folder's row then passes beneath it, or across the bottom, where nothing
 * passes and the outline's edge moves above it; and enters an unrolled group the same two ways. A
 * folded group it passes whole, folder and all: it is not entered folded.
 */
internal fun rowStep(
    order: List<TimerId>,
    folderOf: (TimerId) -> String?,
    dragged: TimerId,
    folder: String?,
    open: (String) -> Boolean,
    down: Boolean,
): DragStep? {
    val at = order.indexOf(dragged)
    if (at < 0) return null
    val next = order.getOrNull(if (down) at + 1 else at - 1)
    val nextFolder = next?.let(folderOf)
    if (folder != null) {
        if (next != null && nextFolder == folder) {
            return DragStep(order.swapped(at, if (down) at + 1 else at - 1), folder, listOf(next))
        }
        // Out of its group: down, past the outline's edge; up, past the folder's own row. At the list's
        // end too, where there is no row beyond but the group can still be left.
        return DragStep(order, null, if (down) emptyList() else listOf(folderKey(folder)))
    }
    if (next == null) return null
    if (nextFolder != null) {
        if (open(nextFolder)) {
            // In: down, past the folder's own row; up, past the outline's bottom edge.
            return DragStep(order, nextFolder, if (down) listOf(folderKey(nextFolder)) else emptyList())
        }
        val block = order.runAt(if (down) at + 1 else at - 1, down) { folderOf(it) == nextFolder }
        val to = if (down) block.last else block.first
        return DragStep(order.moved(at, to), null, listOf(folderKey(nextFolder)))
    }
    return DragStep(order.swapped(at, if (down) at + 1 else at - 1), null, listOf(next))
}

/**
 * The next step of a whole alarm group, [group], carried by its folder, folded: past the next row, or
 * past the next group whole — its folder and, unrolled, its members. Null at the end of the list.
 */
internal fun groupStep(
    order: List<TimerId>,
    folderOf: (TimerId) -> String?,
    group: String,
    open: (String) -> Boolean,
    down: Boolean,
): DragStep? {
    val own = order.indices.filter { folderOf(order[it]) == group }
    if (own.isEmpty()) return null
    val beside = if (down) own.last() + 1 else own.first() - 1
    val next = order.getOrNull(beside) ?: return null
    val nextFolder = folderOf(next)
    val passed = if (nextFolder == null) {
        listOf(beside)
    } else {
        order.runAt(beside, down) { folderOf(it) == nextFolder }.toList()
    }
    val members = own.map { order[it] }
    val rest = order.filterIndexed { i, _ -> i !in own }
    val insertAt = if (down) rest.indexOf(order[passed.max()]) + 1 else rest.indexOf(order[passed.min()])
    val moved = rest.toMutableList().apply { addAll(insertAt, members) }
    val passes = if (nextFolder == null) {
        listOf(next)
    } else {
        listOf(folderKey(nextFolder)) + if (open(nextFolder)) passed.map { order[it] } else emptyList()
    }
    return DragStep(moved, group, passes)
}

/**
 * [order] as the list shows it: each alarm group's members together at its first member's place. Sorted
 * by time, a group's members and other alarms for the same minute can lie between one another in the
 * registry; a drag reckoned on that order took a member's neighbour on screen for an outsider.
 */
internal fun gathered(order: List<TimerId>, folderOf: (TimerId) -> String?): List<TimerId> {
    val done = mutableSetOf<String>()
    return buildList {
        for (id in order) {
            val folder = folderOf(id)
            when {
                folder == null -> add(id)
                done.add(folder) -> addAll(order.filter { folderOf(it) == folder })
            }
        }
    }
}

private fun List<TimerId>.swapped(a: Int, b: Int) = toMutableList().apply { add(b, removeAt(a)) }

private fun List<TimerId>.moved(from: Int, to: Int) = toMutableList().apply { add(to, removeAt(from)) }

/** The indices of the run of items matching [inRun] that starts at [start], going [down] or up. */
private fun List<TimerId>.runAt(start: Int, down: Boolean, inRun: (TimerId) -> Boolean): IntRange {
    var end = start
    val step = if (down) 1 else -1
    while (getOrNull(end + step)?.let(inRun) == true) end += step
    return if (down) start..end else end..start
}
