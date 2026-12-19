package dev.mono.core

import java.text.Normalizer

/**
 * Reduces text to what a listener means when searching: no case, no accents or Arabic vowel marks,
 * one form of each Persian and Arabic letter and digit, and no joiners.
 */
fun fold(text: String): String {
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD)
    val out = StringBuilder(decomposed.length)
    for (c in decomposed) {
        when {
            Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> Unit
            c == '\u200c' || c == '\u200d' || c == '\u0640' -> Unit
            c == 'ي' || c == 'ى' -> out.append('ی')
            c == 'ك' -> out.append('ک')
            c in '٠'..'٩' -> out.append('0' + (c - '٠'))
            c in '۰'..'۹' -> out.append('0' + (c - '۰'))
            else -> out.append(c.lowercaseChar())
        }
    }
    return out.toString()
}
