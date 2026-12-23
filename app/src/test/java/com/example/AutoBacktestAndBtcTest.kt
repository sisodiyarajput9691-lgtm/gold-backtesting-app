package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.analytics.AnalyticsEngine
import com.example.autobacktest.AutoBacktestValidator
import com.example.autobacktest.FrameChangeDetector
import com.example.autobacktest.LiveScreenAnalysisResult
import com.example.autobacktest.ScreenEventType
import com.example.autobacktest.TradeValidationDecision
import com.example.data.CsvBackupManager
import com.example.data.local.GoldEdgeDatabase
import com.example.model.AssetType
import com.example.model.FieldProvenance
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeStatus
import com.example.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class AutoBacktestAndBtcTest {

    @Test
    fun btcFixedRiskReward_neverOutputs1To2To2() {
        assertEquals("1:2", AutoBacktestValidator.normalizeBtcFixedRiskReward("1:2:2"))
        assertEquals("1:2", AutoBacktestValidator.normalizeBtcFixedRiskReward("1:2:3"))
        assertEquals("1:2", AutoBacktestValidator.normalizeBtcFixedRiskReward("1:2"))
        assertEquals("1:2", AutoBacktestValidator.normalizeBtcFixedRiskReward("2R"))
        assertEquals("1:2", AutoBacktestValidator.normalizeBtcFixedRiskReward(null))
        assertEquals("1:2", AutoBacktestValidator.normalizeBtcFixedRiskReward(""))
    }

    @Test
    fun verifiedBtcBuyWin_savesWithFixed1To2Ratio() {
        val result = LiveScreenAnalysisResult(
            screenEventType = ScreenEventType.CLOSED_RESULT,
            isRelevantTradingScreen = true,
            assetTypeDetected = AssetType.BTC,
            symbol = "BTCUSDT",
            direction = "BUY",
            resultStatus = "WIN",
            entryPrice = 94500.0,
            targetPrice = 96500.0,
            entryDateText = "2026-12-20",
            entryTimeText = "09:30 AM",
            exitDateText = "2026-12-20",
            exitTimeText = "11:15 AM",
            riskRewardText = "1:2:2",
            isClosedEvidenceConfirmed = true,
            closedEvidenceReason = "TP hit badge visible on replay summary",
            confidence = 0.94,
            fieldProvenance = mapOf("entryPrice" to FieldProvenance.EXTRACTED),
            modelUsed = "gemini-4-hydrogen",
        )

        val decision = AutoBacktestValidator.evaluate(
            result = result,
            selectedAsset = AssetType.BTC,
            strategyId = "strat_btc",
            strategyName = "BTC 1:2 Strategy",
            existingFingerprints = emptySet(),
            screenshotPath = "/data/user/0/frame.jpg",
        )

        assertTrue("Expected VerifiedReadyToSave, got $decision", decision is TradeValidationDecision.VerifiedReadyToSave)
        val saved = (decision as TradeValidationDecision.VerifiedReadyToSave).trade
        assertEquals(AssetType.BTC.code, saved.assetType)
        assertEquals("BTCUSDT", saved.instrument)
        assertEquals(TradeDirection.BUY.name, saved.direction)
        assertEquals(TradeStatus.WIN.name, saved.status)
        assertEquals(94500.0, saved.entryPrice, 0.001)
        assertEquals(96500.0, saved.targetPrice ?: 0.0, 0.001)
        assertEquals("1:2", saved.riskRewardDisplay)
        assertEquals(2.0, saved.rMultiple, 0.001)
        assertEquals(6300L, saved.holdingDurationSeconds) // 1h 45m
        assertEquals("AUTO_BACKTEST", saved.sourceType)
    }

    @Test
    fun verifiedBtcSellLoss_isAccepted() {
        val result = LiveScreenAnalysisResult(
            screenEventType = ScreenEventType.CLOSED_RESULT,
            isRelevantTradingScreen = true,
            assetTypeDetected = AssetType.BTC,
            symbol = "BTCUSD",
            direction = "SELL",
            resultStatus = "LOSS",
            entryPrice = 98000.0,
            targetPrice = 96000.0,
            entryDateText = "2026-12-21",
            entryTimeText = "02:00 PM",
            exitDateText = "2026-12-21",
            exitTimeText = "02:45 PM",
            riskRewardText = "1:2",
            isClosedEvidenceConfirmed = true,
            closedEvidenceReason = "Closed SL hit row visible",
            confidence = 0.91,
            modelUsed = "gemini-4-hydrogen",
        )

        val decision = AutoBacktestValidator.evaluate(
            result = result,
            selectedAsset = AssetType.BTC,
            strategyId = "s1",
            strategyName = "BTC 1:2 Strategy",
            existingFingerprints = emptySet(),
            screenshotPath = null,
        )

        assertTrue(decision is TradeValidationDecision.VerifiedReadyToSave)
        val trade = (decision as TradeValidationDecision.VerifiedReadyToSave).trade
        assertEquals("SELL", trade.direction)
        assertEquals("LOSS", trade.status)
        assertEquals(-1.0, trade.rMultiple, 0.001)
        assertEquals("1:2", trade.riskRewardDisplay)
    }

    @Test
    fun openOrUnfinishedTrade_isNeverSaved() {
        val openResult = LiveScreenAnalysisResult(
            screenEventType = ScreenEventType.OPEN_POSITION,
            isRelevantTradingScreen = true,
            assetTypeDetected = AssetType.BTC,
            symbol = "BTCUSDT",
            direction = "BUY",
            resultStatus = "OPEN",
            entryPrice = 95000.0,
            targetPrice = 97000.0,
            isClosedEvidenceConfirmed = false,
            confidence = 0.95,
        )

        val decision = AutoBacktestValidator.evaluate(
            result = openResult,
            selectedAsset = AssetType.BTC,
            strategyId = "s1",
            strategyName = "BTC 1:2 Strategy",
            existingFingerprints = emptySet(),
            screenshotPath = null,
        )

        assertEquals(TradeValidationDecision.IgnoreOpenTrade, decision)
    }

    @Test
    fun candleOnlyGuessWithoutClosedEvidence_routesToPendingReview() {
        val result = LiveScreenAnalysisResult(
            screenEventType = ScreenEventType.CLOSED_RESULT,
            isRelevantTradingScreen = true,
            assetTypeDetected = AssetType.BTC,
            symbol = "BTCUSDT",
            direction = "BUY",
            resultStatus = "WIN",
            entryPrice = 95000.0,
            targetPrice = 97000.0,
            entryDateText = "2026-12-21",
            entryTimeText = "10:00 AM",
            exitTimeText = "10:40 AM",
            isClosedEvidenceConfirmed = false, // no explicit proof!
            confidence = 0.85,
        )

        val decision = AutoBacktestValidator.evaluate(
            result = result,
            selectedAsset = AssetType.BTC,
            strategyId = "s1",
            strategyName = "BTC 1:2 Strategy",
            existingFingerprints = emptySet(),
            screenshotPath = null,
        )

        assertTrue(decision is TradeValidationDecision.NeedsPendingReview)
        val pending = (decision as TradeValidationDecision.NeedsPendingReview).pending
        assertTrue(pending.conflictNotes.any { it.contains("not clearly confirmed", ignoreCase = true) })
    }

    @Test
    fun conflictingTargetDirection_routesToPendingReview() {
        val result = LiveScreenAnalysisResult(
            screenEventType = ScreenEventType.CLOSED_RESULT,
            isRelevantTradingScreen = true,
            assetTypeDetected = AssetType.BTC,
            symbol = "BTCUSDT",
            direction = "BUY",
            resultStatus = "WIN",
            entryPrice = 96000.0,
            targetPrice = 94000.0, // invalid for BUY!
            entryDateText = "2026-12-21",
            entryTimeText = "10:00 AM",
            exitTimeText = "11:00 AM",
            isClosedEvidenceConfirmed = true,
            confidence = 0.90,
        )

        val decision = AutoBacktestValidator.evaluate(
            result = result,
            selectedAsset = AssetType.BTC,
            strategyId = "s1",
            strategyName = "BTC 1:2 Strategy",
            existingFingerprints = emptySet(),
            screenshotPath = null,
        )

        assertTrue(decision is TradeValidationDecision.NeedsPendingReview)
        val pending = (decision as TradeValidationDecision.NeedsPendingReview).pending
        assertTrue(pending.conflictNotes.any { it.contains("must be above", ignoreCase = true) })
    }

    @Test
    fun idempotentDuplicateFingerprint_preventsDoubleSave() {
        val result = LiveScreenAnalysisResult(
            screenEventType = ScreenEventType.CLOSED_RESULT,
            isRelevantTradingScreen = true,
            assetTypeDetected = AssetType.GOLD,
            symbol = "XAUUSD",
            direction = "BUY",
            resultStatus = "WIN",
            entryPrice = 2650.50,
            exitPrice = 2662.50,
            entryDateText = "2026-12-21",
            entryTimeText = "01:15 PM",
            exitDateText = "2026-12-21",
            exitTimeText = "02:05 PM",
            actualPnl = 240.0,
            isClosedEvidenceConfirmed = true,
            confidence = 0.93,
            partialExitDetected = false,
            breakEvenDetected = false,
        )

        val first = AutoBacktestValidator.evaluate(
            result = result,
            selectedAsset = AssetType.GOLD,
            strategyId = "g1",
            strategyName = "Trader Casa",
            existingFingerprints = emptySet(),
            screenshotPath = null,
        )
        assertTrue(first is TradeValidationDecision.VerifiedReadyToSave)
        val fp = (first as TradeValidationDecision.VerifiedReadyToSave).fingerprint

        val second = AutoBacktestValidator.evaluate(
            result = result,
            selectedAsset = AssetType.GOLD,
            strategyId = "g1",
            strategyName = "Trader Casa",
            existingFingerprints = setOf(fp),
            screenshotPath = null,
        )
        assertTrue(second is TradeValidationDecision.DuplicateSkipped)
    }

    @Test
    fun frameChangeDetector_skipsStaticAndDuplicateFrames() {
        val detector = FrameChangeDetector(diffThresholdPercent = 3.0, minCooldownMillis = 3_000L)
        val base = IntArray(256) { 100 }
        val slightNoise = IntArray(256) { 102 }
        val changed = IntArray(256) { if (it % 2 == 0) 210 else 40 }

        val d1 = detector.evaluateFrame(base, 1_000L)
        assertTrue(d1.shouldAnalyze)

        val d2 = detector.evaluateFrame(slightNoise, 2_000L)
        assertFalse(d2.shouldAnalyze)

        val d3 = detector.evaluateFrame(base, 10_000L)
        assertFalse("Exact duplicate frame signature must be skipped", d3.shouldAnalyze)

        val d4 = detector.evaluateFrame(changed, 10_500L)
        assertTrue("Significant visual change after cooldown must analyze", d4.shouldAnalyze)
    }

    @Test
    fun assetIsolation_separatesGoldAndBtcAnalytics() {
        val goldTrade = Trade(
            id = "g1",
            instrument = "XAUUSD",
            assetType = AssetType.GOLD.code,
            status = TradeStatus.WIN.name,
            actualPnl = 300.0,
            entryDateIst = "2026-12-20",
        )
        val btcTrade = Trade(
            id = "b1",
            instrument = "BTCUSDT",
            assetType = AssetType.BTC.code,
            status = TradeStatus.LOSS.name,
            actualPnl = 0.0,
            hasMonetaryPnl = false,
            riskRewardDisplay = "1:2",
            entryDateIst = "2026-12-20",
        )
        val all = listOf(goldTrade, btcTrade)

        val onlyGold = AnalyticsEngine.filterTrades(all, AnalyticsEngine.FilterCriteria(assetFilter = AssetType.GOLD))
        val onlyBtc = AnalyticsEngine.filterTrades(all, AnalyticsEngine.FilterCriteria(assetFilter = AssetType.BTC))
        val combined = AnalyticsEngine.filterTrades(all, AnalyticsEngine.FilterCriteria(assetFilter = AssetType.ALL))

        assertEquals(1, onlyGold.size)
        assertEquals("XAUUSD", onlyGold.first().instrument)
        assertEquals(1, onlyBtc.size)
        assertEquals("BTCUSDT", onlyBtc.first().instrument)
        assertEquals(2, combined.size)
    }

    @Test
    fun migration5To6_isNonDestructiveAndCreatesRequiredSchema() {
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0].toString())
            }
            null
        } as SupportSQLiteDatabase

        GoldEdgeDatabase.MIGRATION_5_6.migrate(dbProxy)

        val joined = executedSql.joinToString("\n")
        assertTrue(joined.contains("ALTER TABLE trades ADD COLUMN assetType TEXT NOT NULL DEFAULT 'GOLD'"))
        assertTrue(joined.contains("ALTER TABLE trades ADD COLUMN targetPrice REAL"))
        assertTrue(joined.contains("ALTER TABLE trades ADD COLUMN riskRewardDisplay TEXT NOT NULL DEFAULT ''"))
        assertTrue(joined.contains("ALTER TABLE trades ADD COLUMN uniqueFingerprint TEXT NOT NULL DEFAULT ''"))
        assertTrue(joined.contains("ALTER TABLE trades ADD COLUMN sourceType TEXT NOT NULL DEFAULT 'MANUAL'"))
        assertTrue(joined.contains("ALTER TABLE strategies ADD COLUMN assetType TEXT NOT NULL DEFAULT 'GOLD'"))
        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `pending_review_trades`"))
        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `auto_backtest_retry_queue`"))
        assertFalse("Migration must NEVER drop tables", joined.contains("DROP TABLE", ignoreCase = true))
        assertFalse("Migration must NEVER delete rows", joined.contains("DELETE FROM", ignoreCase = true))
    }

    @Test
    fun jsonBackupRestore_preservesV6BtcFieldsAndStrategies() {
        val strategies = listOf(
            Strategy(id = "s1", name = "BTC 1:2 Strategy", assetType = AssetType.BTC.code, defaultPlannedRR = 2.0),
            Strategy(id = "s2", name = "Trader Casa", assetType = AssetType.GOLD.code, defaultPlannedRR = 2.5),
        )
        val trades = listOf(
            Trade(
                id = "t1",
                tradeCode = "AB-001",
                instrument = "BTCUSDT",
                strategyName = "BTC 1:2 Strategy",
                direction = "BUY",
                status = "WIN",
                entryEpochMillis = 1766200000000L,
                exitEpochMillis = 1766203600000L,
                entryPrice = 95000.0,
                targetPrice = 97000.0,
                riskRewardDisplay = "1:2",
                uniqueFingerprint = "fp_btc_unique_001",
                sourceType = "AUTO_BACKTEST",
                assetType = AssetType.BTC.code,
                hasMonetaryPnl = false,
            ),
        )
        val json = CsvBackupManager.exportFullBackupJson(trades, strategies, UserSettings())
        assertTrue(json.contains("\"schemaVersion\": 3"))
        assertTrue(json.contains("\"assetType\": \"BTC\""))
        assertTrue(json.contains("\"uniqueFingerprint\": \"fp_btc_unique_001\""))

        val preview = CsvBackupManager.parseBackupJsonForPreview(json, existingTrades = emptyList())
        assertEquals(null, preview.error)
        assertEquals(1, preview.trades.size)
        assertEquals(AssetType.BTC.code, preview.trades.first().assetType)
        assertEquals(97000.0, preview.trades.first().targetPrice ?: 0.0, 0.001)
        assertEquals("1:2", preview.trades.first().riskRewardDisplay)
        assertEquals("fp_btc_unique_001", preview.trades.first().uniqueFingerprint)
        assertEquals("AUTO_BACKTEST", preview.trades.first().sourceType)
        assertEquals(2, preview.strategies.size)
        assertEquals(AssetType.BTC.code, preview.strategies.first().assetType)
    }
}
