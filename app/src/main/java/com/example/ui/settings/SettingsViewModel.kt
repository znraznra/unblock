package com.example.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.BackupManager
import com.example.data.BackupPayload
import com.example.data.NearbyTransferManager
import com.example.data.UnblockRepository
import com.example.data.UserPreferences
import com.example.ui.theme.GameThemes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
  private val repository: UnblockRepository,
  appContext: Context,
) : ViewModel() {

  val preferences: StateFlow<UserPreferences> =
    repository.userPreferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = UserPreferences(),
    )

  private val _pendingImportBackup = MutableStateFlow<BackupPayload?>(null)
  val pendingImportBackup: StateFlow<BackupPayload?> = _pendingImportBackup.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  val nearbyTransferManager = NearbyTransferManager(appContext.applicationContext, viewModelScope)

  fun setTheme(themeId: String) {
    viewModelScope.launch { repository.preferencesRepository.setTheme(themeId) }
  }

  fun randomizeTheme() {
    val next = GameThemes.randomOtherThan(preferences.value.selectedThemeId)
    setTheme(next.id)
  }

  fun setSoundEnabled(enabled: Boolean) {
    viewModelScope.launch { repository.preferencesRepository.setSoundEnabled(enabled) }
  }

  fun setHapticsEnabled(enabled: Boolean) {
    viewModelScope.launch { repository.preferencesRepository.setHapticsEnabled(enabled) }
  }

  fun setTimerEnabled(enabled: Boolean) {
    viewModelScope.launch { repository.preferencesRepository.setTimerEnabled(enabled) }
  }

  fun setColorblindPatternsEnabled(enabled: Boolean) {
    viewModelScope.launch { repository.preferencesRepository.setColorblindPatternsEnabled(enabled) }
  }

  fun exportBackupViaShareSheet(context: Context) {
    viewModelScope.launch {
      runCatching {
          val json = repository.createBackupJson()
          val shareIntent = BackupManager.createShareIntent(context, json)
          val chooser = Intent.createChooser(shareIntent, "Export unblock-backup.json")
          context.startActivity(chooser)
        }
        .onFailure { err ->
          _statusMessage.value = "Export failed: ${err.message ?: "Unknown error"}"
        }
    }
  }

  fun prepareImportFromUri(context: Context, uri: Uri) {
    viewModelScope.launch {
      BackupManager.readBackupFromUri(context, uri)
        .onSuccess { payload -> _pendingImportBackup.value = payload }
        .onFailure { err ->
          _statusMessage.value = "Invalid backup file: ${err.message ?: "Unable to read JSON"}"
        }
    }
  }

  fun stageNearbyBackup(payload: BackupPayload) {
    _pendingImportBackup.value = payload
  }

  fun confirmImportBackup() {
    val payload = _pendingImportBackup.value ?: return
    _pendingImportBackup.value = null
    viewModelScope.launch {
      runCatching { repository.applyBackupAtomic(payload) }
        .onSuccess {
          _statusMessage.value =
            "Restored ${payload.summary.completedLevelsCount} levels and ${payload.summary.dailyCompletedCount} daily challenges."
          nearbyTransferManager.resetState()
        }
        .onFailure { err ->
          _statusMessage.value = "Restore failed: ${err.message ?: "Database error"}"
        }
    }
  }

  fun dismissPendingImport() {
    _pendingImportBackup.value = null
  }

  fun clearStatusMessage() {
    _statusMessage.value = null
  }

  fun buildBackupJsonForNearby(onReady: (String) -> Unit) {
    viewModelScope.launch {
      val json = repository.createBackupJson()
      onReady(json)
    }
  }

  override fun onCleared() {
    nearbyTransferManager.stop()
  }

  class Factory(
    private val repository: UnblockRepository,
    private val appContext: Context,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      SettingsViewModel(repository, appContext) as T
  }
}
