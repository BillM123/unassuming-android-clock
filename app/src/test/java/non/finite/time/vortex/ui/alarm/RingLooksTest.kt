package non.finite.time.vortex.ui.alarm

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RingLooksTest {

    @Test
    fun `every look is found by its own key`() {
        RingLooks.forEach { look -> assertEquals(look.key, ringLookFor(look.key, Random(0)).key) }
    }

    @Test
    fun `no choice, and one no build knows any more, are the default`() {
        assertEquals(DefaultRingLook.key, ringLookFor(null, Random(0)).key)
        assertEquals(DefaultRingLook.key, ringLookFor("since-removed", Random(0)).key)
    }

    @Test
    fun `a surprise is one of the looks, and the same one for the same ring`() {
        val keys = RingLooks.map { it.key }
        val picked = ringLookFor(SurpriseRingLook, Random(42)).key
        assertTrue(picked in keys)
        assertEquals(picked, ringLookFor(SurpriseRingLook, Random(42)).key)
    }

    @Test
    fun `keys are distinct and none is the surprise`() {
        val keys = RingLooks.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(SurpriseRingLook !in keys)
    }
}
