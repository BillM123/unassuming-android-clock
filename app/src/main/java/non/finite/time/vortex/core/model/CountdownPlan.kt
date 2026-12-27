package non.finite.time.vortex.core.model

/**
 * What one run of a countdown is set to do, and so everything that follows from how far along it is.
 *
 * The countdown itself is an engine counter counting up (`TimerKind.COUNTDOWN`), so every question here
 * is asked with its elapsed time. Zero and giving up pass without the engine changing: nothing announces
 * them, and nothing stores that they happened.
 */
data class CountdownPlan(
    val lengthMs: Long = DefaultCountdownMs,
    /** Time added to this run; a reset drops it. */
    val addedMs: Long = 0L,
    /** What its add-time button adds. */
    val addStepMs: Long = DefaultAddStepMs,
    /** At zero, ring until stopped rather than alert once. */
    val ringsUntilStopped: Boolean = true,
    /** How long ringing until stopped goes on before giving up; 0 for never. */
    val ringForMs: Long = 0L,
) {
    /** The elapsed time that is zero on its clock. */
    val targetMs: Long get() = lengthMs + addedMs

    /** The elapsed time at which its ringing gives up, or null if it never does. */
    val giveUpMs: Long? get() = if (ringsUntilStopped && ringForMs > 0L) targetMs + ringForMs else null

    /** The elapsed times something happens at by itself, zero first: what to wake for. */
    val instants: Goals get() = Goals.of(listOfNotNull(targetMs, giveUpMs))

    fun remainingMs(elapsedMs: Long): Long = targetMs - elapsedMs

    /** At zero or past it. Never while idle, a length being more than nothing. */
    fun isFinished(elapsedMs: Long): Boolean = elapsedMs >= targetMs

    /** Past the instant its ringing gives up. Still finished, but quiet. */
    fun hasGivenUp(elapsedMs: Long): Boolean = giveUpMs?.let { elapsedMs >= it } ?: false

    fun isRinging(elapsedMs: Long): Boolean = ringsUntilStopped && isFinished(elapsedMs) && !hasGivenUp(elapsedMs)

    /**
     * With one step more. Finished, the step counts from now rather than from zero: after two minutes of
     * ringing, "+1m" would otherwise still be past zero and do nothing.
     */
    fun withTimeAdded(elapsedMs: Long): CountdownPlan =
        copy(addedMs = addedMs + (elapsedMs - targetMs).coerceAtLeast(0L) + addStepMs)
}

/** What a countdown nobody has set yet runs for. */
const val DefaultCountdownMs = 5 * 60_000L

/** What a countdown's add-time button can add, smallest first; the first minute is the default. */
val CountdownAddSteps = listOf(10_000L, 30_000L, 60_000L, 5 * 60_000L, 10 * 60_000L)
const val DefaultAddStepMs = 60_000L
