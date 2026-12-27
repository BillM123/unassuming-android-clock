package non.finite.time.vortex.core.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmShuffleTest {

    private val zone = ZoneId.of("Europe/London")

    /** A Monday. */
    private val start = LocalDate.of(2026, 3, 2)
    private val weekdays = DayOfWeek.entries.take(5).toSet()
    private val everyDay = DayOfWeek.entries.toSet()

    private fun sevenOn(date: LocalDate): Long = date.atTime(7, 0).atZone(zone).toInstant().toEpochMilli()

    private fun alarm(
        id: String,
        days: Set<DayOfWeek> = weekdays,
        hour: Int = 7,
        on: Boolean = true,
        setAt: Long = sevenOn(start.minusDays(30)),
        snoozedUntil: Long? = null,
    ) = Alarm(TimerId(id), hour, 0, days, on, setAtWallMs = setAt, snoozedUntilWallMs = snoozedUntil)

    private fun ids(n: Int) = (0 until n).map { ('a' + it).toString() }

    /** What rings at 7:00 on each of [days] days from [from], as the alarm firing for it would find it. */
    private fun draws(alarms: List<Alarm>, days: Int = 365, from: LocalDate = start): List<TimerId> =
        (0 until days).map { from.plusDays(it.toLong()) }.mapNotNull { date ->
            val at = sevenOn(date)
            drawFrom(alarms, dueAt(alarms, at, zone), at, zone)
        }

    @Test
    fun `nothing due draws nothing, and one alarm rings itself`() {
        val at = sevenOn(start)
        assertNull(drawFrom(emptyList(), emptyList(), at, zone))
        assertEquals(TimerId("a"), drawFrom(listOf(alarm("a")), listOf(TimerId("a")), at, zone))
    }

    @Test
    fun `every alarm of a set rings once in each round`() {
        for (n in listOf(2, 3, 5, 10)) {
            val drawn = draws(ids(n).map { alarm(it) })
            // The rounds are counted from a fixed date, so the year starts somewhere inside one.
            val aligned = (0 until n).any { offset ->
                drawn.drop(offset).chunked(n).filter { it.size == n }.all { it.toSet().size == n }
            }
            assertTrue("rounds of $n", aligned)
        }
    }

    @Test
    fun `no alarm rings twice running, across rounds and weekends too`() {
        for (n in listOf(2, 3, 5, 10)) {
            val drawn = draws(ids(n).map { alarm(it) })
            drawn.zipWithNext().forEach { (before, after) -> assertNotEquals("set of $n", before, after) }
        }
    }

    @Test
    fun `the same ring draws the same alarm, whatever order the set comes in`() {
        val alarms = ids(4).map { alarm(it) }
        val at = sevenOn(start.plusDays(2))
        val due = dueAt(alarms, at, zone)
        val drawn = drawFrom(alarms, due, at, zone)
        assertEquals(drawn, drawFrom(alarms, due.reversed(), at, zone))
        assertEquals(drawn, drawFrom(alarms.shuffled(), due.shuffled(), at, zone))
    }

    @Test
    fun `weekday and daily alarms at one time are a pair on weekdays, and the daily one alone at weekends`() {
        val alarms = listOf(alarm("a", weekdays), alarm("b", everyDay))
        val byDate = (0 until 70).map { start.plusDays(it.toLong()) }.associateWith { date ->
            val at = sevenOn(date)
            drawFrom(alarms, dueAt(alarms, at, zone), at, zone)
        }
        byDate.filterKeys { it.dayOfWeek !in weekdays }.values.forEach { assertEquals(TimerId("b"), it) }
        // The pair's own rings alternate, Friday to Monday included: the weekend is not its.
        byDate.filterKeys { it.dayOfWeek in weekdays }.values.zipWithNext().forEach { (before, after) ->
            assertNotEquals(before, after)
        }
    }

    @Test
    fun `a snooze brings back the snoozed alarm, whatever else falls on its minute`() {
        val at = sevenOn(start)
        val alarms = listOf(alarm("a", everyDay), alarm("b", everyDay, hour = 6, snoozedUntil = at))
        assertEquals(listOf(TimerId("a"), TimerId("b")), dueAt(alarms, at, zone).sortedBy { it.value })
        repeat(3) { assertEquals(TimerId("b"), drawFrom(alarms, dueAt(alarms, at, zone), at, zone)) }
    }

    @Test
    fun `an alarm switched off for a while comes back to where the rotation would have been`() {
        val all = ids(3).map { alarm(it) }
        val afterBreak = start.plusDays(21)
        val withBreak = all.map { if (it.id.value == "c") it.copy(setAtWallMs = sevenOn(afterBreak.minusDays(1))) else it }
        assertEquals(draws(all, 60, afterBreak), draws(withBreak, 60, afterBreak))
    }

    @Test
    fun `a chosen winner rings, and the alarm it took the ring from gets the winner's next turn`() {
        val plain = ids(3).map { alarm(it) }
        // Weekdays only, so index the rings rather than the dates.
        val rings = (0 until 90).map { start.plusDays(it.toLong()) }.filter { it.dayOfWeek in weekdays }
        fun drawOn(alarms: List<Alarm>, date: LocalDate) = sevenOn(date).let { drawFrom(alarms, dueAt(alarms, it, zone), it, zone) }
        val before = rings.map { drawOn(plain, it) }
        val choiceRing = 10
        val taken = before[choiceRing]
        val winner = plain.map { it.id }.first { it != taken }
        val chosen = plain.map { if (it.id == winner) it.copy(winsAtWallMs = sevenOn(rings[choiceRing])) else it }
        val after = rings.map { drawOn(chosen, it) }

        assertEquals(winner, after[choiceRing])
        val payback = (choiceRing + 1 until rings.size).first { before[it] == winner }
        assertEquals(taken, after[payback])
        // Everything else is as the count had it, so over the stretch each rang as often as before.
        (rings.indices - setOf(choiceRing, payback)).forEach { assertEquals(before[it], after[it]) }
    }

    @Test
    fun `a choice left on a past ring does not keep paying back`() {
        val plain = ids(2).map { alarm(it) }
        val longAgo = sevenOn(start.minusDays(200))
        val chosen = plain.map { if (it.id.value == "a") it.copy(winsAtWallMs = longAgo) else it }
        assertEquals(draws(plain, 60), draws(chosen, 60))
    }

    @Test
    fun `the page's set is the next ring's, with the others at its time apart`() {
        val a = alarm("a", weekdays)
        val b = alarm("b", everyDay)
        val c = alarm("c", setOf(DayOfWeek.SATURDAY))
        val friday = start.plusDays(4)
        val now = sevenOn(friday) - 60_000
        val set = alarmSetOf(b, listOf(a, b, c), now, zone)
        assertEquals(listOf("a", "b"), set.members.map { it.value }.sorted())
        assertEquals(listOf(TimerId("c")), set.elsewhere)
        assertNull(set.winner)
        val chosen = alarmSetOf(b, listOf(a.copy(winsAtWallMs = sevenOn(friday)), b, c), now, zone)
        assertEquals(TimerId("a"), chosen.winner)
    }

    @Test
    fun `a set with a one-time alarm in it draws one of its own, the same each time`() {
        val ring = start.plusDays(3)
        val alarms = listOf(alarm("a", days = emptySet(), setAt = sevenOn(ring.minusDays(1))), alarm("b", everyDay))
        val at = sevenOn(ring)
        val due = dueAt(alarms, at, zone)
        assertEquals(2, due.size)
        val drawn = drawFrom(alarms, due, at, zone)
        assertTrue(drawn in due)
        repeat(3) { assertEquals(drawn, drawFrom(alarms, due, at, zone)) }
    }
}
