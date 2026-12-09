package com.example.data

import android.content.Context
import com.example.data.local.GoldEdgeDatabase
import com.example.data.local.StrategyDao
import com.example.data.local.StrategyEntity
import com.example.data.local.TradeDao
import com.example.data.local.TradeEntity
import com.example.data.local.UserSettingsDao
import com.example.data.local.UserSettingsEntity
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class GoldEdgeRepository(
    private val tradeDao: TradeDao,
    private val strategyDao: StrategyDao,
    private val userSettingsDao: UserSettingsDao,
) {
    constructor(database: GoldEdgeDatabase) : this(
        tradeDao = database.tradeDao(),
        strategyDao = database.strategyDao(),
        userSettingsDao = database.userSettingsDao(),
    )

    constructor(context: Context) : this(GoldEdgeDatabase.getInstance(context))

    // --- Reactive Room Observations ---

    fun observeTrades(): Flow<List<Trade>> =
        tradeDao.observeAllTrades().map { entities -> entities.map { it.toDomain() } }

    fun observeStrategies(): Flow<List<Strategy>> =
        strategyDao.observeAllStrategies().map { entities -> entities.map { it.toDomain() } }

    fun observeSettings(): Flow<UserSettings> =
        userSettingsDao.observeSettings().map { entity -> entity?.toDomain() ?: UserSettings() }

    // --- Trades CRUD ---

    suspend fun addTrade(trade: Trade): Result<String> = runCatchingRoom {
        val now = System.currentTimeMillis()
        val id = trade.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val createdAt = trade.createdAtMillis.takeIf { it > 0L } ?: now
        tradeDao.upsertTrade(
            TradeEntity.fromDomain(
                trade = trade,
                resolvedId = id,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
        id
    }

    suspend fun updateTrade(tradeId: String, trade: Trade): Result<Unit> = runCatchingRoom {
        val now = System.currentTimeMillis()
        val existing = tradeDao.getTradeById(tradeId)
        val createdAt = existing?.createdAtMillis ?: trade.createdAtMillis.takeIf { it > 0L } ?: now
        tradeDao.upsertTrade(
            TradeEntity.fromDomain(
                trade = trade,
                resolvedId = tradeId,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
    }

    suspend fun deleteTrade(tradeId: String): Result<Unit> = runCatchingRoom {
        tradeDao.deleteTradeById(tradeId)
    }

    suspend fun batchImportTrades(trades: List<Trade>): Result<Int> = runCatchingRoom {
        if (trades.isEmpty()) return@runCatchingRoom 0
        val now = System.currentTimeMillis()
        val entities = trades.mapIndexed { index, trade ->
            val id = trade.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val ts = now + index
            TradeEntity.fromDomain(
                trade = trade,
                resolvedId = id,
                createdAt = trade.createdAtMillis.takeIf { it > 0L } ?: ts,
                updatedAt = ts,
            )
        }
        tradeDao.upsertTrades(entities)
        entities.size
    }

    // --- Strategies CRUD ---

    suspend fun addStrategy(strategy: Strategy): Result<String> = runCatchingRoom {
        val now = System.currentTimeMillis()
        val id = strategy.id.takeIf { it.isNotBlank() && !it.startsWith("implicit_") }
            ?: UUID.randomUUID().toString()
        val createdAt = strategy.createdAtMillis.takeIf { it > 0L } ?: now
        strategyDao.upsertStrategy(
            StrategyEntity.fromDomain(
                strategy = strategy,
                resolvedId = id,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
        id
    }

    suspend fun updateStrategy(strategyId: String, strategy: Strategy): Result<Unit> = runCatchingRoom {
        val now = System.currentTimeMillis()
        val existing = strategyDao.getStrategyById(strategyId)
        val createdAt = existing?.createdAtMillis ?: strategy.createdAtMillis.takeIf { it > 0L } ?: now
        strategyDao.upsertStrategy(
            StrategyEntity.fromDomain(
                strategy = strategy,
                resolvedId = strategyId,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
    }

    suspend fun deleteStrategy(strategyId: String): Result<Unit> = runCatchingRoom {
        strategyDao.deleteStrategyById(strategyId)
    }

    // --- Settings Persistence ---

    suspend fun saveSettings(settings: UserSettings): Result<Unit> = runCatchingRoom {
        val now = System.currentTimeMillis()
        val existing = userSettingsDao.getSettings()
        val createdAt = existing?.createdAtMillis ?: now
        userSettingsDao.upsertSettings(
            UserSettingsEntity.fromDomain(
                settings = settings,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
    }

    private inline fun <T> runCatchingRoom(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
