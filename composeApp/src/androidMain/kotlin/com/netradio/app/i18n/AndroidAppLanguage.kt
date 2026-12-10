package com.netradio.app.i18n

import java.util.Locale

internal actual fun systemLanguageTag(): String = Locale.getDefault().toLanguageTag()
