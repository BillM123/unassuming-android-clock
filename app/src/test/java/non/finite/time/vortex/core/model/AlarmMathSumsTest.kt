package non.finite.time.vortex.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AlarmMathSumsTest {

    private fun sums(math: AlarmMath, seed: Int = 1, rounds: Int = 200): List<Sum> =
        (0 until rounds).flatMap { math.makeSums(Random(seed + it)) }

    @Test
    fun `as many sums as asked`() {
        (1..3).forEach { count ->
            assertEquals(count, AlarmMath(on = true, count = count).makeSums(Random(7)).size)
        }
    }

    @Test
    fun `every number has exactly the digits asked`() {
        (1..4).forEach { digits ->
            val range = when (digits) {
                1 -> 1..9
                2 -> 10..99
                3 -> 100..999
                else -> 1000..9999
            }
            sums(AlarmMath(on = true, digits = digits, count = 3, operations = MathOperation.entries.toSet())).forEach {
                assertTrue("$it", it.left in range && it.right in range)
            }
        }
    }

    @Test
    fun `only the operations asked for, and in time all of them`() {
        val asked = setOf(MathOperation.Subtract, MathOperation.Multiply)
        val used = sums(AlarmMath(on = true, count = 3, operations = asked)).map { it.operation }.toSet()
        assertEquals(asked, used)
    }

    @Test
    fun `no subtraction comes out negative`() {
        sums(AlarmMath(on = true, digits = 2, count = 3, operations = setOf(MathOperation.Subtract))).forEach {
            assertTrue("$it", it.answer >= 0)
        }
    }

    @Test
    fun `the largest multiplication fits`() {
        assertEquals(99_980_001, Sum(9999, MathOperation.Multiply, 9999).answer)
    }

    @Test
    fun `the same seed makes the same sums`() {
        val math = AlarmMath(on = true, digits = 3, count = 3, operations = MathOperation.entries.toSet())
        assertEquals(math.makeSums(Random(42)), math.makeSums(Random(42)))
    }

    @Test
    fun `settings out of range still make sums`() {
        val made = AlarmMath(on = true, digits = 0, count = 9, operations = emptySet()).makeSums(Random(3))
        assertEquals(3, made.size)
        made.forEach { assertEquals(MathOperation.Add, it.operation) }
    }
}
