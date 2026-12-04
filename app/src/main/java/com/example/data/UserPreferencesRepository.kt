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

const val DEFAULT_INITIAL_HINTS = 5

data class UserPreferences(
  val selectedThemeId: String = "minimalist_slate",
  val soundEnabled: Boolean = true,
  val hapticsEnabled: Boolean = true,
  val timerEnabled: Boolean = true,
  val colorblindPatternsEnabled: Boolean = true,
  val onboardingCompleted: Boolean = false,
  val highestUnlockedLevel: Int = 1,
  val hintBalance: Int = DEFAULT_INITIAL_HINTS,
  val lastDailyHintClaimDate: String = "",
  val claimedStarMilestones: Int = 0,
  val hintSprintsCompleted: Int = 0,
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
    val HINT_BALANCE = intPreferencesKey("hint_balance")
    val LAST_DAILY_HINT_CLAIM_DATE = stringPreferencesKey("last_daily_hint_claim_date")
    val CLAIMED_STAR_MILESTONES = intPreferencesKey("claimed_star_milestones")
    val HINT_SPRINTS_COMPLETED = intPreferencesKey("hint_sprints_completed")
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
        hintBalance = (prefs[Keys.HINT_BALANCE] ?: DEFAULT_INITIAL_HINTS).coerceAtLeast(0),
        lastDailyHintClaimDate = prefs[Keys.LAST_DAILY_HINT_CLAIM_DATE] ?: "",
        claimedStarMilestones = (prefs[Keys.CLAIMED_STAR_MILESTONES] ?: 0).coerceAtLeast(0),
        hintSprintsCompleted = (prefs[Keys.HINT_SPRINTS_COMPLETED] ?: 0).coerceAtLeast(0),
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

  suspend fun spendHint(): Boolean {
    var spent = false
    dataStore.edit { prefs ->
      val current = (prefs[Keys.HINT_BALANCE] ?: DEFAULT_INITIAL_HINTS).coerceAtLeast(0)
      if (current > 0) {
        prefs[Keys.HINT_BALANCE] = current - 1
        spent = true
      }
    }
    return spent
  }

  suspend fun addHints(amount: Int) {
    if (amount <= 0) return
    dataStore.edit { prefs ->
      val current = (prefs[Keys.HINT_BALANCE] ?: DEFAULT_INITIAL_HINTS).coerceAtLeast(0)
      prefs[Keys.HINT_BALANCE] = current + amount
    }
  }

  suspend fun claimDailyFreeHints(todayIso: String, amount: Int = 2): Boolean {
    var claimed = false
    dataStore.edit { prefs ->
      val lastClaim = prefs[Keys.LAST_DAILY_HINT_CLAIM_DATE] ?: ""
      if (lastClaim != todayIso) {
        val current = (prefs[Keys.HINT_BALANCE] ?: DEFAULT_INITIAL_HINTS).coerceAtLeast(0)
        prefs[Keys.HINT_BALANCE] = current + amount.coerceAtLeast(0)
        prefs[Keys.LAST_DAILY_HINT_CLAIM_DATE] = todayIso
        claimed = true
      }
    }
    return claimed
  }

  suspend fun tryAdvanceStarMilestones(
    totalStars: Int,
    starsPerMilestone: Int = 10,
    rewardPerMilestone: Int = 3,
  ): Int {
    val reached = (totalStars / starsPerMilestone).coerceAtLeast(0)
    var awarded = 0
    dataStore.edit { prefs ->
      val claimed = (prefs[Keys.CLAIMED_STAR_MILESTONES] ?: 0).coerceAtLeast(0)
      if (reached > claimed) {
        awarded = (reached - claimed) * rewardPerMilestone
        val current = (prefs[Keys.HINT_BALANCE] ?: DEFAULT_INITIAL_HINTS).coerceAtLeast(0)
        prefs[Keys.HINT_BALANCE] = current + awarded
        prefs[Keys.CLAIMED_STAR_MILESTONES] = reached
      }
    }
    return awarded
  }

  suspend fun recordHintSprintClear(reward: Int = 2): Int {
    val safeReward = reward.coerceAtLeast(0)
    dataStore.edit { prefs ->
      val current = (prefs[Keys.HINT_BALANCE] ?: DEFAULT_INITIAL_HINTS).coerceAtLeast(0)
      val sprints = (prefs[Keys.HINT_SPRINTS_COMPLETED] ?: 0).coerceAtLeast(0)
      prefs[Keys.HINT_BALANCE] = current + safeReward
      prefs[Keys.HINT_SPRINTS_COMPLETED] = sprints + 1
    }
    return safeReward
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
      prefs[Keys.HINT_BALANCE] = restored.hintBalance.coerceAtLeast(0)
      prefs[Keys.LAST_DAILY_HINT_CLAIM_DATE] = restored.lastDailyHintClaimDate
      prefs[Keys.CLAIMED_STAR_MILESTONES] = restored.claimedStarMilestones.coerceAtLeast(0)
      prefs[Keys.HINT_SPRINTS_COMPLETED] = restored.hintSprintsCompleted.coerceAtLeast(0)
    }
  }
}
