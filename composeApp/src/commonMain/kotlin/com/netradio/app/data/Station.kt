package com.netradio.app.data

import com.netradio.app.i18n.AppLocale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One radio station as returned by the Radio Browser community directory.
 *
 * Every field has a default value: the API is community maintained, so a missing
 * key must never break deserialization for the whole response.
 */
@Serializable
data class Station(
    @SerialName("stationuuid") val stationuuid: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("url") val url: String = "",
    @SerialName("url_resolved") val urlResolved: String = "",
    @SerialName("homepage") val homepage: String = "",
    @SerialName("favicon") val favicon: String = "",
    @SerialName("tags") val tags: String = "",
    @SerialName("country") val country: String = "",
    @SerialName("countrycode") val countrycode: String = "",
    @SerialName("language") val language: String = "",
    @SerialName("codec") val codec: String = "",
    @SerialName("bitrate") val bitrate: Int = 0,
    @SerialName("hls") val hls: Int = 0,
    @SerialName("votes") val votes: Int = 0,
    @SerialName("clickcount") val clickcount: Int = 0,
    @SerialName("lastcheckok") val lastCheckOk: Int = 1,
) {
    /** Prefer the resolved URL: [url] is often a playlist the station itself rewrites. */
    val streamUrl: String
        get() = urlResolved.ifBlank { url }

    val displayName: String
        get() = name.trim().ifBlank { AppLocale.tr("未知电台", "Unknown station") }

    val tagList: List<String>
        get() = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    val prettyTags: String
        get() = tagList
            .take(2)
            .joinToString(" · ") { tag -> tag.replaceFirstChar { it.uppercase() } }

    val metaLine: String
        get() = listOf(country, prettyTags)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

    val qualityLabel: String
        get() = buildList {
            codec.trim().takeIf { it.isNotEmpty() }?.let { add(it.uppercase()) }
            if (bitrate > 0) add("$bitrate kbps")
        }.joinToString(" · ")

    val isHls: Boolean
        get() = hls == 1 || streamUrl.contains(".m3u8", ignoreCase = true)
}
