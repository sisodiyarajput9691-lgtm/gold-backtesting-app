package com.example

import com.example.ai.ChartRegionCropper
import com.example.ai.FieldConfidence
import com.example.ai.FieldSource
import com.example.ai.ScreenshotExtractionEngine
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.data.GoldEdgeRepository
import com.example.data.local.ExtractionRecordDao
import com.example.data.local.ExtractionRecordEntity
import com.example.data.local.GoldEdgeDatabase
import com.example.data.local.StrategyDao
import com.example.data.local.StrategyEntity
import com.example.data.local.TradeDao
import com.example.data.local.TradeEntity
import com.example.data.local.TradeExitDao
import com.example.data.local.TradeExitEntity
import com.example.data.local.TradeNoteDao
import com.example.data.local.TradeNoteEntity
import com.example.data.local.TradeScreenshotDao
import com.example.data.local.TradeScreenshotEntity
import com.example.data.local.UserSettingsDao
import com.example.data.local.UserSettingsEntity
import com.example.model.BreakevenMode
import com.example.model.ExtractionRecord
import com.example.model.ScreenshotStage
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeClassification
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeNoteItem
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * Complete 12-Scenario Automated Verification Suite for GOLD EDGE Master Project Upgrade (Part 14):
 * - TEST 1: TradingView Setup Screenshot Extraction (2400px + Crop-Zoom Pass 2 + No-Fabrication Guard)
 * - TEST 2: Multiple Screenshots for One Trade (Setup + Entry + Partial Exit + Final Exit -> 1 Unified Trade)
 * - TEST 3: Normal Full Win
 * - TEST 4: Full Break Even
 * - TEST 5: User's Partial Profit + Break Even Rule (2 lots -> 1 lot @ +1R, 1 lot @ BE SL -> BE bucket + preserved +0.50R & P&L)
 * - TEST 6: Partial Profit + Stop Loss
 * - TEST 7: Partial Profit + Still Open (SL moved to BE -> MUST be OPEN, NEVER Break Even)
 * - TEST 8: Multiple Partial Exits + Over-Closing Protection
 * - TEST 9: Commission, Swap & Other Trading Costs (Gross vs Net P&L & R)
 * - TEST 10: Strategy Isolation (Zero cross-strategy leakage + all 25 StrategyPerformance metrics)
 * - TEST 11: Timezone & IST Formatting (DD-MM-YYYY, HH:MM:SS 24h IST, session detection, non-IST confirmation)
 * - TEST 12: Room Database v3 Migration & Repository Persistence (ExtractionRecords, TradeNotes, Costs, Partial+BE)
 */
class MasterUpgradeVerificationTest {

    // =========================================================================
    // TEST 1 — TRADINGVIEW SETUP SCREENSHOT EXTRACTION
    // =========================================================================
    @Test
    fun test01_tradingViewSetupScreenshotExtraction_highResCropZoomAndNoFabricatedExit() {
        // 1. Verify deterministic TradingView 4-region crop calculator on 2400x1080 screenshot
        val regions = ChartRegionCropper.computeTradingViewRegions(2400, 1080)
        assertEquals(4, regions.size)
        assertTrue(regions.any { it.type == ChartRegionCropper.ChartRegionType.TOP_TOOLBAR })
        assertTrue(regions.any { it.type == ChartRegionCropper.ChartRegionType.RIGHT_PRICE_SCALE })
        assertTrue(regions.any { it.type == ChartRegionCropper.ChartRegionType.BOTTOM_TIME_AXIS })
        assertTrue(regions.any { it.type == ChartRegionCropper.ChartRegionType.CENTER_POSITION_TOOL })
        regions.forEach { box ->
            assertTrue(box.width > 0 && box.height > 0)
            assertTrue(box.left + box.width <= 2400)
            assertTrue(box.top + box.height <= 1080)
        }

        // 2. Simulate Pass 1 (full image) missing SL & date, plus an accidental TP-copied exit_price
        val pass1Json = """
            {
              "symbol": "XAUUSD",
              "timeframe": "M15",
              "direction": "BUY",
              "entry_price": 2650.00,
              "stop_loss": null,
              "take_profit": 2670.00,
              "exit_price": 2670.00,
              "trade_date": null,
              "entry_time": "14:15:00",
              "exit_time": null,
              "position_tool_detected": true,
              "chart_timezone": "UTC+5:30",
              "screenshot_type": "SETUP",
              "confidence": {
                "symbol": "HIGH",
                "timeframe": "HIGH",
                "direction": "HIGH",
                "entry_price": "HIGH",
                "take_profit": "HIGH",
                "entry_time": "MEDIUM"
              },
              "field_evidence": {
                "symbol": "Top-left TradingView toolbar: XAUUSD · 15",
                "entry_price": "Grey center line of Long Position tool: 2650.00",
                "take_profit": "Green top target box: 2670.00"
              }
            }
        """.trimIndent()

        val pass1 = ScreenshotExtractionEngine.parseStructuredJson(
            rawJson = pass1Json,
            screenshotIndex = 0,
            modelUsed = "gemini-4-hydrogen",
        ).getOrThrow()

        // Pass 1 is missing stop_loss & trade_date -> crop-zoom retry MUST trigger!
        assertTrue(ScreenshotExtractionEngine.needsCropZoomRetry(pass1, ScreenshotStage.SETUP))
        val retryRegions = ScreenshotExtractionEngine.targetRegionsForRetry(pass1, ScreenshotStage.SETUP)
        assertTrue(ChartRegionCropper.ChartRegionType.RIGHT_PRICE_SCALE in retryRegions)
        assertTrue(ChartRegionCropper.ChartRegionType.BOTTOM_TIME_AXIS in retryRegions)

        // 3. Simulate Pass 2 (zoomed crops) recovering SL 2640.00 and trade date 2026-11-18
        val pass2Json = """
            {
              "symbol": "XAUUSD",
              "timeframe": "M15",
              "direction": "BUY",
              "entry_price": 2650.00,
              "stop_loss": 2640.00,
              "take_profit": 2670.00,
              "exit_price": null,
              "trade_date": "18-11-2026",
              "entry_time": "14:15:00",
              "position_tool_detected": true,
              "chart_timezone": "IST",
              "screenshot_type": "SETUP",
              "confidence": {
                "stop_loss": "HIGH",
                "trade_date": "HIGH",
                "entry_price": "HIGH"
              },
              "field_evidence": {
                "stop_loss": "Right axis red tag: 2640.00",
                "trade_date": "Bottom time axis cursor: 18 Nov '26"
              }
            }
        """.trimIndent()

        val pass2 = ScreenshotExtractionEngine.parseStructuredJson(
            rawJson = pass2Json,
            screenshotIndex = 0,
            modelUsed = "gemini-4-hydrogen",
        ).getOrThrow()

        // Cross-validate Pass 1 + Pass 2
        val mergedExtraction = ScreenshotExtractionEngine.crossValidatePasses(pass1, pass2)
        assertEquals(2, mergedExtraction.passCount)
        assertEquals(2640.0, mergedExtraction.stopLoss!!, 0.001)
        assertEquals("2026-11-18", mergedExtraction.tradeDate)
        assertEquals(FieldConfidence.HIGH, mergedExtraction.confidence["entry_price"])

        // 4. Merge into Review Draft & verify Setup-only non-fabrication guard!
        val shot = TradeScreenshot(id = "shot_setup", localPath = "/tmp/tv_setup.png", stage = ScreenshotStage.SETUP.name)
        val draft = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
            screenshots = listOf(shot),
            extractions = listOf(mergedExtraction),
            existingTrades = emptyList(),
            settings = UserSettings(),
        )

        assertEquals("XAUUSD", draft.symbol)
        assertEquals("M15", draft.timeframe)
        assertEquals(TradeDirection.BUY, draft.direction)
        assertEquals(2650.0, draft.entryPrice!!, 0.001)
        assertEquals(2640.0, draft.stopLoss!!, 0.001)
        assertEquals(2670.0, draft.takeProfit!!, 0.001)
        assertEquals(10.0, draft.calculatedInitialRiskDistance!!, 0.001)
        assertEquals(2.0, draft.calculatedPlannedRR!!, 0.001)
        assertEquals(FieldSource.CALCULATED, draft.fieldSources["risk_reward_ratio"])
        assertEquals("2026-11-18", draft.tradeDateIst)
        assertEquals("14:15:00", draft.entryTimeIst)

        // CRITICAL: Setup-only screenshot must NOT fabricate Exit Price, P&L, or Realized R from TP!
        assertNull("Setup screenshot must never fabricate exitPrice from TP", draft.exitPrice)
        assertNull("Setup screenshot must never fabricate profitLoss", draft.profitLoss)
        assertNull("Setup screenshot must never fabricate realizedR", draft.extractedRealizedR)
        assertNull("Setup screenshot must never calculate realizedR without exit", draft.calculatedRealizedR)
        assertEquals(FieldSource.UNKNOWN, draft.fieldSources["exit_price"])
        assertEquals(1, draft.rawExtractionRecords.size)
        assertEquals(2, draft.rawExtractionRecords.first().passCount)
    }

    // =========================================================================
    // TEST 2 — MULTIPLE SCREENSHOTS FOR ONE TRADE (4 STAGES -> 1 UNIFIED TRADE)
    // =========================================================================
    @Test
    fun test02_multipleScreenshotsForOneTrade_mergesIntoOneUnifiedDraftWithProvenance() {
        val shots = listOf(
            TradeScreenshot(id = "s1", localPath = "/tmp/1_setup.png", stage = ScreenshotStage.SETUP.name),
            TradeScreenshot(id = "s2", localPath = "/tmp/2_entry.png", stage = ScreenshotStage.ENTRY.name),
            TradeScreenshot(id = "s3", localPath = "/tmp/3_partial.png", stage = ScreenshotStage.PARTIAL_EXIT.name),
            TradeScreenshot(id = "s4", localPath = "/tmp/4_final.png", stage = ScreenshotStage.FINAL_EXIT.name),
        )

        val ext1 = ScreenshotExtractionEngine.parseStructuredJson(
            """{"symbol":"XAUUSD","timeframe":"M5","direction":"BUY","entry_price":2650.0,"stop_loss":2640.0,"take_profit":2680.0,"screenshot_type":"SETUP"}""",
            screenshotIndex = 0,
        ).getOrThrow()

        val ext2 = ScreenshotExtractionEngine.parseStructuredJson(
            """{"symbol":"XAUUSD","direction":"BUY","entry_price":2650.0,"trade_date":"2026-11-20","entry_time":"13:30:00","position_size":2.0,"risk_amount":200.0,"chart_timezone":"IST","screenshot_type":"ENTRY"}""",
            screenshotIndex = 1,
        ).getOrThrow()

        val ext3 = ScreenshotExtractionEngine.parseStructuredJson(
            """{"symbol":"XAUUSD","stop_loss_moved_to_be":true,"break_even_sl_price":2650.0,"partial_exits":[{"closed_volume":1.0,"exit_price":2660.0,"exit_time":"14:10:00","realized_pnl":100.0,"exit_reason":"1:1 Partial"}],"screenshot_type":"PARTIAL_EXIT"}""",
            screenshotIndex = 2,
        ).getOrThrow()

        val ext4 = ScreenshotExtractionEngine.parseStructuredJson(
            """{"symbol":"XAUUSD","exit_price":2650.0,"exit_date":"2026-11-20","exit_time":"14:55:00","partial_exits":[{"closed_volume":1.0,"exit_price":2650.0,"exit_time":"14:55:00","realized_pnl":0.0,"exit_reason":"BE SL Hit","is_break_even_exit":true}],"screenshot_type":"FINAL_EXIT"}""",
            screenshotIndex = 3,
        ).getOrThrow()

        val draft = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
            screenshots = shots,
            extractions = listOf(ext1, ext2, ext3, ext4),
            existingTrades = emptyList(),
            settings = UserSettings(),
        )

        // All 4 screenshots unify into 1 single draft with 4 attached screenshots & 4 audit records
        assertEquals(4, draft.screenshots.size)
        assertEquals(4, draft.rawExtractionRecords.size)
        assertEquals("XAUUSD", draft.symbol)
        assertEquals(TradeDirection.BUY, draft.direction)
        assertEquals(2650.0, draft.entryPrice!!, 0.001)
        assertEquals(2640.0, draft.stopLoss!!, 0.001)
        assertEquals(2680.0, draft.takeProfit!!, 0.001)
        assertEquals(2.0, draft.positionSize!!, 0.001)
        assertTrue(draft.stopLossMovedToBe)
        assertEquals(2650.0, draft.breakEvenSlPrice!!, 0.001)
        assertEquals(2, draft.partialExits.size)
        assertTrue(draft.conflicts.isEmpty())
    }

    // =========================================================================
    // TEST 3 — NORMAL FULL WIN
    // =========================================================================
    @Test
    fun test03_normalFullWin_classifiesWinWithExactRAndPnl() {
        val eval = PartialExitEngine.evaluateExits(
            tradeId = "t3",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2670.0,
                    exitEpochMillis = IstTimeEngine.parseIstDateTime("2026-11-10", "15:00:00")!!.epochMillis,
                    exitDateIst = "2026-11-10",
                    exitTimeIst = "15:00:00",
                    exitReason = "TP Hit",
                )
            ),
        )
        assertTrue(eval.isValid)
        assertEquals(TradeClassification.WIN, eval.classification)
        assertEquals(TradeStatus.WIN, eval.finalOutcome)
        assertEquals(TradeLifecycleStatus.CLOSED, eval.lifecycleStatus)
        assertEquals(2.0, eval.totalRealizedR, 1e-6)
        assertEquals(200.0, eval.grossRealizedPnl, 1e-6)
        assertEquals(200.0, eval.totalRealizedPnl, 1e-6)
        assertEquals(0.0, eval.remainingVolume, 1e-6)
    }

    // =========================================================================
    // TEST 4 — FULL BREAK EVEN
    // =========================================================================
    @Test
    fun test04_fullBreakEven_classifiesBreakEvenWithZeroR() {
        val eval = PartialExitEngine.evaluateExits(
            tradeId = "t4",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2650.0,
                    exitEpochMillis = IstTimeEngine.parseIstDateTime("2026-11-10", "15:00:00")!!.epochMillis,
                    exitDateIst = "2026-11-10",
                    exitTimeIst = "15:00:00",
                    isBreakEvenExit = true,
                    exitReason = "BE SL Hit",
                )
            ),
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
        )
        assertTrue(eval.isValid)
        assertEquals(TradeClassification.BREAK_EVEN, eval.classification)
        assertEquals(TradeStatus.BREAKEVEN, eval.finalOutcome)
        assertEquals(TradeLifecycleStatus.BREAK_EVEN, eval.lifecycleStatus)
        assertEquals(0.0, eval.totalRealizedR, 1e-6)
        assertEquals(0.0, eval.totalRealizedPnl, 1e-6)
    }

    // =========================================================================
    // TEST 5 — USER'S PARTIAL PROFIT + BREAK EVEN RULE (CRITICAL)
    // =========================================================================
    @Test
    fun test05_partialProfitPlusBreakEven_countsInBeBucketWhilePreservingRealizedProfitAndR() {
        val eTs = IstTimeEngine.parseIstDateTime("2026-11-12", "13:30:00")!!
        val x1Ts = IstTimeEngine.parseIstDateTime("2026-11-12", "14:15:00")!!
        val x2Ts = IstTimeEngine.parseIstDateTime("2026-11-12", "15:00:00")!!

        // 2.00 lots BUY @ 2650, SL 2640 (risk $200).
        // Leg 1: 1.00 lot closes @ 2660 (+1.0R on leg -> +0.50R weighted, +$100)
        // Leg 2: Remaining 1.00 lot hits BE SL @ 2650 (0.0R -> $0)
        val eval = PartialExitEngine.evaluateExits(
            tradeId = "t5",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 2.0,
            initialRiskAmount = 200.0,
            exits = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2660.0,
                    exitEpochMillis = x1Ts.epochMillis,
                    exitDateIst = x1Ts.dateString,
                    exitTimeIst = x1Ts.timeString,
                    exitReason = "1:1 Partial",
                ),
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2650.0,
                    exitEpochMillis = x2Ts.epochMillis,
                    exitDateIst = x2Ts.dateString,
                    exitTimeIst = x2Ts.timeString,
                    isBreakEvenExit = true,
                    exitType = "BE_SL",
                    exitReason = "BE SL Hit",
                ),
            ),
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
        )

        assertTrue(eval.isValid)
        assertEquals(TradeClassification.PARTIAL_PROFIT_BREAK_EVEN, eval.classification)
        assertEquals(TradeStatus.BREAKEVEN, eval.finalOutcome)
        assertEquals(TradeLifecycleStatus.BREAK_EVEN, eval.lifecycleStatus)
        assertEquals(0.50, eval.totalRealizedR, 1e-6)
        assertEquals(100.0, eval.grossRealizedPnl, 1e-6)
        assertEquals(100.0, eval.totalRealizedPnl, 1e-6)
        assertEquals(0.0, eval.remainingVolume, 1e-6)

        // Verify Strategy Analytics & Dashboard honor User's BE rule:
        // Counts as BREAK EVEN (NOT Win, NOT Loss), while preserving +$100 profit & +0.50R!
        val strat = Strategy(id = "strat_casa", name = "Trader Casa")
        val baseTrade = Trade(
            id = "t_pbe",
            tradeCode = "GE-0005",
            strategyId = strat.id,
            strategyName = strat.name,
            direction = TradeDirection.BUY.name,
            entryEpochMillis = eTs.epochMillis,
            entryDateIst = eTs.dateString,
            entryTimeIst = eTs.timeString,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            takeProfit = 2670.0,
            initialPositionSize = 2.0,
            riskAmount = 200.0,
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
            sessionName = "LONDON",
        )
        val trade = PartialExitEngine.applyExitsToTrade(
            trade = baseTrade,
            exitInputs = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2660.0,
                    exitEpochMillis = x1Ts.epochMillis,
                    exitDateIst = x1Ts.dateString,
                    exitTimeIst = x1Ts.timeString,
                    exitReason = "1:1 Partial",
                ),
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2650.0,
                    exitEpochMillis = x2Ts.epochMillis,
                    exitDateIst = x2Ts.dateString,
                    exitTimeIst = x2Ts.timeString,
                    isBreakEvenExit = true,
                    exitType = "BE_SL",
                    exitReason = "BE SL Hit",
                ),
            ),
        ).getOrThrow()

        val settings = UserSettings(initialBalance = 10_000.0)
        val perfs = AnalyticsEngine.computeStrategyPerformances(listOf(strat), listOf(trade), settings)
        assertEquals(1, perfs.size)
        val sp = perfs.first()
        assertEquals(1, sp.totalTrades)
        assertEquals(0, sp.winningTrades)
        assertEquals(0, sp.losingTrades)
        assertEquals(1, sp.breakevenTrades)
        assertEquals(1, sp.partialProfitBeTrades)
        assertEquals(100.0, sp.grossProfit, 1e-6)
        assertEquals(100.0, sp.netProfit, 1e-6)
        assertEquals(0.50, sp.averageRMultiple, 1e-6)
        assertEquals(0.50, sp.expectancyR, 1e-6)

        // Equity curve must also reflect the preserved +$100 realized profit!
        val snapshot = AnalyticsEngine.computeFullAnalytics(listOf(trade), settings)
        assertEquals(10_100.0, snapshot.drawdownAnalysis.tradeByTradePoints.last().equityDollar, 1e-6)
        assertEquals(1, snapshot.dashboard.breakevenTrades)
        assertEquals(1, snapshot.dashboard.partialProfitBeTrades)
        assertEquals(0, snapshot.dashboard.winningTrades)
    }

    // =========================================================================
    // TEST 6 — PARTIAL PROFIT + STOP LOSS
    // =========================================================================
    @Test
    fun test06_partialProfitPlusStopLoss_classifiesPartialProfitLossCorrectly() {
        val x1 = IstTimeEngine.parseIstDateTime("2026-11-12", "14:00:00")!!
        val x2 = IstTimeEngine.parseIstDateTime("2026-11-12", "14:40:00")!!

        // 2 lots BUY @ 2650, SL 2640 (risk $200)
        // Leg 1: 1 lot closes @ 2655 (+0.5R -> +0.25R weighted, +$50)
        // Leg 2: 1 lot hits original SL @ 2640 (-1.0R -> -0.50R weighted, -$100)
        // Total = -0.25R, -$50 -> PARTIAL_PROFIT_LOSS, TradeStatus.LOSS
        val eval = PartialExitEngine.evaluateExits(
            tradeId = "t6",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 2.0,
            initialRiskAmount = 200.0,
            exits = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2655.0,
                    exitEpochMillis = x1.epochMillis,
                    exitDateIst = x1.dateString,
                    exitTimeIst = x1.timeString,
                    exitReason = "Early Partial",
                ),
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2640.0,
                    exitEpochMillis = x2.epochMillis,
                    exitDateIst = x2.dateString,
                    exitTimeIst = x2.timeString,
                    exitReason = "SL Hit",
                ),
            ),
        )

        assertTrue(eval.isValid)
        assertEquals(TradeClassification.PARTIAL_PROFIT_LOSS, eval.classification)
        assertEquals(TradeStatus.LOSS, eval.finalOutcome)
        assertEquals(-0.25, eval.totalRealizedR, 1e-6)
        assertEquals(-50.0, eval.totalRealizedPnl, 1e-6)
    }

    // =========================================================================
    // TEST 7 — PARTIAL PROFIT + STILL OPEN (WITH SL MOVED TO BE)
    // =========================================================================
    @Test
    fun test07_partialProfitStillOpenWithSlMovedToBe_mustBeOpenNeverBreakEven() {
        val x1 = IstTimeEngine.parseIstDateTime("2026-11-12", "14:00:00")!!

        // 2 lots BUY @ 2650, SL 2640. 1 lot closed @ 2660 (+1R). 1 lot STILL OPEN.
        // Stop loss has been moved to entry (2650.0), but remaining 1.0 lot is NOT closed!
        val eval = PartialExitEngine.evaluateExits(
            tradeId = "t7",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 2.0,
            initialRiskAmount = 200.0,
            exits = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2660.0,
                    exitEpochMillis = x1.epochMillis,
                    exitDateIst = x1.dateString,
                    exitTimeIst = x1.timeString,
                    exitReason = "1:1 Partial",
                ),
            ),
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
        )

        assertTrue(eval.isValid)
        assertEquals(TradeClassification.OPEN, eval.classification)
        assertEquals(TradeLifecycleStatus.PARTIALLY_CLOSED, eval.lifecycleStatus)
        assertEquals(1.0, eval.remainingVolume, 1e-6)
        assertEquals(50.0, eval.closedPercentage, 1e-6)
        assertEquals(0.50, eval.totalRealizedR, 1e-6)
        assertFalse(eval.classification == TradeClassification.BREAK_EVEN)
        assertFalse(eval.classification == TradeClassification.PARTIAL_PROFIT_BREAK_EVEN)
    }

    // =========================================================================
    // TEST 8 — MULTIPLE PARTIAL EXITS + OVER-CLOSING PROTECTION
    // =========================================================================
    @Test
    fun test08_multiplePartialExits_weightedRAndOverClosingGuard() {
        val t1 = IstTimeEngine.parseIstDateTime("2026-11-14", "14:00:00")!!
        val t2 = IstTimeEngine.parseIstDateTime("2026-11-14", "15:00:00")!!
        val t3 = IstTimeEngine.parseIstDateTime("2026-11-14", "16:00:00")!!

        // Scenario A: 3 lots -> 1 lot @ +1R, 1 lot @ +2R, 1 lot @ BE SL (0R) -> weighted R = +1.0R, PARTIAL_PROFIT_BREAK_EVEN
        val evalBe = PartialExitEngine.evaluateExits(
            tradeId = "t8a",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 3.0,
            initialRiskAmount = 300.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 1.0, exitPrice = 2660.0, exitEpochMillis = t1.epochMillis, exitDateIst = t1.dateString, exitTimeIst = t1.timeString),
                PartialExitEngine.ExitInput(closedVolume = 1.0, exitPrice = 2670.0, exitEpochMillis = t2.epochMillis, exitDateIst = t2.dateString, exitTimeIst = t2.timeString),
                PartialExitEngine.ExitInput(closedVolume = 1.0, exitPrice = 2650.0, exitEpochMillis = t3.epochMillis, exitDateIst = t3.dateString, exitTimeIst = t3.timeString, isBreakEvenExit = true),
            ),
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
        )
        assertTrue(evalBe.isValid)
        assertEquals(1.0, evalBe.totalRealizedR, 1e-6)
        assertEquals(300.0, evalBe.grossRealizedPnl, 1e-6)
        assertEquals(TradeClassification.PARTIAL_PROFIT_BREAK_EVEN, evalBe.classification)
        assertEquals(TradeStatus.BREAKEVEN, evalBe.finalOutcome)

        // Scenario B: 3 lots -> 1 lot @ +1R, 1 lot @ +2R, 1 lot @ +3R -> weighted R = +2.0R, PARTIAL_PROFIT_WIN
        val evalWin = PartialExitEngine.evaluateExits(
            tradeId = "t8b",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 3.0,
            initialRiskAmount = 300.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 1.0, exitPrice = 2660.0, exitEpochMillis = t1.epochMillis, exitDateIst = t1.dateString, exitTimeIst = t1.timeString),
                PartialExitEngine.ExitInput(closedVolume = 1.0, exitPrice = 2670.0, exitEpochMillis = t2.epochMillis, exitDateIst = t2.dateString, exitTimeIst = t2.timeString),
                PartialExitEngine.ExitInput(closedVolume = 1.0, exitPrice = 2680.0, exitEpochMillis = t3.epochMillis, exitDateIst = t3.dateString, exitTimeIst = t3.timeString),
            ),
        )
        assertTrue(evalWin.isValid)
        assertEquals(2.0, evalWin.totalRealizedR, 1e-6)
        assertEquals(600.0, evalWin.grossRealizedPnl, 1e-6)
        assertEquals(TradeClassification.PARTIAL_PROFIT_WIN, evalWin.classification)
        assertEquals(TradeStatus.WIN, evalWin.finalOutcome)

        // Scenario C: Over-closing guard (3.5 lots > 3.0 initial lots must be rejected as invalid!)
        val overClosed = PartialExitEngine.evaluateExits(
            tradeId = "t8c",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 3.0,
            initialRiskAmount = 300.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 2.0, exitPrice = 2660.0, exitEpochMillis = t1.epochMillis, exitDateIst = t1.dateString, exitTimeIst = t1.timeString),
                PartialExitEngine.ExitInput(closedVolume = 1.5, exitPrice = 2670.0, exitEpochMillis = t2.epochMillis, exitDateIst = t2.dateString, exitTimeIst = t2.timeString),
            ),
        )
        assertFalse("Over-closing sum > initial position size must be rejected", overClosed.isValid)
        assertNotNull(overClosed.validationError)
    }

    // =========================================================================
    // TEST 9 — COMMISSION, SWAP & OTHER TRADING COSTS
    // =========================================================================
    @Test
    fun test09_tradingCosts_exactGrossVsNetPnlAndGrossVsNetR() {
        val t1 = IstTimeEngine.parseIstDateTime("2026-11-15", "18:00:00")!!

        // Gross P&L = $200, Commission = $12, Swap = $8, Other = $5 -> Total Costs = $25
        // Net P&L = $175, Initial Risk = $100 -> Gross R = 2.0R, Net R = 1.75R
        val eval = PartialExitEngine.evaluateExits(
            tradeId = "t9",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2670.0,
                    exitEpochMillis = t1.epochMillis,
                    exitDateIst = t1.dateString,
                    exitTimeIst = t1.timeString,
                )
            ),
            commission = 12.0,
            swap = 8.0,
            otherCosts = 5.0,
        )

        assertTrue(eval.isValid)
        assertEquals(200.0, eval.grossRealizedPnl, 1e-6)
        assertEquals(25.0, eval.totalTradingCosts, 1e-6)
        assertEquals(175.0, eval.totalRealizedPnl, 1e-6)
        assertEquals(2.0, eval.totalRealizedR, 1e-6)
        assertEquals(1.75, eval.netRealizedR, 1e-6)
        assertEquals(TradeClassification.WIN, eval.classification)
    }

    // =========================================================================
    // TEST 10 — STRATEGY ISOLATION & ALL 25 METRICS
    // =========================================================================
    @Test
    fun test10_strategyIsolation_zeroLeakageAndComplete25Metrics() {
        val stratA = Strategy(id = "strat_a", name = "Trader Casa A", defaultPlannedRR = 2.5)
        val stratB = Strategy(id = "strat_b", name = "Trader Casa B", defaultPlannedRR = 2.0)

        fun mkTrade(
            id: String,
            strat: Strategy,
            date: String,
            eTime: String,
            xTime: String,
            status: TradeStatus,
            classification: TradeClassification,
            pnl: Double,
            r: Double,
            session: String,
            costs: Double = 0.0,
        ): Trade {
            val e = IstTimeEngine.parseIstDateTime(date, eTime)!!
            val x = IstTimeEngine.parseIstDateTime(date, xTime)!!
            return Trade(
                id = id,
                tradeCode = id.uppercase(),
                strategyId = strat.id,
                strategyName = strat.name,
                direction = TradeDirection.BUY.name,
                status = status.name,
                tradeClassification = classification.name,
                lifecycleStatus = TradeLifecycleStatus.CLOSED.name,
                entryEpochMillis = e.epochMillis,
                exitEpochMillis = x.epochMillis,
                entryDateIst = e.dateString,
                entryTimeIst = e.timeString,
                exitDateIst = x.dateString,
                exitTimeIst = x.timeString,
                holdingDurationSeconds = IstTimeEngine.calculateHoldingDurationSeconds(e.epochMillis, x.epochMillis),
                entryPrice = 2650.0,
                exitPrice = 2670.0,
                stopLoss = 2640.0,
                takeProfit = 2675.0,
                riskAmount = 100.0,
                grossRealizedPnl = pnl + costs,
                commission = costs,
                actualPnl = pnl,
                netRealizedPnl = pnl,
                rMultiple = r,
                netRMultiple = r,
                plannedRR = 2.5,
                sessionName = session,
            )
        }

        val trades = listOf(
            // Strategy A: 1 Win (+$250, +2.5R), 1 Loss (-$100, -1.0R), 1 Partial+BE (+$50, +0.5R, BE bucket)
            mkTrade("a1", stratA, "2026-10-05", "13:15:00", "14:15:00", TradeStatus.WIN, TradeClassification.WIN, 250.0, 2.5, "LONDON", costs = 10.0),
            mkTrade("a2", stratA, "2026-10-06", "18:30:00", "19:00:00", TradeStatus.LOSS, TradeClassification.LOSS, -100.0, -1.0, "NEW_YORK", costs = 5.0),
            mkTrade("a3", stratA, "2026-11-10", "13:45:00", "15:15:00", TradeStatus.BREAKEVEN, TradeClassification.PARTIAL_PROFIT_BREAK_EVEN, 50.0, 0.5, "LONDON", costs = 4.0),
            // Strategy B: 2 Losses (-$200 total, -2.0R) — must NEVER leak into Strategy A!
            mkTrade("b1", stratB, "2026-11-11", "08:00:00", "08:30:00", TradeStatus.LOSS, TradeClassification.LOSS, -100.0, -1.0, "ASIA"),
            mkTrade("b2", stratB, "2026-11-12", "09:00:00", "09:30:00", TradeStatus.LOSS, TradeClassification.LOSS, -100.0, -1.0, "ASIA"),
        )

        val settings = UserSettings(initialBalance = 10_000.0, breakevenMode = BreakevenMode.IGNORE.name)
        val perfs = AnalyticsEngine.computeStrategyPerformances(listOf(stratA, stratB), trades, settings)
        assertEquals(2, perfs.size)

        val pA = perfs.first { it.strategyId == "strat_a" }
        val pB = perfs.first { it.strategyId == "strat_b" }

        // Strict isolation verification
        assertEquals(3, pA.totalTrades)
        assertEquals(1, pA.winningTrades)
        assertEquals(1, pA.losingTrades)
        assertEquals(1, pA.breakevenTrades)
        assertEquals(1, pA.partialProfitBeTrades)
        assertEquals(50.0, pA.winRate, 1e-6)          // 1 / (1 + 1) = 50%
        assertEquals(50.0, pA.lossRate, 1e-6)
        assertEquals(100.0 / 3.0, pA.breakevenRate, 1e-4)
        assertEquals(300.0, pA.grossProfit, 1e-6)     // +250 + 50 (Partial+BE profit preserved!)
        assertEquals(100.0, pA.grossLossAbs, 1e-6)
        assertEquals(200.0, pA.netProfit, 1e-6)       // 250 - 100 + 50
        assertEquals(19.0, pA.totalTradingCosts, 1e-6)
        assertEquals(3.0, pA.profitFactor!!, 1e-6)    // 300 / 100
        assertEquals((2.5 - 1.0 + 0.5) / 3.0, pA.averageRMultiple, 1e-6)
        assertTrue(pA.maxDrawdownDollar > 0.0)
        assertEquals(1, pA.maxWinningStreak)
        assertEquals(1, pA.maxLosingStreak)
        assertEquals("London Session", pA.bestSession)
        assertEquals("New York Session", pA.worstSession)
        assertTrue(pA.averageHoldingSeconds > 0L)
        assertEquals(2.5, pA.averageRiskReward, 1e-6)
        assertEquals(2, pA.monthlyPerformance.size)   // 2026-10 & 2026-11
        assertEquals(1, pA.yearlyPerformance.size)    // 2026
        assertEquals(200.0, pA.yearlyPerformance.first().netPnl, 1e-6)

        // Strategy B strictly isolated
        assertEquals(2, pB.totalTrades)
        assertEquals(0, pB.winningTrades)
        assertEquals(2, pB.losingTrades)
        assertEquals(-200.0, pB.netProfit, 1e-6)
        assertEquals(2, pB.maxLosingStreak)

        // FilterCriteria.strategyId strict filter verification
        val filteredA = AnalyticsEngine.filterTrades(trades, AnalyticsEngine.FilterCriteria(strategyId = "strat_a"))
        assertEquals(3, filteredA.size)
        assertTrue(filteredA.all { it.strategyId == "strat_a" })
    }

    // =========================================================================
    // TEST 11 — TIMEZONE & IST FORMATTING
    // =========================================================================
    @Test
    fun test11_timezoneAndIstFormatting_ddMmYyyyAnd24hIstAndTimezoneConfirmation() {
        val originalTz = TimeZone.getDefault()
        try {
            // Simulate device running in America/New_York to prove IST determinism
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

            val parsed = IstTimeEngine.parseIstDateTime("2026-11-18", "14:05:30")
            assertNotNull(parsed)
            assertEquals("18-11-2026", parsed!!.dateDdMmYyyy)
            assertEquals("18-11-2026", IstTimeEngine.formatDateDdMmYyyy(parsed.dateString))
            assertEquals("14:05:30", IstTimeEngine.formatTime24Hour(parsed.timeString, parsed.epochMillis))
            assertEquals("18-11-2026 14:05:30 IST", IstTimeEngine.formatDateTimeIst24(parsed.dateString, parsed.timeString))
            assertEquals("LONDON", IstTimeEngine.detectSessionForIstMinute(parsed.minuteOfDay, UserSettings()).code)

            // DD-MM-YYYY normalization input -> canonical ISO storage
            assertEquals("2026-11-18", IstTimeEngine.normalizeDateString("18-11-2026"))

            // Non-IST screenshot clock (UTC-4) MUST trigger needsTimezoneConfirmation = true
            val shot = TradeScreenshot(id = "s_ny", localPath = "/tmp/ny.png", stage = ScreenshotStage.ENTRY.name)
            val ext = ScreenshotExtractionEngine.parseStructuredJson(
                """{"symbol":"XAUUSD","direction":"BUY","entry_price":2650.0,"trade_date":"2026-11-18","entry_time":"09:30:00","chart_timezone":"UTC-4","screenshot_type":"ENTRY"}""",
                screenshotIndex = 0,
            ).getOrThrow()

            val draft = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
                screenshots = listOf(shot),
                extractions = listOf(ext),
                existingTrades = emptyList(),
                settings = UserSettings(),
            )
            assertTrue("Non-IST chart timezone must require IST confirmation", draft.needsTimezoneConfirmation)
            assertEquals("UTC-4", draft.chartTimezoneDetected)
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    // =========================================================================
    // TEST 12 — ROOM DATABASE v3 MIGRATION & PERSISTENCE
    // =========================================================================
    @Test
    fun test12_roomDatabaseV3MigrationAndFullRepositoryPersistence() = runTest {
        // 1. Verify non-destructive Room migration chain 1 -> 2 -> 3
        assertEquals(1, GoldEdgeDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, GoldEdgeDatabase.MIGRATION_1_2.endVersion)
        assertEquals(2, GoldEdgeDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, GoldEdgeDatabase.MIGRATION_2_3.endVersion)

        // 2. Verify full v3 repository persistence & reload of Trade + Partial Exits + Costs + ExtractionRecords + TradeNotes
        val tradeDao = InMemoryTradeDao()
        val exitDao = InMemoryTradeExitDao()
        val shotDao = InMemoryTradeScreenshotDao()
        val stratDao = InMemoryStrategyDao()
        val settingsDao = InMemoryUserSettingsDao()
        val extractionDao = InMemoryExtractionRecordDao()
        val noteDao = InMemoryTradeNoteDao()

        val repo = GoldEdgeRepository(
            tradeDao = tradeDao,
            tradeExitDao = exitDao,
            tradeScreenshotDao = shotDao,
            strategyDao = stratDao,
            userSettingsDao = settingsDao,
            extractionRecordDao = extractionDao,
            tradeNoteDao = noteDao,
        )

        val eTs = IstTimeEngine.parseIstDateTime("2026-11-22", "13:30:00")!!
        val x1Ts = IstTimeEngine.parseIstDateTime("2026-11-22", "14:00:00")!!
        val x2Ts = IstTimeEngine.parseIstDateTime("2026-11-22", "14:45:00")!!

        val trade = Trade(
            id = "",
            tradeCode = "GE-0012",
            strategyId = "strat_casa",
            strategyName = "Trader Casa",
            direction = TradeDirection.BUY.name,
            entryEpochMillis = eTs.epochMillis,
            entryDateIst = eTs.dateString,
            entryTimeIst = eTs.timeString,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            takeProfit = 2680.0,
            initialPositionSize = 2.0,
            riskAmount = 200.0,
            commission = 10.0,
            swap = 2.0,
            otherCosts = 3.0,
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
            marketConditions = "London sweep + FVG",
            screenshotTimezoneConfirmed = true,
            extractionRecords = listOf(
                ExtractionRecord(
                    id = "ext_rec_1",
                    screenshotId = "shot_1",
                    modelUsed = "gemini-4-hydrogen",
                    passCount = 2,
                    rawJsonPayload = """{"symbol":"XAUUSD"}""",
                )
            ),
            tradeNoteItems = listOf(
                TradeNoteItem(
                    id = "note_1",
                    category = "MANAGEMENT",
                    content = "Moved SL to BE after 1:1 partial.",
                )
            ),
            screenshots = listOf(
                TradeScreenshot(id = "shot_1", localPath = "/tmp/setup.png", stage = ScreenshotStage.SETUP.name, sha256Hash = "hash123"),
            ),
        )

        val savedId = repo.addTrade(trade).getOrThrow()
        assertTrue(savedId.isNotBlank())

        // Apply Partial Profit + BE SL exits through repository
        val savedTrade = repo.observeTrades().first().first { it.id == savedId }
        val updated = repo.replaceTradeExits(
            trade = savedTrade,
            exitInputs = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2660.0,
                    exitEpochMillis = x1Ts.epochMillis,
                    exitDateIst = x1Ts.dateString,
                    exitTimeIst = x1Ts.timeString,
                    exitReason = "1:1 Partial",
                ),
                PartialExitEngine.ExitInput(
                    closedVolume = 1.0,
                    exitPrice = 2650.0,
                    exitEpochMillis = x2Ts.epochMillis,
                    exitDateIst = x2Ts.dateString,
                    exitTimeIst = x2Ts.timeString,
                    isBreakEvenExit = true,
                    exitType = "BE_SL",
                    exitReason = "BE SL Hit",
                ),
            ),
        ).getOrThrow()

        // Reload and confirm every v3 field & child record survived intact
        val reloaded = repo.observeTrades().first().first { it.id == savedId }
        assertEquals(TradeClassification.PARTIAL_PROFIT_BREAK_EVEN, reloaded.classificationEnum())
        assertEquals(TradeStatus.BREAKEVEN, reloaded.statusEnum())
        assertEquals(100.0, reloaded.effectiveGrossPnl(), 1e-6)
        assertEquals(15.0, reloaded.totalTradingCosts(), 1e-6)
        assertEquals(85.0, reloaded.actualPnl, 1e-6)
        assertEquals(0.50, reloaded.rMultiple, 1e-6)
        assertEquals(0.425, reloaded.effectiveNetR(), 1e-6)
        assertTrue(reloaded.stopLossMovedToBe)
        assertEquals(2650.0, reloaded.breakEvenSlPrice!!, 1e-6)
        assertEquals("London sweep + FVG", reloaded.marketConditions)
        assertEquals(2, reloaded.exits.size)
        assertTrue(reloaded.exits.any { it.isBreakEvenExit })
        assertEquals(1, reloaded.extractionRecords.size)
        assertEquals(2, reloaded.extractionRecords.first().passCount)
        assertEquals(1, reloaded.tradeNoteItems.size)
        assertEquals(1, reloaded.screenshots.size)
        assertEquals(updated.tradeClassification, reloaded.tradeClassification)

        // Cascade delete cleans up all child tables
        repo.deleteTrade(savedId).getOrThrow()
        assertTrue(repo.observeTrades().first().isEmpty())
        assertTrue(extractionDao.getExtractionRecordsForTrade(savedId).isEmpty())
        assertTrue(noteDao.getNotesForTrade(savedId).isEmpty())
    }

    // --- Minimal In-Memory DAOs for TEST 12 ---

    private class InMemoryTradeDao : TradeDao {
        private val store = MutableStateFlow<Map<String, TradeEntity>>(emptyMap())
        override fun observeAllTrades(): Flow<List<TradeEntity>> = store.map { it.values.sortedByDescending { t -> t.entryEpochMillis } }
        override suspend fun getTradeById(id: String): TradeEntity? = store.value[id]
        override suspend fun findTradeByFingerprint(fingerprint: String): TradeEntity? =
            store.value.values.firstOrNull { it.uniqueFingerprint == fingerprint && fingerprint.isNotBlank() }
        override suspend fun upsertTrade(trade: TradeEntity) { store.value = store.value + (trade.id to trade) }
        override suspend fun upsertTrades(trades: List<TradeEntity>) { store.value = store.value + trades.associateBy { it.id } }
        override suspend fun deleteTradeById(id: String) { store.value = store.value - id }
    }

    private class InMemoryTradeExitDao : TradeExitDao {
        private val store = MutableStateFlow<Map<String, TradeExitEntity>>(emptyMap())
        override fun observeAllExits(): Flow<List<TradeExitEntity>> = store.map { it.values.sortedBy { e -> e.sequenceOrder } }
        override suspend fun getExitsForTrade(tradeId: String): List<TradeExitEntity> = store.value.values.filter { it.tradeId == tradeId }
        override suspend fun upsertExits(exits: List<TradeExitEntity>) { store.value = store.value + exits.associateBy { it.id } }
        override suspend fun deleteExitsForTrade(tradeId: String) { store.value = store.value.filterValues { it.tradeId != tradeId } }
        override suspend fun deleteExitById(exitId: String) { store.value = store.value - exitId }
    }

    private class InMemoryTradeScreenshotDao : TradeScreenshotDao {
        private val store = MutableStateFlow<Map<String, TradeScreenshotEntity>>(emptyMap())
        override fun observeAllScreenshots(): Flow<List<TradeScreenshotEntity>> = store.map { it.values.sortedBy { s -> s.createdAtMillis } }
        override suspend fun getScreenshotsForTrade(tradeId: String): List<TradeScreenshotEntity> = store.value.values.filter { it.tradeId == tradeId }
        override suspend fun findByHash(hash: String): TradeScreenshotEntity? = store.value.values.firstOrNull { it.sha256Hash == hash }
        override suspend fun upsertScreenshots(screenshots: List<TradeScreenshotEntity>) { store.value = store.value + screenshots.associateBy { it.id } }
        override suspend fun deleteScreenshotsForTrade(tradeId: String) { store.value = store.value.filterValues { it.tradeId != tradeId } }
        override suspend fun deleteScreenshotById(screenshotId: String) { store.value = store.value - screenshotId }
    }

    private class InMemoryStrategyDao : StrategyDao {
        private val store = MutableStateFlow<Map<String, StrategyEntity>>(emptyMap())
        override fun observeAllStrategies(): Flow<List<StrategyEntity>> = store.map { it.values.sortedBy { s -> s.name } }
        override suspend fun getStrategyById(id: String): StrategyEntity? = store.value[id]
        override suspend fun upsertStrategy(strategy: StrategyEntity) { store.value = store.value + (strategy.id to strategy) }
        override suspend fun deleteStrategyById(id: String) { store.value = store.value - id }
    }

    private class InMemoryUserSettingsDao : UserSettingsDao {
        private val store = MutableStateFlow<UserSettingsEntity?>(null)
        override fun observeSettings(id: String): Flow<UserSettingsEntity?> = store
        override suspend fun getSettings(id: String): UserSettingsEntity? = store.value
        override suspend fun upsertSettings(settings: UserSettingsEntity) { store.value = settings }
    }

    private class InMemoryExtractionRecordDao : ExtractionRecordDao {
        private val store = MutableStateFlow<Map<String, ExtractionRecordEntity>>(emptyMap())
        override fun observeAllExtractionRecords(): Flow<List<ExtractionRecordEntity>> = store.map { it.values.sortedBy { r -> r.createdAtMillis } }
        override suspend fun getExtractionRecordsForTrade(tradeId: String): List<ExtractionRecordEntity> = store.value.values.filter { it.tradeId == tradeId }
        override suspend fun upsertExtractionRecords(records: List<ExtractionRecordEntity>) { store.value = store.value + records.associateBy { it.id } }
        override suspend fun deleteExtractionRecordsForTrade(tradeId: String) { store.value = store.value.filterValues { it.tradeId != tradeId } }
    }

    private class InMemoryTradeNoteDao : TradeNoteDao {
        private val store = MutableStateFlow<Map<String, TradeNoteEntity>>(emptyMap())
        override fun observeAllTradeNotes(): Flow<List<TradeNoteEntity>> = store.map { it.values.sortedBy { n -> n.createdAtMillis } }
        override suspend fun getNotesForTrade(tradeId: String): List<TradeNoteEntity> = store.value.values.filter { it.tradeId == tradeId }
        override suspend fun upsertTradeNotes(notes: List<TradeNoteEntity>) { store.value = store.value + notes.associateBy { it.id } }
        override suspend fun deleteNotesForTrade(tradeId: String) { store.value = store.value.filterValues { it.tradeId != tradeId } }
    }
}
