package com.example.analytics

import com.example.model.SessionKey
import com.example.model.UserSettings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Authoritative Asia/Kolkata (IST, UTC+05:30) date and time utility.
 * Never depends on the host device's local timezone.
 * Compatible with Android minSdk 24+ and JVM unit tests.
 */
object IstTimeEngine {
    const val IST_ZONE_ID = "Asia/Kolkata"
    val IST_TIME_ZONE: TimeZone = TimeZone.getTimeZone(IST_ZONE_ID)

    data class IstComponents(
        val year: Int,
        val month: Int,       // 1..12
        val dayOfMonth: Int,  // 1..31
        val hour: Int,        // 0..23
        val minute: Int,      // 0..59
        val second: Int,      // 0..59
        val dayOfWeekMon1: Int, // 1=Mon .. 7=Sun
        val dateString: String, // yyyy-MM-dd
        val timeString: String, // HH:mm:ss
        val epochMillis: Long,
    ) {
        val minuteOfDay: Int get() = hour * 60 + minute
        val yearMonth: String get() = String.format(Locale.US, "%04d-%02d", year, month)
    }

    fun nowEpochMillis(): Long = System.currentTimeMillis()

    fun nowIst(): IstComponents = fromEpochMillis(nowEpochMillis())

    fun fromEpochMillis(epochMillis: Long): IstComponents {
        val cal = Calendar.getInstance(IST_TIME_ZONE, Locale.US)
        cal.timeInMillis = epochMillis
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val second = cal.get(Calendar.SECOND)
        val calDow = cal.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2..Sat=7
        val dowMon1 = if (calDow == Calendar.SUNDAY) 7 else calDow - 1
        return IstComponents(
            year = year,
            month = month,
            dayOfMonth = day,
            hour = hour,
            minute = minute,
            second = second,
            dayOfWeekMon1 = dowMon1,
            dateString = String.format(Locale.US, "%04d-%02d-%02d", year, month, day),
            timeString = String.format(Locale.US, "%02d:%02d:%02d", hour, minute, second),
            epochMillis = epochMillis,
        )
    }

    /**
     * Parses an IST date ("yyyy-MM-dd") and 24-hour time ("HH:mm" or "HH:mm:ss")
     * explicitly in Asia/Kolkata timezone. Returns null if invalid.
     */
    fun parseIstDateTime(dateStr: String, timeStr: String): IstComponents? {
        val cleanDate = dateStr.trim()
        val cleanTime = timeStr.trim()
        val dateParts = cleanDate.split("-")
        if (dateParts.size != 3) return null
        val year = dateParts[0].toIntOrNull() ?: return null
        val month = dateParts[1].toIntOrNull() ?: return null
        val day = dateParts[2].toIntOrNull() ?: return null
        if (year !in 1970..2100 || month !in 1..12 || day !in 1..31) return null

        val timeParts = cleanTime.split(":")
        if (timeParts.size !in 2..3) return null
        val hour = timeParts[0].toIntOrNull() ?: return null
        val minute = timeParts[1].toIntOrNull() ?: return null
        val second = if (timeParts.size == 3) timeParts[2].toIntOrNull() ?: return null else 0
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null

        val cal = Calendar.getInstance(IST_TIME_ZONE, Locale.US)
        cal.isLenient = false
        return try {
            cal.clear()
            cal.set(year, month - 1, day, hour, minute, second)
            cal.set(Calendar.MILLISECOND, 0)
            val epoch = cal.timeInMillis
            fromEpochMillis(epoch)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses flexible date strings (yyyy-MM-dd, dd/MM/yyyy, MM/dd/yyyy) for CSV import.
     */
    fun normalizeDateString(raw: String): String? {
        val trimmed = raw.trim()
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) {
            return if (parseIstDateTime(trimmed, "00:00:00") != null) trimmed else null
        }
        val patterns = listOf("yyyy/MM/dd", "dd-MM-yyyy", "dd/MM/yyyy")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = IST_TIME_ZONE
                    isLenient = false
                }
                val parsed: Date = sdf.parse(trimmed) ?: continue
                return fromEpochMillis(parsed.time).dateString
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return null
    }

    /**
     * Normalizes 24-hour time strings ("9:5" -> "09:05:00", "14:30" -> "14:30:00").
     */
    fun normalizeTimeString(raw: String): String? {
        val trimmed = raw.trim()
        val parts = trimmed.split(":")
        if (parts.size !in 2..3) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val s = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
        if (h !in 0..23 || m !in 0..59 || s !in 0..59) return null
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    fun calculateHoldingDurationSeconds(entryEpochMillis: Long, exitEpochMillis: Long): Long {
        if (exitEpochMillis < entryEpochMillis) return -1L
        return (exitEpochMillis - entryEpochMillis) / 1000L
    }

    fun isOvernightIst(entryEpochMillis: Long, exitEpochMillis: Long): Boolean {
        val entry = fromEpochMillis(entryEpochMillis)
        val exit = fromEpochMillis(exitEpochMillis)
        return entry.dateString != exit.dateString
    }

    fun formatDuration(totalSeconds: Long): String {
        if (totalSeconds <= 0L) return "0m"
        val days = totalSeconds / 86400L
        val hours = (totalSeconds % 86400L) / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return buildString {
            if (days > 0) append("${days}d ")
            if (hours > 0) append("${hours}h ")
            if (minutes > 0 || (days == 0L && hours == 0L)) append("${minutes}m")
            if (days == 0L && hours == 0L && seconds > 0L) append(" ${seconds}s")
        }.trim()
    }

    fun formatMinuteOfDay(minuteOfDay: Long): String {
        val clamped = ((minuteOfDay % 1440L) + 1440L) % 1440L
        val h = clamped / 60L
        val m = clamped % 60L
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    fun parseMinuteOfDay(hhmm: String): Long? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60L + m
    }

    fun isMinuteInWindow(minuteOfDay: Int, startMinute: Long, endMinute: Long): Boolean {
        val m = minuteOfDay.toLong()
        return if (startMinute <= endMinute) {
            m in startMinute until endMinute
        } else {
            // Overnight wrap window (e.g., NY 17:30 -> 03:00 IST)
            m >= startMinute || m < endMinute
        }
    }

    fun detectSessionForIstMinute(minuteOfDay: Int, settings: UserSettings): SessionKey {
        // Check custom overlap / London / NY / Asia in priority order
        return when {
            isMinuteInWindow(minuteOfDay, settings.londonStartMinute, settings.londonEndMinute) -> SessionKey.LONDON
            isMinuteInWindow(minuteOfDay, settings.newYorkStartMinute, settings.newYorkEndMinute) -> SessionKey.NEW_YORK
            isMinuteInWindow(minuteOfDay, settings.asiaStartMinute, settings.asiaEndMinute) -> SessionKey.ASIA
            else -> SessionKey.CUSTOM
        }
    }

    fun weekdayName(dayOfWeekMon1: Int): String = when (dayOfWeekMon1) {
        1 -> "Monday"
        2 -> "Tuesday"
        3 -> "Wednesday"
        4 -> "Thursday"
        5 -> "Friday"
        6 -> "Saturday"
        7 -> "Sunday"
        else -> "Unknown"
    }

    fun weekdayShort(dayOfWeekMon1: Int): String = when (dayOfWeekMon1) {
        1 -> "Mon"
        2 -> "Tue"
        3 -> "Wed"
        4 -> "Thu"
        5 -> "Fri"
        6 -> "Sat"
        7 -> "Sun"
        else -> "?"
    }

    fun monthDisplayName(yearMonth: String): String {
        val parts = yearMonth.split("-")
        if (parts.size != 2) return yearMonth
        val year = parts[0].toIntOrNull() ?: return yearMonth
        val month = parts[1].toIntOrNull() ?: return yearMonth
        val names = listOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
        )
        val mName = names.getOrNull(month - 1) ?: return yearMonth
        return "$mName $year"
    }

    fun daysInMonth(year: Int, month1Based: Int): Int {
        val cal = Calendar.getInstance(IST_TIME_ZONE, Locale.US)
        cal.clear()
        cal.set(year, month1Based - 1, 1)
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun firstDayOfWeekMon1(year: Int, month1Based: Int): Int {
        val cal = Calendar.getInstance(IST_TIME_ZONE, Locale.US)
        cal.clear()
        cal.set(year, month1Based - 1, 1)
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        return if (dow == Calendar.SUNDAY) 7 else dow - 1
    }

    fun addDaysToIstDate(dateStr: String, deltaDays: Int): String {
        val parsed = parseIstDateTime(dateStr, "12:00:00") ?: return dateStr
        val cal = Calendar.getInstance(IST_TIME_ZONE, Locale.US)
        cal.timeInMillis = parsed.epochMillis
        cal.add(Calendar.DAY_OF_MONTH, deltaDays)
        return fromEpochMillis(cal.timeInMillis).dateString
    }
}
