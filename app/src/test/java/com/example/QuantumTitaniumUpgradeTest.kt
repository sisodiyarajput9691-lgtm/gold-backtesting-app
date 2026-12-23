package com.example

import com.example.ai.AiAnalysisPhase
import com.example.ai.AiErrorCategory
import com.example.ai.AiErrorInfo
import com.example.ai.CachedExtractionEntry
import com.example.ai.ChartRegionCropper
import com.example.ai.FieldConfidence
import com.example.ai.GeminiVisionScreenshotAnalyzer
import com.example.ai.ScreenshotAnalysisResult
import com.example.ai.ScreenshotExtractionCacheStore
import com.example.ai.ScreenshotExtractionEngine
import com.example.ai.StructuredScreenshotExtraction
import com.example.analytics.AnalyticsEngine
import com.example.analytics.HeatmapDimension
import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.analytics.TradingIntelligenceEngine
import com.example.data.GoldEdgeRepository
import com.example.data.local.GoldEdgeDatabase
import com.example.data.local.ScreenshotExtractionCacheDao
import com.example.data.local.ScreenshotExtractionCacheEntity
import com.example.data.local.StrategyDao
import com.example.data.local.StrategyEntity
import com.example.data.local.TradeDao
import com.example.data.local.TradeEntity
import com.example.data.local.TradeExitDao
import com.example.data.local.TradeExitEntity
import com.example.data.local.TradeScreenshotDao
import com.example.data.local.TradeScreenshotEntity
import com.example.data.local.UserSettingsDao
import com.example.data.local.UserSettingsEntity
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeClassification
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.ui.components.ChartFocusPreset
import com.example.ui.components.ViewerTransformMath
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
import kotlin.math.abs

/**
 * Comprehensive verification suite for GOLD EDGE — QUANTUM TITANIUM X upgrade:
 * - Room v1->v2->v3->v4 migration chain & SHA-256 extraction cache store integrity
 * - Optimized 1600px RGB_565 decode plan, Pass-2 gating, max-2 region prioritization & parse speed
 * - Persistent cache hit bypass & performance telemetry accounting
 * - Full-Screen Interactive Screenshot Viewer transform & focus-region math
 * - AI Strategy Coach real-data-only 10-pillar bilingual EN/HI engine + insufficient-data honesty
 * - Interactive Performance Heatmap (all 5 views + underlying trade drill-down)
 * - Advanced Equity & Drawdown Analyzer (Trade/Daily/Weekly/Monthly + Monetary vs R Drawdown)
 * - Preservation of PARTIAL_PROFIT_BREAK_EVEN custom strategy rule & IST integrity
 */
class QuantumTitaniumUpgradeTest {

    // ---- In-memory DAOs to verify repository + Room v4 cache integration ----

    private class MemTradeDao : TradeDao {
        private val map = MutableStateFlow<Map<String, TradeEntity>>(emptyMap())
        override fun observeAllTrades(): Flow<List<TradeEntity>> = map.map { it.values.toList() }
        override suspend fun getTradeById(id: String): TradeEntity? = map.value[id]
        override suspend fun findTradeByFingerprint(fingerprint: String): TradeEntity? =
            map.value.values.firstOrNull { it.uniqueFingerprint == fingerprint && fingerprint.isNotBlank() }
        override suspend fun upsertTrade(trade: TradeEntity) { map.value = map.value + (trade.id to trade) }
        override suspend fun upsertTrades(trades: List<TradeEntity>) {
            map.value = map.value + trades.associateBy { it.id }
        }
        override suspend fun deleteTradeById(id: String) { map.value = map.value - id }
    }

    private class MemExitDao : TradeExitDao {
        private val map = MutableStateFlow<Map<String, TradeExitEntity>>(emptyMap())
        override fun observeAllExits(): Flow<List<TradeExitEntity>> = map.map { it.values.toList() }
        override suspend fun getExitsForTrade(tradeId: String): List<TradeExitEntity> =
            map.value.values.filter { it.tradeId == tradeId }
        override suspend fun upsertExits(exits: List<TradeExitEntity>) {
            map.value = map.value + exits.associateBy { it.id }
        }
        override suspend fun deleteExitsForTrade(tradeId: String) {
            map.value = map.value.filterValues { it.tradeId != tradeId }
        }
        override suspend fun deleteExitById(exitId: String) { map.value = map.value - exitId }
    }

    private class MemScreenshotDao : TradeScreenshotDao {
        private val map = MutableStateFlow<Map<String, TradeScreenshotEntity>>(emptyMap())
        override fun observeAllScreenshots(): Flow<List<TradeScreenshotEntity>> = map.map { it.values.toList() }
        override suspend fun getScreenshotsForTrade(tradeId: String): List<TradeScreenshotEntity> =
            map.value.values.filter { it.tradeId == tradeId }
        override suspend fun findByHash(hash: String): TradeScreenshotEntity? =
            map.value.values.firstOrNull { it.sha256Hash == hash }
        override suspend fun upsertScreenshots(screenshots: List<TradeScreenshotEntity>) {
            map.value = map.value + screenshots.associateBy { it.id }
        }
        override suspend fun deleteScreenshotsForTrade(tradeId: String) {
            map.value = map.value.filterValues { it.tradeId != tradeId }
        }
        override suspend fun deleteScreenshotById(screenshotId: String) { map.value = map.value - screenshotId }
    }

    private class MemStrategyDao : StrategyDao {
        private val map = MutableStateFlow<Map<String, StrategyEntity>>(emptyMap())
        override fun observeAllStrategies(): Flow<List<StrategyEntity>> = map.map { it.values.toList() }
        override suspend fun getStrategyById(id: String): StrategyEntity? = map.value[id]
        override suspend fun upsertStrategy(strategy: StrategyEntity) { map.value = map.value + (strategy.id to strategy) }
        override suspend fun deleteStrategyById(id: String) { map.value = map.value - id }
    }

    private class MemSettingsDao : UserSettingsDao {
        private val state = MutableStateFlow<UserSettingsEntity?>(null)
        override fun observeSettings(id: String): Flow<UserSettingsEntity?> = state
        override suspend fun getSettings(id: String): UserSettingsEntity? = state.value
        override suspend fun upsertSettings(settings: UserSettingsEntity) { state.value = settings }
    }

    private class MemCacheDao : ScreenshotExtractionCacheDao {
        private val map = linkedMapOf<String, ScreenshotExtractionCacheEntity>()
        override suspend fun getByKey(cacheKey: String): ScreenshotExtractionCacheEntity? = map[cacheKey]
        override suspend fun upsert(entry: ScreenshotExtractionCacheEntity) { map[entry.cacheKey] = entry }
        override suspend fun deleteByKey(cacheKey: String) { map.remove(cacheKey) }
        override suspend fun clearAll() { map.clear() }
        fun size(): Int = map.size
    }

    private fun buildSampleTrade(
        id: String,
        dateIst: String,
        timeIst: String,
        strategyId: String,
        strategyName: String,
        direction: TradeDirection,
        status: TradeStatus,
        pnl: Double,
        rMultiple: Double,
        session: SessionKey,
        timeframe: String = "M5",
        mistakes: String = "",
        classification: TradeClassification = when (status) {
            TradeStatus.WIN -> TradeClassification.WIN
            TradeStatus.LOSS -> TradeClassification.LOSS
            TradeStatus.BREAKEVEN -> TradeClassification.BREAK_EVEN
        },
        lifecycleStatus: TradeLifecycleStatus = when (status) {
            TradeStatus.WIN, TradeStatus.LOSS -> TradeLifecycleStatus.CLOSED
            TradeStatus.BREAKEVEN -> TradeLifecycleStatus.BREAK_EVEN
        },
        riskAmount: Double = 100.0,
    ): Trade {
        val entry = IstTimeEngine.parseIstDateTime(dateIst, timeIst)!!
        val exitEpoch = entry.epochMillis + 45 * 60_000L
        val exitParts = IstTimeEngine.fromEpochMillis(exitEpoch)
        val exitTime = exitParts.timeString
        return Trade(
            id = id,
            tradeCode = "GE-$id",
            instrument = "XAUUSD",
            strategyId = strategyId,
            strategyName = strategyName,
            direction = direction.name,
            status = status.name,
            lifecycleStatus = lifecycleStatus.name,
            tradeClassification = classification.name,
            entryEpochMillis = entry.epochMillis,
            exitEpochMillis = exitEpoch,
            entryDateIst = entry.dateString,
            entryTimeIst = entry.timeString,
            exitDateIst = entry.dateString,
            exitTimeIst = exitTime,
            holdingDurationSeconds = 2700L,
            entryPrice = 2650.0,
            stopLoss = if (direction == TradeDirection.BUY) 2645.0 else 2655.0,
            takeProfit = if (direction == TradeDirection.BUY) 2665.0 else 2635.0,
            exitPrice = if (direction == TradeDirection.BUY) 2650.0 + rMultiple * 5.0 else 2650.0 - rMultiple * 5.0,
            initialPositionSize = 0.2,
            riskAmount = riskAmount,
            actualPnl = pnl,
            rMultiple = rMultiple,
            sessionName = session.code,
            timeframe = timeframe,
            mistakes = mistakes,
        )
    }

    // ---- 1. Room v1 -> v2 -> v3 -> v4 Migration Chain & Extraction Cache Store ----

    @Test
    fun `Room non-destructive migration chain 1 to 4 and cache store isolate user trades`() = runTest {
        assertEquals(1, GoldEdgeDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, GoldEdgeDatabase.MIGRATION_1_2.endVersion)
        assertEquals(2, GoldEdgeDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, GoldEdgeDatabase.MIGRATION_2_3.endVersion)
        assertEquals(3, GoldEdgeDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, GoldEdgeDatabase.MIGRATION_3_4.endVersion)

        val tradeDao = MemTradeDao()
        val cacheDao = MemCacheDao()
        val repo = GoldEdgeRepository(
            tradeDao = tradeDao,
            tradeExitDao = MemExitDao(),
            tradeScreenshotDao = MemScreenshotDao(),
            strategyDao = MemStrategyDao(),
            userSettingsDao = MemSettingsDao(),
            screenshotExtractionCacheDao = cacheDao,
        )

        val trade = buildSampleTrade(
            id = "T1",
            dateIst = "2026-12-01",
            timeIst = "14:00:00",
            strategyId = "s1",
            strategyName = "Trader Casa",
            direction = TradeDirection.BUY,
            status = TradeStatus.WIN,
            pnl = 200.0,
            rMultiple = 2.0,
            session = SessionKey.LONDON,
        )
        assertTrue(repo.addTrade(trade).isSuccess)

        val cacheStore = repo.asExtractionCacheStore()
        cacheStore.put(
            CachedExtractionEntry(
                cacheKey = "sha256_chart_001::SETUP",
                sha256Hash = "sha256_chart_001",
                stage = ScreenshotStage.SETUP.name,
                rawJsonPayload = """{"symbol":"XAUUSD","direction":"BUY","entry_price":2650.0}""",
                modelUsed = "gemini-4-hydrogen",
                passCount = 1,
                extractedFieldCount = 3,
                cachedAtMillis = 1_700_000_000_000L,
            )
        )

        val fetched = cacheStore.get("sha256_chart_001::SETUP")
        assertNotNull(fetched)
        assertEquals("gemini-4-hydrogen", fetched?.modelUsed)
        assertEquals(1, cacheDao.size())

        // Clearing extraction cache must NEVER delete user trade records
        assertTrue(repo.clearScreenshotExtractionCache().isSuccess)
        assertNull(cacheStore.get("sha256_chart_001::SETUP"))
        assertEquals(1, repo.observeTrades().first().size)
    }

    // ---- 2. Optimized Decode Plan, Pass-2 Gating & Max-2 Prioritization ----

    @Test
    fun `decode plan downsamples 4K screenshots to 1600px and saves over 55 percent pixels`() {
        val plan = ChartRegionCropper.computeDecodePlan(
            srcWidth = 3840,
            srcHeight = 2160,
            maxDimensionPx = ChartRegionCropper.OPTIMAL_PASS1_DIMENSION_PX,
        )
        assertTrue("Expected inSampleSize >= 2 for 3840px width", plan.sampleSize >= 2)
        assertTrue("Target width must be <= 1600", plan.targetWidth <= 1600)
        assertTrue("Target height must be <= 1600", plan.targetHeight <= 1600)
        val originalPixels = 3840L * 2160L
        val optimizedPixels = plan.targetWidth.toLong() * plan.targetHeight.toLong()
        val reductionRatio = 1.0 - (optimizedPixels.toDouble() / originalPixels.toDouble())
        assertTrue("Expected >70% pixel reduction from 4K to 1600px, got $reductionRatio", reductionRatio > 0.70)
    }

    @Test
    fun `needsCropZoomRetry skips Pass 2 when core fields are complete and caps retry regions to 2`() {
        val completePass1 = StructuredScreenshotExtraction(
            symbol = "XAUUSD",
            direction = "BUY",
            entryPrice = 2650.0,
            stopLoss = 2642.0,
            takeProfit = 2674.0,
            tradeDate = "2026-12-08",
            entryTime = "14:15:00",
            timeframe = "M5",
            screenshotType = ScreenshotStage.SETUP,
            confidence = mapOf(
                "symbol" to FieldConfidence.HIGH,
                "direction" to FieldConfidence.HIGH,
                "entry_price" to FieldConfidence.HIGH,
                "stop_loss" to FieldConfidence.HIGH,
                "take_profit" to FieldConfidence.HIGH,
                "trade_date" to FieldConfidence.HIGH,
                "entry_time" to FieldConfidence.HIGH,
            ),
        )
        assertFalse(
            "Complete Pass 1 extraction should skip Pass 2 crop retry to halve Gemini latency",
            ScreenshotExtractionEngine.needsCropZoomRetry(completePass1, ScreenshotStage.SETUP),
        )

        val sparsePass1 = StructuredScreenshotExtraction(
            symbol = null,
            direction = null,
            entryPrice = null,
            stopLoss = null,
            takeProfit = null,
            tradeDate = null,
            entryTime = null,
            timeframe = null,
            screenshotType = ScreenshotStage.SETUP,
        )
        assertTrue(ScreenshotExtractionEngine.needsCropZoomRetry(sparsePass1, ScreenshotStage.SETUP))
        val prioritized = ScreenshotExtractionEngine.prioritizeTargetRegions(sparsePass1, ScreenshotStage.SETUP, maxRegions = 2)
        assertEquals(2, prioritized.size)
        assertEquals(ChartRegionCropper.ChartRegionType.RIGHT_PRICE_SCALE, prioritized[0])
    }

    // ---- 3. Persistent SHA-256 Cache Hit Bypass & Parse Performance ----

    @Test
    fun `GeminiVisionScreenshotAnalyzer serves SHA-256 cached extraction instantaneously with telemetry`() = runTest {
        val inMemoryCache = mutableMapOf<String, CachedExtractionEntry>()
        val cacheStore = object : ScreenshotExtractionCacheStore {
            override suspend fun get(cacheKey: String): CachedExtractionEntry? = inMemoryCache[cacheKey]
            override suspend fun put(entry: CachedExtractionEntry) { inMemoryCache[entry.cacheKey] = entry }
            override suspend fun clear() { inMemoryCache.clear() }
        }

        val cachedJson = """
            {
              "symbol": "XAUUSD",
              "direction": "SELL",
              "entry_price": 2682.5,
              "stop_loss": 2688.5,
              "take_profit": 2664.5,
              "exit_price": 2664.5,
              "trade_date": "2026-12-09",
              "entry_time": "19:30",
              "timeframe": "M5",
              "chart_timezone": "UTC+5:30",
              "screenshot_type": "RESULT",
              "risk_reward_ratio": 3.0,
              "confidence": {
                "symbol": "HIGH",
                "direction": "HIGH",
                "entry_price": "HIGH",
                "stop_loss": "HIGH",
                "take_profit": "HIGH",
                "exit_price": "HIGH"
              }
            }
        """.trimIndent()

        val shot = TradeScreenshot(
            id = "shot1",
            localPath = "/nonexistent/not_needed_on_cache_hit.png",
            stage = ScreenshotStage.RESULT.name,
            sha256Hash = "deadbeef_cached_hash_01",
        )
        val expectedKey = "deadbeef_cached_hash_01_RESULT"
        cacheStore.put(
            CachedExtractionEntry(
                cacheKey = expectedKey,
                sha256Hash = shot.sha256Hash,
                stage = ScreenshotStage.RESULT.name,
                rawJsonPayload = cachedJson,
                modelUsed = "gemini-4-hydrogen",
                passCount = 1,
                extractedFieldCount = 10,
                cachedAtMillis = System.currentTimeMillis(),
            )
        )

        val analyzer = GeminiVisionScreenshotAnalyzer(cacheStore = cacheStore)

        val startNs = System.nanoTime()
        val result = analyzer.analyzeScreenshots(
            screenshots = listOf(shot),
            existingTrades = emptyList(),
            settings = UserSettings(),
            forceRescan = false,
            onProgress = {},
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue("Cache hit must succeed without invoking live Firebase AI", result is ScreenshotAnalysisResult.Success)
        val draft = (result as ScreenshotAnalysisResult.Success).draft
        assertEquals("XAUUSD", draft.symbol)
        assertEquals(TradeDirection.SELL, draft.direction)
        assertEquals(2682.5, draft.entryPrice!!, 0.001)
        assertEquals(2688.5, draft.stopLoss!!, 0.001)
        assertEquals(2664.5, draft.exitPrice!!, 0.001)
        val metrics = draft.performanceMetrics
        assertNotNull("Real performance telemetry must be attached to draft", metrics)
        assertEquals(1, metrics!!.cacheHits)
        assertEquals(0L, metrics.pass2CropAndInferenceMs)
        assertTrue("Cache hit + JSON parse + merge should complete under 500ms, took ${elapsedMs}ms", elapsedMs < 500L)
    }

    // ---- 4. Full-Screen Interactive Screenshot Viewer Transform Math ----

    @Test
    fun `ViewerTransformMath clamps zoom, bounds pan offsets, toggles double tap, and focuses regions`() {
        assertEquals(1f, ViewerTransformMath.clampScale(0.2f), 0.001f)
        assertEquals(5f, ViewerTransformMath.clampScale(9.5f), 0.001f)
        assertEquals(2.5f, ViewerTransformMath.clampScale(2.5f), 0.001f)

        // At 1x scale, pan must be locked to (0, 0)
        val (x1, y1) = ViewerTransformMath.clampOffset(250f, -180f, 1f, 1080f, 1920f)
        assertEquals(0f, x1, 0.001f)
        assertEquals(0f, y1, 0.001f)

        // At 3x scale on 1000x2000 viewport, max pan is (1000, 2000)
        val (x3, y3) = ViewerTransformMath.clampOffset(9999f, -9999f, 3f, 1000f, 2000f)
        assertEquals(1000f, x3, 0.001f)
        assertEquals(-2000f, y3, 0.001f)

        // Double tap toggles 1f -> 2.75f -> 1f
        val zoomed = ViewerTransformMath.toggleDoubleTap(1f)
        assertEquals(ViewerTransformMath.DOUBLE_TAP_ZOOM_SCALE, zoomed.scale, 0.001f)
        val reset = ViewerTransformMath.toggleDoubleTap(zoomed.scale)
        assertEquals(1f, reset.scale, 0.001f)

        // All 5 TradingView focus presets produce valid clamped transforms
        ChartFocusPreset.entries.forEach { preset ->
            val tf = ViewerTransformMath.computeRegionFocusTransform(preset, 1080f, 2400f)
            assertTrue(tf.scale in ViewerTransformMath.MIN_SCALE..ViewerTransformMath.MAX_SCALE)
            if (preset == ChartFocusPreset.FULL) {
                assertEquals(1f, tf.scale, 0.001f)
            } else {
                assertTrue("Preset $preset should zoom in", tf.scale > 1.5f)
            }
        }
    }

    // ---- 5. AI Strategy Coach — Insufficient Data Honesty & Full 10-Pillar Real-Data Verification ----

    @Test
    fun `AI Strategy Coach enforces insufficient data guard and covers all 10 pillars accurately`() {
        val settings = UserSettings(initialBalance = 10_000.0, defaultCurrency = "USD")
        val strategies = listOf(
            Strategy(id = "s1", name = "Trader Casa"),
            Strategy(id = "s2", name = "Asian Sweep"),
        )

        // Empty dataset -> honest notice in EN & HI, zero fabricated stats
        val emptySnapshot = TradingIntelligenceEngine.computeCoachSnapshot(emptyList(), strategies, settings)
        assertFalse(emptySnapshot.hasSufficientData)
        assertEquals(0, emptySnapshot.sampleSize)
        assertNotNull(emptySnapshot.insufficiencyNoticeEn)
        assertNotNull(emptySnapshot.insufficiencyNoticeHi)
        assertEquals(10, emptySnapshot.insights.size)

        // Rich 6-trade dataset covering both strategies, BUY & SELL, sessions, weekdays, mistakes, and PARTIAL_PROFIT_BREAK_EVEN
        val trades = listOf(
            buildSampleTrade("1", "2026-12-01", "14:00:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.WIN, 250.0, 2.5, SessionKey.LONDON, "M5"),
            buildSampleTrade("2", "2026-12-02", "19:30:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.WIN, 300.0, 3.0, SessionKey.NEW_YORK, "M5"),
            buildSampleTrade("3", "2026-12-03", "19:45:00", "s1", "Trader Casa", TradeDirection.SELL, TradeStatus.LOSS, -100.0, -1.0, SessionKey.NEW_YORK, "M15", mistakes = "FOMO entry"),
            buildSampleTrade("4", "2026-12-04", "07:30:00", "s2", "Asian Sweep", TradeDirection.SELL, TradeStatus.LOSS, -100.0, -1.0, SessionKey.ASIA, "M15", mistakes = "FOMO entry, Early exit"),
            buildSampleTrade(
                id = "5",
                dateIst = "2026-12-07",
                timeIst = "14:30:00",
                strategyId = "s1",
                strategyName = "Trader Casa",
                direction = TradeDirection.BUY,
                status = TradeStatus.BREAKEVEN,
                pnl = 50.0,
                rMultiple = 0.5,
                session = SessionKey.LONDON,
                timeframe = "M5",
                classification = TradeClassification.PARTIAL_PROFIT_BREAK_EVEN,
                lifecycleStatus = TradeLifecycleStatus.BREAK_EVEN,
            ),
            buildSampleTrade("6", "2026-12-08", "14:15:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.WIN, 200.0, 2.0, SessionKey.LONDON, "M5"),
        )

        val snap = TradingIntelligenceEngine.computeCoachSnapshot(trades, strategies, settings)
        assertTrue(snap.hasSufficientData)
        assertEquals(6, snap.sampleSize)
        assertEquals(6, snap.resolvedCount)
        assertEquals("01-12-2026", snap.dateRangeStartIst)
        assertEquals("08-12-2026", snap.dateRangeEndIst)
        assertEquals(10, snap.insights.size)

        val byId = snap.insights.associateBy { it.id }
        assertTrue(byId["strategy_comparison"]!!.summaryEn.contains("Trader Casa"))
        assertTrue(byId["best_session"]!!.summaryEn.contains("London"))
        assertTrue(byId["buy_vs_sell"]!!.summaryEn.contains("BUY"))
        assertTrue(byId["timeframe_perf"]!!.summaryEn.contains("M5"))
        assertTrue(byId["repeated_mistakes"]!!.summaryEn.contains("fomo entry", ignoreCase = true))
        assertTrue(byId["partial_be_analysis"]!!.summaryEn.contains("Partial+BE Rule: 1 trade(s)"))
        assertTrue(byId["partial_be_analysis"]!!.summaryEn.contains("+$50.00"))
        // Every insight has non-blank Hindi translation
        snap.insights.forEach { card ->
            assertTrue("Missing Hindi title on ${card.id}", card.titleHi.isNotBlank())
            assertTrue("Missing Hindi summary on ${card.id}", card.summaryHi.isNotBlank())
        }
        assertTrue(snap.groundingJson.contains("\"totalTrades\": 6"))
        assertTrue(snap.groundingJson.contains("\"partialProfitBeTrades\": 1"))
    }

    // ---- 6. Interactive Performance Heatmap — All 5 Dimensions & Underlying Trade Drill-Down ----

    @Test
    fun `Interactive Performance Heatmap computes all 5 views accurately with clickable trade lists`() {
        val settings = UserSettings(initialBalance = 10_000.0)
        val strategies = listOf(Strategy(id = "s1", name = "Trader Casa"))
        val trades = listOf(
            buildSampleTrade("1", "2026-11-10", "14:00:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.WIN, 300.0, 3.0, SessionKey.LONDON),
            buildSampleTrade("2", "2026-12-01", "14:30:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.WIN, 200.0, 2.0, SessionKey.LONDON),
            buildSampleTrade("3", "2026-12-02", "19:30:00", "s1", "Trader Casa", TradeDirection.SELL, TradeStatus.LOSS, -100.0, -1.0, SessionKey.NEW_YORK),
        )

        val weekdayCells = TradingIntelligenceEngine.computeHeatmap(trades, settings, HeatmapDimension.WEEKDAY)
        assertEquals(7, weekdayCells.size)
        val tuesday = weekdayCells.first { it.title == "Tuesday" }
        assertEquals(2, tuesday.tradeCount)
        assertEquals(500.0, tuesday.netPnl, 0.01)
        assertTrue(tuesday.intensity > 0f)
        assertEquals(setOf("1", "2"), tuesday.trades.map { it.id }.toSet())

        val sessionCells = TradingIntelligenceEngine.computeHeatmap(trades, settings, HeatmapDimension.SESSION)
        val london = sessionCells.first { it.key == SessionKey.LONDON.code }
        val ny = sessionCells.first { it.key == SessionKey.NEW_YORK.code }
        assertEquals(500.0, london.netPnl, 0.01)
        assertTrue(london.intensity > 0f)
        assertEquals(-100.0, ny.netPnl, 0.01)
        assertTrue(ny.intensity < 0f)

        val stratCells = TradingIntelligenceEngine.computeHeatmap(trades, settings, HeatmapDimension.STRATEGY)
        assertEquals(1, stratCells.size)
        assertEquals(3, stratCells.first().tradeCount)
        assertEquals(400.0, stratCells.first().netPnl, 0.01)

        val dirCells = TradingIntelligenceEngine.computeHeatmap(trades, settings, HeatmapDimension.DIRECTION)
        assertEquals(2, dirCells.size)
        assertEquals(500.0, dirCells.first { it.key == "BUY" }.netPnl, 0.01)
        assertEquals(-100.0, dirCells.first { it.key == "SELL" }.netPnl, 0.01)

        val monthlyCells = TradingIntelligenceEngine.computeHeatmap(trades, settings, HeatmapDimension.MONTHLY)
        assertEquals(2, monthlyCells.size)
        assertEquals("month_2026-11", monthlyCells[0].key)
        assertEquals("month_2026-12", monthlyCells[1].key)
        assertEquals(100.0, monthlyCells[1].netPnl, 0.01)
    }

    // ---- 7. Advanced Equity & Drawdown Analyzer — Multi-Granularity & Separate Monetary vs R Drawdown ----

    @Test
    fun `Drawdown Analyzer computes Trade Daily Weekly Monthly curves and separates Monetary vs R Drawdown`() {
        val settings = UserSettings(initialBalance = 10_000.0)
        // Peak at Trade 1 (+400 / +4R), then 2 losses across 7 days (-150 / -1.5R, -100 / -1.0R => DD $250 / 2.5R), then recovery (+350 / +3.5R)
        val trades = listOf(
            buildSampleTrade("1", "2026-11-02", "14:00:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.WIN, 400.0, 4.0, SessionKey.LONDON),
            buildSampleTrade("2", "2026-11-05", "14:00:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.LOSS, -150.0, -1.5, SessionKey.LONDON),
            buildSampleTrade("3", "2026-11-09", "14:00:00", "s1", "Trader Casa", TradeDirection.SELL, TradeStatus.LOSS, -100.0, -1.0, SessionKey.NEW_YORK),
            buildSampleTrade("4", "2026-12-03", "14:00:00", "s1", "Trader Casa", TradeDirection.BUY, TradeStatus.WIN, 350.0, 3.5, SessionKey.LONDON),
        )

        val report = AnalyticsEngine.computeFullAnalytics(trades, settings).drawdownAnalysis
        // Monetary Drawdown metrics
        assertEquals(10_500.0, report.highestEquityPeakDollar, 0.01)
        assertEquals(250.0, report.maxDrawdownDollar, 0.01)
        assertEquals(0.0, report.currentDrawdownDollar, 0.01)
        assertTrue(abs(report.maxDrawdownPercent - (250.0 / 10_400.0 * 100.0)) < 0.05)

        // R-Multiple Drawdown metrics (strictly separated)
        assertEquals(5.0, report.highestPeakR, 0.001)
        assertEquals(2.5, report.maxDrawdownR, 0.001)
        assertEquals(0.0, report.currentDrawdownR, 0.001)

        // Duration & recovery tracking
        assertEquals(2, report.longestDrawdownPeriodTrades)
        assertTrue("Expected drawdown duration >= 7 days, got ${report.drawdownDurationDays}", report.drawdownDurationDays >= 7)
        assertTrue("Expected recovery duration > 0 days, got ${report.recoveryDurationDays}", (report.recoveryDurationDays ?: 0) > 0)
        assertEquals(100.0, report.recoveryFromPreviousPeakPercent, 0.01)

        // All 4 granularities populated accurately (each curve includes index-0 initial balance anchor)
        assertEquals(5, report.tradeByTradePoints.size)
        assertEquals(5, report.dailyPoints.size)
        assertTrue("Expected >= 3 ISO weeks across Nov 2 -> Dec 3", report.weeklyPoints.size >= 3)
        assertTrue("Expected >= 2 monthly points across Nov & Dec", report.monthlyPoints.size >= 2)
    }

    // ---- 8. Custom PARTIAL_PROFIT_BREAK_EVEN & Open-SL-Moved-to-BE Rules Preserved ----

    @Test
    fun `Partial profit plus BE SL exit preserves realized profit while open SL-at-BE stays OPEN`() {
        val closedPartialBe = PartialExitEngine.evaluateExits(
            tradeId = "be-trade-1",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0, // 1R = $10
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2660.0, exitReason = "TP1 1R"),
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2650.0, exitReason = "SL at BE", isBreakEvenExit = true),
            ),
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
        )
        assertEquals(TradeLifecycleStatus.BREAK_EVEN, closedPartialBe.lifecycleStatus)
        assertEquals(TradeClassification.PARTIAL_PROFIT_BREAK_EVEN, closedPartialBe.classification)
        assertEquals(TradeStatus.BREAKEVEN, closedPartialBe.finalOutcome)
        assertEquals(0.5, closedPartialBe.totalRealizedR, 0.001)
        assertEquals(50.0, closedPartialBe.totalRealizedPnl, 0.01)

        // Open trade where SL was moved to BE (50% still open!) must remain PARTIALLY_CLOSED / OPEN — never BREAK_EVEN
        val openMovedToBe = PartialExitEngine.evaluateExits(
            tradeId = "open-be-trade-2",
            direction = TradeDirection.BUY,
            entryPrice = 2650.0,
            stopLoss = 2640.0,
            initialPositionSize = 1.0,
            initialRiskAmount = 100.0,
            exits = listOf(
                PartialExitEngine.ExitInput(closedVolume = 0.5, exitPrice = 2660.0, exitReason = "TP1 1R"),
            ),
            stopLossMovedToBe = true,
            breakEvenSlPrice = 2650.0,
            isKnownOpenTrade = true,
        )
        assertEquals(TradeLifecycleStatus.PARTIALLY_CLOSED, openMovedToBe.lifecycleStatus)
        assertEquals(TradeClassification.OPEN, openMovedToBe.classification)
    }

    // ---- 9. Analyzer Error Handling & In-Flight Deduplication Cleanup ----

    @Test
    fun `GeminiVisionScreenshotAnalyzer fails cleanly on missing file and releases in-flight lock for retries`() = runTest {
        val analyzer = GeminiVisionScreenshotAnalyzer(cacheStore = null)
        val missingShot = TradeScreenshot(
            id = "missing_1",
            localPath = "/does/not/exist/chart_missing.png",
            stage = ScreenshotStage.SETUP.name,
            sha256Hash = "missing_hash_999",
        )

        val first = analyzer.analyzeScreenshots(
            screenshots = listOf(missingShot),
            existingTrades = emptyList(),
            settings = UserSettings(),
            forceRescan = true,
        )
        assertTrue(first is ScreenshotAnalysisResult.Failure)
        assertEquals(AiErrorCategory.INVALID_IMAGE, (first as ScreenshotAnalysisResult.Failure).error.category)

        // Second retry must not hang on a leaked in-flight deduplication deferred
        val second = analyzer.analyzeScreenshots(
            screenshots = listOf(missingShot),
            existingTrades = emptyList(),
            settings = UserSettings(),
            forceRescan = true,
        )
        assertTrue(second is ScreenshotAnalysisResult.Failure)
        assertEquals(AiErrorCategory.INVALID_IMAGE, (second as ScreenshotAnalysisResult.Failure).error.category)
    }
}
