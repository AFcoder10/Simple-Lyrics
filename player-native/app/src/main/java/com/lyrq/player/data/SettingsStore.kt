package com.lyrq.player.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class BackgroundStyle {
    SPINNING_BLUR,
    ACRYLIC,
    STATIC_COLOR,
}

enum class MotionArtworkSource {
    APPLE_FIRST,
    CANVAS_FIRST,
    APPLE_ONLY,
    CANVAS_ONLY,
    OFF;

    val usesApple: Boolean
        get() = this == APPLE_FIRST || this == CANVAS_FIRST || this == APPLE_ONLY

    val usesCanvas: Boolean
        get() = this == APPLE_FIRST || this == CANVAS_FIRST || this == CANVAS_ONLY
}

/**
 * Persists user settings via SharedPreferences and exposes reactive StateFlows.
 */
object SettingsStore {
    private const val PREFS_NAME = "simple_lyrics_prefs"
    private lateinit var prefs: SharedPreferences

    private val _romanizationEnabled = MutableStateFlow(true)
    val romanizationEnabled: StateFlow<Boolean> = _romanizationEnabled.asStateFlow()

    private val _lyricsFontSize = MutableStateFlow(33f)
    val lyricsFontSize: StateFlow<Float> = _lyricsFontSize.asStateFlow()

    private val _lyricsOffsetMs = MutableStateFlow(0)
    val lyricsOffsetMs: StateFlow<Int> = _lyricsOffsetMs.asStateFlow()

    private val _activeAudioOutputKey = MutableStateFlow("speaker")
    private val _activeAudioOutputLabel = MutableStateFlow("Phone Speaker")
    val activeAudioOutputLabel: StateFlow<String> = _activeAudioOutputLabel.asStateFlow()
    private val audioOutputOffsets = mutableMapOf<String, Int>()

    private val _playerOffsetMs = MutableStateFlow(0)
    val playerOffsetMs: StateFlow<Int> = _playerOffsetMs.asStateFlow()

    private val _activePlayerPackage = MutableStateFlow("")
    val activePlayerPackage: StateFlow<String> = _activePlayerPackage.asStateFlow()
    private val _activePlayerLabel = MutableStateFlow("No Player Active")
    val activePlayerLabel: StateFlow<String> = _activePlayerLabel.asStateFlow()
    private val playerOffsets = mutableMapOf<String, Int>()

    private val _adaptiveAccentEnabled = MutableStateFlow(false)
    val adaptiveAccentEnabled: StateFlow<Boolean> = _adaptiveAccentEnabled.asStateFlow()

    private val _colorBloomEnabled = MutableStateFlow(false)
    val colorBloomEnabled: StateFlow<Boolean> = _colorBloomEnabled.asStateFlow()

    private val _colorBloomIntensity = MutableStateFlow(0.70f)
    val colorBloomIntensity: StateFlow<Float> = _colorBloomIntensity.asStateFlow()

    private val _colorBloomSpeed = MutableStateFlow(1.0f)
    val colorBloomSpeed: StateFlow<Float> = _colorBloomSpeed.asStateFlow()

    private val _hapticLyricsEnabled = MutableStateFlow(false)
    val hapticLyricsEnabled: StateFlow<Boolean> = _hapticLyricsEnabled.asStateFlow()

    private val _hapticIntensity = MutableStateFlow(0.5f)
    val hapticIntensity: StateFlow<Float> = _hapticIntensity.asStateFlow()

    private val _wordToWordHapticsEnabled = MutableStateFlow(true)
    val wordToWordHapticsEnabled: StateFlow<Boolean> = _wordToWordHapticsEnabled.asStateFlow()

    private val _parallaxEnabled = MutableStateFlow(false)
    val parallaxEnabled: StateFlow<Boolean> = _parallaxEnabled.asStateFlow()

    private val _parallaxStrength = MutableStateFlow(1f)
    val parallaxStrength: StateFlow<Float> = _parallaxStrength.asStateFlow()

    private val _keepScreenOnEnabled = MutableStateFlow(true)
    val keepScreenOnEnabled: StateFlow<Boolean> = _keepScreenOnEnabled.asStateFlow()

    private val _performanceModeEnabled = MutableStateFlow(false)
    val performanceModeEnabled: StateFlow<Boolean> = _performanceModeEnabled.asStateFlow()

    private val _animatedArtworkEnabled = MutableStateFlow(true)
    val animatedArtworkEnabled: StateFlow<Boolean> = _animatedArtworkEnabled.asStateFlow()

    private val _motionArtworkSource = MutableStateFlow(MotionArtworkSource.APPLE_FIRST)
    val motionArtworkSource: StateFlow<MotionArtworkSource> = _motionArtworkSource.asStateFlow()

    private val _showBackgroundInFullScreenArtwork = MutableStateFlow(false)
    val showBackgroundInFullScreenArtwork: StateFlow<Boolean> =
        _showBackgroundInFullScreenArtwork.asStateFlow()

    private val _upNextEnabled = MutableStateFlow(true)
    val upNextEnabled: StateFlow<Boolean> = _upNextEnabled.asStateFlow()

    private val _backgroundStyle = MutableStateFlow(BackgroundStyle.SPINNING_BLUR)
    val backgroundStyle: StateFlow<BackgroundStyle> = _backgroundStyle.asStateFlow()

    private val _blurIntensity = MutableStateFlow(3.0f)
    val blurIntensity: StateFlow<Float> = _blurIntensity.asStateFlow()

    private val _blurAnimationSpeed = MutableStateFlow(1f)
    val blurAnimationSpeed: StateFlow<Float> = _blurAnimationSpeed.asStateFlow()

    private val _grainIntensity = MutableStateFlow(0.04f)
    val grainIntensity: StateFlow<Float> = _grainIntensity.asStateFlow()

    private val _staticVibrancy = MutableStateFlow(1.8f)
    val staticVibrancy: StateFlow<Float> = _staticVibrancy.asStateFlow()

    private val _staticContrast = MutableStateFlow(1f)
    val staticContrast: StateFlow<Float> = _staticContrast.asStateFlow()

    val defaultProviderOrder: List<String> = listOf(
        "bareminimum",
        "lrcmux",
        "unison",
        "amll_ttml_db",
        "lrc_red",
        "rmm_revival",
        "netease",
        "kugou",
        "qq_music",
        "kuwo",
        "lrclib",
    )

    val defaultDisabledProviders: Set<String> = setOf("kuwo", "lrclib")

    private val _providerOrder = MutableStateFlow(defaultProviderOrder)
    val providerOrder: StateFlow<List<String>> = _providerOrder.asStateFlow()

    private val _disabledProviders = MutableStateFlow(defaultDisabledProviders)
    val disabledProviders: StateFlow<Set<String>> = _disabledProviders.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _romanizationEnabled.value = prefs.getBoolean("romanization_enabled", true)
            _lyricsFontSize.value = prefs.getFloat("lyrics_font_size", 33f)
            _lyricsOffsetMs.value = prefs.getInt("lyrics_offset_ms", 0)
            audioOutputOffsets.clear()
            prefs.getString("lyrics_offset_by_output", null)?.let { raw ->
                runCatching {
                    val obj = JSONObject(raw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        audioOutputOffsets[k] = obj.optInt(k, 0).coerceIn(-1000, 1000)
                    }
                }
            }
            if (!audioOutputOffsets.containsKey("speaker") && _lyricsOffsetMs.value != 0) {
                audioOutputOffsets["speaker"] = _lyricsOffsetMs.value
            }
            playerOffsets.clear()
            prefs.getString("lyrics_offset_by_player", null)?.let { raw ->
                runCatching {
                    val obj = JSONObject(raw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optInt(k, 0).coerceIn(-1000, 1000)
                        if (v != 0) playerOffsets[k] = v
                    }
                }
            }
            _playerOffsetMs.value = _activePlayerPackage.value.takeIf { it.isNotBlank() }?.let { playerOffsets[it] } ?: 0
            _adaptiveAccentEnabled.value = prefs.getBoolean("adaptive_accent_enabled", false)
            _colorBloomEnabled.value = prefs.getBoolean("color_bloom_enabled", false)
            _colorBloomIntensity.value = prefs.getFloat("color_bloom_intensity", 0.70f).coerceIn(0.20f, 1.0f)
            _colorBloomSpeed.value = prefs.getFloat("color_bloom_speed", 1.0f).coerceIn(0.5f, 2.0f)
            _hapticLyricsEnabled.value = prefs.getBoolean("haptic_lyrics_enabled", false)
            _hapticIntensity.value = prefs.getFloat("haptic_intensity", 0.5f)
            _wordToWordHapticsEnabled.value = prefs.getBoolean("word_to_word_haptics_enabled", true)
            _parallaxEnabled.value = prefs.getBoolean("parallax_enabled", false)
            _parallaxStrength.value = prefs.getFloat("parallax_strength", 1f)
            _keepScreenOnEnabled.value = prefs.getBoolean("keep_screen_on_enabled", true)
            _performanceModeEnabled.value = prefs.getBoolean("performance_mode_enabled", false)
            val legacyAnimEnabled = prefs.getBoolean("animated_artwork_enabled", true)
            val savedMotionName = prefs.getString("motion_artwork_source", null)
            val motionSource = savedMotionName
                ?.let { name -> MotionArtworkSource.entries.firstOrNull { it.name == name } }
                ?: if (legacyAnimEnabled) MotionArtworkSource.APPLE_FIRST else MotionArtworkSource.OFF
            _motionArtworkSource.value = motionSource
            _animatedArtworkEnabled.value = motionSource.usesApple
            _showBackgroundInFullScreenArtwork.value =
                prefs.getBoolean("show_background_in_full_screen_artwork", false)
            _upNextEnabled.value = prefs.getBoolean("up_next_enabled", true)

            val styleIdx = prefs.getInt("background_style", 0)
                .coerceIn(0, BackgroundStyle.entries.lastIndex)
            _backgroundStyle.value = BackgroundStyle.entries[styleIdx]

            _blurIntensity.value = prefs.getFloat("blur_intensity", 3.0f)
            _blurAnimationSpeed.value = prefs.getFloat("blur_animation_speed", 1f)
            _grainIntensity.value = prefs.getFloat("grain_intensity", 0.04f)
            _staticVibrancy.value = prefs.getFloat("static_vibrancy", 1.8f)
            _staticContrast.value = prefs.getFloat("static_contrast", 1f)

            val savedOrder = prefs.getString("lyrics_provider_order", null)
                ?.split(',')
                ?.filter { it in defaultProviderOrder }
                .orEmpty()
            val mergedOrder = (savedOrder + defaultProviderOrder).distinct()
            _providerOrder.value = mergedOrder
            _disabledProviders.value = prefs.getStringSet("lyrics_disabled_providers", defaultDisabledProviders)
                ?.filter { it in defaultProviderOrder }
                ?.toSet()
                ?: defaultDisabledProviders
            initialized = true
        }
    }

    fun setRomanizationEnabled(value: Boolean) {
        _romanizationEnabled.value = value
        prefs.edit().putBoolean("romanization_enabled", value).apply()
    }

    fun setLyricsFontSize(value: Float) {
        val clamped = value.coerceIn(20f, 60f)
        _lyricsFontSize.value = clamped
        prefs.edit().putFloat("lyrics_font_size", clamped).apply()
    }

    fun setLyricsOffsetMs(value: Int) {
        val clamped = value.coerceIn(-1000, 1000)
        _lyricsOffsetMs.value = clamped
        val key = _activeAudioOutputKey.value
        audioOutputOffsets[key] = clamped
        val json = JSONObject()
        audioOutputOffsets.forEach { (k, v) -> json.put(k, v) }
        prefs.edit()
            .putInt("lyrics_offset_ms", clamped)
            .putString("lyrics_offset_by_output", json.toString())
            .apply()
    }

    fun setActiveAudioOutput(key: String, label: String) {
        val cleanKey = key.trim().ifBlank { "speaker" }
        _activeAudioOutputKey.value = cleanKey
        _activeAudioOutputLabel.value = label.trim().ifBlank { "Phone Speaker" }
        val saved = audioOutputOffsets[cleanKey] ?: 0
        if (_lyricsOffsetMs.value != saved) {
            _lyricsOffsetMs.value = saved
        }
    }

    fun setPlayerOffsetMs(value: Int) {
        val pkg = _activePlayerPackage.value.trim()
        if (pkg.isBlank()) return
        val clamped = value.coerceIn(-1000, 1000)
        _playerOffsetMs.value = clamped
        if (clamped == 0) {
            playerOffsets.remove(pkg)
        } else {
            playerOffsets[pkg] = clamped
        }
        val json = JSONObject()
        playerOffsets.forEach { (k, v) -> json.put(k, v) }
        prefs.edit()
            .putString("lyrics_offset_by_player", json.toString())
            .apply()
    }

    fun setActivePlayer(packageName: String, label: String) {
        val cleanPkg = packageName.trim()
        _activePlayerPackage.value = cleanPkg
        _activePlayerLabel.value = when {
            cleanPkg.isBlank() -> "No Player Active"
            label.isNotBlank() -> label.trim()
            else -> cleanPkg
        }
        val saved = if (cleanPkg.isNotBlank()) playerOffsets[cleanPkg] ?: 0 else 0
        if (_playerOffsetMs.value != saved) {
            _playerOffsetMs.value = saved
        }
    }

    fun setAdaptiveAccentEnabled(value: Boolean) {
        _adaptiveAccentEnabled.value = value
        prefs.edit().putBoolean("adaptive_accent_enabled", value).apply()
    }

    fun setColorBloomEnabled(value: Boolean) {
        _colorBloomEnabled.value = value
        prefs.edit().putBoolean("color_bloom_enabled", value).apply()
    }

    fun setColorBloomIntensity(value: Float) {
        val clamped = value.coerceIn(0.20f, 1.0f)
        _colorBloomIntensity.value = clamped
        prefs.edit().putFloat("color_bloom_intensity", clamped).apply()
    }

    fun setColorBloomSpeed(value: Float) {
        val clamped = value.coerceIn(0.5f, 2.0f)
        _colorBloomSpeed.value = clamped
        prefs.edit().putFloat("color_bloom_speed", clamped).apply()
    }

    fun resetBloomDefaults() {
        _colorBloomIntensity.value = 0.70f
        _colorBloomSpeed.value = 1.0f
        prefs.edit()
            .putFloat("color_bloom_intensity", 0.70f)
            .putFloat("color_bloom_speed", 1.0f)
            .apply()
    }

    fun setHapticLyricsEnabled(value: Boolean) {
        _hapticLyricsEnabled.value = value
        prefs.edit().putBoolean("haptic_lyrics_enabled", value).apply()
    }

    fun setHapticIntensity(value: Float) {
        _hapticIntensity.value = value
        prefs.edit().putFloat("haptic_intensity", value).apply()
    }

    fun setWordToWordHapticsEnabled(value: Boolean) {
        _wordToWordHapticsEnabled.value = value
        prefs.edit().putBoolean("word_to_word_haptics_enabled", value).apply()
    }

    fun setParallaxEnabled(value: Boolean) {
        _parallaxEnabled.value = value
        prefs.edit().putBoolean("parallax_enabled", value).apply()
    }

    fun setParallaxStrength(value: Float) {
        _parallaxStrength.value = value
        prefs.edit().putFloat("parallax_strength", value).apply()
    }

    fun setKeepScreenOnEnabled(value: Boolean) {
        _keepScreenOnEnabled.value = value
        prefs.edit().putBoolean("keep_screen_on_enabled", value).apply()
    }

    fun setPerformanceModeEnabled(value: Boolean) {
        _performanceModeEnabled.value = value
        prefs.edit().putBoolean("performance_mode_enabled", value).apply()
    }

    fun setAnimatedArtworkEnabled(value: Boolean) {
        val next = if (value) {
            if (_motionArtworkSource.value == MotionArtworkSource.OFF) MotionArtworkSource.APPLE_FIRST
            else _motionArtworkSource.value
        } else {
            MotionArtworkSource.OFF
        }
        setMotionArtworkSource(next)
    }

    fun setMotionArtworkSource(source: MotionArtworkSource) {
        _motionArtworkSource.value = source
        _animatedArtworkEnabled.value = source.usesApple
        prefs.edit()
            .putString("motion_artwork_source", source.name)
            .putBoolean("animated_artwork_enabled", source.usesApple)
            .apply()
    }

    fun setShowBackgroundInFullScreenArtwork(value: Boolean) {
        _showBackgroundInFullScreenArtwork.value = value
        prefs.edit().putBoolean("show_background_in_full_screen_artwork", value).apply()
    }

    fun setUpNextEnabled(value: Boolean) {
        _upNextEnabled.value = value
        prefs.edit().putBoolean("up_next_enabled", value).apply()
    }

    fun setBackgroundStyle(style: BackgroundStyle) {
        _backgroundStyle.value = style
        prefs.edit().putInt("background_style", style.ordinal).apply()
    }

    fun setBlurIntensity(value: Float) {
        _blurIntensity.value = value
        prefs.edit().putFloat("blur_intensity", value).apply()
    }

    fun setBlurAnimationSpeed(value: Float) {
        _blurAnimationSpeed.value = value
        prefs.edit().putFloat("blur_animation_speed", value).apply()
    }

    fun setGrainIntensity(value: Float) {
        _grainIntensity.value = value
        prefs.edit().putFloat("grain_intensity", value).apply()
    }

    fun setStaticVibrancy(value: Float) {
        _staticVibrancy.value = value
        prefs.edit().putFloat("static_vibrancy", value).apply()
    }

    fun setStaticContrast(value: Float) {
        _staticContrast.value = value
        prefs.edit().putFloat("static_contrast", value).apply()
    }

    fun setProviderOrder(order: List<String>) {
        val cleaned = (order.filter { it in defaultProviderOrder } + defaultProviderOrder).distinct()
        _providerOrder.value = cleaned
        prefs.edit().putString("lyrics_provider_order", cleaned.joinToString(",")).apply()
    }

    fun setProviderEnabled(id: String, enabled: Boolean) {
        if (id !in defaultProviderOrder) return
        val next = _disabledProviders.value.toMutableSet()
        if (enabled) next.remove(id) else next.add(id)
        _disabledProviders.value = next
        prefs.edit().putStringSet("lyrics_disabled_providers", next).apply()
    }

    fun resetProviderDefaults() {
        _providerOrder.value = defaultProviderOrder
        _disabledProviders.value = defaultDisabledProviders
        prefs.edit()
            .putString("lyrics_provider_order", defaultProviderOrder.joinToString(","))
            .putStringSet("lyrics_disabled_providers", defaultDisabledProviders)
            .apply()
    }
}
