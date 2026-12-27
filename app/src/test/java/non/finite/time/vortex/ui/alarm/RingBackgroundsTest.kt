package non.finite.time.vortex.ui.alarm

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RingBackgroundsTest {

    @Test
    fun `every background is found by its own key, and an unknown one is the default`() {
        RingBackgrounds.forEach { assertEquals(it.key, ringBackgroundFor(it.key).key) }
        assertEquals(DefaultRingBackground.key, ringBackgroundFor(null).key)
        assertEquals(DefaultRingBackground.key, ringBackgroundFor("since-removed").key)
        assertEquals(RingBackgrounds.size, RingBackgrounds.map { it.key }.toSet().size)
    }

    @Test
    fun `the default follows the phone's light or dark and leaves the brightness alone`() {
        assertNull(DefaultRingBackground.dayness(0.5f, photoLight = null))
        assertNull(DefaultRingBackground.brightness(0.5f))
    }

    @Test
    fun `the journeys run from night to day, never backwards`() {
        RingBackgrounds.forEach { background ->
            listOf(null, false, true).forEach { photoLight ->
                val days = (0..20).map { background.dayness(it / 20f, photoLight) }
                if (days.first() == null) return@forEach
                val values = days.map { it!! }
                assertTrue("${background.key} goes backwards", values.zipWithNext().all { (a, b) -> b >= a })
                assertTrue(values.all { it in 0f..1f })
            }
        }
    }

    @Test
    fun `a photo's own light or dark is the screen's, once it is known`() {
        val photo = ringBackgroundFor("photo")
        assertNull(photo.dayness(0.5f, photoLight = null))
        assertEquals(1f, photo.dayness(0.5f, photoLight = true))
        assertEquals(0f, photo.dayness(0.5f, photoLight = false))
        val dawn = ringBackgroundFor("dawn-photo")
        assertEquals(0f, dawn.dayness(0f, photoLight = true))
        assertEquals(1f, dawn.dayness(1f, photoLight = true))
        assertEquals(0f, dawn.dayness(1f, photoLight = false))
    }

    @Test
    fun `the text never fades into the paint behind it`() {
        val night = darkColorScheme()
        val day = lightColorScheme()
        // Wherever the paint has got to, the text is whole night or whole day, whichever reads on it.
        (0..20).map { it / 20f }.forEach { t ->
            val content = contentWants(night, day, t)
            assertTrue(content == 0f || content == 1f)
            val scheme = lerpScheme(night, day, t, content)
            val gap = kotlin.math.abs(scheme.background.luminance() - scheme.onBackground.luminance())
            assertTrue("text and paint too alike at $t", gap > 0.15f)
        }
    }

    @Test
    fun `a mixed scheme is night at the start and day at the end`() {
        val night = darkColorScheme()
        val day = lightColorScheme()
        assertEquals(night.background, lerpScheme(night, day, 0f).background)
        assertEquals(day.background, lerpScheme(night, day, 1f).background)
    }
}
