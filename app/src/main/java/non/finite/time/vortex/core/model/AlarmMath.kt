package non.finite.time.vortex.core.model

/**
 * The sums an alarm asks for before it lets itself be stopped: "annoying alarms", app-wide, has to be
 * on as well. Kept while [on] is off, so switching it back brings the same sums.
 */
data class AlarmMath(
    val on: Boolean = false,
    /** Digits in each number. */
    val digits: Int = 2,
    /** Sums in a row. */
    val count: Int = 1,
    /** Never empty. */
    val operations: Set<MathOperation> = setOf(MathOperation.Add, MathOperation.Subtract),
) {
    companion object {
        val DigitRange = 1..4
        val CountRange = 1..3
    }
}

enum class MathOperation { Add, Subtract, Multiply }

/** One sum to answer. */
data class Sum(val left: Int, val operation: MathOperation, val right: Int) {
    val answer: Int
        get() = when (operation) {
            MathOperation.Add -> left + right
            MathOperation.Subtract -> left - right
            MathOperation.Multiply -> left * right
        }
}

/**
 * [count] sums of [digits]-digit numbers, each with one of [operations]. A subtraction puts the larger
 * number first, so no answer is negative and the keypad needs no minus. Four digits each way is at
 * most 9999 × 9999, which an Int holds.
 */
fun AlarmMath.makeSums(random: kotlin.random.Random): List<Sum> {
    val safe = clamped()
    val lowest = pow10(safe.digits - 1)
    val highest = pow10(safe.digits) - 1
    val operations = safe.operations.toList()
    return List(safe.count) {
        val a = random.nextInt(lowest, highest + 1)
        val b = random.nextInt(lowest, highest + 1)
        val operation = operations[random.nextInt(operations.size)]
        if (operation == MathOperation.Subtract && b > a) Sum(b, operation, a) else Sum(a, operation, b)
    }
}

private fun pow10(n: Int): Int = (1..n).fold(1) { p, _ -> p * 10 }

/** One sum's points: a digit more is a step for + and −, a doubling or more for ×. */
fun MathOperation.points(digits: Int): Float = when (this) {
    MathOperation.Add, MathOperation.Subtract -> digits.toFloat()
    MathOperation.Multiply -> MultiplyPoints[digits.coerceIn(AlarmMath.DigitRange) - 1]
}

private val MultiplyPoints = floatArrayOf(1f, 4f, 8f, 16f)

/**
 * How hard the sums are to answer, from [DifficultyRange]'s start to its end: the average sum, as an
 * operation is picked at random for each, and a little more for each one in a row.
 */
fun AlarmMath.difficulty(): Float {
    val safe = clamped()
    val perSum = safe.operations.map { it.points(safe.digits) }.average().toFloat()
    return perSum * (1f + RepeatWeight * (safe.count - 1))
}

private const val RepeatWeight = 0.25f

val DifficultyRange = 1f..24f

/** [difficulty] as 0 to 1, each doubling an equal step, so the easy end is not crowded together. */
fun AlarmMath.difficultyLevel(): Float =
    (kotlin.math.ln(difficulty()) / kotlin.math.ln(DifficultyRange.endInclusive)).coerceIn(0f, 1f)

/** Made safe to ring with: anything out of range is pulled in, and no operation means addition. */
fun AlarmMath.clamped(): AlarmMath = copy(
    digits = digits.coerceIn(AlarmMath.DigitRange),
    count = count.coerceIn(AlarmMath.CountRange),
    operations = operations.ifEmpty { setOf(MathOperation.Add) },
)
