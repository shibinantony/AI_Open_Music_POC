package com.brave.jsabmusic.equalizer

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Interfaces directly with Android's native AudioEffect HAL.
 * Configures the hardware 5-band parametric equalizer and sub-bass booster via audioSessionId.
 */
class HardwareEqualizerManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("jsab_hw_equalizer_prefs", Context.MODE_PRIVATE)

    private var nativeEqualizer: Equalizer? = null
    private var nativeBassBoost: BassBoost? = null
    private var currentSessionId: Int = 0

    private val _bandGains = MutableStateFlow(FloatArray(5) { 0f })
    val bandGains: StateFlow<FloatArray> = _bandGains.asStateFlow()

    private val _bassBoost = MutableStateFlow(0f)
    val bassBoost: StateFlow<Float> = _bassBoost.asStateFlow()

    private val _currentPreset = MutableStateFlow("Flat")
    val currentPreset: StateFlow<String> = _currentPreset.asStateFlow()

    init {
        loadPersistedState()
    }

    /**
     * Attaches native audio effects to the active ExoPlayer [audioSessionId].
     */
    fun attachToAudioSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || (audioSessionId == currentSessionId && nativeEqualizer != null)) return
        currentSessionId = audioSessionId

        releaseEffectsOnly()

        try {
            nativeEqualizer = Equalizer(0, audioSessionId).apply {
                enabled = true
            }
            nativeBassBoost = BassBoost(0, audioSessionId).apply {
                enabled = true
            }
            applyCurrentSettingsToHardware()
        } catch (_: Throwable) {
            // Audio HAL not exposed on this output route
        }
    }

    fun setBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex in 0..4) {
            val clamped = gainDb.coerceIn(-12f, 12f)
            val updated = _bandGains.value.clone()
            updated[bandIndex] = clamped
            _bandGains.value = updated
            _currentPreset.value = "Custom"
            saveState()
            applyBandGainToHardware(bandIndex, clamped)
        }
    }

    fun setBassBoost(gainDb: Float) {
        val clamped = gainDb.coerceIn(0f, 10f)
        _bassBoost.value = clamped
        saveState()
        applyBassBoostToHardware(clamped)
    }

    fun applyPreset(presetName: String) {
        val preset = EqualizerDefaults.PRESETS.find { it.name == presetName } ?: return
        _bandGains.value = preset.gains.clone()
        _bassBoost.value = preset.bassBoost
        _currentPreset.value = preset.name
        saveState()
        applyCurrentSettingsToHardware()
    }

    fun resetToFlat() {
        applyPreset("Flat")
    }

    private fun applyCurrentSettingsToHardware() {
        for (i in 0..4) {
            applyBandGainToHardware(i, _bandGains.value[i])
        }
        applyBassBoostToHardware(_bassBoost.value)
    }

    private fun applyBandGainToHardware(bandIndex: Int, gainDb: Float) {
        nativeEqualizer?.let { eq ->
            try {
                if (bandIndex < eq.numberOfBands) {
                    val range = eq.bandLevelRange
                    val minMb = range.getOrNull(0)?.toInt() ?: -1500
                    val maxMb = range.getOrNull(1)?.toInt() ?: 1500
                    val millibels = (gainDb * 100).toInt().coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(bandIndex.toShort(), millibels)
                }
            } catch (_: Throwable) {}
        }
    }

    private fun applyBassBoostToHardware(gainDb: Float) {
        nativeBassBoost?.let { bb ->
            try {
                val strength = ((gainDb / 10.0f) * 1000).toInt().coerceIn(0, 1000).toShort()
                bb.setStrength(strength)
            } catch (_: Throwable) {}
        }
    }

    private fun saveState() {
        prefs.edit().apply {
            for (i in 0..4) {
                putFloat("band_$i", _bandGains.value[i])
            }
            putFloat("bass_boost", _bassBoost.value)
            putString("preset_name", _currentPreset.value)
            apply()
        }
    }

    private fun loadPersistedState() {
        val gains = FloatArray(5)
        for (i in 0..4) {
            gains[i] = prefs.getFloat("band_$i", 0f)
        }
        _bandGains.value = gains
        _bassBoost.value = prefs.getFloat("bass_boost", 0f)
        _currentPreset.value = prefs.getString("preset_name", "Flat") ?: "Flat"
    }

    private fun releaseEffectsOnly() {
        try {
            nativeEqualizer?.release()
            nativeBassBoost?.release()
        } catch (_: Throwable) {}
        nativeEqualizer = null
        nativeBassBoost = null
    }

    fun release() {
        releaseEffectsOnly()
        currentSessionId = 0
    }
}
