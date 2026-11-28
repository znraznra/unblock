package com.example.engine

import java.util.Calendar
import java.util.Locale

/**
 * Pure Gregorian calendar utilities compatible with minSdk = 24 without requiring API 26 java.time
 * or desugaring overhead.
 */
object CalendarUtils {
  fun todayIso(): String {
    val cal = Calendar.getInstance()
    return formatIso(
      cal.get(Calendar.YEAR),
      cal.get(Calendar.MONTH) + 1,
      cal.get(Calendar.DAY_OF_MONTH),
    )
  }

  fun formatIso(year: Int, month: Int, day: Int): String =
    String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

  /** Howard Hinnant's civil-from-days / days-from-civil algorithm (exact proleptic Gregorian). */
  fun parseDateEpochDay(iso: String): Long {
    val parts = iso.split('-')
    if (parts.size != 3) return 0L
    val y0 = parts[0].toIntOrNull() ?: return 0L
    val m0 = parts[1].toIntOrNull() ?: return 0L
    val d = parts[2].toIntOrNull() ?: return 0L
    val y = y0 - (if (m0 <= 2) 1 else 0)
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val doy = (153 * (m0 + (if (m0 > 2) -3 else 9)) + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146097L + doe - 719468L
  }

  fun calculateCurrentStreak(completedDatesIso: Collection<String>, todayIso: String): Int {
    if (completedDatesIso.isEmpty()) return 0
    val days = completedDatesIso.map(::parseDateEpochDay).toHashSet()
    val todayDay = parseDateEpochDay(todayIso)
    var cursor =
      when {
        days.contains(todayDay) -> todayDay
        days.contains(todayDay - 1) -> todayDay - 1
        else -> return 0
      }
    var streak = 0
    while (days.contains(cursor)) {
      streak++
      cursor--
    }
    return streak
  }

  fun calculateBestStreak(completedDatesIso: Collection<String>): Int {
    if (completedDatesIso.isEmpty()) return 0
    val sorted = completedDatesIso.map(::parseDateEpochDay).distinct().sorted()
    var best = 1
    var run = 1
    for (i in 1 until sorted.size) {
      if (sorted[i] == sorted[i - 1] + 1L) {
        run++
        if (run > best) best = run
      } else {
        run = 1
      }
    }
    return best
  }
}
