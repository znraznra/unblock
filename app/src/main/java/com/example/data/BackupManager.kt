package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.engine.CalendarUtils
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummary(
  val exportedAtMs: Long,
  val schemaVersion: Int,
  val completedLevelsCount: Int,
  val totalStars: Int,
  val dailyCompletedCount: Int,
  val bestDailyStreak: Int,
  val highestUnlockedLevel: Int,
)

data class BackupPayload(
  val summary: BackupSummary,
  val levelRecords: List<LevelRecordEntity>,
  val dailyChallenges: List<DailyChallengeEntity>,
  val preferences: UserPreferences,
)

/**
 * Zero-permission JSON backup exporter and importer using Android's built-in org.json parser and
 * FileProvider Share Sheet.
 */
object BackupManager {
  const val BACKUP_FILENAME = "unblock-backup.json"
  const val SCHEMA_VERSION = 1

  fun exportToJsonString(
    levelRecords: List<LevelRecordEntity>,
    dailyChallenges: List<DailyChallengeEntity>,
    preferences: UserPreferences,
    exportedAtMs: Long = System.currentTimeMillis(),
  ): String {
    val root = JSONObject()
    root.put("app", "Unblock!")
    root.put("developer", "znraznra")
    root.put("project", "unblock")
    root.put("schemaVersion", SCHEMA_VERSION)
    root.put("exportedAtMs", exportedAtMs)

    val prefsObj = JSONObject()
    prefsObj.put("selectedThemeId", preferences.selectedThemeId)
    prefsObj.put("soundEnabled", preferences.soundEnabled)
    prefsObj.put("hapticsEnabled", preferences.hapticsEnabled)
    prefsObj.put("timerEnabled", preferences.timerEnabled)
    prefsObj.put("colorblindPatternsEnabled", preferences.colorblindPatternsEnabled)
    prefsObj.put("onboardingCompleted", preferences.onboardingCompleted)
    prefsObj.put("highestUnlockedLevel", preferences.highestUnlockedLevel)
    prefsObj.put("hintBalance", preferences.hintBalance)
    prefsObj.put("lastDailyHintClaimDate", preferences.lastDailyHintClaimDate)
    prefsObj.put("claimedStarMilestones", preferences.claimedStarMilestones)
    prefsObj.put("hintSprintsCompleted", preferences.hintSprintsCompleted)
    root.put("preferences", prefsObj)

    val levelsArray = JSONArray()
    for (rec in levelRecords) {
      val item = JSONObject()
      item.put("levelNumber", rec.levelNumber)
      item.put("tierName", rec.tierName)
      item.put("completed", rec.completed)
      item.put("stars", rec.stars)
      item.put("bestMoves", rec.bestMoves)
      item.put("bestTimeMs", rec.bestTimeMs)
      item.put("parMoves", rec.parMoves)
      item.put("updatedAtMs", rec.updatedAtMs)
      levelsArray.put(item)
    }
    root.put("levelRecords", levelsArray)

    val dailyArray = JSONArray()
    for (daily in dailyChallenges) {
      val item = JSONObject()
      item.put("dateIso", daily.dateIso)
      item.put("completed", daily.completed)
      item.put("moves", daily.moves)
      item.put("parMoves", daily.parMoves)
      item.put("timeMs", daily.timeMs)
      item.put("stars", daily.stars)
      item.put("completedAtMs", daily.completedAtMs)
      dailyArray.put(item)
    }
    root.put("dailyChallenges", dailyArray)

    return root.toString(2)
  }

  fun parseBackupJson(json: String): Result<BackupPayload> = runCatching {
    val root = JSONObject(json)
    val schemaVersion = root.optInt("schemaVersion", -1)
    require(schemaVersion in 1..SCHEMA_VERSION) {
      "Unsupported backup schema version: $schemaVersion"
    }
    val exportedAtMs = root.optLong("exportedAtMs", 0L)

    val prefsObj = root.optJSONObject("preferences") ?: JSONObject()
    val preferences =
      UserPreferences(
        selectedThemeId = prefsObj.optString("selectedThemeId", "minimalist_slate"),
        soundEnabled = prefsObj.optBoolean("soundEnabled", true),
        hapticsEnabled = prefsObj.optBoolean("hapticsEnabled", true),
        timerEnabled = prefsObj.optBoolean("timerEnabled", true),
        colorblindPatternsEnabled = prefsObj.optBoolean("colorblindPatternsEnabled", true),
        onboardingCompleted = prefsObj.optBoolean("onboardingCompleted", false),
        highestUnlockedLevel = prefsObj.optInt("highestUnlockedLevel", 1).coerceAtLeast(1),
        hintBalance = prefsObj.optInt("hintBalance", DEFAULT_INITIAL_HINTS).coerceAtLeast(0),
        lastDailyHintClaimDate = prefsObj.optString("lastDailyHintClaimDate", ""),
        claimedStarMilestones = prefsObj.optInt("claimedStarMilestones", 0).coerceAtLeast(0),
        hintSprintsCompleted = prefsObj.optInt("hintSprintsCompleted", 0).coerceAtLeast(0),
      )

    val levelsArray = root.optJSONArray("levelRecords") ?: JSONArray()
    val levelRecords = ArrayList<LevelRecordEntity>(levelsArray.length())
    for (i in 0 until levelsArray.length()) {
      val obj = levelsArray.getJSONObject(i)
      val lvl = obj.getInt("levelNumber")
      require(lvl >= 1) { "Invalid level number in backup" }
      levelRecords.add(
        LevelRecordEntity(
          levelNumber = lvl,
          tierName = obj.optString("tierName", "beginner"),
          completed = obj.optBoolean("completed", false),
          stars = obj.optInt("stars", 0).coerceIn(0, 3),
          bestMoves = obj.optInt("bestMoves", 0).coerceAtLeast(0),
          bestTimeMs = obj.optLong("bestTimeMs", 0L).coerceAtLeast(0L),
          parMoves = obj.optInt("parMoves", 0).coerceAtLeast(0),
          updatedAtMs = obj.optLong("updatedAtMs", 0L).coerceAtLeast(0L),
        )
      )
    }

    val dailyArray = root.optJSONArray("dailyChallenges") ?: JSONArray()
    val dailyChallenges = ArrayList<DailyChallengeEntity>(dailyArray.length())
    for (i in 0 until dailyArray.length()) {
      val obj = dailyArray.getJSONObject(i)
      val dateIso = obj.getString("dateIso")
      require(dateIso.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "Invalid daily date: $dateIso" }
      dailyChallenges.add(
        DailyChallengeEntity(
          dateIso = dateIso,
          completed = obj.optBoolean("completed", false),
          moves = obj.optInt("moves", 0).coerceAtLeast(0),
          parMoves = obj.optInt("parMoves", 0).coerceAtLeast(0),
          timeMs = obj.optLong("timeMs", 0L).coerceAtLeast(0L),
          stars = obj.optInt("stars", 0).coerceIn(0, 3),
          completedAtMs = obj.optLong("completedAtMs", 0L).coerceAtLeast(0L),
        )
      )
    }

    val completedLevels = levelRecords.count { it.completed }
    val totalStars = levelRecords.sumOf { it.stars }
    val dailyDates = dailyChallenges.filter { it.completed }.map { it.dateIso }
    val maxLevelUnlocked =
      maxOf(
        preferences.highestUnlockedLevel,
        (levelRecords.filter { it.completed }.maxOfOrNull { it.levelNumber } ?: 0) + 1,
      )

    val summary =
      BackupSummary(
        exportedAtMs = exportedAtMs,
        schemaVersion = schemaVersion,
        completedLevelsCount = completedLevels,
        totalStars = totalStars,
        dailyCompletedCount = dailyDates.size,
        bestDailyStreak = CalendarUtils.calculateBestStreak(dailyDates),
        highestUnlockedLevel = maxLevelUnlocked,
      )

    BackupPayload(
      summary = summary,
      levelRecords = levelRecords,
      dailyChallenges = dailyChallenges,
      preferences = preferences.copy(highestUnlockedLevel = maxLevelUnlocked),
    )
  }

  fun createShareIntent(context: Context, jsonContent: String): Intent {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportDir, BACKUP_FILENAME)
    outFile.writeText(jsonContent, Charsets.UTF_8)
    val uri: Uri =
      FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    return Intent(Intent.ACTION_SEND).apply {
      type = "application/json"
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "Unblock! Offline Progress Backup")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  fun readBackupFromUri(context: Context, uri: Uri): Result<BackupPayload> =
    runCatching {
        val text =
          context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
          } ?: error("Unable to open selected backup file")
        parseBackupJson(text).getOrThrow()
      }
}
