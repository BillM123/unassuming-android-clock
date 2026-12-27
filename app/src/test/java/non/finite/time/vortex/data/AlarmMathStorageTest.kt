package non.finite.time.vortex.data

import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.MathOperation
import non.finite.time.vortex.core.model.clamped
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmMathStorageTest {

    @Test
    fun `the column's default is the model's default`() {
        // AlarmEntity.mathOperations and Migration22To23 both say 3.
        assertEquals(3, operationsMask(AlarmMath().operations))
    }

    @Test
    fun `every set of operations comes back as it went in`() {
        val all = MathOperation.entries
        (0 until (1 shl all.size)).forEach { mask ->
            assertEquals(mask, operationsMask(operationsOf(mask)))
        }
    }

    @Test
    fun `clamped pulls the numbers into range and never leaves no operation`() {
        val safe = AlarmMath(on = true, digits = 9, count = 0, operations = emptySet()).clamped()
        assertEquals(AlarmMath(on = true, digits = 4, count = 1, operations = setOf(MathOperation.Add)), safe)
    }
}
