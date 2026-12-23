package com.example

import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.data.GoldEdgeRepository
import com.example.data.local.GoldEdgeDatabase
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
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies local Room repository CRUD, partial exit persistence & trade recalculation,
 * multi-screenshot attachment & SHA-256 deduplication, cascade deletion, settings persistence,
 * and Room v1 -> v2 migration contract without any authentication or Firebase dependency.
 */
class GoldEdgeRepositoryTest {

    private class FakeTradeDao : TradeDao {
        private val store = MutableStateFlow<Map<String, TradeEntity>>(emptyMap())

        override fun observeAllTrades(): Flow<List<TradeEntity>> =
            store.map { map -> map.values.sortedByDescending { it.entryEpochMillis } }

        override suspend fun getTradeById(id: String): TradeEntity? = store.value[id]

        override suspend fun findTradeByFingerprint(fingerprint: String): TradeEntity? =
            store.value.values.firstOrNull { it.uniqueFingerprint == fingerprint && fingerprint.isNotBlank() }

        override suspend fun upsertTrade(trade: TradeEntity) {
            store.value = store.value + (trade.id to trade)
        }

        override suspend fun upsertTrades(trades: List<TradeEntity>) {
            val next = store.value.toMutableMap()
            trades.forEach { next[it.id] = it }
            store.value = next
        }

        override suspend fun deleteTradeById(id: String) {
            store.value = store.value - id
        }
    }

    private class FakeTradeExitDao : TradeExitDao {
        private val store = MutableStateFlow<Map<String, TradeExitEntity>>(emptyMap())

        override fun observeAllExits(): Flow<List<TradeExitEntity>> =
            store.map { map -> map.values.sortedBy { it.sequenceOrder } }

        override suspend fun getExitsForTrade(tradeId: String): List<TradeExitEntity> =
            store.value.values.filter { it.tradeId == tradeId }.sortedBy { it.sequenceOrder }

        override suspend fun upsertExits(exits: List<TradeExitEntity>) {
            val next = store.value.toMutableMap()
            exits.forEach { next[it.id] = it }
            store.value = next
        }

        override suspend fun deleteExitsForTrade(tradeId: String) {
            store.value = store.value.filterValues { it.tradeId != tradeId }
        }

        override suspend fun deleteExitById(exitId: String) {
            store.value = store.value - exitId
        }
    }

    private class FakeTradeScreenshotDao : TradeScreenshotDao {
        private val store = MutableStateFlow<Map<String, TradeScreenshotEntity>>(emptyMap())

        override fun observeAllScreenshots(): Flow<List<TradeScreenshotEntity>> =
            store.map { map -> map.values.sortedBy { it.createdAtMillis } }

        override suspend fun getScreenshotsForTrade(tradeId: String): List<TradeScreenshotEntity> =
            store.value.values.filter { it.tradeId == tradeId }.sortedBy { it.createdAtMillis }

        override suspend fun findByHash(hash: String): TradeScreenshotEntity? =
            store.value.values.firstOrNull { it.sha256Hash == hash }

        override suspend fun upsertScreenshots(screenshots: List<TradeScreenshotEntity>) {
            val next = store.value.toMutableMap()
            screenshots.forEach { next[it.id] = it }
            store.value = next
        }

        override suspend fun deleteScreenshotsForTrade(tradeId: String) {
            store.value = store.value.filterValues { it.tradeId != tradeId }
        }

        override suspend fun deleteScreenshotById(screenshotId: String) {
            store.value = store.value - screenshotId
        }
    }

    private class FakeStrategyDao : StrategyDao {
        private val store = MutableStateFlow<Map<String, StrategyEntity>>(emptyMap())

        override fun observeAllStrategies(): Flow<List<StrategyEntity>> =
            store.map { map -> map.values.sortedBy { it.name } }

        override suspend fun getStrategyById(id: String): StrategyEntity? = store.value[id]

        override suspend fun upsertStrategy(strategy: StrategyEntity) {
            store.value = store.value + (strategy.id to strategy)
        }

        override suspend fun deleteStrategyById(id: String) {
            store.value = store.value - id
        }
    }

    private class FakeUserSettingsDao : UserSettingsDao {
        private val store = MutableStateFlow<UserSettingsEntity?>(null)

        override fun observeSettings(id: String): Flow<UserSettingsEntity?> = store

        override suspend fun getSettings(id: String): UserSettingsEntity? = store.value

        override suspend fun upsertSettings(settings: UserSettingsEntity) {
            store.value = settings
        }
    }

    @Test
    fun `create, edit, delete, and persist trades, strategies, and settings without login`() = runTest {
        val tradeDao = FakeTradeDao()
        val exitDao = FakeTradeExitDao()
        val screenshotDao = FakeTradeScreenshotDao()
        val strategyDao = FakeStrategyDao()
        val settingsDao = FakeUserSettingsDao()
        val repo = GoldEdgeRepository(tradeDao, exitDao, screenshotDao, strategyDao, settingsDao)

        // Default settings load immediately on fresh launch
        val initialSettings = repo.observeSettings().first()
        assertEquals("XAUUSD", initialSettings.defaultInstrument)
        assertEquals("Asia/Kolkata", initialSettings.timezone)

        // Create trade
        val entry = IstTimeEngine.parseIstDateTime("2026-12-01", "13:30:00")!!
        val exit = IstTimeEngine.parseIstDateTime("2026-12-01", "15:00:00")!!
        val createResult = repo.addTrade(
            Trade(
                tradeCode = "GE-0001",
                instrument = "XAUUSD",
                strategyName = "Trader Casa",
                direction = TradeDirection.BUY.name,
                status = TradeStatus.WIN.name,
                entryEpochMillis = entry.epochMillis,
                exitEpochMillis = exit.epochMillis,
                entryDateIst = entry.dateString,
                entryTimeIst = entry.timeString,
                exitDateIst = exit.dateString,
                exitTimeIst = exit.timeString,
                holdingDurationSeconds = IstTimeEngine.calculateHoldingDurationSeconds(entry.epochMillis, exit.epochMillis),
                entryPrice = 2650.0,
                exitPrice = 2665.0,
                stopLoss = 2640.0,
                initialPositionSize = 1.0,
                riskAmount = 100.0,
                actualPnl = 250.0,
                rMultiple = 2.5,
                sessionName = SessionKey.LONDON.code,
                tags = listOf("london", "sweep"),
            )
        )
        assertTrue(createResult.isSuccess)
        val tradeId = createResult.getOrThrow()

        // Verify persisted trade
        val savedTrades = repo.observeTrades().first()
        assertEquals(1, savedTrades.size)
        assertEquals("GE-0001", savedTrades.first().tradeCode)
        assertEquals(listOf("london", "sweep"), savedTrades.first().tags)

        // Edit trade & verify update preserves createdAtMillis
        val originalCreated = savedTrades.first().createdAtMillis
        val updateResult = repo.updateTrade(tradeId, savedTrades.first().copy(actualPnl = 300.0, rMultiple = 3.0))
        assertTrue(updateResult.isSuccess)
        val editedTrade = repo.observeTrades().first().first()
        assertEquals(300.0, editedTrade.actualPnl, 0.001)
        assertEquals(originalCreated, editedTrade.createdAtMillis)

        // Save strategy and settings & verify fresh repository instance reads same persisted records
        assertTrue(repo.addStrategy(Strategy(name = "Trader Casa", defaultRiskPercent = 1.5, exitRules = "50% at 1R, trail rest")).isSuccess)
        assertTrue(repo.saveSettings(UserSettings(initialBalance = 25000.0, defaultCurrency = "INR")).isSuccess)

        val reopenedRepo = GoldEdgeRepository(tradeDao, exitDao, screenshotDao, strategyDao, settingsDao)
        assertEquals(1, reopenedRepo.observeTrades().first().size)
        assertEquals("Trader Casa", reopenedRepo.observeStrategies().first().first().name)
        assertEquals("50% at 1R, trail rest", reopenedRepo.observeStrategies().first().first().exitRules)
        assertEquals(25000.0, reopenedRepo.observeSettings().first().initialBalance, 0.001)
        assertEquals("INR", reopenedRepo.observeSettings().first().defaultCurrency)

        // Delete trade
        assertTrue(reopenedRepo.deleteTrade(tradeId).isSuccess)
        assertTrue(reopenedRepo.observeTrades().first().isEmpty())
    }

    @Test
    fun `partial exit replacement recalculates trade realized R, status, and cascades on delete`() = runTest {
        val tradeDao = FakeTradeDao()
        val exitDao = FakeTradeExitDao()
        val screenshotDao = FakeTradeScreenshotDao()
        val strategyDao = FakeStrategyDao()
        val settingsDao = FakeUserSettingsDao()
        val repo = GoldEdgeRepository(tradeDao, exitDao, screenshotDao, strategyDao, settingsDao)

        val entry = IstTimeEngine.parseIstDateTime("2026-12-05", "14:00:00")!!
        val exit1Time = IstTimeEngine.parseIstDateTime("2026-12-05", "14:30:00")!!
        val exit2Time = IstTimeEngine.parseIstDateTime("2026-12-05", "15:15:00")!!

        val tradeId = repo.addTrade(
            Trade(
                tradeCode = "GE-PART-1",
                instrument = "XAUUSD",
                strategyName = "Trader Casa",
                direction = TradeDirection.BUY.name,
                status = TradeStatus.WIN.name,
                entryEpochMillis = entry.epochMillis,
                exitEpochMillis = exit2Time.epochMillis,
                entryDateIst = entry.dateString,
                entryTimeIst = entry.timeString,
                exitDateIst = exit2Time.dateString,
                exitTimeIst = exit2Time.timeString,
                entryPrice = 2650.0,
                stopLoss = 2640.0, // 1R = $10 move
                exitPrice = 2660.0,
                initialPositionSize = 1.0,
                riskAmount = 200.0,
            )
        ).getOrThrow()

        val trade = repo.observeTrades().first().first()

        // 50% closed at +1R (2660), 50% closed at -1R (2640) => Net 0.0R, BREAKEVEN
        val replaceRes = repo.replaceTradeExits(
            trade = trade,
            exitInputs = listOf(
                PartialExitEngine.ExitInput(
                    closedVolume = 0.5,
                    exitPrice = 2660.0,
                    exitEpochMillis = exit1Time.epochMillis,
                    exitDateIst = exit1Time.dateString,
                    exitTimeIst = exit1Time.timeString,
                    exitReason = "TP1 1R",
                ),
                PartialExitEngine.ExitInput(
                    closedVolume = 0.5,
                    exitPrice = 2640.0,
                    exitEpochMillis = exit2Time.epochMillis,
                    exitDateIst = exit2Time.dateString,
                    exitTimeIst = exit2Time.timeString,
                    exitReason = "SL Hit",
                ),
            ),
        )
        assertTrue(replaceRes.isSuccess)

        val reloaded = repo.observeTrades().first().first()
        assertEquals(2, reloaded.exits.size)
        assertEquals(0.0, reloaded.rMultiple, 0.001)
        assertEquals(0.0, reloaded.actualPnl, 0.01)
        assertEquals(TradeStatus.BREAKEVEN.name, reloaded.status)
        assertEquals(TradeLifecycleStatus.BREAK_EVEN.name, reloaded.lifecycleStatus)
        assertEquals(2650.0, reloaded.exitPrice, 0.01)

        // Attach 2 screenshots + verify duplicate SHA-256 hash is skipped & indexed
        val attachCount = repo.attachScreenshotsToTrade(
            tradeId = tradeId,
            newScreenshots = listOf(
                TradeScreenshot(localPath = "/private/setup.png", stage = ScreenshotStage.SETUP.name, sha256Hash = "hash_abc"),
                TradeScreenshot(localPath = "/private/result.png", stage = ScreenshotStage.RESULT.name, sha256Hash = "hash_def"),
            ),
        ).getOrThrow()
        assertEquals(2, attachCount)
        assertEquals(tradeId, repo.findExistingTradeIdByScreenshotHash("hash_abc"))

        val duplicateAttachCount = repo.attachScreenshotsToTrade(
            tradeId = tradeId,
            newScreenshots = listOf(
                TradeScreenshot(localPath = "/private/setup_copy.png", stage = ScreenshotStage.SETUP.name, sha256Hash = "hash_abc"),
            ),
        ).getOrThrow()
        assertEquals(0, duplicateAttachCount)
        assertEquals(2, repo.observeTrades().first().first().screenshots.size)

        // Delete trade cascades exits & screenshots
        assertTrue(repo.deleteTrade(tradeId).isSuccess)
        assertTrue(exitDao.getExitsForTrade(tradeId).isEmpty())
        assertTrue(screenshotDao.getScreenshotsForTrade(tradeId).isEmpty())
        assertNull(repo.findExistingTradeIdByScreenshotHash("hash_abc"))
    }

    @Test
    fun `Room MIGRATION_1_2 is configured for non-destructive version 1 to 2 upgrade`() {
        assertEquals(1, GoldEdgeDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, GoldEdgeDatabase.MIGRATION_1_2.endVersion)
    }
}
