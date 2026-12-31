package ru.zpotify.core.data

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface CacheSettingsStore {
    val maxCachedCollections: StateFlow<Int>

    fun setMaxCachedCollections(value: Int)
}

class SharedPreferencesCacheSettingsStore(
    private val prefs: SharedPreferences,
) : CacheSettingsStore {
    private val mutableMax =
        MutableStateFlow(prefs.getInt(KEY_MAX_CACHED, DEFAULT_MAX_CACHED).coerceIn(MIN_MAX_CACHED, MAX_MAX_CACHED))
    override val maxCachedCollections: StateFlow<Int> = mutableMax.asStateFlow()

    override fun setMaxCachedCollections(value: Int) {
        val clamped = value.coerceIn(MIN_MAX_CACHED, MAX_MAX_CACHED)
        prefs.edit().putInt(KEY_MAX_CACHED, clamped).apply()
        mutableMax.value = clamped
    }

    companion object {
        const val DEFAULT_MAX_CACHED = 30
        const val MIN_MAX_CACHED = 5
        const val MAX_MAX_CACHED = 100
        private const val KEY_MAX_CACHED = "max_cached_collections"
    }
}

class InMemoryCacheSettingsStore(
    initial: Int = SharedPreferencesCacheSettingsStore.DEFAULT_MAX_CACHED,
) : CacheSettingsStore {
    private val mutableMax = MutableStateFlow(initial)
    override val maxCachedCollections: StateFlow<Int> = mutableMax.asStateFlow()

    override fun setMaxCachedCollections(value: Int) {
        mutableMax.value = value
    }
}
