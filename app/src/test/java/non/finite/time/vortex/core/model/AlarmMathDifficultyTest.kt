package non.finite.time.vortex.core.model

import non.finite.time.vortex.core.model.MathOperation.Add
import non.finite.time.vortex.core.model.MathOperation.Multiply
import non.finite.time.vortex.core.model.MathOperation.Subtract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmMathDifficultyTest {

    private fun math(digits: Int, vararg ops: MathOperation, count: Int = 1) =
        AlarmMath(on = true, digits = digits, count = count, operations = ops.toSet())

    @Test
    fun `the range's ends are the easiest and the hardest settings`() {
        assertEquals(DifficultyRange.start, math(1, Add).difficulty(), 0f)
        assertEquals(DifficultyRange.endInclusive, math(4, Multiply, count = 3).difficulty(), 0f)
        assertEquals(0f, math(1, Add).difficultyLevel(), 0f)
        assertEquals(1f, math(4, Multiply, count = 3).difficultyLevel(), 0f)
    }

    @Test
    fun `multiplying two-digit numbers counts as adding four-digit ones`() {
        assertEquals(math(4, Add).difficulty(), math(2, Multiply).difficulty(), 0f)
        assertTrue(math(2, Multiply).difficulty() > math(3, Add).difficulty())
    }

    @Test
    fun `the times table is no harder than single-digit addition`() {
        assertEquals(math(1, Add).difficulty(), math(1, Multiply).difficulty(), 0f)
    }

    @Test
    fun `ticking an easier operation beside a harder one softens the average`() {
        assertEquals(5.5f, math(3, Add, Multiply).difficulty(), 0f)
        assertTrue(math(3, Add, Multiply).difficulty() < math(3, Multiply).difficulty())
        assertEquals(math(2, Add).difficulty(), math(2, Add, Subtract).difficulty(), 0f)
    }

    @Test
    fun `sums in a row add a quarter each`() {
        assertEquals(4f, math(4, Add).difficulty(), 0f)
        assertEquals(5f, math(4, Add, count = 2).difficulty(), 0f)
        assertEquals(6f, math(4, Add, count = 3).difficulty(), 0f)
    }

    @Test
    fun `each doubling is an equal step of level`() {
        val step = math(2, Add).difficultyLevel() - math(1, Add).difficultyLevel()
        assertEquals(step, math(4, Add).difficultyLevel() - math(2, Add).difficultyLevel(), 1e-6f)
        assertEquals(step, math(3, Multiply).difficultyLevel() - math(2, Multiply).difficultyLevel(), 1e-6f)
    }
}
