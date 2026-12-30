package com.lyrq.player.data.sources

import android.content.Context
import android.content.SharedPreferences
import com.lyrq.player.core.AddonManifest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists user-added BitChord-compatible addons (zero hardcoded proxy URLs).
 */
object AddonStore {
    private const val PREFS_NAME = "lyrq_player_addons"
    private const val KEY_ADDONS = "addons_json"

    private lateinit var prefs: SharedPreferences
    private val _addons = MutableStateFlow<List<AddonManifest>>(emptyList())
    val addons: StateFlow<List<AddonManifest>> = _addons.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _addons.value = loadFromPrefs()
            initialized = true
        }
    }

    fun upsert(manifest: AddonManifest) {
        val current = _addons.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == manifest.id || it.baseUrl == manifest.baseUrl }
        if (existingIdx >= 0) {
            val prev = current[existingIdx]
            current[existingIdx] = manifest.copy(enabled = prev.enabled, priority = prev.priority)
        } else {
            current.add(manifest.copy(priority = current.size))
        }
        save(current)
    }

    fun remove(id: String) {
        val next = _addons.value.filterNot { it.id == id }
            .mapIndexed { idx, a -> a.copy(priority = idx) }
        save(next)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val next = _addons.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        save(next)
    }

    fun move(fromIndex: Int, toIndex: Int) {
        val current = _addons.value.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val item = current.removeAt(fromIndex)
        current.add(toIndex, item)
        save(current.mapIndexed { idx, a -> a.copy(priority = idx) })
    }

    private fun save(list: List<AddonManifest>) {
        _addons.value = list
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("version", a.version)
                    .put("baseUrl", a.baseUrl)
                    .put("description", a.description)
                    .put("searchPath", a.searchPath)
                    .put("streamPath", a.streamPath)
                    .put("supportsSearch", a.supportsSearch)
                    .put("supportsStream", a.supportsStream)
                    .put("supportsAuth", a.supportsAuth)
                    .put("enabled", a.enabled)
                    .put("priority", a.priority),
            )
        }
        prefs.edit().putString(KEY_ADDONS, arr.toString()).apply()
    }

    private fun loadFromPrefs(): List<AddonManifest> {
        val raw = prefs.getString(KEY_ADDONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        AddonManifest(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            version = o.optString("version", "1.0.0"),
                            baseUrl = o.optString("baseUrl"),
                            description = o.optString("description"),
                            searchPath = o.optString("searchPath", "/search"),
                            streamPath = o.optString("streamPath", "/stream"),
                            supportsSearch = o.optBoolean("supportsSearch", true),
                            supportsStream = o.optBoolean("supportsStream", true),
                            supportsAuth = o.optBoolean("supportsAuth", false),
                            enabled = o.optBoolean("enabled", true),
                            priority = o.optInt("priority", i),
                        ),
                    )
                }
            }.sortedBy { it.priority }
        }.getOrDefault(emptyList())
    }
}
