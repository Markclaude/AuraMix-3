package com.example.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mixSettingsDataStore by preferencesDataStore(name = "automix_settings")

data class MixSettings(
  val autoMixEnabled: Boolean = true,
  val maxTransitionSeconds: Int = DEFAULT_TRANSITION_SECONDS,
  val tempoMatchingEnabled: Boolean = true,
  val analyzeOnlyWhileCharging: Boolean = false,
  val instrumentTaggingEnabled: Boolean = false,
) {
  companion object {
    const val MIN_TRANSITION_SECONDS = 2
    const val DEFAULT_TRANSITION_SECONDS = 8
    const val MAX_TRANSITION_SECONDS = 32
  }
}

class MixSettingsRepository private constructor(context: Context) {
  private val dataStore = context.applicationContext.mixSettingsDataStore

  val settingsFlow: Flow<MixSettings> =
    dataStore.data.map { prefs ->
      val enabled = prefs[KEY_AUTOMIX_ENABLED] ?: true
      val seconds =
        (prefs[KEY_MAX_TRANSITION_SECONDS] ?: MixSettings.DEFAULT_TRANSITION_SECONDS)
          .coerceIn(MixSettings.MIN_TRANSITION_SECONDS, MixSettings.MAX_TRANSITION_SECONDS)
      val tempoMatching = prefs[KEY_TEMPO_MATCHING_ENABLED] ?: true
      val chargingOnly = prefs[KEY_ANALYZE_WHILE_CHARGING] ?: false
      val instrumentTagging = prefs[KEY_INSTRUMENT_TAGGING_ENABLED] ?: false
      MixSettings(
        autoMixEnabled = enabled,
        maxTransitionSeconds = seconds,
        tempoMatchingEnabled = tempoMatching,
        analyzeOnlyWhileCharging = chargingOnly,
        instrumentTaggingEnabled = instrumentTagging,
      )
    }

  suspend fun setAutoMixEnabled(enabled: Boolean) {
    dataStore.edit { prefs -> prefs[KEY_AUTOMIX_ENABLED] = enabled }
  }

  suspend fun setMaxTransitionSeconds(seconds: Int) {
    val clamped =
      seconds.coerceIn(MixSettings.MIN_TRANSITION_SECONDS, MixSettings.MAX_TRANSITION_SECONDS)
    dataStore.edit { prefs -> prefs[KEY_MAX_TRANSITION_SECONDS] = clamped }
  }

  suspend fun setTempoMatchingEnabled(enabled: Boolean) {
    dataStore.edit { prefs -> prefs[KEY_TEMPO_MATCHING_ENABLED] = enabled }
  }

  suspend fun setAnalyzeOnlyWhileCharging(chargingOnly: Boolean) {
    dataStore.edit { prefs -> prefs[KEY_ANALYZE_WHILE_CHARGING] = chargingOnly }
  }

  suspend fun setInstrumentTaggingEnabled(enabled: Boolean) {
    dataStore.edit { prefs -> prefs[KEY_INSTRUMENT_TAGGING_ENABLED] = enabled }
  }

  companion object {
    private val KEY_AUTOMIX_ENABLED = booleanPreferencesKey("automix_enabled")
    private val KEY_MAX_TRANSITION_SECONDS = intPreferencesKey("max_transition_seconds")
    private val KEY_TEMPO_MATCHING_ENABLED = booleanPreferencesKey("tempo_matching_enabled")
    private val KEY_ANALYZE_WHILE_CHARGING = booleanPreferencesKey("analyze_while_charging")
    private val KEY_INSTRUMENT_TAGGING_ENABLED =
      booleanPreferencesKey("instrument_tagging_enabled")

    @Volatile private var instance: MixSettingsRepository? = null

    fun getInstance(context: Context): MixSettingsRepository =
      instance
        ?: synchronized(this) {
          instance ?: MixSettingsRepository(context.applicationContext).also { instance = it }
        }
  }
}
