package ru.zpotify.core.data

import android.content.SharedPreferences

object HomeSectionOrder {
    const val LIKES = "likes"
    const val ALBUMS = "albums"
    const val PLAYLISTS = "playlists"
    const val PREFS_NAME = "zpotify_home_prefs"
    const val KEY_ORDER = "section_order"

    val DEFAULT: List<String> = listOf(LIKES, ALBUMS, PLAYLISTS)

    fun normalize(raw: String?): List<String> {
        val parsed =
            raw
                ?.split(',')
                ?.map(String::trim)
                ?.filter { it in DEFAULT }
                ?.distinct()
                .orEmpty()
        return parsed + DEFAULT.filterNot { it in parsed }
    }

    fun read(prefs: SharedPreferences): List<String> = normalize(prefs.getString(KEY_ORDER, null))

    fun write(
        prefs: SharedPreferences,
        order: List<String>,
    ) {
        val clean = normalize(order.joinToString(","))
        prefs.edit().putString(KEY_ORDER, clean.joinToString(",")).apply()
    }

    fun reset(prefs: SharedPreferences) {
        prefs.edit().remove(KEY_ORDER).apply()
    }
}
