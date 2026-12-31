package com.dnc.ailang.presentation.components

import java.util.Locale

private val VIETNAMESE_LOCALE = Locale("vi", "VN")

/**
 * Vietnamese IME-safe word-start capitalizer for live typing in OutlinedTextField.
 * Never lowercases mid-word characters and never trims trailing spaces so Telex/VNI
 * diacritic composition continues to work naturally.
 */
fun capitalizeWordStartsWhileTyping(input: String): String {
    if (input.isEmpty()) return input
    val sb = StringBuilder(input.length)
    var atWordStart = true
    for (ch in input) {
        if (ch.isWhitespace()) {
            sb.append(ch)
            atWordStart = true
        } else if (atWordStart) {
            sb.append(ch.titlecase(VIETNAMESE_LOCALE))
            atWordStart = false
        } else {
            sb.append(ch)
        }
    }
    return sb.toString()
}

/**
 * Full Title Case normalization applied on submit/save and on the backend.
 */
fun capitalizeEachWord(input: String): String {
    val words = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.joinToString(" ") { word ->
        val lowered = word.lowercase(VIETNAMESE_LOCALE)
        lowered.replaceFirstChar { it.titlecase(VIETNAMESE_LOCALE) }
    }
}
