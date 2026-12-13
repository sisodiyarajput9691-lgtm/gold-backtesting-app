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
        val timeString: String, // HH:mm:ss (canonical storage format)
        val epochMillis: Long,
    ) {
        val minuteOfDay: Int get() = hour * 60 + minute
        val yearMonth: String get() = String.format(Locale.US, "%04d-%02d", year, month)
        val dateDdMmYyyy: String get() = String.format(Locale.US, "%02d-%02d-%04d", dayOfMonth, month, year)
        val time12Hour: String get() = formatTime12Hour(hour, minute)
        val time12HourWithSeconds: String get() = formatTime12Hour(hour, minute, second, includeSeconds = true)
    }

    private val twelveHourRegex = Regex("^(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?\\s*([AaPp][Mm])$")
    private val twentyFourHourRegex = Regex("^(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?$")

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
     * Parses either 12-hour AM/PM ("09:05 AM", "12:00 PM", "02:45:30 PM")
     * or 24-hour ("09:05", "14:30:00") time strings into (hour24, minute, second).
     */
    fun parseTimeToHms(raw: String): Triple<Int, Int, Int>? {
        val trimmed = raw.trim()
        val match12 = twelveHourRegex.matchEntire(trimmed)
        if (match12 != null) {
            val h12 = match12.groupValues[1].toIntOrNull() ?: return null
            val m = match12.groupValues[2].toIntOrNull() ?: return null
            val s = match12.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val period = match12.groupValues[4].uppercase(Locale.US)
            if (h12 !in 1..12 || m !in 0..59 || s !in 0..59) return null
            val h24 = when {
                period == "AM" && h12 == 12 -> 0
                period == "AM" -> h12
                period == "PM" && h12 == 12 -> 12
                else -> h12 + 12
            }
            return Triple(h24, m, s)
        }

        val match24 = twentyFourHourRegex.matchEntire(trimmed)
        if (match24 != null) {
            val h24 = match24.groupValues[1].toIntOrNull() ?: return null
            val m = match24.groupValues[2].toIntOrNull() ?: return null
            val s = match24.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            if (h24 !in 0..23 || m !in 0..59 || s !in 0..59) return null
            return Triple(h24, m, s)
        }
        return null
    }

    fun parseTimeToHourMinute(raw: String): Pair<Int, Int>? {
        val hms = parseTimeToHms(raw) ?: return null
        return hms.first to hms.second
    }

    /**
     * Formats hour24 (0..23), minute (0..59), and optional second into 12-hour AM/PM format
     * (e.g., "12:00 AM", "09:05 AM", "12:00 PM", "02:45 PM", "11:59 PM").
     */
    fun formatTime12Hour(
        hour24: Int,
        minute: Int,
        second: Int = 0,
        includeSeconds: Boolean = false,
    ): String {
        val h24 = ((hour24 % 24) + 24) % 24
        val min = ((minute % 60) + 60) % 60
        val sec = ((second % 60) + 60) % 60
        val period = if (h24 < 12) "AM" else "PM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return if (includeSeconds) {
            String.format(Locale.US, "%02d:%02d:%02d %s", h12, min, sec, period)
        } else {
            String.format(Locale.US, "%02d:%02d %s", h12, min, period)
        }
    }

    /**
     * Compact 12-hour label for chart axes (e.g., "12 AM", "09 AM", "12 PM", "02 PM").
     */
    fun formatCompactHour12(hour24: Int): String {
        val h24 = ((hour24 % 24) + 24) % 24
        val period = if (h24 < 12) "AM" else "PM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return String.format(Locale.US, "%02d %s", h12, period)
    }

    /**
     * Formats an epoch timestamp directly into IST 12-hour AM/PM format.
     */
    fun formatEpochTime12Hour(epochMillis: Long, includeSeconds: Boolean = false): String {
        val comp = fromEpochMillis(epochMillis)
        return formatTime12Hour(comp.hour, comp.minute, comp.second, includeSeconds)
    }

    /**
     * Formats any stored time string (24-hour canonical or 12-hour AM/PM) into consistent
     * 12-hour AM/PM display format (e.g., "14:30:00" -> "02:30 PM", "00:00:00" -> "12:00 AM").
     */
    fun formatStoredTime12Hour(
        rawTime: String,
        fallbackEpochMillis: Long? = null,
        includeSeconds: Boolean = false,
    ): String {
        val parsed = parseTimeToHms(rawTime)
        if (parsed != null) {
            return formatTime12Hour(parsed.first, parsed.second, parsed.third, includeSeconds)
        }
        if (fallbackEpochMillis != null && fallbackEpochMillis > 0L) {
            return formatEpochTime12Hour(fallbackEpochMillis, includeSeconds)
        }
        return rawTime
    }

    /**
     * Formats any canonical ("yyyy-MM-dd") or flexible date string into "DD-MM-YYYY" display format (Part 9).
     */
    fun formatDateDdMmYyyy(rawDate: String): String {
        val norm = normalizeDateString(rawDate) ?: return rawDate
        val parts = norm.split("-")
        if (parts.size != 3) return rawDate
        return "${parts[2]}-${parts[1]}-${parts[0]}"
    }

    /**
     * Formats any stored time string (24h or 12h) into canonical "HH:MM:SS" 24-hour IST display format (Part 9).
     */
    fun formatTime24Hour(
        rawTime: String,
        fallbackEpochMillis: Long? = null,
    ): String {
        val parsed = parseTimeToHms(rawTime)
        if (parsed != null) {
            return String.format(Locale.US, "%02d:%02d:%02d", parsed.first, parsed.second, parsed.third)
        }
        if (fallbackEpochMillis != null && fallbackEpochMillis > 0L) {
            return fromEpochMillis(fallbackEpochMillis).timeString
        }
        return rawTime
    }

    /**
     * Formats date + time together as "DD-MM-YYYY HH:MM:SS IST" (Part 9).
     */
    fun formatDateTimeIst24(rawDate: String, rawTime: String): String {
        val d = formatDateDdMmYyyy(rawDate)
        val t = formatTime24Hour(rawTime)
        return "$d $t IST"
    }

    /**
     * Parses an IST date ("yyyy-MM-dd" or "dd-MM-yyyy") and time (12-hour AM/PM or 24-hour "HH:mm[:ss]")
     * explicitly in Asia/Kolkata timezone. Returns null if invalid.
     */
    fun parseIstDateTime(dateStr: String, timeStr: String): IstComponents? {
        val cleanDate = dateStr.trim()
        val dateParts = cleanDate.split("-")
        if (dateParts.size != 3) return null
        val (year, month, day) = if (dateParts[0].length == 4) {
            Triple(
                dateParts[0].toIntOrNull() ?: return null,
                dateParts[1].toIntOrNull() ?: return null,
                dateParts[2].toIntOrNull() ?: return null,
            )
        } else if (dateParts[2].length == 4) {
            Triple(
                dateParts[2].toIntOrNull() ?: return null,
                dateParts[1].toIntOrNull() ?: return null,
                dateParts[0].toIntOrNull() ?: return null,
            )
        } else {
            return null
        }
        if (year !in 1970..2100 || month !in 1..12 || day !in 1..31) return null

        val (hour, minute, second) = parseTimeToHms(timeStr) ?: return null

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
     * Parses flexible date strings (yyyy-MM-dd, dd-MM-yyyy, dd/MM/yyyy, TradingView "10 Dec '26",
     * MT5 "2026.12.10", etc.) into canonical storage "yyyy-MM-dd".
     */
    fun normalizeDateString(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) {
            return if (parseIstDateTime(trimmed, "00:00:00") != null) trimmed else null
        }
        val patterns = listOf(
            "yyyy/MM/dd",
            "yyyy.MM.dd",
            "dd-MM-yyyy",
            "dd/MM/yyyy",
            "dd.MM.yyyy",
            "dd MMM ''yy",
            "dd MMM yyyy",
            "d MMM ''yy",
            "d MMM yyyy",
            "MMM dd, yyyy",
            "MMM d, yyyy",
            "EEE dd MMM ''yy",
        )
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
     * Normalizes 12-hour AM/PM or 24-hour time strings into canonical storage "HH:mm:ss"
     * ("09:05 AM" -> "09:05:00", "02:45 PM" -> "14:45:00", "12:00 AM" -> "00:00:00").
     */
    fun normalizeTimeString(raw: String): String? {
        val (h, m, s) = parseTimeToHms(raw) ?: return null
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

    /**
     * Formats minute-of-day (0..1439) in 12-hour AM/PM format (e.g., "12:00 AM", "09:05 AM", "02:45 PM").
     */
    fun formatMinuteOfDay(minuteOfDay: Long): String {
        val clamped = ((minuteOfDay % 1440L) + 1440L) % 1440L
        val h = (clamped / 60L).toInt()
        val m = (clamped % 60L).toInt()
        return formatTime12Hour(h, m)
    }

    /**
     * Compact 12-hour label for chart axes: whole-hour buckets show "01 PM", sub-hour buckets show "01:30 PM".
     */
    fun formatMinuteOfDayShort(minuteOfDay: Long, preferCompactHour: Boolean = false): String {
        val clamped = ((minuteOfDay % 1440L) + 1440L) % 1440L
        val h = (clamped / 60L).toInt()
        val m = (clamped % 60L).toInt()
        return if (preferCompactHour && m == 0) {
            formatCompactHour12(h)
        } else {
            formatTime12Hour(h, m)
        }
    }

    /**
     * Parses a 12-hour AM/PM ("05:30 PM", "12:00 AM") or 24-hour ("17:30", "00:00") time string
     * into minute-of-day (0..1439).
     */
    fun parseMinuteOfDay(timeStr: String): Long? {
        val (h, m, _) = parseTimeToHms(timeStr) ?: return null
        return h * 60L + m
    }

    /**
     * Converts a UTC midnight epoch (as returned by Material 3 DatePicker) into an IST yyyy-MM-dd date string.
     */
    fun utcMidnightMillisToDateString(utcMillis: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)
        cal.timeInMillis = utcMillis
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    /**
     * Converts a yyyy-MM-dd date string into UTC midnight epoch millis for initializing Material 3 DatePicker.
     */
    fun dateStringToUtcMidnightMillis(dateStr: String): Long? {
        val parts = dateStr.trim().split("-")
        if (parts.size != 3) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        if (year !in 1970..2100 || month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)
        cal.isLenient = false
        return try {
            cal.clear()
            cal.set(year, month - 1, day, 0, 0, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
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
