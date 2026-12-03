package com.command.domain.handshake

/**
 * The voice challenge: the person says the phrase that is on the screen, and the phone's own recogniser writes down what it heard. A
 * recogniser is not a keyboard: it drops or adds a small word, hears "too" for "two", and writes its own punctuation. So the check is looser
 * than [TypedPhrase]'s. Both sides are compared as words only (no capitals, no punctuation, one space between words), and what was heard is
 * right when it is within [MAX_DISTANCE_RATIO] of the phrase: the number of single-character edits (insert, delete, replace) that turn one
 * into the other, over the length of the phrase. A recogniser gives several guesses, best first; any one of them that is close enough is
 * right. Nothing heard is never right, and neither is a guess that is close only because the phrase is very short (a phrase shorter than
 * [MIN_PHRASE_CHARS] must be heard exactly).
 *
 * Nothing here keeps or logs what was heard: it is compared and dropped.
 */
object SpokenPhrase {
    /** At most a quarter of the phrase may differ (spec section 4: edit distance at most 0.25). */
    const val MAX_DISTANCE_RATIO = 0.25

    /** Below this many characters a phrase is too short for a share of it to mean anything: it must be heard exactly. */
    const val MIN_PHRASE_CHARS = 8

    /** Letters and digits of any script stay; everything else is a gap between words. */
    fun normalize(text: String): String {
        val out = StringBuilder(text.length)
        var gap = false
        for (c in text.lowercase()) {
            // "don't" and "dont" are the same word to a recogniser: an apostrophe is dropped, and is not a gap.
            if (c == '\'' || c == '’') continue
            if (c.isLetterOrDigit()) {
                if (gap && out.isNotEmpty()) out.append(' ')
                gap = false
                out.append(c)
            } else {
                gap = true
            }
        }
        return out.toString()
    }

    /** The fewest single-character inserts, deletes and replacements that turn [a] into [b]. */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    /** Whether one heard guess is the phrase, by the rule above. */
    fun matchesOne(heard: String, phrase: String): Boolean {
        val target = normalize(phrase)
        val answer = normalize(heard)
        if (answer.isEmpty() || target.isEmpty()) return false
        if (target.length < MIN_PHRASE_CHARS) return answer == target
        return distance(answer, target) <= MAX_DISTANCE_RATIO * target.length
    }

    /** Whether any of the recogniser's guesses is the phrase. No guess, or only blank ones, is never right. */
    fun matches(heard: List<String>, phrase: String): Boolean = heard.any { matchesOne(it, phrase) }

    /** Whether the recogniser heard anything at all: a list of blank guesses is the same as hearing nothing, which is never a try. */
    fun heardAnything(heard: List<String>): Boolean = heard.any { normalize(it).isNotEmpty() }
}
