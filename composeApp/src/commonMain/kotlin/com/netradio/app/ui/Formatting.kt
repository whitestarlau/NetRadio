package com.netradio.app.ui

import com.netradio.app.data.Country
import com.netradio.app.i18n.AppStrings

/** Display name for the selected country in the current UI language, or "Worldwide" for none. */
fun countryLabel(country: Country?, strings: AppStrings): String {
    if (country == null || country.code.isBlank()) return strings.worldwide
    return strings.countryName(country.code, country.name)
}

/** Builds the flag emoji from the two-letter code using regional indicator symbols. */
fun flagEmoji(code: String): String {
    val normalized = code.trim().uppercase()
    if (normalized.length != 2 || normalized.any { it !in 'A'..'Z' }) return "🌐"
    val first = regionalIndicator(normalized[0])
    val second = regionalIndicator(normalized[1])
    return first + second
}

private fun regionalIndicator(letter: Char): String {
    val codePoint = 0x1F1E6 + (letter - 'A')
    val offset = codePoint - 0x10000
    val high = (0xD800 + (offset shr 10)).toChar()
    val low = (0xDC00 + (offset and 0x3FF)).toChar()
    return charArrayOf(high, low).concatToString()
}
