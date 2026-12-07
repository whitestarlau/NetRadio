package com.netradio.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Country(
    val name: String = "",
    @SerialName("iso_3166_1") val code: String = "",
    @SerialName("stationcount") val stationcount: Int = 0,
)
