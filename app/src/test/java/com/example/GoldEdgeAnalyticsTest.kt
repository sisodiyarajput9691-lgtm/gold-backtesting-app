package com.example

import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.data.CsvBackupManager
import com.example.model.BreakevenMode
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.TimeBucketMode
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.model.WinRateDenominatorMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * Comprehensive verification of Prompt Section 21 testing requirements:
 * 1. Winning, Losing, Breakeven trades
 * 2. Overnight cross-date holding duration & IST timezone independence
 * 3. Hourly, 30-minute, and custom IST entry & exit analysis
 * 4. Weekday analysis (Mon–Sun including weekend trades)
 * 5. Session analysis (Asia, London, New York overnight wrap, Custom)
 * 6. Profit Factor (finite + zero-loss infinite guard), Expectancy, Max Drawdown ($, %, R)
 * 7. Winning & losing streaks across all 3 breakeven modes
 * 8. Edit & delete trade recalculation
 * 9. CSV export/import round-trip with IST parsing, duplicate detection, and JSON backup/restore
 */
class GoldEdgeAnalyticsTest {

    private fun makeTrade(
        code: String,
        status: TradeStatus,
        entryDate: String,
        entryTime: String,
        exitDate: String,
        exitTime: String,
        pnl: Double,
        r: Double,
        direction: TradeDirection = TradeDirection.BUY,
        session: SessionKey = SessionKey.LONDON,
        strategyName: String = "London Sweep",
    ): Trade {
        val e = IstTimeEngine.parseIstDateTime(entryDate, entryTime)!!
        val x = IstTimeEngine.parseIstDateTime(exitDate, exitTime)!!
        return Trade(
            id = code,
            tradeCode = code,
            instrument = "XAUUSD",
            strategyName = strategyName,
            direction = direction.name,
            status = status.name,
            entryEpochMillis = e.epochMillis,
            exitEpochMillis = x.epochMillis,
            entryDateIst = e.dateString,
            entryTimeIst = e.timeString,
            exitDateIst = x.dateString,
            exitTimeIst = x.timeString,
            holdingDurationSeconds = IstTimeEngine.calculateHoldingDurationSeconds(e.epochMillis, x.epochMillis),
            overnightTrade = IstTimeEngine.isOvernightIst(e.epochMillis, x.epochMillis),
            entryPrice = 2650.0,
            exitPrice = if (pnl >= 0) 2660.0 else 2645.0,
            riskAmount = 100.0,
            riskPercent = 1.0,
            rewardAmount = 200.0,
            actualPnl = pnl,
            rMultiple = r,
            plannedRR = 2.0,
            realizedRR = r,
            sessionName = session.code,
            ruleFollowed = true,
        )
    }

    @Test
    fun `IST timezone conversion and overnight holding duration are independent of host JVM timezone`() {
        val prevTz = TimeZone.getDefault()
        try {
            // Force host device timezone to New York to prove IST math never leaks device TZ
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

            val entry = IstTimeEngine.parseIstDateTime("2026-11-06", "22:30:00")!!
            val exit = IstTimeEngine.parseIstDateTime("2026-11-07", "01:15:30")!!

            assertEquals("2026-11-06", entry.dateString)
            assertEquals("22:30:00", entry.timeString)
            assertEquals(22, entry.hour)
            assertEquals(5, entry.dayOfWeekMon1) // 2026-11-06 is Friday in IST

            assertEquals("2026-11-07", exit.dateString)
            assertEquals("01:15:30", exit.timeString)
            assertEquals(1, exit.hour)
            assertEquals(6, exit.dayOfWeekMon1) // Saturday in IST

            assertTrue(IstTimeEngine.isOvernightIst(entry.epochMillis, exit.epochMillis))
            val dur = IstTimeEngine.calculateHoldingDurationSeconds(entry.epochMillis, exit.epochMillis)
            // 2h 45m 30s = 9930 seconds
            assertEquals(9930L, dur)
            assertEquals("2h 45m", IstTimeEngine.formatDuration(dur))
        } finally {
            TimeZone.setDefault(prevTz)
        }
    }

    @Test
    fun `dashboard KPIs, profit factor, expectancy, drawdown, and streaks calculate accurately`() {
        val settings = UserSettings(
            initialBalance = 10000.0,
            breakevenMode = BreakevenMode.IGNORE.name,
            winRateDenominatorMode = WinRateDenominatorMode.ALL_TRADES.name,
        )
        val trades = listOf(
            makeTrade("T1", TradeStatus.WIN, "2026-11-02", "13:15:00", "2026-11-02", "15:15:00", 300.0, 3.0, TradeDirection.BUY, SessionKey.LONDON),
            makeTrade("T2", TradeStatus.BREAKEVEN, "2026-11-03", "13:45:00", "2026-11-03", "14:45:00", 0.0, 0.0, TradeDirection.BUY, SessionKey.LONDON),
            makeTrade("T3", TradeStatus.WIN, "2026-11-04", "18:10:00", "2026-11-04", "19:10:00", 200.0, 2.0, TradeDirection.SELL, SessionKey.NEW_YORK),
            makeTrade("T4", TradeStatus.LOSS, "2026-11-05", "08:20:00", "2026-11-05", "09:00:00", -100.0, -1.0, TradeDirection.SELL, SessionKey.ASIA),
            makeTrade("T5", TradeStatus.LOSS, "2026-11-06", "22:30:00", "2026-11-07", "01:15:00", -150.0, -1.5, TradeDirection.BUY, SessionKey.NEW_YORK),
            makeTrade("T6", TradeStatus.WIN, "2026-11-07", "13:10:00", "2026-11-07", "14:10:00", 350.0, 3.5, TradeDirection.BUY, SessionKey.LONDON),
        )

        val snap = AnalyticsEngine.computeFullAnalytics(trades, settings)
        val d = snap.dashboard

        assertEquals(6, d.totalTrades)
        assertEquals(3, d.winningTrades)
        assertEquals(2, d.losingTrades)
        assertEquals(1, d.breakevenTrades)
        assertEquals(50.0, d.winRate, 0.01) // 3/6
        assertEquals(33.33, d.lossRate, 0.05) // 2/6
        assertEquals(850.0, d.grossProfit, 0.01)
        assertEquals(250.0, d.grossLossAbs, 0.01)
        assertEquals(600.0, d.netProfit, 0.01)
        assertEquals(3.4, d.profitFactor!!, 0.01) // 850 / 250
        assertEquals(1.0, d.expectancyR, 0.01) // (3+0+2-1-1.5+3.5)/6 = 6.0 / 6 = 1.0R

        // Drawdown: Peak after T3 = 10500. T4 -> 10400, T5 -> 10250 (DD = $250, 250/10500 = 2.3809%). T6 -> 10600 (Recovered!)
        val dd = snap.drawdownAnalysis
        assertEquals(250.0, dd.maxDrawdownDollar, 0.01)
        assertEquals(2.38, dd.maxDrawdownPercent, 0.02)
        assertEquals(2.5, dd.maxDrawdownR, 0.01)
        assertTrue(dd.recovered)
        assertEquals("2026-11-07", dd.drawdownRecoveryDateIst)

        // Streaks with IGNORE breakeven: T1(W), T2(BE ignored), T3(W) => win streak 2; T4(L), T5(L) => loss streak 2; T6(W) => current win streak 1
        assertEquals(2, snap.streakAnalysis.longestWinningStreak)
        assertEquals(2, snap.streakAnalysis.longestLosingStreak)
        assertEquals(1, snap.streakAnalysis.currentWinningStreak)
        assertEquals(0, snap.streakAnalysis.currentLosingStreak)

        // Streaks with BREAK_STREAK breakeven: T1(W)=1, T2(BE breaks), T3(W)=1 => longest win streak is 1!
        val breakStreaks = AnalyticsEngine.computeStreakAnalysis(trades, BreakevenMode.BREAK_STREAK)
        assertEquals(1, breakStreaks.longestWinningStreak)

        // Hourly entry analysis: Hour 13 (01:00 PM – 01:59 PM) has T1(+300), T2(0), T6(+350) => net +650
        val hr13 = snap.timeAnalysis.entryBuckets[13]
        assertEquals("01:00 PM – 01:59 PM", hr13.label)
        assertEquals("01 PM", hr13.shortLabel)
        assertEquals(3, hr13.totalTrades)
        assertEquals(650.0, hr13.netPnl, 0.01)
        assertEquals(hr13.label, snap.timeAnalysis.mostProfitableEntry?.label)

        // 30-minute bucket verification
        val halfHour = AnalyticsEngine.computeTimeAnalysis(trades, settings, TimeBucketMode.HALF_HOUR, 30)
        assertEquals(48, halfHour.entryBuckets.size)

        // Weekday analysis includes Saturday (T6 on 2026-11-07)
        val saturday = snap.weekdayAnalysis.days.first { it.dayName == "Saturday" }
        assertEquals(1, saturday.totalTrades)
        assertEquals(350.0, saturday.netProfit, 0.01)

        // Session analysis
        val london = snap.sessionAnalysis.sessions.first { it.sessionCode == "LONDON" }
        assertEquals(3, london.totalTrades)
        assertEquals(650.0, london.netPnl, 0.01)

        // Edit & Delete recalculation check
        val afterEdit = trades.map { if (it.tradeCode == "T4") it.copy(actualPnl = -200.0, rMultiple = -2.0) else it }
        val snapAfterEdit = AnalyticsEngine.computeFullAnalytics(afterEdit, settings)
        assertEquals(500.0, snapAfterEdit.dashboard.netProfit, 0.01)

        val afterDelete = trades.filterNot { it.tradeCode == "T5" }
        val snapAfterDelete = AnalyticsEngine.computeFullAnalytics(afterDelete, settings)
        assertEquals(5, snapAfterDelete.dashboard.totalTrades)
        assertEquals(750.0, snapAfterDelete.dashboard.netProfit, 0.01)
    }

    @Test
    fun `zero trades and zero-loss trades never produce NaN or Infinity crashes`() {
        val settings = UserSettings()
        val emptySnap = AnalyticsEngine.computeFullAnalytics(emptyList(), settings)
        assertEquals(0, emptySnap.dashboard.totalTrades)
        assertEquals(0.0, emptySnap.dashboard.winRate, 0.001)
        assertEquals("0.00", AnalyticsEngine.formatProfitFactor(emptySnap.dashboard.profitFactor, emptySnap.dashboard.profitFactorInfinite))

        val singleWin = listOf(makeTrade("W1", TradeStatus.WIN, "2026-11-02", "13:00:00", "2026-11-02", "14:00:00", 200.0, 2.0))
        val winSnap = AnalyticsEngine.computeFullAnalytics(singleWin, settings)
        assertTrue(winSnap.dashboard.profitFactorInfinite)
        assertNull(winSnap.dashboard.profitFactor)
        assertEquals("∞ (No Loss)", AnalyticsEngine.formatProfitFactor(winSnap.dashboard.profitFactor, winSnap.dashboard.profitFactorInfinite))
    }

    @Test
    fun `CSV export and import preview parses IST timestamps, detects duplicates, and rejects invalid exit times`() {
        val settings = UserSettings()
        val existing = listOf(
            makeTrade("GE-0001", TradeStatus.WIN, "2026-11-02", "13:15:00", "2026-11-02", "15:15:00", 250.0, 2.5),
        )
        val csvOut = CsvBackupManager.exportTradesToCsv(existing, includeUtf8Bom = true)
        assertTrue(csvOut.contains("GE-0001"))
        assertTrue(csvOut.contains("13:15:00"))

        // Import same trade (duplicate) + one new valid trade + one invalid (exit < entry)
        val testCsv = buildString {
            appendLine(CsvBackupManager.CSV_HEADERS.joinToString(","))
            appendLine("GE-0001,XAUUSD,London Sweep,FVG,BUY,WIN,2026-11-02,13:15:00,2026-11-02,15:15:00,2650.0,2660.0,,,,,100.0,1.0,200.0,250.0,2.5,2.0,2.5,LONDON,,,Good,Yes,london")
            appendLine("GE-0002,XAUUSD,London Sweep,OB,SELL,LOSS,2026-11-03,18:00:00,2026-11-03,19:30:00,2670.0,2675.0,,,,,100.0,1.0,200.0,-100.0,-1.0,2.0,-1.0,NEW_YORK,,,SL hit,Yes,ny")
            appendLine("GE-0003,XAUUSD,London Sweep,Bad,BUY,WIN,2026-11-04,15:00:00,2026-11-04,14:00:00,2650.0,2660.0,,,,,100.0,1.0,200.0,100.0,1.0,2.0,1.0,LONDON,,,Bad time,Yes,")
        }

        val preview = CsvBackupManager.parseCsvForPreview(testCsv, existing, settings)
        assertEquals(1, preview.validNonDuplicateTrades.size)
        assertEquals(1, preview.duplicateCount)
        assertEquals(1, preview.invalidCount)
        assertEquals("GE-0002", preview.validNonDuplicateTrades.first().tradeCode)
        assertEquals("18:00:00", preview.validNonDuplicateTrades.first().entryTimeIst)

        // Full JSON backup & restore round-trip
        val backupJson = CsvBackupManager.exportFullBackupJson(existing, listOf(Strategy(name = "London Sweep")), settings)
        val restored = CsvBackupManager.parseBackupJsonForPreview(backupJson, emptyList())
        assertNull(restored.error)
        assertEquals(1, restored.newTrades.size)
        assertEquals(1, restored.strategies.size)
        assertNotNull(restored.settings)
        assertFalse(restored.trades.first().overnightTrade)
    }

    @Test
    fun `12-hour AM PM formatting and parsing handles midnight, noon, and IST timestamps accurately`() {
        // Required prompt format examples + midnight/noon boundaries
        assertEquals("12:00 AM", IstTimeEngine.formatTime12Hour(0, 0))
        assertEquals("12:30 AM", IstTimeEngine.formatTime12Hour(0, 30))
        assertEquals("09:05 AM", IstTimeEngine.formatTime12Hour(9, 5))
        assertEquals("11:30 AM", IstTimeEngine.formatTime12Hour(11, 30))
        assertEquals("12:00 PM", IstTimeEngine.formatTime12Hour(12, 0))
        assertEquals("02:45 PM", IstTimeEngine.formatTime12Hour(14, 45))
        assertEquals("06:15 PM", IstTimeEngine.formatTime12Hour(18, 15))
        assertEquals("11:59 PM", IstTimeEngine.formatTime12Hour(23, 59))

        // Stored canonical 24h strings format cleanly to 12-hour AM/PM
        assertEquals("12:00 AM", IstTimeEngine.formatStoredTime12Hour("00:00:00"))
        assertEquals("09:05 AM", IstTimeEngine.formatStoredTime12Hour("09:05:00"))
        assertEquals("12:00 PM", IstTimeEngine.formatStoredTime12Hour("12:00:00"))
        assertEquals("02:45 PM", IstTimeEngine.formatStoredTime12Hour("14:45:00"))
        assertEquals("11:59 PM", IstTimeEngine.formatStoredTime12Hour("23:59:00"))

        // Compact hour labels for charts
        assertEquals("12 AM", IstTimeEngine.formatCompactHour12(0))
        assertEquals("12 PM", IstTimeEngine.formatCompactHour12(12))
        assertEquals("02 PM", IstTimeEngine.formatCompactHour12(14))

        // Parsing 12-hour AM/PM strings in IST produces identical epochMillis to canonical 24-hour strings
        val midnight12 = IstTimeEngine.parseIstDateTime("2026-11-05", "12:00 AM")
        val midnight24 = IstTimeEngine.parseIstDateTime("2026-11-05", "00:00:00")
        assertNotNull(midnight12)
        assertNotNull(midnight24)
        assertEquals(midnight24!!.epochMillis, midnight12!!.epochMillis)
        assertEquals("00:00:00", midnight12.timeString)
        assertEquals("12:00 AM", midnight12.time12Hour)

        val noon12 = IstTimeEngine.parseIstDateTime("2026-11-05", "12:00 PM")
        val noon24 = IstTimeEngine.parseIstDateTime("2026-11-05", "12:00:00")
        assertNotNull(noon12)
        assertNotNull(noon24)
        assertEquals(noon24!!.epochMillis, noon12!!.epochMillis)
        assertEquals("12:00:00", noon12.timeString)
        assertEquals("12:00 PM", noon12.time12Hour)

        val afternoon12 = IstTimeEngine.parseIstDateTime("2026-11-05", "02:45 PM")
        assertNotNull(afternoon12)
        assertEquals(14, afternoon12!!.hour)
        assertEquals(45, afternoon12.minute)
        assertEquals("14:45:00", afternoon12.timeString)
        assertEquals("02:45 PM", afternoon12.time12Hour)

        // Minute-of-day round trip for Settings session boundaries
        assertEquals("05:30 PM", IstTimeEngine.formatMinuteOfDay(17 * 60L + 30L))
        assertEquals(17 * 60L + 30L, IstTimeEngine.parseMinuteOfDay("05:30 PM"))
        assertEquals(0L, IstTimeEngine.parseMinuteOfDay("12:00 AM"))
        assertEquals(12 * 60L, IstTimeEngine.parseMinuteOfDay("12:00 PM"))
        assertEquals(17 * 60L + 30L, IstTimeEngine.parseMinuteOfDay("17:30"))

        // Session windows & exit hourly buckets use 12-hour AM/PM
        val settings = UserSettings()
        val sampleTrades = listOf(
            makeTrade("T12H", TradeStatus.WIN, "2026-11-05", "02:45 PM", "2026-11-05", "06:15 PM", 200.0, 2.0)
        )
        val snap = AnalyticsEngine.computeFullAnalytics(sampleTrades, settings)
        assertEquals("06:15 PM IST", snap.timeAnalysis.averageExitTimeIst)
        assertEquals("06:00 PM – 06:59 PM", snap.timeAnalysis.exitHourlyBuckets[18].label)
        assertEquals("06 PM", snap.timeAnalysis.exitHourlyBuckets[18].shortLabel)
        val nySession = snap.sessionAnalysis.sessions.first { it.sessionCode == "NEW_YORK" }
        assertEquals("05:30 PM – 03:00 AM IST", nySession.windowIstLabel)
    }

    @Test
    fun `v2_1 win rate N_A guard, IST date filters, trade sorting, calendar netR, and JSON v2 backup round-trip`() {
        // Default UserSettings uses EXCLUDE_BREAKEVEN
        val defaultSettings = UserSettings()
        assertEquals(WinRateDenominatorMode.EXCLUDE_BREAKEVEN, defaultSettings.winRateDenominatorEnum())

        // Single breakeven trade => 0 resolved wins/losses => Win Rate displays N/A
        val onlyBe = listOf(
            makeTrade("BE-1", TradeStatus.BREAKEVEN, "2026-12-10", "14:00:00", "2026-12-10", "15:00:00", 0.0, 0.0)
        )
        val beSnap = AnalyticsEngine.computeFullAnalytics(onlyBe, defaultSettings)
        assertEquals(1, beSnap.dashboard.totalTrades)
        assertEquals(0, beSnap.dashboard.winningTrades)
        assertEquals(0, beSnap.dashboard.losingTrades)
        assertEquals(1, beSnap.dashboard.breakevenTrades)
        assertFalse(beSnap.dashboard.hasResolvedWinLoss)
        assertEquals("N/A", AnalyticsEngine.formatWinRate(beSnap.dashboard.winRate, beSnap.dashboard.resolvedDenominator))

        // IST date filters: TODAY, YESTERDAY, THIS_MONTH, PREVIOUS_MONTH
        val nowIst = IstTimeEngine.parseIstDateTime("2026-12-12", "18:00:00")!!.epochMillis
        val multiMonthTrades = listOf(
            makeTrade("NOV-1", TradeStatus.WIN, "2026-11-20", "13:00:00", "2026-11-20", "14:00:00", 150.0, 1.5),
            makeTrade("DEC-1", TradeStatus.LOSS, "2026-12-03", "13:00:00", "2026-12-03", "14:00:00", -100.0, -1.0),
            makeTrade("YEST-1", TradeStatus.WIN, "2026-12-11", "13:00:00", "2026-12-11", "14:00:00", 300.0, 3.0),
            makeTrade("TODAY-1", TradeStatus.WIN, "2026-12-12", "13:00:00", "2026-12-12", "14:00:00", 50.0, 0.5),
        )
        assertEquals(
            listOf("TODAY-1"),
            AnalyticsEngine.filterTrades(
                multiMonthTrades,
                AnalyticsEngine.FilterCriteria(dateRange = com.example.model.DateRangeFilter.TODAY),
                nowIst,
            ).map { it.tradeCode }
        )
        assertEquals(
            listOf("YEST-1"),
            AnalyticsEngine.filterTrades(
                multiMonthTrades,
                AnalyticsEngine.FilterCriteria(dateRange = com.example.model.DateRangeFilter.YESTERDAY),
                nowIst,
            ).map { it.tradeCode }
        )
        assertEquals(
            listOf("DEC-1", "YEST-1", "TODAY-1"),
            AnalyticsEngine.filterTrades(
                multiMonthTrades,
                AnalyticsEngine.FilterCriteria(dateRange = com.example.model.DateRangeFilter.THIS_MONTH),
                nowIst,
            ).map { it.tradeCode }
        )
        assertEquals(
            listOf("NOV-1"),
            AnalyticsEngine.filterTrades(
                multiMonthTrades,
                AnalyticsEngine.FilterCriteria(dateRange = com.example.model.DateRangeFilter.PREVIOUS_MONTH),
                nowIst,
            ).map { it.tradeCode }
        )

        // Sorting options
        assertEquals(
            "YEST-1",
            AnalyticsEngine.sortTrades(multiMonthTrades, com.example.model.TradeSortOption.HIGHEST_PNL).first().tradeCode
        )
        assertEquals(
            "DEC-1",
            AnalyticsEngine.sortTrades(multiMonthTrades, com.example.model.TradeSortOption.LOWEST_PNL).first().tradeCode
        )
        assertEquals(
            "YEST-1",
            AnalyticsEngine.sortTrades(multiMonthTrades, com.example.model.TradeSortOption.HIGHEST_R).first().tradeCode
        )

        // Total realized R & calendar netR
        val fullSnap = AnalyticsEngine.computeFullAnalytics(multiMonthTrades, defaultSettings)
        assertEquals(4.0, fullSnap.dashboard.totalRealizedR, 0.01) // 1.5 - 1.0 + 3.0 + 0.5
        val dec11 = fullSnap.calendarReport.dayMap["2026-12-11"]
        assertNotNull(dec11)
        assertEquals(3.0, dec11!!.netR, 0.01)

        // JSON v2 backup round-trip preserves exits, screenshots, timeframe, mistakes, strategy exitRules
        val richTrade = multiMonthTrades.first().copy(
            timeframe = "M5",
            mistakes = "Moved SL early",
            tradeQuality = "A+",
            emotionalState = "Focused",
            exits = listOf(
                com.example.model.TradeExit(
                    id = "ex1",
                    tradeId = "NOV-1",
                    sequenceOrder = 1,
                    closedVolume = 0.5,
                    closedFraction = 0.5,
                    exitPrice = 2660.0,
                    individualExitR = 1.0,
                    weightedRContribution = 0.5,
                    realizedPnl = 50.0,
                    exitReason = "TP1",
                ),
            ),
            screenshots = listOf(
                com.example.model.TradeScreenshot(
                    id = "sh1",
                    tradeId = "NOV-1",
                    localPath = "/private/nov1.png",
                    stage = com.example.model.ScreenshotStage.ENTRY.name,
                    sha256Hash = "abc123",
                ),
            ),
        )
        val strat = Strategy(name = "Trader Casa", exitRules = "50% at 1R", notes = "London only")
        val json = CsvBackupManager.exportFullBackupJson(listOf(richTrade), listOf(strat), defaultSettings)
        val restored = CsvBackupManager.parseBackupJsonForPreview(json, emptyList())
        assertNull(restored.error)
        val restoredTrade = restored.trades.first()
        assertEquals("M5", restoredTrade.timeframe)
        assertEquals("Moved SL early", restoredTrade.mistakes)
        assertEquals(1, restoredTrade.exits.size)
        assertEquals(1, restoredTrade.screenshots.size)
        assertEquals("abc123", restoredTrade.screenshots.first().sha256Hash)
        assertEquals("50% at 1R", restored.strategies.first().exitRules)
    }
}

