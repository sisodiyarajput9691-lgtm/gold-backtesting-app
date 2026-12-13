package com.example

import com.example.ai.FieldConfidence
import com.example.ai.FieldSource
import com.example.ai.LocalAssistedScreenshotAnalyzer
import com.example.ai.ScreenshotExtractionEngine
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.model.ScreenshotStage
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.model.WinRateDenominatorMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mandatory GOLD EDGE v2.1 verification suite covering:
 * - Partial Exit Engine (all weighted Realized R scenarios, BE = 0R / N/A Win Rate,
 *   multi-leg weighted average exit price, partial remaining volume, over-closing guard,
 *   BUY & SELL price-to-R math, duplicate exit detection).
 * - Structured Vision JSON parsing (clean JSON, markdown-fenced JSON, UNKNOWN / invalid rejection).
 * - Multi-screenshot unification into ONE trade draft, conflict detection, calculated vs extracted
 *   provenance separation, duplicate SHA-256 / metadata detection, and strict no-guessing behavior.
 */
class PartialExitAndScreenshotTest {

    @Test
    fun `partial exit 50 percent at +1R and 50 percent at -1R equals 0R Breakeven with N_A win rate`() {
        val summary = PartialExitEngine.evaluateExits(
            tradeId = "T-BE",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0, // 1R = $10
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2660.0, exitReason = "TP1 +1R"),
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2640.0, exitReason = "SL -1R"),
            ),
        )

        assertTrue(summary.isValid)
        assertEquals(0.0, summary.totalRealizedR, 0.0001)
        assertEquals(0.0, summary.totalRealizedPnl, 0.001)
        assertEquals(0.0, summary.remainingVolume, 0.0001)
        assertEquals(100.0, summary.closedPercentage, 0.001)
        assertEquals(2650.0, summary.weightedAverageExitPrice!!, 0.001)
        assertEquals(TradeStatus.BREAKEVEN, summary.finalOutcome)
        assertEquals(TradeLifecycleStatus.BREAK_EVEN, summary.lifecycleStatus)
        assertEquals(0.5, summary.computedExits[0].weightedRContribution, 0.0001)
        assertEquals(-0.5, summary.computedExits[1].weightedRContribution, 0.0001)

        // Apply to trade and verify AnalyticsEngine counts: Total=1, Wins=0, Losses=0, BE=1, Win Rate="N/A"
        val entry = IstTimeEngine.parseIstDateTime("2026-12-10", "13:30:00")!!
        val exit = IstTimeEngine.parseIstDateTime("2026-12-10", "14:45:00")!!
        val baseTrade = Trade(
            id = "T-BE",
            tradeCode = "GE-BE",
            direction = TradeDirection.BUY.name,
            entryEpochMillis = entry.epochMillis,
            exitEpochMillis = exit.epochMillis,
            entryDateIst = entry.dateString,
            entryTimeIst = entry.timeString,
            exitDateIst = exit.dateString,
            exitTimeIst = exit.timeString,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 1.0,
            riskAmount = 100.0,
        )
        val applied = PartialExitEngine.applyExitsToTrade(
            baseTrade,
            listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2660.0, exitEpochMillis = exit.epochMillis),
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2640.0, exitEpochMillis = exit.epochMillis),
            ),
        ).getOrThrow()

        val settings = UserSettings(winRateDenominatorMode = WinRateDenominatorMode.EXCLUDE_BREAKEVEN.name)
        val snap = AnalyticsEngine.computeFullAnalytics(listOf(applied), settings)
        assertEquals(1, snap.dashboard.totalTrades)
        assertEquals(0, snap.dashboard.winningTrades)
        assertEquals(0, snap.dashboard.losingTrades)
        assertEquals(1, snap.dashboard.breakevenTrades)
        assertEquals(0.0, snap.dashboard.totalRealizedR, 0.001)
        assertEquals("N/A", AnalyticsEngine.formatWinRate(snap.dashboard.winRate, snap.dashboard.resolvedDenominator))
    }

    @Test
    fun `partial exit 50 percent at +1R and 50 percent at +2R equals +1_5R Win`() {
        val summary = PartialExitEngine.evaluateExits(
            tradeId = "T-WIN",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2660.0), // +1R * 0.5 = +0.5R
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2670.0), // +2R * 0.5 = +1.0R
            ),
        )
        assertTrue(summary.isValid)
        assertEquals(1.5, summary.totalRealizedR, 0.0001)
        assertEquals(150.0, summary.totalRealizedPnl, 0.01)
        assertEquals(2665.0, summary.weightedAverageExitPrice!!, 0.01)
        assertEquals(TradeStatus.WIN, summary.finalOutcome)
        assertEquals(TradeLifecycleStatus.CLOSED, summary.lifecycleStatus)
    }

    @Test
    fun `partial exit 25 percent at +1R and 75 percent at -1R equals -0_5R Loss`() {
        val summary = PartialExitEngine.evaluateExits(
            tradeId = "T-LOSS",
            direction = TradeDirection.SELL,
            entryPrice = 2650.0,
            stopLoss = 2660.0, // SELL 1R = $10 move down
            initialPositionSize = 2.0,
            initialRiskAmount = 200.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2640.0), // 25% * +1R = +0.25R
                PartialExitEngine.ExitInput(closedVolume = 1.5, exitPrice = 2660.0), // 75% * -1R = -0.75R
            ),
        )
        assertTrue(summary.isValid)
        assertEquals(-0.5, summary.totalRealizedR, 0.0001)
        assertEquals(-100.0, summary.totalRealizedPnl, 0.01)
        assertEquals(2655.0, summary.weightedAverageExitPrice!!, 0.01)
        assertEquals(TradeStatus.LOSS, summary.finalOutcome)
        assertEquals(TradeLifecycleStatus.CLOSED, summary.lifecycleStatus)
    }

    @Test
    fun `three-leg partial exits, single 100 percent exit, partially closed trade, and over-closing rejection`() {
        // 30% at +1R, 30% at +2R, 40% at +3R => 0.3 + 0.6 + 1.2 = +2.1R
        val threeLeg = PartialExitEngine.evaluateExits(
            tradeId = "T-3",
            direction = TradeDirection.BUY,
            entryPrice = 2600.0,
            stopLoss = 2590.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.3, exitPrice = 2610.0),
                PartialExitEngine.ExitInput(closedVolume = 0.3, exitPrice = 2620.0),
                PartialExitEngine.ExitInput(closedVolume = 0.4, exitPrice = 2630.0),
            ),
        )
        assertTrue(threeLeg.isValid)
        assertEquals(2.1, threeLeg.totalRealizedR, 0.0001)
        assertEquals(2621.0, threeLeg.weightedAverageExitPrice!!, 0.01) // 0.3*2610 + 0.3*2620 + 0.4*2630 = 2621
        assertEquals(TradeStatus.WIN, threeLeg.finalOutcome)

        // Single 100% exit
        val singleFull = PartialExitEngine.evaluateExits(
            tradeId = "T-1",
            direction = TradeDirection.BUY,
            entryPrice = 2600.0,
            stopLoss = 2590.0,
            initialPositionSize = 0.5,
            initialRiskAmount = 100.0,
            exits = listOf(PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2625.0)),
        )
        assertTrue(singleFull.isValid)
        assertEquals(2.5, singleFull.totalRealizedR, 0.0001)
        assertEquals(100.0, singleFull.closedPercentage, 0.001)
        assertEquals(TradeLifecycleStatus.CLOSED, singleFull.lifecycleStatus)

        // Partially closed (50% closed, 50% remaining)
        val partialOpen = PartialExitEngine.evaluateExits(
            tradeId = "T-OPEN",
            direction = TradeDirection.BUY,
            entryPrice = 2600.0,
            stopLoss = 2590.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2610.0)),
        )
        assertTrue(partialOpen.isValid)
        assertEquals(0.5, partialOpen.remainingVolume, 0.0001)
        assertEquals(50.0, partialOpen.closedPercentage, 0.001)
        assertEquals(TradeLifecycleStatus.PARTIALLY_CLOSED, partialOpen.lifecycleStatus)

        // Invalid over-closing (1.2 > 1.0)
        val overClosed = PartialExitEngine.evaluateExits(
            tradeId = "T-BAD",
            direction = TradeDirection.BUY,
            entryPrice = 2600.0,
            stopLoss = 2590.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.7, exitPrice = 2610.0),
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2620.0),
            ),
        )
        assertFalse(overClosed.isValid)
        assertNotNull(overClosed.validationError)

        // BUY & SELL computeIndividualExitR direct verification
        assertEquals(2.0, PartialExitEngine.computeIndividualExitR(TradeDirection.BUY, 2650.0, 2645.0, 2660.0)!!, 0.001)
        assertEquals(-1.0, PartialExitEngine.computeIndividualExitR(TradeDirection.SELL, 2650.0, 2655.0, 2655.0)!!, 0.001)
        assertEquals(3.0, PartialExitEngine.computeIndividualExitR(TradeDirection.SELL, 2650.0, 2655.0, 2635.0)!!, 0.001)

        // Duplicate exit detection
        val exitEpoch = IstTimeEngine.parseIstDateTime("2026-12-10", "14:00:00")!!.epochMillis
        val candidate = PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2610.0, exitEpochMillis = exitEpoch)
        val existing = PartialExitEngine.evaluateExits(
            tradeId = "T-DUP",
            direction = TradeDirection.BUY,
            entryPrice = 2600.0,
            stopLoss = 2590.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(candidate),
        ).computedExits
        assertTrue(PartialExitEngine.isDuplicateExit(existing, candidate))
    }

    @Test
    fun `structured vision JSON parsing handles fenced JSON, UNKNOWN fields, and rejects bad numeric strings`() {
        val fencedJson = """
            ```json
            {
              "symbol": "XAUUSD",
              "direction": "BUY",
              "entry_price": 2652.40,
              "stop_loss": "2647.40",
              "take_profit": "UNKNOWN",
              "exit_price": "not_a_number",
              "trade_date": "2026-12-10",
              "entry_time": "02:15 PM",
              "exit_time": "UNKNOWN",
              "position_size": 0.5,
              "profit_loss": "N/A",
              "session": "UNKNOWN",
              "timeframe": "M15",
              "screenshot_type": "ENTRY",
              "confidence": {
                "symbol": "HIGH",
                "entry_price": "HIGH",
                "stop_loss": "LOW"
              },
              "missing_fields": ["take_profit", "exit_price"]
            }
            ```
        """.trimIndent()

        val parsed = ScreenshotExtractionEngine.parseStructuredJson(fencedJson, screenshotIndex = 0).getOrThrow()
        assertEquals("XAUUSD", parsed.symbol)
        assertEquals("BUY", parsed.direction)
        assertEquals(2652.40, parsed.entryPrice!!, 0.001)
        assertEquals(2647.40, parsed.stopLoss!!, 0.001)
        assertNull(parsed.takeProfit)
        assertNull(parsed.exitPrice)
        assertEquals("2026-12-10", parsed.tradeDate)
        assertEquals("14:15:00", parsed.entryTime)
        assertNull(parsed.exitTime)
        assertEquals(0.5, parsed.positionSize!!, 0.001)
        assertNull(parsed.profitLoss)
        assertEquals("M15", parsed.timeframe)
        assertEquals(ScreenshotStage.ENTRY, parsed.screenshotType)
        assertEquals(FieldConfidence.LOW, parsed.confidence["stop_loss"])
        assertTrue("take_profit" in parsed.missingFields)
        assertTrue("exit_price" in parsed.missingFields)
        assertTrue("profit_loss" in parsed.missingFields)

        // Malformed JSON fails gracefully without throwing uncaught exceptions
        assertTrue(ScreenshotExtractionEngine.parseStructuredJson("{bad json").isFailure)
    }

    @Test
    fun `multi-screenshot merger unifies into one draft, flags conflicts, separates calculated fields, and detects duplicates`() {
        val shot1Json = """
            {
              "symbol": "XAUUSD",
              "direction": "BUY",
              "entry_price": 2650.0,
              "stop_loss": 2645.0,
              "take_profit": 2665.0,
              "trade_date": "2026-12-10",
              "entry_time": "14:00:00",
              "timeframe": "M15",
              "screenshot_type": "ENTRY",
              "confidence": { "entry_price": "HIGH", "stop_loss": "HIGH", "take_profit": "HIGH" }
            }
        """.trimIndent()

        val shot2Json = """
            {
              "symbol": "XAUUSD",
              "direction": "BUY",
              "entry_price": 2651.5,
              "exit_price": 2660.0,
              "exit_time": "15:30:00",
              "profit_loss": 200.0,
              "screenshot_type": "RESULT",
              "confidence": { "entry_price": "HIGH", "exit_price": "HIGH", "profit_loss": "LOW" }
            }
        """.trimIndent()

        val ext1 = ScreenshotExtractionEngine.parseStructuredJson(shot1Json, 0).getOrThrow()
        val ext2 = ScreenshotExtractionEngine.parseStructuredJson(shot2Json, 1).getOrThrow()

        val shots = listOf(
            TradeScreenshot(id = "s1", localPath = "/app/s1.png", stage = ScreenshotStage.ENTRY.name, sha256Hash = "sha_1"),
            TradeScreenshot(id = "s2", localPath = "/app/s2.png", stage = ScreenshotStage.RESULT.name, sha256Hash = "sha_2"),
        )
        val existingTrade = Trade(
            id = "existing-1",
            tradeCode = "GE-0010",
            instrument = "XAUUSD",
            direction = TradeDirection.BUY.name,
            entryDateIst = "2026-12-10",
            entryTimeIst = "14:00:00",
            entryPrice = 2650.0,
            screenshots = listOf(TradeScreenshot(id = "old", tradeId = "existing-1", localPath = "/old.png", sha256Hash = "sha_2")),
        )

        val draft = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
            screenshots = shots,
            extractions = listOf(ext1, ext2),
            existingTrades = listOf(existingTrade),
            settings = UserSettings(),
        )

        // Unified into 1 draft with both screenshots
        assertEquals(2, draft.screenshots.size)
        assertEquals("XAUUSD", draft.symbol)
        assertEquals(TradeDirection.BUY, draft.direction)

        // Entry price conflict (2650.0 vs 2651.5) detected instead of silent overwrite
        assertEquals(FieldSource.CONFLICTING, draft.fieldSources["entry_price"])
        assertTrue(draft.conflicts.any { it.fieldName == "entry_price" })

        // Low-confidence profit_loss marked UNCERTAIN
        assertEquals(FieldSource.UNCERTAIN, draft.fieldSources["profit_loss"])
        assertTrue("profit_loss" in draft.uncertainFields)

        // Calculated fields explicitly separated (session derived from IST 14:00 -> LONDON, Planned RR = 3.0, Realized R = 2.0, Duration = 5400s)
        assertEquals("LONDON", draft.sessionCode)
        assertEquals(FieldSource.CALCULATED, draft.fieldSources["session"])
        assertEquals(3.0, draft.calculatedPlannedRR!!, 0.01)
        assertEquals(2.0, draft.calculatedRealizedR!!, 0.01)
        assertEquals(5400L, draft.calculatedDurationSeconds)

        // Duplicate screenshot detected by SHA-256 hash
        assertEquals(1, draft.duplicateMatches.size)
        assertTrue(draft.duplicateMatches.first().matchedByHash)
        assertEquals("GE-0010", draft.duplicateMatches.first().existingTrade.tradeCode)
    }

    @Test
    fun `LocalAssistedScreenshotAnalyzer obeys strict no-guessing and never invents values`() = runTest {
        val analyzer = LocalAssistedScreenshotAnalyzer()
        val shot = TradeScreenshot(
            id = "s-local",
            localPath = "/private/shot.png",
            stage = ScreenshotStage.SETUP.name,
            sha256Hash = "hash_unique",
        )
        val result = analyzer.analyzeScreenshots(
            screenshots = listOf(shot),
            existingTrades = emptyList(),
            settings = UserSettings(),
        )
        assertTrue(result is com.example.ai.ScreenshotAnalysisResult.Success)
        val draft = (result as com.example.ai.ScreenshotAnalysisResult.Success).draft

        assertNull(draft.symbol)
        assertNull(draft.direction)
        assertNull(draft.entryPrice)
        assertNull(draft.stopLoss)
        assertNull(draft.takeProfit)
        assertNull(draft.exitPrice)
        assertNull(draft.profitLoss)
        assertNull(draft.tradeDateIst)
        assertNull(draft.entryTimeIst)
        assertEquals(ScreenshotExtractionEngine.ALL_TRACKED_FIELDS.size, draft.missingFields.size)
        assertTrue(draft.aiStatusTitle.contains("Manual Review", ignoreCase = true))
    }

    @Test
    fun `v3_0 Trader Casa vision schema parses full chart & journal fields and tracks per-screenshot evidence`() {
        val entryShotJson = """
            {
              "symbol": "XAUUSD",
              "direction": "SELL",
              "entry_price": 2684.50,
              "stop_loss": 2689.50,
              "take_profit": 2669.50,
              "position_size": 0.4,
              "risk_percent": 1.0,
              "risk_reward_ratio": 3.0,
              "trade_date": "2026-12-12",
              "entry_time": "01:30 PM",
              "timeframe": "M5",
              "screenshot_type": "ENTRY",
              "visible_price_levels": ["Asia High 2685.10", "PDH 2688.00"],
              "chart_markers": ["Short Position Tool @ 2684.50"],
              "setup_quality": "A+",
              "strategy_name": "Trader Casa",
              "emotional_state": "Focused",
              "confidence": {
                "symbol": "HIGH",
                "direction": "HIGH",
                "entry_price": "HIGH",
                "stop_loss": "HIGH",
                "take_profit": "HIGH",
                "risk_percent": "MEDIUM"
              },
              "field_evidence": {
                "entry_price": "Short position tool entry line 2684.50",
                "stop_loss": "Red SL box 2689.50"
              }
            }
        """.trimIndent()

        val resultShotJson = """
            {
              "symbol": "XAUUSD",
              "direction": "SELL",
              "exit_price": 2674.50,
              "exit_time": "02:45 PM",
              "profit_loss": 200.0,
              "realized_r": 2.0,
              "screenshot_type": "RESULT",
              "trade_notes": "Closed at 2R London liquidity target",
              "confidence": {
                "exit_price": "HIGH",
                "profit_loss": "HIGH",
                "realized_r": "HIGH"
              },
              "field_evidence": {
                "exit_price": "Exit marker at 2674.50",
                "profit_loss": "Terminal closed P&L +200.00"
              }
            }
        """.trimIndent()

        val ext1 = ScreenshotExtractionEngine.parseStructuredJson(entryShotJson, 0).getOrThrow()
        val ext2 = ScreenshotExtractionEngine.parseStructuredJson(resultShotJson, 1).getOrThrow()

        val shots = listOf(
            TradeScreenshot(id = "e1", localPath = "/app/e1.png", stage = ScreenshotStage.ENTRY.name, sha256Hash = "h1"),
            TradeScreenshot(id = "r1", localPath = "/app/r1.png", stage = ScreenshotStage.RESULT.name, sha256Hash = "h2"),
        )

        val draft = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
            screenshots = shots,
            extractions = listOf(ext1, ext2),
            existingTrades = emptyList(),
            settings = UserSettings(),
        )

        assertEquals("XAUUSD", draft.symbol)
        assertEquals(TradeDirection.SELL, draft.direction)
        assertEquals(2684.50, draft.entryPrice!!, 0.001)
        assertEquals(2674.50, draft.exitPrice!!, 0.001)
        assertEquals(1.0, draft.riskPercent!!, 0.001)
        assertEquals(2.0, draft.extractedRealizedR!!, 0.001)
        assertEquals("A+", draft.setupQuality)
        assertEquals("Trader Casa", draft.strategyName)
        assertEquals("Focused", draft.emotionalState)
        assertTrue(draft.visiblePriceLevels.contains("Asia High 2685.10"))
        assertTrue(draft.chartMarkers.contains("Short Position Tool @ 2684.50"))
        assertTrue(draft.fieldEvidence["entry_price"]!!.first().contains("Shot #1"))
        assertTrue(draft.fieldEvidence["exit_price"]!!.first().contains("Shot #2"))
        assertEquals(FieldSource.VISUALLY_EXTRACTED, draft.fieldSources["entry_price"])
        assertEquals(FieldSource.CALCULATED, draft.fieldSources["session"])
        assertEquals("LONDON", draft.sessionCode)
    }

    @Test
    fun `App Check 403, rate limit, timeout, network, API unavailable errors classify accurately and redact tokens`() {
        val appCheckErr = ScreenshotExtractionEngine.classifyAiError(
            errorClassName = "ServerException",
            rawMessage = "HTTP 403 App Check token 12345678-1234-1234-1234-1234567890ab rejected",
        )
        assertEquals(com.example.ai.AiErrorCategory.APP_CHECK_FAILED, appCheckErr.category)
        assertFalse(appCheckErr.technicalDetail.contains("12345678-1234"))
        assertTrue(appCheckErr.technicalDetail.contains("[REDACTED_TOKEN]"))

        val quotaErr = ScreenshotExtractionEngine.classifyAiError(
            errorClassName = "QuotaExceededException",
            rawMessage = "429 RESOURCE_EXHAUSTED quota exceeded",
        )
        assertEquals(com.example.ai.AiErrorCategory.RATE_LIMITED, quotaErr.category)

        val timeoutErr = ScreenshotExtractionEngine.classifyAiError(
            errorClassName = "TimeoutCancellationException",
            rawMessage = "Timed out waiting for 35000 ms",
        )
        assertEquals(com.example.ai.AiErrorCategory.TIMEOUT, timeoutErr.category)

        val netErr = ScreenshotExtractionEngine.classifyAiError(
            errorClassName = "UnknownHostException",
            rawMessage = "Unable to resolve host firebasevertexai.googleapis.com",
        )
        assertEquals(com.example.ai.AiErrorCategory.NETWORK_ERROR, netErr.category)

        val unavailableErr = ScreenshotExtractionEngine.classifyAiError(
            errorClassName = "ServerException",
            rawMessage = "HTTP 503 Service unavailable due to high demand",
        )
        assertEquals(com.example.ai.AiErrorCategory.API_UNAVAILABLE, unavailableErr.category)

        val imgErr = ScreenshotExtractionEngine.classifyAiError(
            errorClassName = "IllegalArgumentException",
            rawMessage = "Screenshot image file is too large (22 MB)",
        )
        assertEquals(com.example.ai.AiErrorCategory.INVALID_IMAGE, imgErr.category)
        assertFalse(imgErr.canRetry)

        // AppCheckStatusHolder initializes safely without crashing in offline JVM environment
        assertNotNull(com.example.ai.AppCheckStatusHolder.diagnostics)
    }

    @Test
    fun `App Check diagnostics enforce release-build redaction, SDK store contract, and invalid-token 403 classification`() {
        val sampleUuid = "a1b2c3d4-e5f6-4789-abcd-0123456789ef"

        // 1. Official Firebase DebugAppCheckProvider SharedPreferences store naming contract
        assertEquals(
            "com.google.firebase.appcheck.debug.store.DEFAULT+appId",
            com.example.ai.AppCheckContract.debugStoreName("DEFAULT+appId"),
        )
        assertTrue(com.example.ai.AppCheckContract.isValidDebugTokenFormat(sampleUuid))
        assertFalse(com.example.ai.AppCheckContract.isValidDebugTokenFormat("not-a-valid-uuid"))
        assertFalse(com.example.ai.AppCheckContract.isValidDebugTokenFormat(""))

        // 2. Debug build preserves SDK-captured token; Release build unconditionally strips it
        val debugDiag = com.example.ai.AppCheckDiagnostics(
            firebaseInitialized = true,
            isDebugBuild = true,
            packageName = "com.aistudio.goldedge.vxkrmn",
            providerInstalled = "DebugAppCheckProviderFactory (Debug Build)",
            debugTokenInjectedFromIntent = false,
            debugSecretToken = sampleUuid,
            debugTokenSource = com.example.ai.DebugTokenSource.SDK_GENERATED,
            verificationState = com.example.ai.AppCheckVerificationState.FAILED,
        )
        val sanitizedDebug = debugDiag.sanitizeForBuild(isDebug = true)
        assertEquals(sampleUuid, sanitizedDebug.debugSecretToken)
        assertEquals(com.example.ai.DebugTokenSource.SDK_GENERATED, sanitizedDebug.debugTokenSource)

        val sanitizedRelease = debugDiag.sanitizeForBuild(isDebug = false)
        assertFalse(sanitizedRelease.isDebugBuild)
        assertNull(sanitizedRelease.debugSecretToken)
        assertFalse(sanitizedRelease.debugTokenInjectedFromIntent)
        assertEquals(com.example.ai.DebugTokenSource.NONE, sanitizedRelease.debugTokenSource)

        // 3. Exact production error string "Firebase App Check token is invalid." classifies as APP_CHECK_FAILED
        assertTrue(com.example.ai.AppCheckContract.isAuthorizationFailureMessage("Firebase App Check token is invalid."))
        val classified = ScreenshotExtractionEngine.classifyAiError(
            errorClassName = "ServerException",
            rawMessage = "Firebase App Check token is invalid.",
        )
        assertEquals(com.example.ai.AiErrorCategory.APP_CHECK_FAILED, classified.category)
        assertTrue(classified.canRetry)
        assertTrue(classified.message.contains("com.aistudio.goldedge.vxkrmn"))
        assertTrue(classified.message.contains("Manage debug tokens"))
    }

    @Test
    fun `AppCheckStatusHolder reactive flow tracks verification failure and recovery cleanly`() = runTest {
        val sampleUuid = "11223344-5566-4778-99aa-bbccddeeff00"
        val initial = com.example.ai.AppCheckDiagnostics(
            firebaseInitialized = true,
            isDebugBuild = true,
            providerInstalled = "DebugAppCheckProviderFactory (Debug Build)",
            debugSecretToken = sampleUuid,
            debugTokenSource = com.example.ai.DebugTokenSource.SDK_GENERATED,
            verificationState = com.example.ai.AppCheckVerificationState.FAILED,
            lastError = "Firebase App Check token is invalid.",
        )

        com.example.ai.AppCheckStatusHolder.resetForTest(initial)
        assertEquals(
            com.example.ai.AppCheckVerificationState.FAILED,
            com.example.ai.AppCheckStatusHolder.diagnosticsFlow.value.verificationState,
        )

        // Simulate successful App Check force-refresh verification after Firebase Console registration
        val fakeManager = object : com.example.ai.AppCheckTokenManager {
            var refreshCalls = 0
            override suspend fun verifyAndRefreshToken(forceRefresh: Boolean): com.example.ai.AppCheckVerificationResult {
                refreshCalls++
                assertTrue(forceRefresh)
                com.example.ai.AppCheckStatusHolder.updateDiagnostics(isDebugBuild = true) { current ->
                    current.copy(
                        verificationState = com.example.ai.AppCheckVerificationState.VERIFIED,
                        tokenExpireTimeMillis = 1_800_000_000_000L,
                        lastError = null,
                        lastVerificationMessage = "Verified",
                    )
                }
                return com.example.ai.AppCheckVerificationResult.Verified(1_800_000_000_000L)
            }

            override fun refreshDebugSecretSnapshot() = Unit
        }

        val result = fakeManager.verifyAndRefreshToken(forceRefresh = true)
        assertTrue(result is com.example.ai.AppCheckVerificationResult.Verified)
        assertEquals(1, fakeManager.refreshCalls)
        assertEquals(
            com.example.ai.AppCheckVerificationState.VERIFIED,
            com.example.ai.AppCheckStatusHolder.diagnosticsFlow.value.verificationState,
        )
        assertNull(com.example.ai.AppCheckStatusHolder.diagnosticsFlow.value.lastError)
    }
}


