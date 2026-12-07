package com.netradio.app.ui

import com.netradio.app.data.Country
import kotlin.math.roundToLong

private val COUNTRY_NAMES_ZH = mapOf(
    "CN" to "中国",
    "US" to "美国",
    "GB" to "英国",
    "JP" to "日本",
    "KR" to "韩国",
    "FR" to "法国",
    "DE" to "德国",
    "IT" to "意大利",
    "ES" to "西班牙",
    "CA" to "加拿大",
    "AU" to "澳大利亚",
    "BR" to "巴西",
    "IN" to "印度",
    "RU" to "俄罗斯",
    "NL" to "荷兰",
    "SE" to "瑞典",
    "MX" to "墨西哥",
    "AR" to "阿根廷",
    "PL" to "波兰",
    "TR" to "土耳其",
    "TH" to "泰国",
    "VN" to "越南",
    "SG" to "新加坡",
    "MY" to "马来西亚",
    "ID" to "印度尼西亚",
    "PH" to "菲律宾",
    "TW" to "中国台湾",
    "HK" to "中国香港",
    "MO" to "中国澳门",
    "CH" to "瑞士",
    "AT" to "奥地利",
    "BE" to "比利时",
    "DK" to "丹麦",
    "NO" to "挪威",
    "FI" to "芬兰",
    "IE" to "爱尔兰",
    "PT" to "葡萄牙",
    "GR" to "希腊",
    "NZ" to "新西兰",
    "ZA" to "南非",
    "EG" to "埃及",
    "SA" to "沙特阿拉伯",
    "AE" to "阿联酋",
)

/** Chinese display name for an ISO-3166 alpha-2 code, falling back to the English name. */
fun countryNameZh(code: String, fallbackName: String = ""): String {
    val key = code.trim().uppercase()
    val mapped = COUNTRY_NAMES_ZH[key]
    if (mapped != null) return mapped
    return fallbackName.trim().ifBlank { if (key.isBlank()) "未知地区" else key }
}

fun countryLabel(country: Country?): String {
    if (country == null || country.code.isBlank()) return "全球"
    return countryNameZh(country.code, country.name)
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

/** 1_234 → "1.2 千", 12_345 → "1.2 万". */
fun compactCount(count: Int): String = when {
    count < 1_000 -> count.toString()
    count < 10_000 -> "${oneDecimal(count / 1_000.0)} 千"
    else -> "${oneDecimal(count / 10_000.0)} 万"
}

private fun oneDecimal(value: Double): String {
    val scaled = (value * 10).roundToLong()
    val whole = scaled / 10
    val fraction = scaled % 10
    return if (fraction == 0L) whole.toString() else "$whole.$fraction"
}
