package non.finite.time.vortex.ui.stopwatch

import kotlin.random.Random

/**
 * The hidden clock from stage 7 (PLAN §11): a real clock, running in real time, showing different
 * values.
 *
 * That sentence is the whole design, and everything here falls out of it rather than being decided
 * separately. Five glyphs in the shape `AB:CD`, and **each glyph is re-rolled exactly when the digit
 * beneath it would change** — nothing else. Seconds tick once a second, minutes turn over once a
 * minute, and the user is denied the value without being denied the reassurance that it is running.
 *
 * No hours and no hundredths. `formatElapsed` grows from `mm:ss.hh` to `h:mm:ss.hh` at the hour mark,
 * so a display that mirrored the real shape would announce the hour boundary by changing length;
 * fixing the shape at five glyphs and feeding it only the sub-hour part removes that, and the
 * hundredths go with it because a display refusing to name the hour has no business rendering
 * hundredths.
 *
 * Pure Kotlin on purpose, [Random] injected for the same reason `TimeSource` is (§1.5): the rules get
 * asserted in milliseconds by plain JUnit instead of by holding a phone and waiting a minute.
 *
 * **Fresh glyphs come from a fresh instance.** §11.1 wants a new arrangement on every app open and
 * every reveal, and there is no `reseed()` because the caller already gets that for free by keying
 * the instance on whether the clock is obscured — see `ElapsedDisplay`. Nothing here is persisted, so
 * no arrangement survives long enough to be learned.
 */
class SymbolClock(private val random: Random = Random.Default) {

    /**
     * The formatted real time this instance last saw, and the glyphs currently standing in for it.
     * Held together because the whole behaviour is a comparison between consecutive frames: what
     * changed *there* is what re-rolls *here*.
     */
    private var lastSource: String? = null
    private var glyphs: CharArray = CharArray(0)

    /**
     * The glyphs to draw for [elapsedMs], as a five-character `AB:CD`.
     *
     * Called once per frame from the display, which is why it does as little as possible when nothing
     * changed: the common frame formats a string, finds it identical to the last one, and returns the
     * glyphs it already had.
     */
    fun render(elapsedMs: Long): String {
        val source = sourceFor(elapsedMs)
        val previous = lastSource

        if (previous == null || previous.length != source.length) {
            // First frame, or a shape change that should not be reachable while the source is always
            // sub-hour. Roll everything rather than trying to align two different strings.
            glyphs = CharArray(source.length) { index ->
                if (source[index].isDigit()) randomGlyph(null) else source[index]
            }
        } else {
            for (index in source.indices) {
                if (source[index] != previous[index] && source[index].isDigit()) {
                    glyphs[index] = randomGlyph(glyphs[index])
                }
            }
        }

        lastSource = source
        return String(glyphs)
    }

    /**
     * A glyph that is not [replacing].
     *
     * The exclusion is the point rather than a nicety: with 26 letters, one change in 26 would
     * otherwise redraw the same letter and be invisible — and it would be invisible at exactly the
     * moment the clock is meant to prove it is alive.
     */
    private fun randomGlyph(replacing: Char?): Char {
        while (true) {
            val candidate = ALPHABET[random.nextInt(ALPHABET.length)]
            if (candidate != replacing) return candidate
        }
    }

    private companion object {
        /**
         * All twenty-six capitals.
         *
         * Digit lookalikes (`O`, `I`, `S`) are deliberately *not* excluded: in a display made entirely
         * of symbols there are no digits for them to be confused with. Capitals rather than lowercase
         * because they are uniform-height with no descenders, so they sit on the same baseline and
         * carry the same optical weight as the lining figures they replace — which matters when the
         * clock sizes its glyphs geometrically to fill a circle.
         */
        const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    }
}

/**
 * The real string the symbols stand in for: `mm:ss`, wrapped at the hour.
 *
 * Wrapping rather than growing is what keeps the hour secret. Past an hour the minute glyphs simply
 * roll over, which looks like every other change and says nothing.
 */
internal fun sourceFor(elapsedMs: Long): String =
    formatElapsedCoarse(elapsedMs.coerceAtLeast(0L) % 3_600_000L)

/**
 * What the *other* surfaces show for an obscured stopwatch: the shade and the Quick Settings panel.
 *
 * Static, where the app's clock moves. Those are places a user lands while doing something else, so
 * motion there is an attention magnet with no payoff — movement belongs only where the user chose to
 * look (§11.2). Defined here rather than twice so the two surfaces cannot drift apart, and as a
 * literal rather than a string resource because it is punctuation in every language.
 */
const val OBSCURED_TIME = "??:??"

/**
 * The same, for the lap list, which shows hundredths where the tile and the shade do not.
 *
 * Static rather than symbols for a different reason than the surfaces above: a lap is a *finished*
 * measurement. Nothing about it is still running, so there is nothing for moving glyphs to stand for
 * — the display moves only when the thing behind it does.
 *
 * Fixed at eight characters, so a lap past the hour does not announce itself by growing, exactly as
 * the clock does not.
 */
const val OBSCURED_LAP = "??:??.??"
