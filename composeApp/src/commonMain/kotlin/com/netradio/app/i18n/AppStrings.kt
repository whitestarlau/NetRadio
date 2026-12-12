package com.netradio.app.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import com.netradio.app.dictionary.WordForm
import com.netradio.app.player.PlaybackError

/**
 * Every user-facing string in the app. Two implementations ([ZhStrings], [EnStrings]) are
 * selected once at the top of the composition, so switching languages recomposes the whole UI
 * without restarting the app.
 */
interface AppStrings {
    val language: Language

    // Tabs and shared actions
    val tabDiscover: String
    val tabSearch: String
    val tabFavorites: String
    val tabSettings: String
    val retry: String
    val refresh: String
    val about: String
    val back: String
    val clear: String
    val cancel: String
    val pause: String
    val play: String
    val stop: String
    val favorite: String
    val favorited: String
    val removeFavorite: String

    // Discover
    val discoverTitle: String
    val discoverSubtitle: String
    val searchEntry: String
    val heroTitle: String
    val surpriseMe: String
    val heroBadge: String
    val exploreByGenre: String
    val exploreByGenreSubtitle: String
    val popularStations: String
    val globalPopularity: String
    fun countryPopularity(country: String): String
    val homeErrorTitle: String
    val homeLoadError: String
    val reload: String
    val homeEmptyTitle: String
    val homeEmptyMessage: String
    val footerData: String
    val footerVersion: String
    fun genreName(tag: String?): String

    // Search
    val searchTitle: String
    val searchSubtitle: String
    val searchPlaceholder: String
    val searching: String
    val searchFailedTitle: String
    val searchLoadError: String
    val searchEmptyTitle: String
    val searchEmptyMessage: String
    val sortedByPopularity: String
    fun resultCount(count: Int): String
    val searchGuidanceTitle: String
    val searchGuidanceBody: String
    val tryThese: String

    // Favorites
    val favoritesSubtitleEmpty: String
    fun favoritesSubtitleCount(count: Int): String
    val favoritesEmptyTitle: String
    val favoritesEmptyMessage: String
    val goDiscover: String
    val removeFavoriteTitle: String
    fun removeFavoriteMessage(stationName: String): String

    // Country picker
    val countryPickerTitle: String
    val countryPickerSubtitle: String
    val countrySearchPlaceholder: String
    val worldwide: String
    val allCountries: String
    val selected: String
    fun stationCount(count: Int): String
    fun countryName(code: String, fallbackName: String): String

    // Now playing / playback
    val statusPlaybackError: String
    val statusConnecting: String
    val statusLive: String
    val statusPaused: String
    val nowPlayingFooter: String
    val listening: String
    val networkRadio: String
    val buffering: String
    fun playbackError(error: PlaybackError): String

    // Live subtitles
    val liveSubtitles: String
    val subtitleHintOffEnabled: String
    val subtitleHintOffDisabled: String
    val subtitleHintNeedsModel: String
    val subtitleHintUnpacking: String
    val subtitleHintDownloading: String
    val subtitleHintLoading: String
    val subtitleHintRunning: String
    val subtitleHintFailed: String
    val subtitleModelSizeHint: String
    val download: String
    val preparing: String
    fun unpackProgress(percent: Int): String
    fun downloadProgress(percent: Int): String
    val waitingForSpeech: String
    val subtitleJumpToLatest: String
    val fullscreenSubtitles: String
    val exitFullscreen: String
    val subtitleUnavailable: String
    val subtitleOffFullscreen: String
    val subtitleOffPlayback: String

    // Word popup
    val lookingUp: String
    val wordNotInDictionary: String
    val wordHintNames: String
    fun formLabel(form: WordForm): String
    fun formPhrase(baseForm: String, form: WordForm): String

    // About
    val aboutTitle: String
    val aboutBody1: String
    val aboutBody2: String
    val aboutBody3: String
    val aboutVersion: String
    val gotIt: String

    // Settings
    val settingsTitle: String
    val settingsSubtitle: String
    val languageSection: String
    val languageSectionSubtitle: String
    val followSystem: String
    fun followSystemDescription(systemLanguage: Language): String
    val chinese: String
    val english: String
    val chineseDescription: String
    val englishDescription: String
    val languageFootnote: String
    val aboutSection: String
    val versionSummary: String
    fun languageName(language: Language): String
}

/** Chinese (the original UI language). */
object ZhStrings : AppStrings {
    override val language = Language.ZH

    override val tabDiscover = "发现"
    override val tabSearch = "搜索"
    override val tabFavorites = "收藏"
    override val tabSettings = "设置"
    override val retry = "重试"
    override val refresh = "刷新"
    override val about = "关于"
    override val back = "返回"
    override val clear = "清空"
    override val cancel = "取消"
    override val pause = "暂停"
    override val play = "播放"
    override val stop = "停止"
    override val favorite = "收藏"
    override val favorited = "已收藏"
    override val removeFavorite = "取消收藏"

    override val discoverTitle = "发现好声音"
    override val discoverSubtitle = "从 6 万多个电台里，找到此刻的频道"
    override val searchEntry = "搜索电台、流派或国家"
    override val heroTitle = "把世界调到\n你的频道"
    override val surpriseMe = "随便听听"
    override val heroBadge = "全球直播 · 无需登录"
    override val exploreByGenre = "按流派探索"
    override val exploreByGenreSubtitle = "挑一种心情，换个世界"
    override val popularStations = "热门电台"
    override val globalPopularity = "按全球收听热度排序"
    override fun countryPopularity(country: String) = "$country · 按收听热度排序"
    override val homeErrorTitle = "暂时听不到声音"
    override val homeLoadError = "无法加载电台，请检查网络后重试"
    override val reload = "重新加载"
    override val homeEmptyTitle = "这里还很安静"
    override val homeEmptyMessage = "这个筛选条件下暂时没有可用电台"
    override val footerData = "数据由 Radio Browser 社区提供 · 音频流来自各电台"
    override val footerVersion = "NetRadio 0.2 · Kotlin Multiplatform"

    override fun genreName(tag: String?): String = when (tag) {
        null -> "全部"
        "jazz" -> "爵士"
        "classical" -> "古典"
        "rock" -> "摇滚"
        "pop" -> "流行"
        "electronic" -> "电子"
        "news" -> "新闻"
        "ambient" -> "氛围"
        "hip hop" -> "嘻哈"
        "oldies" -> "老歌"
        "talk" -> "脱口秀"
        else -> tag
    }

    override val searchTitle = "搜索"
    override val searchSubtitle = "按名称或流派寻找电台"
    override val searchPlaceholder = "例如：jazz、新闻、lofi"
    override val searching = "正在搜索…"
    override val searchFailedTitle = "搜索没有完成"
    override val searchLoadError = "搜索失败，请检查网络后重试"
    override val searchEmptyTitle = "没有找到相关电台"
    override val searchEmptyMessage = "换一个关键词，或试试搜索流派，比如 jazz、lofi、news。"
    override val sortedByPopularity = "按热度排序"
    override fun resultCount(count: Int) = "找到 $count 个电台"
    override val searchGuidanceTitle = "找到你的频道"
    override val searchGuidanceBody = "搜索电台名称或流派。Radio Browser\n收录了来自 190 多个国家的电台。"
    override val tryThese = "试试这些"

    override val favoritesSubtitleEmpty = "把喜欢的电台留在这里"
    override fun favoritesSubtitleCount(count: Int) = "$count 个电台，随时回来听"
    override val favoritesEmptyTitle = "还没有收藏"
    override val favoritesEmptyMessage = "遇到喜欢的电台时，打开正在播放页面点一下爱心，就能在这里找到它。"
    override val goDiscover = "去发现电台"
    override val removeFavoriteTitle = "取消收藏？"
    override fun removeFavoriteMessage(stationName: String) =
        "确定要将「$stationName」从收藏中移除吗？之后还可以再收藏回来。"

    override val countryPickerTitle = "选择国家或地区"
    override val countryPickerSubtitle = "看看其他地方的人正在听什么"
    override val countrySearchPlaceholder = "搜索国家，例如：日本"
    override val worldwide = "全球"
    override val allCountries = "所有国家"
    override val selected = "已选择"
    override fun stationCount(count: Int) = "${compactCountZh(count)}个电台"
    override fun countryName(code: String, fallbackName: String) = countryNameZh(code, fallbackName)

    override val statusPlaybackError = "播放遇到问题"
    override val statusConnecting = "正在连接电台…"
    override val statusLive = "正在直播"
    override val statusPaused = "已暂停"
    override val nowPlayingFooter = "音频流由电台直接提供 · 数据来自 Radio Browser"
    override val listening = "正在收听"
    override val networkRadio = "网络电台"
    override val buffering = "缓冲中"
    override fun playbackError(error: PlaybackError): String = when (error) {
        PlaybackError.NO_STREAM -> "这个电台没有可用的音频地址"
        PlaybackError.SERVICE_UNAVAILABLE -> "无法连接播放服务，请重启应用后重试"
        PlaybackError.CONNECTION_TIMEOUT -> "连接电台超时，请检查网络或换一个电台"
        PlaybackError.SOURCE_UNAVAILABLE -> "电台源暂时不可用，可能已经失效"
        PlaybackError.UNSUPPORTED_FORMAT -> "这个电台的音频格式暂不支持"
        PlaybackError.BLOCKED_BY_POLICY -> "这个电台的地址被系统安全策略拦截"
        PlaybackError.AUDIO_BACKEND_MISSING -> "桌面端音频组件不可用：缺少 FFmpeg 原生库"
        PlaybackError.UNPLAYABLE -> "无法播放这个电台，可能源地址已经失效"
    }

    override val liveSubtitles = "实时字幕"
    override val subtitleHintOffEnabled = "播放时自动开始识别"
    override val subtitleHintOffDisabled = "在本机识别中英文，音频不会上传"
    override val subtitleHintNeedsModel = "首次使用需要下载识别模型"
    override val subtitleHintUnpacking = "正在解压预置模型"
    override val subtitleHintDownloading = "正在下载识别模型"
    override val subtitleHintLoading = "正在加载识别模型…"
    override val subtitleHintRunning = "正在识别 · 中英双语"
    override val subtitleHintFailed = "字幕暂不可用"
    override val subtitleModelSizeHint = "模型约 168 MB，建议在 Wi-Fi 下下载"
    override val download = "下载"
    override val preparing = "正在准备…"
    override fun unpackProgress(percent: Int) = "已解出 $percent%"
    override fun downloadProgress(percent: Int) = "已下载 $percent%"
    override val waitingForSpeech = "等待语音…"
    override val subtitleJumpToLatest = "回到最新"
    override val fullscreenSubtitles = "全屏字幕"
    override val exitFullscreen = "退出全屏"
    override val subtitleUnavailable = "字幕暂不可用"
    override val subtitleOffFullscreen = "实时字幕未开启"
    override val subtitleOffPlayback = "播放时自动开始识别"

    override val lookingUp = "查找中…"
    override val wordNotInDictionary = "离线词库未收录这个词"
    override val wordHintNames = "人名、缩写、俚语通常不在其中"
    override fun formLabel(form: WordForm): String = when (form) {
        WordForm.POSSESSIVE -> "所有格"
        WordForm.PAST -> "过去式"
        WordForm.PAST_PARTICIPLE -> "过去分词"
        WordForm.PRESENT_PARTICIPLE -> "现在分词"
        WordForm.THIRD_PERSON_SINGULAR -> "第三人称单数"
        WordForm.COMPARATIVE -> "比较级"
        WordForm.SUPERLATIVE -> "最高级"
        WordForm.PLURAL -> "复数"
        WordForm.INFLECTION -> "变形"
    }

    override fun formPhrase(baseForm: String, form: WordForm) = "${baseForm} 的${formLabel(form)}"

    override val aboutTitle = "关于 NetRadio"
    override val aboutBody1 = "一个用 Kotlin Multiplatform 和 Compose 构建的开放网络收音机，Android 端已经可以后台播放。"
    override val aboutBody2 = "电台目录来自 Radio Browser 社区，收录 6 万多个电台。音频流由各电台直接提供，如果某个电台没有声音，通常是源地址已经失效，换一个试试。"
    override val aboutBody3 = "本应用适合学习与个人收听。公开分发或商业使用前，请自行确认音乐版权与电台使用条款。"
    override val aboutVersion = "版本 0.2.0 · radio-browser.info"
    override val gotIt = "知道了"

    override val settingsTitle = "设置"
    override val settingsSubtitle = "调整语言与了解应用"
    override val languageSection = "语言"
    override val languageSectionSubtitle = "界面语言会立即切换"
    override val followSystem = "跟随系统"
    override fun followSystemDescription(systemLanguage: Language) = "应用将使用：${languageName(systemLanguage)}"
    override val chinese = "中文"
    override val english = "English"
    override val chineseDescription = "使用简体中文界面"
    override val englishDescription = "使用英文界面"
    override val languageFootnote = "跟随系统时，应用会自动使用系统语言；其他语言会回退到英文。"
    override val aboutSection = "关于"
    override val versionSummary = "版本 0.2.0 · 开放网络收音机"
    override fun languageName(language: Language): String = when (language) {
        Language.ZH -> "中文"
        Language.EN -> "英文"
    }
}

/** English. */
object EnStrings : AppStrings {
    override val language = Language.EN

    override val tabDiscover = "Discover"
    override val tabSearch = "Search"
    override val tabFavorites = "Favorites"
    override val tabSettings = "Settings"
    override val retry = "Retry"
    override val refresh = "Refresh"
    override val about = "About"
    override val back = "Back"
    override val clear = "Clear"
    override val cancel = "Cancel"
    override val pause = "Pause"
    override val play = "Play"
    override val stop = "Stop"
    override val favorite = "Favorite"
    override val favorited = "Favorited"
    override val removeFavorite = "Remove from favorites"

    override val discoverTitle = "Find your sound"
    override val discoverSubtitle = "Find this moment's channel among 60,000+ stations"
    override val searchEntry = "Search stations, genres, or countries"
    override val heroTitle = "Tune the world\nto your channel"
    override val surpriseMe = "Surprise me"
    override val heroBadge = "Live worldwide · No sign-in"
    override val exploreByGenre = "Explore by genre"
    override val exploreByGenreSubtitle = "Pick a mood, change the world"
    override val popularStations = "Popular stations"
    override val globalPopularity = "Sorted by global popularity"
    override fun countryPopularity(country: String) = "Sorted by popularity in $country"
    override val homeErrorTitle = "Can't hear anything right now"
    override val homeLoadError = "Couldn't load stations. Check your connection and try again."
    override val reload = "Reload"
    override val homeEmptyTitle = "It's quiet here"
    override val homeEmptyMessage = "No stations are available for this filter right now"
    override val footerData = "Directory by the Radio Browser community · Streams provided by stations"
    override val footerVersion = "NetRadio 0.2 · Kotlin Multiplatform"

    override fun genreName(tag: String?): String = when (tag) {
        null -> "All"
        "jazz" -> "Jazz"
        "classical" -> "Classical"
        "rock" -> "Rock"
        "pop" -> "Pop"
        "electronic" -> "Electronic"
        "news" -> "News"
        "ambient" -> "Ambient"
        "hip hop" -> "Hip-hop"
        "oldies" -> "Oldies"
        "talk" -> "Talk"
        else -> tag
    }

    override val searchTitle = "Search"
    override val searchSubtitle = "Find stations by name or genre"
    override val searchPlaceholder = "e.g. jazz, news, lofi"
    override val searching = "Searching…"
    override val searchFailedTitle = "Search didn't finish"
    override val searchLoadError = "Search failed. Check your connection and try again."
    override val searchEmptyTitle = "No matching stations"
    override val searchEmptyMessage = "Try another keyword, or search for a genre such as jazz, lofi, or news."
    override val sortedByPopularity = "Sorted by popularity"
    override fun resultCount(count: Int) =
        if (count == 1) "1 station found" else "$count stations found"
    override val searchGuidanceTitle = "Find your channel"
    override val searchGuidanceBody = "Search by station name or genre. Radio Browser\nlists stations from more than 190 countries."
    override val tryThese = "Try these"

    override val favoritesSubtitleEmpty = "Keep the stations you love here"
    override fun favoritesSubtitleCount(count: Int) =
        if (count == 1) "1 saved station, ready when you are" else "$count saved stations, ready when you are"
    override val favoritesEmptyTitle = "No favorites yet"
    override val favoritesEmptyMessage = "When you find a station you like, tap the heart on the now-playing screen to save it here."
    override val goDiscover = "Discover stations"
    override val removeFavoriteTitle = "Remove from favorites?"
    override fun removeFavoriteMessage(stationName: String) =
        "Remove \"$stationName\" from your favorites? You can add it back anytime."

    override val countryPickerTitle = "Choose a country or region"
    override val countryPickerSubtitle = "See what people elsewhere are listening to"
    override val countrySearchPlaceholder = "Search countries, e.g. Japan"
    override val worldwide = "Worldwide"
    override val allCountries = "All countries"
    override val selected = "Selected"
    override fun stationCount(count: Int) = "${compactCountEn(count)} stations"
    override fun countryName(code: String, fallbackName: String) = countryNameEn(code, fallbackName)

    override val statusPlaybackError = "Playback problem"
    override val statusConnecting = "Connecting to station…"
    override val statusLive = "Live now"
    override val statusPaused = "Paused"
    override val nowPlayingFooter = "Streams provided by stations · Directory by Radio Browser"
    override val listening = "Listening"
    override val networkRadio = "Internet radio"
    override val buffering = "Buffering"
    override fun playbackError(error: PlaybackError): String = when (error) {
        PlaybackError.NO_STREAM -> "This station has no playable stream URL"
        PlaybackError.SERVICE_UNAVAILABLE -> "Couldn't connect to the playback service. Restart the app and try again."
        PlaybackError.CONNECTION_TIMEOUT -> "The station timed out. Check your connection or try another station."
        PlaybackError.SOURCE_UNAVAILABLE -> "The station is temporarily unavailable and may be offline."
        PlaybackError.UNSUPPORTED_FORMAT -> "This station's audio format isn't supported."
        PlaybackError.BLOCKED_BY_POLICY -> "This station's address was blocked by system security policy."
        PlaybackError.AUDIO_BACKEND_MISSING -> "Audio backend unavailable on desktop: FFmpeg natives are missing."
        PlaybackError.UNPLAYABLE -> "Couldn't play this station. Its stream may be offline."
    }

    override val liveSubtitles = "Live subtitles"
    override val subtitleHintOffEnabled = "Recognition starts automatically when playback begins"
    override val subtitleHintOffDisabled = "Chinese and English recognition on this device; audio never leaves it"
    override val subtitleHintNeedsModel = "The recognition model is needed for first use"
    override val subtitleHintUnpacking = "Unpacking the bundled model"
    override val subtitleHintDownloading = "Downloading the recognition model"
    override val subtitleHintLoading = "Loading the recognition model…"
    override val subtitleHintRunning = "Recognizing · Chinese + English"
    override val subtitleHintFailed = "Subtitles are unavailable"
    override val subtitleModelSizeHint = "The model is about 168 MB; Wi-Fi is recommended"
    override val download = "Download"
    override val preparing = "Preparing…"
    override fun unpackProgress(percent: Int) = "Unpacked $percent%"
    override fun downloadProgress(percent: Int) = "Downloaded $percent%"
    override val waitingForSpeech = "Waiting for speech…"
    override val subtitleJumpToLatest = "Jump to latest"
    override val fullscreenSubtitles = "Fullscreen subtitles"
    override val exitFullscreen = "Exit fullscreen"
    override val subtitleUnavailable = "Subtitles are unavailable"
    override val subtitleOffFullscreen = "Live subtitles are off"
    override val subtitleOffPlayback = "Recognition starts automatically when playback begins"

    override val lookingUp = "Looking up…"
    override val wordNotInDictionary = "This word isn't in the offline dictionary"
    override val wordHintNames = "Names, abbreviations, and slang are often missing"
    override fun formLabel(form: WordForm): String = when (form) {
        WordForm.POSSESSIVE -> "possessive"
        WordForm.PAST -> "past tense"
        WordForm.PAST_PARTICIPLE -> "past participle"
        WordForm.PRESENT_PARTICIPLE -> "present participle"
        WordForm.THIRD_PERSON_SINGULAR -> "third-person singular"
        WordForm.COMPARATIVE -> "comparative"
        WordForm.SUPERLATIVE -> "superlative"
        WordForm.PLURAL -> "plural"
        WordForm.INFLECTION -> "inflected form"
    }

    override fun formPhrase(baseForm: String, form: WordForm) = "${formLabel(form)} of $baseForm"

    override val aboutTitle = "About NetRadio"
    override val aboutBody1 = "An open internet radio built with Kotlin Multiplatform and Compose. On Android it keeps playing in the background."
    override val aboutBody2 = "The directory comes from the Radio Browser community and includes 60,000+ stations. Audio streams are provided by the stations themselves; if one is silent, its stream is probably offline—try another."
    override val aboutBody3 = "This app is intended for learning and personal listening. Before public distribution or commercial use, verify the music copyrights and station terms yourself."
    override val aboutVersion = "Version 0.2.0 · radio-browser.info"
    override val gotIt = "Got it"

    override val settingsTitle = "Settings"
    override val settingsSubtitle = "Choose your language and learn about the app"
    override val languageSection = "Language"
    override val languageSectionSubtitle = "The interface language changes immediately"
    override val followSystem = "Follow system"
    override fun followSystemDescription(systemLanguage: Language) = "The app will use: ${languageName(systemLanguage)}"
    override val chinese = "中文"
    override val english = "English"
    override val chineseDescription = "Use the Simplified Chinese interface"
    override val englishDescription = "Use the English interface"
    override val languageFootnote = "When following the system, the app uses the system language automatically. Other languages fall back to English."
    override val aboutSection = "About"
    override val versionSummary = "Version 0.2.0 · Open internet radio"
    override fun languageName(language: Language): String = when (language) {
        Language.ZH -> "Chinese"
        Language.EN -> "English"
    }
}

val LocalStrings = staticCompositionLocalOf<AppStrings> { ZhStrings }

fun stringsFor(language: Language): AppStrings = when (language) {
    Language.ZH -> ZhStrings
    Language.EN -> EnStrings
}

/** Chinese country names live in the UI layer; English names are provided here for fallback. */
private val COUNTRY_NAMES_EN = mapOf(
    "CN" to "China",
    "US" to "United States",
    "GB" to "United Kingdom",
    "JP" to "Japan",
    "KR" to "South Korea",
    "FR" to "France",
    "DE" to "Germany",
    "IT" to "Italy",
    "ES" to "Spain",
    "CA" to "Canada",
    "AU" to "Australia",
    "BR" to "Brazil",
    "IN" to "India",
    "RU" to "Russia",
    "NL" to "Netherlands",
    "SE" to "Sweden",
    "MX" to "Mexico",
    "AR" to "Argentina",
    "PL" to "Poland",
    "TR" to "Türkiye",
    "TH" to "Thailand",
    "VN" to "Vietnam",
    "SG" to "Singapore",
    "MY" to "Malaysia",
    "ID" to "Indonesia",
    "PH" to "Philippines",
    "TW" to "Taiwan",
    "HK" to "Hong Kong",
    "MO" to "Macao",
    "CH" to "Switzerland",
    "AT" to "Austria",
    "BE" to "Belgium",
    "DK" to "Denmark",
    "NO" to "Norway",
    "FI" to "Finland",
    "IE" to "Ireland",
    "PT" to "Portugal",
    "GR" to "Greece",
    "NZ" to "New Zealand",
    "ZA" to "South Africa",
    "EG" to "Egypt",
    "SA" to "Saudi Arabia",
    "AE" to "United Arab Emirates",
)

fun countryNameEn(code: String, fallbackName: String): String {
    val key = code.trim().uppercase()
    return COUNTRY_NAMES_EN[key] ?: fallbackName.trim().ifBlank { if (key.isBlank()) "Unknown region" else key }
}

fun countryNameZh(code: String, fallbackName: String): String {
    val key = code.trim().uppercase()
    return COUNTRY_NAMES_ZH[key] ?: fallbackName.trim().ifBlank { if (key.isBlank()) "未知地区" else key }
}

private fun compactCountZh(count: Int): String = when {
    count < 1_000 -> count.toString()
    count < 10_000 -> "${oneDecimal(count / 1_000.0)} 千"
    else -> "${oneDecimal(count / 10_000.0)} 万"
}

private fun compactCountEn(count: Int): String = when {
    count < 1_000 -> count.toString()
    count < 1_000_000 -> "${oneDecimal(count / 1_000.0)}K"
    else -> "${oneDecimal(count / 1_000_000.0)}M"
}

private fun oneDecimal(value: Double): String {
    val scaled = kotlin.math.round(value * 10).toLong()
    val whole = scaled / 10
    val fraction = scaled % 10
    return if (fraction == 0L) whole.toString() else "$whole.$fraction"
}

// Kept here (rather than in Formatting.kt) so both the localized strings and the picker can use it.
internal val COUNTRY_NAMES_ZH = mapOf(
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
