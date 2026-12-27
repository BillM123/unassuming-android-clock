package non.finite.time.vortex.ui.dock

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [colour] Which two pages' colours the dock and the background mix (PLAN §18.2): the neighbours of a
 * swipe, or — during a dock tap's jump of more than one page — the jump's two ends.
 */
class SchemeBlendTest {

    private fun assertBlend(from: Int, to: Int, t: Float, actual: SchemeBlend) {
        assertEquals(from, actual.from)
        assertEquals(to, actual.to)
        assertEquals(t, actual.t, 0.0001f)
    }

    @Test
    fun `a swipe mixes the two pages either side`() {
        assertBlend(0, 1, 0.25f, schemeBlend(0.25f, pages = 3, jump = null))
    }

    @Test
    fun `a jump across a page mixes its ends, by how far along it is`() {
        // Halfway from page 0 to page 2 is page 1 itself, but the colours are halfway from 0 to 2.
        assertBlend(0, 2, 0.5f, schemeBlend(1f, pages = 3, jump = 0 to 2))
        assertBlend(2, 0, 0.25f, schemeBlend(1.5f, pages = 3, jump = 2 to 0))
    }

    @Test
    fun `a jump to the next page is just a swipe`() {
        assertBlend(1, 2, 0.4f, schemeBlend(1.4f, pages = 3, jump = 1 to 2))
    }

    @Test
    fun `a settled page mixes nothing`() {
        assertBlend(2, 2, 0f, schemeBlend(2f, pages = 3, jump = null))
    }
}
