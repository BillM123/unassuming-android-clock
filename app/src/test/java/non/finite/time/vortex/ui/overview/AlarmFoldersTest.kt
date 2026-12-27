package non.finite.time.vortex.ui.overview

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import non.finite.time.vortex.core.model.AlarmGroup
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** PLAN §22: an alarm group in the list is its folder, then its members only while unrolled. */
class AlarmFoldersTest {
    private fun row(id: String, folder: String? = null) =
        OverviewRow(TimerId(id), Icons.Filled.Alarm, id, colour = null, RowTime.Alarm(null), on = true, folder = folder)

    private val rows = listOf(row("a"), row("m1", "g"), row("b"), row("m2", "g"), row("c"))
    private val group = OverviewGroup(TimerKind.ALARM, rows, folders = mapOf("g" to AlarmGroup("g", true, listOf(TimerId("m1"), TimerId("m2")))))

    private fun List<FolderEntry>.described() = map { entry ->
        when (entry) {
            is FolderEntry.Header -> "folder ${entry.folder.id}${if (entry.open) " open" else ""}"
            is FolderEntry.Member -> entry.row.id.value + (entry.slice?.let { " $it" } ?: "")
        }
    }

    @Test
    fun `folded, a group is its folder at its first member's place`() {
        assertEquals(listOf("a", "folder g", "b", "c"), folderEntries(group) { false }.described())
    }

    @Test
    fun `unrolled, its members follow it together, the last closing the outline`() {
        assertEquals(
            listOf("a", "folder g open", "m1 Middle", "m2 Bottom", "b", "c"),
            folderEntries(group) { true }.described(),
        )
    }

    @Test
    fun `a member whose group is not known is a plain row`() {
        val stray = OverviewGroup(TimerKind.ALARM, listOf(row("x", "lost")))
        assertEquals(listOf("x"), folderEntries(stray) { true }.described())
    }
}
