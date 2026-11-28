package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.unblockDataStore: DataStore<Preferences> by preferencesDataStore(name = "unblock_prefs")

data class UserPreferences(
  val selectedThemeId: String = "minimalist_slate",
  val soundEnabled: Boolean = true,
  val hapticsEnabled: Boolean = true,
  val timerEnabled: Boolean = true,
  val colorblindPatternsEnabled: Boolean = true,
  val onboardingCompleted: Boolean = false,
  val highestUnlockedLevel: Int = 1,
)

class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {
  constructor(context: Context) : this(context.applicationContext.unblockDataStore)

  private object Keys {
    val SELECTED_THEME = stringPreferencesKey("selected_theme")
    val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
    val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    val TIMER_ENABLED = booleanPreferencesKey("timer_enabled")
    val COLORBLIND_PATTERNS = booleanPreferencesKey("colorblind_patterns")
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val HIGHEST_UNLOCKED_LEVEL = intPreferencesKey("highest_unlocked_level")
  }

  val preferences: Flow<UserPreferences> =
    dataStore.data.map { prefs ->
      UserPreferences(
        selectedThemeId = prefs[Keys.SELECTED_THEME] ?: "minimalist_slate",
        soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
        hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
        timerEnabled = prefs[Keys.TIMER_ENABLED] ?: true,
        colorblindPatternsEnabled = prefs[Keys.COLORBLIND_PATTERNS] ?: true,
        onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
        highestUnlockedLevel = (prefs[Keys.HIGHEST_UNLOCKED_LEVEL] ?: 1).coerceAtLeast(1),
      )
    }

  suspend fun getSnapshot(): UserPreferences = preferences.first()

  suspend fun setTheme(themeId: String) {
    dataStore.edit { it[Keys.SELECTED_THEME] = themeId }
  }

  suspend fun setSoundEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
  }

  suspend fun setHapticsEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
  }

  suspend fun setTimerEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.TIMER_ENABLED] = enabled }
  }

  suspend fun setColorblindPatternsEnabled(enabled: Boolean) {
    dataStore.edit { it[Keys.COLORBLIND_PATTERNS] = enabled }
  }

  suspend fun markOnboardingCompleted() {
    dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = true }
  }

  suspend fun unlockUpToLevel(levelNumber: Int) {
    dataStore.edit { prefs ->
      val current = prefs[Keys.HIGHEST_UNLOCKED_LEVEL] ?: 1
      if (levelNumber > current) {
        prefs[Keys.HIGHEST_UNLOCKED_LEVEL] = levelNumber
      }
    }
  }

  suspend fun restoreFromBackup(restored: UserPreferences) {
    dataStore.edit { prefs ->
      prefs[Keys.SELECTED_THEME] = restored.selectedThemeId
      prefs[Keys.SOUND_ENABLED] = restored.soundEnabled
      prefs[Keys.HAPTICS_ENABLED] = restored.hapticsEnabled
      prefs[Keys.TIMER_ENABLED] = restored.timerEnabled
      prefs[Keys.COLORBLIND_PATTERNS] = restored.colorblindPatternsEnabled
      prefs[Keys.ONBOARDING_COMPLETED] = restored.onboardingCompleted
      prefs[Keys.HIGHEST_UNLOCKED_LEVEL] = restored.highestUnlockedLevel.coerceAtLeast(1)
    }
  }
}
