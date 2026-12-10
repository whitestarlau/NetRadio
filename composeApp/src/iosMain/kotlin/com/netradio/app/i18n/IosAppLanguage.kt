package com.netradio.app.i18n

import platform.Foundation.NSUserDefaults

/**
 * `NSLocale.preferredLanguages` is awkward to reach from Kotlin/Native, while the same list is
 * stored in the standard defaults under "AppleLanguages". The first entry is the OS UI language,
 * e.g. "zh-Hans-CN" or "en-US".
 */
internal actual fun systemLanguageTag(): String {
    val languages = NSUserDefaults.standardUserDefaults.stringArrayForKey("AppleLanguages")
    return (languages?.firstOrNull() as? String)?.takeIf { it.isNotBlank() } ?: "en"
}
