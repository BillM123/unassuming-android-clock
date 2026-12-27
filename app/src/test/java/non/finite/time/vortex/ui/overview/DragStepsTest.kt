package non.finite.time.vortex.ui.overview

import non.finite.time.vortex.core.model.TimerId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** PLAN §22: a row dragged through alarm groups, entering and leaving them at either end. */
class DragStepsTest {
    // a, then group g (g1, g2), then b, then group h (h1), then c.
    private val order = listOf("a", "g1", "g2", "b", "h1", "c").map(::TimerId)
    private val folders = mapOf("g1" to "g", "g2" to "g", "h1" to "h")
    private fun folderOf(id: TimerId) = folders[id.value]
    private fun ids(step: DragStep?) = step?.order?.map { it.value }
    private fun passes(step: DragStep?) = step?.passes?.map { it.value }

    @Test
    fun `down into an unrolled group, past its folder, keeping the order`() {
        val step = rowStep(order, ::folderOf, TimerId("a"), null, { true }, down = true)
        assertEquals(ids(DragStep(order, "g", emptyList())), ids(step))
        assertEquals("g", step?.folder)
        assertEquals(listOf("folder:g"), passes(step))
    }

    @Test
    fun `within a group, a member trades places with the next`() {
        val step = rowStep(order, ::folderOf, TimerId("g1"), "g", { true }, down = true)
        assertEquals(listOf("a", "g2", "g1", "b", "h1", "c"), ids(step))
        assertEquals("g", step?.folder)
    }

    @Test
    fun `out across the bottom edge, nothing passes`() {
        val step = rowStep(order, ::folderOf, TimerId("g2"), "g", { true }, down = true)
        assertEquals(order.map { it.value }, ids(step))
        assertNull(step?.folder)
        assertEquals(emptyList<String>(), passes(step))
    }

    @Test
    fun `out across the top, the folder passes beneath it`() {
        val step = rowStep(order, ::folderOf, TimerId("g1"), "g", { true }, down = false)
        assertNull(step?.folder)
        assertEquals(listOf("folder:g"), passes(step))
    }

    @Test
    fun `up into an unrolled group across its bottom edge`() {
        val step = rowStep(order, ::folderOf, TimerId("b"), null, { true }, down = false)
        assertEquals("g", step?.folder)
        assertEquals(emptyList<String>(), passes(step))
    }

    @Test
    fun `a folded group is passed whole, never entered`() {
        val down = rowStep(order, ::folderOf, TimerId("a"), null, { false }, down = true)
        assertEquals(listOf("g1", "g2", "a", "b", "h1", "c"), ids(down))
        assertNull(down?.folder)
        val up = rowStep(order, ::folderOf, TimerId("b"), null, { false }, down = false)
        assertEquals(listOf("a", "b", "g1", "g2", "h1", "c"), ids(up))
    }

    @Test
    fun `no step past either end`() {
        assertNull(rowStep(order, ::folderOf, TimerId("a"), null, { true }, down = false))
        assertNull(rowStep(order, ::folderOf, TimerId("c"), null, { true }, down = true))
    }

    @Test
    fun `a whole group passes a row, and another group whole`() {
        val pastRow = groupStep(order, ::folderOf, "g", { true }, down = true)
        assertEquals(listOf("a", "b", "g1", "g2", "h1", "c"), ids(pastRow))
        val pastGroup = groupStep(ids(pastRow)!!.map(::TimerId), ::folderOf, "g", { true }, down = true)
        assertEquals(listOf("a", "b", "h1", "g1", "g2", "c"), ids(pastGroup))
        assertEquals(listOf("folder:h", "h1"), passes(pastGroup))
        assertEquals(listOf("g1", "g2", "a", "b", "h1", "c"), ids(groupStep(order, ::folderOf, "g", { true }, down = false)))
    }

    @Test
    fun `a drag goes by the order shown, each group's members together`() {
        val mixed = listOf("g1", "a", "g2", "b").map(::TimerId)
        assertEquals(listOf("g1", "g2", "a", "b"), gathered(mixed, ::folderOf).map { it.value })
    }

    @Test
    fun `a group that is the whole list can be left at either end`() {
        val alone = listOf("g1", "g2").map(::TimerId)
        val down = rowStep(alone, ::folderOf, TimerId("g2"), "g", { true }, down = true)
        assertNull(down?.folder)
        assertEquals(emptyList<String>(), passes(down))
        val up = rowStep(alone, ::folderOf, TimerId("g1"), "g", { true }, down = false)
        assertNull(up?.folder)
        assertEquals(listOf("folder:g"), passes(up))
    }

    @Test
    fun `out of the group at the list's end, nothing further`() {
        val alone = listOf("g1", "g2").map(::TimerId)
        assertNull(rowStep(alone, ::folderOf, TimerId("g2"), null, { true }, down = true))
        assertNull(rowStep(alone, ::folderOf, TimerId("g1"), null, { true }, down = false))
    }
}
