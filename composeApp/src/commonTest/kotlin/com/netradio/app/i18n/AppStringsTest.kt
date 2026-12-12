package com.netradio.app.i18n

import com.netradio.app.dictionary.WordForm
import com.netradio.app.player.PlaybackError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AppStringsTest {

    @Test
    fun systemLanguageFallsBackToEnglishForUnsupportedLocales() {
        assertEquals(Language.ZH, Language.fromTag("zh-Hans-CN"))
        assertEquals(Language.ZH, Language.fromTag("zh-TW"))
        assertEquals(Language.EN, Language.fromTag("en-US"))
        assertEquals(Language.EN, Language.fromTag("fr-FR"))
        assertEquals(Language.EN, Language.fromTag(null))
    }

    @Test
    fun preferenceResolvesAgainstSystemLanguage() {
        assertEquals(Language.ZH, AppLanguage.SYSTEM.resolve(Language.ZH))
        assertEquals(Language.EN, AppLanguage.SYSTEM.resolve(Language.EN))
        assertEquals(Language.ZH, AppLanguage.CHINESE.resolve(Language.EN))
        assertEquals(Language.EN, AppLanguage.ENGLISH.resolve(Language.ZH))
    }

    @Test
    fun preferenceRoundTripsThroughStorage() {
        AppLanguage.entries.forEach { preference ->
            assertEquals(preference, AppLanguage.fromStorage(preference.storageValue))
        }
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage("bogus"))
    }

    @Test
    fun bothCataloguesDescribeTheSameUi() {
        assertEquals(Language.ZH, ZhStrings.language)
        assertEquals(Language.EN, EnStrings.language)
        assertNotEquals(ZhStrings.settingsTitle, EnStrings.settingsTitle)
        assertNotEquals(ZhStrings.liveSubtitles, EnStrings.liveSubtitles)
        assertNotEquals(ZhStrings.subtitleJumpToLatest, EnStrings.subtitleJumpToLatest)
        assertNotEquals(
            ZhStrings.playbackError(PlaybackError.CONNECTION_TIMEOUT),
            EnStrings.playbackError(PlaybackError.CONNECTION_TIMEOUT),
        )
        assertNotEquals(
            ZhStrings.formPhrase("go", WordForm.PAST),
            EnStrings.formPhrase("go", WordForm.PAST),
        )
    }

    @Test
    fun countsUseLanguageSpecificPluralisationAndUnits() {
        assertEquals("1 station found", EnStrings.resultCount(1))
        assertEquals("12 stations found", EnStrings.resultCount(12))
        assertEquals("找到 12 个电台", ZhStrings.resultCount(12))
        assertTrue(EnStrings.stationCount(12_000).contains("12K"))
        assertTrue(ZhStrings.stationCount(12_000).contains("1.2 万"))
    }

    @Test
    fun countryNamesFollowTheUiLanguage() {
        assertEquals("日本", ZhStrings.countryName("JP", "Japan"))
        assertEquals("Japan", EnStrings.countryName("JP", "Japan"))
        assertEquals("Türkiye", EnStrings.countryName("TR", "Turkey"))
        assertEquals("未知地区", ZhStrings.countryName("", ""))
        assertEquals("Unknown region", EnStrings.countryName("", ""))
    }

    @Test
    fun favoriteRemovalPromptNamesTheStationInBothLanguages() {
        assertEquals("取消收藏？", ZhStrings.removeFavoriteTitle)
        assertEquals("Remove from favorites?", EnStrings.removeFavoriteTitle)
        assertTrue(ZhStrings.removeFavoriteMessage("Jazz FM").contains("Jazz FM"))
        assertTrue(EnStrings.removeFavoriteMessage("Jazz FM").contains("Jazz FM"))
        assertNotEquals(
            ZhStrings.removeFavoriteMessage("Jazz FM"),
            EnStrings.removeFavoriteMessage("Jazz FM"),
        )
    }

    @Test
    fun genreAndPlaybackFallbacksAreLocalized() {
        assertEquals("全部", ZhStrings.genreName(null))
        assertEquals("All", EnStrings.genreName(null))
        assertEquals("Hip-hop", EnStrings.genreName("hip hop"))
        assertEquals("缓冲中", ZhStrings.buffering)
        assertEquals("Buffering", EnStrings.buffering)
    }
}
