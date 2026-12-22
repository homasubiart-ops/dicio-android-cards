package org.stypox.dicio.cards

import org.dicio.numbers.ParserFormatter
import java.util.Locale

/** Lowercase, strip accents and punctuation variants, as in the overlay mockup. */
fun normalizeCardsText(input: String): String {
    return java.text.Normalizer.normalize(input.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(Regex("[\\u0300-\\u036f]"), "")
        .replace(Regex("['’\\-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

fun normalizedWords(input: String): List<String> =
    normalizeCardsText(input).split(" ").filter { it.isNotEmpty() }

/**
 * Normalized Levenshtein similarity, tolerant of Vosk FR transcription errors.
 * Short words (<= 3 chars) must match exactly to avoid false positives.
 */
fun wordSimilarity(a: String, b: String): Double {
    if (a == b) return 1.0
    if (a.length <= 3 || b.length <= 3) return 0.0
    val maxLen = maxOf(a.length, b.length)
    val distance = levenshtein(a, b)
    return 1.0 - distance.toDouble() / maxLen
}

private fun levenshtein(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
        }
        val tmp = previous
        previous = current
        current = tmp
    }
    return previous[b.length]
}

const val FUZZY_WORD_THRESHOLD = 0.8

/** Converts spoken French numbers to digits in a sentence (e.g. "deux fois sept" -> "2 fois 7"). */
fun convertSpokenNumbers(formatter: ParserFormatter, text: String): String {
    if (text.isBlank()) return text
    val parts = formatter.extractNumber(text).parseMixedWithText()
    return buildString {
        for (part in parts) {
            when (part) {
                is org.dicio.numbers.unit.Number -> append(
                    if (part.isDecimal) part.decimalValue().toString() else part.integerValue().toString()
                )
                is String -> append(part)
                else -> append(part.toString())
            }
        }
    }
}

val defaultFrenchFormatter: ParserFormatter by lazy { ParserFormatter(Locale.FRANCE) }
