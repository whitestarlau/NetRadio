package com.netradio.app.i18n

import kotlin.concurrent.Volatile

/** A language the UI is actually rendered in. */
enum class Language(val code: String) {
    ZH("zh"),
    EN("en"),
    ;

    companion object {
        fun fromTag(tag: String?): Language =
            if (tag?.trim()?.lowercase()?.startsWith("zh") == true) ZH else EN
    }
}

/**
 * The user's preference. [SYSTEM] is the default and follows the OS locale; the other two
 * pin the interface language regardless of the system setting.
 */
enum class AppLanguage(val storageValue: String) {
    SYSTEM("system"),
    CHINESE("zh"),
    ENGLISH("en"),
    ;

    fun resolve(systemLanguage: Language): Language = when (this) {
        SYSTEM -> systemLanguage
        CHINESE -> Language.ZH
        ENGLISH -> Language.EN
    }

    companion object {
        fun fromStorage(value: String?): AppLanguage =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

/** BCP-47 tag of the OS UI language, e.g. "zh-Hans-CN" or "en-US". */
internal expect fun systemLanguageTag(): String

/** The OS language mapped onto the languages this app ships. Unsupported locales fall back to English. */
fun detectSystemLanguage(): Language = Language.fromTag(systemLanguageTag())

/**
 * Process-wide effective language. Non-UI layers (audio players, subtitle engine) generate
 * user-facing error text and cannot read a CompositionLocal; the store keeps this in sync so
 * their messages are written in the language the user is looking at right now.
 */
object AppLocale {
    @Volatile
    var language: Language = detectSystemLanguage()

    fun tr(chinese: String, english: String): String =
        if (language == Language.EN) english else chinese
}
