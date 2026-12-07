package com.netradio.app.data

import android.content.Context

class AndroidKeyValueStore(context: Context) : KeyValueStore {

    private val preferences = context.getSharedPreferences("netradio_prefs", Context.MODE_PRIVATE)

    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun putString(key: String, value: String) {
        preferences.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        preferences.edit().remove(key).apply()
    }
}
