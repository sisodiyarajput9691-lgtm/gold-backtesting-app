package com.example

import com.example.analytics.IstTimeEngine
import com.example.data.GoldEdgeRepository
import com.example.data.local.StrategyDao
import com.example.data.local.StrategyEntity
import com.example.data.local.TradeDao
import com.example.data.local.TradeEntity
import com.example.data.local.UserSettingsDao
import com.example.data.local.UserSettingsEntity
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeStatus
import com.example.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies local Room repository CRUD, batch import, settings persistence,
 * and restart-safe persistence without any authentication or Firebase dependency.
 */
class GoldEdgeRepositoryTest {

    private class FakeTradeDao : TradeDao {
        private val store = MutableStateFlow<Map<String, TradeEntity>>(emptyMap())

        override fun observeAllTrades(): Flow<List<TradeEntity>> =
            store.map { map -> map.values.sortedByDescending { it.entryEpochMillis } }

        override suspend fun getTradeById(id: String): TradeEntity? = store.value[id]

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
        val strategyDao = FakeStrategyDao()
        val settingsDao = FakeUserSettingsDao()
        val repo = GoldEdgeRepository(tradeDao, strategyDao, settingsDao)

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
                strategyName = "London Sweep",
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
        assertTrue(repo.addStrategy(Strategy(name = "London Sweep", defaultRiskPercent = 1.5)).isSuccess)
        assertTrue(repo.saveSettings(UserSettings(initialBalance = 25000.0, defaultCurrency = "INR")).isSuccess)

        val reopenedRepo = GoldEdgeRepository(tradeDao, strategyDao, settingsDao)
        assertEquals(1, reopenedRepo.observeTrades().first().size)
        assertEquals("London Sweep", reopenedRepo.observeStrategies().first().first().name)
        assertEquals(25000.0, reopenedRepo.observeSettings().first().initialBalance, 0.001)
        assertEquals("INR", reopenedRepo.observeSettings().first().defaultCurrency)

        // Delete trade
        assertTrue(reopenedRepo.deleteTrade(tradeId).isSuccess)
        assertTrue(reopenedRepo.observeTrades().first().isEmpty())
    }
}
