package non.finite.time.vortex.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Test

class StoredSwitchTest {
    private val written = mutableListOf<Boolean>()
    private val switch = StoredSwitch(initial = true) { written += it }

    @Test
    fun `a set moves at once and is written`() {
        switch.set(false)
        assertEquals(false, switch.value)
        assertEquals(listOf(false), written)
    }

    @Test
    fun `setting what it already is writes nothing`() {
        switch.set(true)
        assertEquals(emptyList<Boolean>(), written)
    }

    @Test
    fun `stored values from taps faster than the store do not flick it back`() {
        switch.set(false)
        switch.set(true)
        switch.stored(false) // the first write, arriving after the second tap
        assertEquals(true, switch.value)
        switch.stored(true)
        assertEquals(true, switch.value)
    }

    @Test
    fun `with nothing asked, the stored value is taken`() {
        switch.stored(false)
        assertEquals(false, switch.value)
    }
}
