package com.example.data

import android.content.Context
import androidx.room.withTransaction
import com.example.ai.CachedExtractionEntry
import com.example.ai.ScreenshotExtractionCacheStore
import com.example.analytics.PartialExitEngine
import com.example.data.local.AutoBacktestRetryDao
import com.example.data.local.AutoBacktestRetryEntity
import com.example.data.local.CsvImportHistoryDao
import com.example.data.local.CsvImportHistoryEntity
import com.example.data.local.ExtractionRecordDao
import com.example.data.local.ExtractionRecordEntity
import com.example.data.local.GoldEdgeDatabase
import com.example.data.local.PendingReviewTradeDao
import com.example.data.local.PendingReviewTradeEntity
import com.example.data.local.ScreenshotExtractionCacheDao
import com.example.data.local.ScreenshotExtractionCacheEntity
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
import com.example.model.AutoBacktestRetryEvent
import com.example.model.CsvImportHistory
import com.example.model.ExtractionRecord
import com.example.model.PendingReviewTrade
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeExit
import com.example.model.TradeNoteItem
import com.example.model.TradeScreenshot
import com.example.model.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID

class GoldEdgeRepository(
    private val tradeDao: TradeDao,
    private val tradeExitDao: TradeExitDao,
    private val tradeScreenshotDao: TradeScreenshotDao,
    private val strategyDao: StrategyDao,
    private val userSettingsDao: UserSettingsDao,
    private val extractionRecordDao: ExtractionRecordDao? = null,
    private val tradeNoteDao: TradeNoteDao? = null,
    private val screenshotExtractionCacheDao: ScreenshotExtractionCacheDao? = null,
    private val csvImportHistoryDao: CsvImportHistoryDao? = null,
    private val pendingReviewTradeDao: PendingReviewTradeDao? = null,
    private val autoBacktestRetryDao: AutoBacktestRetryDao? = null,
    private val database: GoldEdgeDatabase? = null,
) {
    constructor(database: GoldEdgeDatabase) : this(
        tradeDao = database.tradeDao(),
        tradeExitDao = database.tradeExitDao(),
        tradeScreenshotDao = database.tradeScreenshotDao(),
        strategyDao = database.strategyDao(),
        userSettingsDao = database.userSettingsDao(),
        extractionRecordDao = database.extractionRecordDao(),
        tradeNoteDao = database.tradeNoteDao(),
        screenshotExtractionCacheDao = database.screenshotExtractionCacheDao(),
        csvImportHistoryDao = database.csvImportHistoryDao(),
        pendingReviewTradeDao = database.pendingReviewTradeDao(),
        autoBacktestRetryDao = database.autoBacktestRetryDao(),
        database = database,
    )

    constructor(context: Context) : this(GoldEdgeDatabase.getInstance(context))

    /**
     * Exposes Room v4 verified SHA-256 Gemini screenshot extraction cache to the Vision analyzer.
     */
    fun asExtractionCacheStore(): ScreenshotExtractionCacheStore = object : ScreenshotExtractionCacheStore {
        override suspend fun get(cacheKey: String): CachedExtractionEntry? {
            val entity = screenshotExtractionCacheDao?.getByKey(cacheKey) ?: return null
            return CachedExtractionEntry(
                cacheKey = entity.cacheKey,
                sha256Hash = entity.sha256Hash,
                stage = entity.stage,
                modelUsed = entity.modelUsed,
                passCount = entity.passCount,
                rawJsonPayload = entity.rawJsonPayload,
                extractedFieldCount = 0,
                cachedAtMillis = entity.createdAtMillis,
            )
        }

        override suspend fun put(entry: CachedExtractionEntry) {
            screenshotExtractionCacheDao?.upsert(
                ScreenshotExtractionCacheEntity(
                    cacheKey = entry.cacheKey,
                    sha256Hash = entry.sha256Hash,
                    stage = entry.stage,
                    modelUsed = entry.modelUsed,
                    passCount = entry.passCount,
                    rawJsonPayload = entry.rawJsonPayload,
                    createdAtMillis = entry.cachedAtMillis,
                )
            )
        }

        override suspend fun clear() {
            screenshotExtractionCacheDao?.clearAll()
        }
    }

    suspend fun clearScreenshotExtractionCache(): Result<Unit> = runCatchingRoom {
        screenshotExtractionCacheDao?.clearAll()
    }

    // --- Reactive Room Observations ---

    fun observeTrades(): Flow<List<Trade>> = combine(
        tradeDao.observeAllTrades(),
        tradeExitDao.observeAllExits(),
        tradeScreenshotDao.observeAllScreenshots(),
        extractionRecordDao?.observeAllExtractionRecords() ?: flowOf(emptyList()),
        tradeNoteDao?.observeAllTradeNotes() ?: flowOf(emptyList()),
    ) { tradeEntities, exitEntities, screenshotEntities, extractionEntities, noteEntities ->
        val exitsByTrade = exitEntities.groupBy { it.tradeId }
        val shotsByTrade = screenshotEntities.groupBy { it.tradeId }
        val recordsByTrade = extractionEntities.groupBy { it.tradeId }
        val notesByTrade = noteEntities.groupBy { it.tradeId }
        tradeEntities.map { entity ->
            entity.toDomain(
                exits = exitsByTrade[entity.id].orEmpty().map { it.toDomain() },
                screenshots = shotsByTrade[entity.id].orEmpty().map { it.toDomain() },
                extractionRecords = recordsByTrade[entity.id].orEmpty().map { it.toDomain() },
                tradeNoteItems = notesByTrade[entity.id].orEmpty().map { it.toDomain() },
            )
        }
    }

    fun observeStrategies(): Flow<List<Strategy>> =
        strategyDao.observeAllStrategies().map { entities -> entities.map { it.toDomain() } }

    fun observeSettings(): Flow<UserSettings> =
        userSettingsDao.observeSettings().map { entity -> entity?.toDomain() ?: UserSettings() }

    fun observeImportHistory(): Flow<List<CsvImportHistory>> =
        csvImportHistoryDao?.observeAllHistory()?.map { entities -> entities.map { it.toDomain() } }
            ?: flowOf(emptyList())

    fun observePendingReviews(): Flow<List<PendingReviewTrade>> =
        pendingReviewTradeDao?.observePendingReviews()?.map { entities -> entities.map { it.toDomain() } }
            ?: flowOf(emptyList())

    fun observeRetryQueue(): Flow<List<AutoBacktestRetryEvent>> =
        autoBacktestRetryDao?.observeAll()?.map { entities -> entities.map { it.toDomain() } }
            ?: flowOf(emptyList())

    // --- Idempotent Auto Backtest & Pending Review Operations ---

    suspend fun findTradeByFingerprint(fingerprint: String): Trade? {
        if (fingerprint.isBlank()) return null
        return tradeDao.findTradeByFingerprint(fingerprint)?.toDomain()
    }

    /**
     * Atomically checks for an existing trade matching uniqueFingerprint before saving.
     * Returns Result.success(savedId) if inserted, or Result.success(null) if skipped as duplicate.
     */
    suspend fun saveValidatedAutoTrade(trade: Trade): Result<String?> = runCatchingRoomSuspend {
        runInTransactionIfAvailable {
            val fp = trade.uniqueFingerprint.trim()
            if (fp.isNotBlank() && tradeDao.findTradeByFingerprint(fp) != null) {
                return@runInTransactionIfAvailable null
            }
            val now = System.currentTimeMillis()
            val id = trade.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val normalized = normalizeTradeWithExits(trade.copy(id = id))
            tradeDao.upsertTrade(
                TradeEntity.fromDomain(
                    trade = normalized,
                    resolvedId = id,
                    createdAt = normalized.createdAtMillis.takeIf { it > 0L } ?: now,
                    updatedAt = now,
                )
            )
            persistChildCollections(
                tradeId = id,
                exits = normalized.exits,
                screenshots = normalized.screenshots,
                extractionRecords = normalized.extractionRecords,
                tradeNotes = normalized.tradeNoteItems,
                now = now,
            )
            id
        }
    }

    /**
     * Saves a PendingReviewTrade while preventing duplicate pending entries with the same fingerprint.
     */
    suspend fun savePendingReview(item: PendingReviewTrade): Result<String?> = runCatchingRoomSuspend {
        val dao = pendingReviewTradeDao ?: return@runCatchingRoomSuspend null
        val fp = item.uniqueFingerprint.trim()
        if (fp.isNotBlank()) {
            if (tradeDao.findTradeByFingerprint(fp) != null) return@runCatchingRoomSuspend null
            if (dao.findPendingByFingerprint(fp) != null) return@runCatchingRoomSuspend null
        }
        val now = System.currentTimeMillis()
        val id = item.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        dao.upsert(PendingReviewTradeEntity.fromDomain(item, id, now))
        id
    }

    suspend fun markPendingReviewStatus(id: String, status: String): Result<Unit> = runCatchingRoomSuspend {
        pendingReviewTradeDao?.updateStatus(id, status)
    }

    suspend fun deletePendingReview(id: String): Result<Unit> = runCatchingRoomSuspend {
        pendingReviewTradeDao?.deleteById(id)
    }

    suspend fun enqueueRetryEvent(event: AutoBacktestRetryEvent): Result<String?> = runCatchingRoomSuspend {
        val dao = autoBacktestRetryDao ?: return@runCatchingRoomSuspend null
        if (event.frameSha256.isNotBlank() && dao.findBySha(event.frameSha256) != null) {
            return@runCatchingRoomSuspend null
        }
        val now = System.currentTimeMillis()
        val id = event.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        dao.upsert(AutoBacktestRetryEntity.fromDomain(event, id, now))
        id
    }

    suspend fun getRetryEvents(): List<AutoBacktestRetryEvent> =
        autoBacktestRetryDao?.getAll()?.map { it.toDomain() }.orEmpty()

    suspend fun updateRetryEvent(event: AutoBacktestRetryEvent): Result<Unit> = runCatchingRoomSuspend {
        val now = System.currentTimeMillis()
        autoBacktestRetryDao?.upsert(AutoBacktestRetryEntity.fromDomain(event, event.id, now))
    }

    suspend fun deleteRetryEvent(id: String): Result<Unit> = runCatchingRoomSuspend {
        autoBacktestRetryDao?.deleteById(id)
    }

    // --- Trades CRUD (with Partial Exits, Screenshots, Extraction Audit Records & Notes) ---

    suspend fun addTrade(trade: Trade): Result<String> = runCatchingRoom {
        val now = System.currentTimeMillis()
        val id = trade.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val createdAt = trade.createdAtMillis.takeIf { it > 0L } ?: now
        val normalizedTrade = normalizeTradeWithExits(trade.copy(id = id))

        tradeDao.upsertTrade(
            TradeEntity.fromDomain(
                trade = normalizedTrade,
                resolvedId = id,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
        persistChildCollections(
            tradeId = id,
            exits = normalizedTrade.exits,
            screenshots = normalizedTrade.screenshots,
            extractionRecords = normalizedTrade.extractionRecords,
            tradeNotes = normalizedTrade.tradeNoteItems,
            now = now,
        )
        id
    }

    suspend fun updateTrade(tradeId: String, trade: Trade): Result<Unit> = runCatchingRoom {
        val now = System.currentTimeMillis()
        val existing = tradeDao.getTradeById(tradeId)
        val createdAt = existing?.createdAtMillis ?: trade.createdAtMillis.takeIf { it > 0L } ?: now
        val normalizedTrade = normalizeTradeWithExits(trade.copy(id = tradeId))

        tradeDao.upsertTrade(
            TradeEntity.fromDomain(
                trade = normalizedTrade,
                resolvedId = tradeId,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
        persistChildCollections(
            tradeId = tradeId,
            exits = normalizedTrade.exits,
            screenshots = normalizedTrade.screenshots,
            extractionRecords = normalizedTrade.extractionRecords,
            tradeNotes = normalizedTrade.tradeNoteItems,
            now = now,
        )
    }

    suspend fun deleteTrade(tradeId: String): Result<Unit> = runCatchingRoom {
        tradeExitDao.deleteExitsForTrade(tradeId)
        tradeScreenshotDao.deleteScreenshotsForTrade(tradeId)
        extractionRecordDao?.deleteExtractionRecordsForTrade(tradeId)
        tradeNoteDao?.deleteNotesForTrade(tradeId)
        tradeDao.deleteTradeById(tradeId)
    }

    suspend fun batchImportTrades(trades: List<Trade>): Result<Int> = runCatchingRoomSuspend {
        if (trades.isEmpty()) return@runCatchingRoomSuspend 0
        runInTransactionIfAvailable {
            insertBatchInternal(trades)
        }
    }

    suspend fun importCsvBatchWithHistory(
        trades: List<Trade>,
        history: CsvImportHistory,
    ): Result<Int> = runCatchingRoomSuspend {
        runInTransactionIfAvailable {
            val inserted = if (trades.isNotEmpty()) insertBatchInternal(trades) else 0
            val now = System.currentTimeMillis()
            val historyId = history.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            csvImportHistoryDao?.upsertHistory(
                CsvImportHistoryEntity.fromDomain(
                    history = history.copy(importedCount = inserted),
                    resolvedId = historyId,
                    now = now,
                )
            )
            inserted
        }
    }

    private suspend fun <T> runInTransactionIfAvailable(block: suspend () -> T): T {
        val db = database
        return if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private suspend fun insertBatchInternal(trades: List<Trade>): Int {
        val now = System.currentTimeMillis()
        val entities = mutableListOf<TradeEntity>()
        val allExits = mutableListOf<TradeExitEntity>()
        val allShots = mutableListOf<TradeScreenshotEntity>()
        val allRecords = mutableListOf<ExtractionRecordEntity>()
        val allNotes = mutableListOf<TradeNoteEntity>()

        trades.forEachIndexed { index, rawTrade ->
            val id = rawTrade.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val ts = now + index
            val normalized = normalizeTradeWithExits(rawTrade.copy(id = id))
            entities.add(
                TradeEntity.fromDomain(
                    trade = normalized,
                    resolvedId = id,
                    createdAt = normalized.createdAtMillis.takeIf { it > 0L } ?: ts,
                    updatedAt = ts,
                )
            )
            normalized.exits.forEachIndexed { eIdx, exit ->
                val eId = exit.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                allExits.add(TradeExitEntity.fromDomain(exit.copy(sequenceOrder = eIdx + 1), eId, id, ts))
            }
            normalized.screenshots.forEach { shot ->
                val sId = shot.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                allShots.add(TradeScreenshotEntity.fromDomain(shot, sId, id, ts))
            }
            normalized.extractionRecords.forEach { rec ->
                val rId = rec.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                allRecords.add(ExtractionRecordEntity.fromDomain(rec, rId, id, ts))
            }
            normalized.tradeNoteItems.forEach { note ->
                val nId = note.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                allNotes.add(TradeNoteEntity.fromDomain(note, nId, id, ts))
            }
        }
        entities.chunked(500).forEach { chunk -> tradeDao.upsertTrades(chunk) }
        if (allExits.isNotEmpty()) allExits.chunked(500).forEach { tradeExitDao.upsertExits(it) }
        if (allShots.isNotEmpty()) allShots.chunked(500).forEach { tradeScreenshotDao.upsertScreenshots(it) }
        if (allRecords.isNotEmpty()) allRecords.chunked(500).forEach { extractionRecordDao?.upsertExtractionRecords(it) }
        if (allNotes.isNotEmpty()) allNotes.chunked(500).forEach { tradeNoteDao?.upsertTradeNotes(it) }
        return entities.size
    }

    private suspend inline fun <T> runCatchingRoomSuspend(crossinline block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- Partial Exits Mutations ---

    suspend fun replaceTradeExits(
        trade: Trade,
        exitInputs: List<PartialExitEngine.ExitInput>,
    ): Result<Trade> = runCatchingRoom {
        val contractMultiplier = userSettingsDao.getSettings()?.contractMultiplier ?: 0.0
        val updated = PartialExitEngine.applyExitsToTrade(trade, exitInputs, contractMultiplier).getOrThrow()
        val now = System.currentTimeMillis()
        val existing = tradeDao.getTradeById(trade.id)
        val createdAt = existing?.createdAtMillis ?: trade.createdAtMillis.takeIf { it > 0L } ?: now
        tradeDao.upsertTrade(
            TradeEntity.fromDomain(
                trade = updated,
                resolvedId = trade.id,
                createdAt = createdAt,
                updatedAt = now,
            )
        )
        val exitEntities = updated.exits.mapIndexed { idx, ex ->
            val exitId = ex.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            TradeExitEntity.fromDomain(ex.copy(sequenceOrder = idx + 1), exitId, trade.id, now)
        }
        tradeExitDao.replaceExitsForTrade(trade.id, exitEntities)
        updated.copy(exits = exitEntities.map { it.toDomain() }, updatedAtMillis = now)
    }

    // --- Multi-Screenshot Attachments ---

    suspend fun attachScreenshotsToTrade(
        tradeId: String,
        newScreenshots: List<TradeScreenshot>,
    ): Result<Int> = runCatchingRoom {
        if (newScreenshots.isEmpty()) return@runCatchingRoom 0
        val now = System.currentTimeMillis()
        val existing = tradeScreenshotDao.getScreenshotsForTrade(tradeId)
        val existingHashes = existing.map { it.sha256Hash }.filter { it.isNotBlank() }.toSet()
        val existingPaths = existing.map { it.localPath }.toSet()

        val uniqueToInsert = newScreenshots.filter { shot ->
            shot.localPath.isNotBlank() &&
                shot.localPath !in existingPaths &&
                (shot.sha256Hash.isBlank() || shot.sha256Hash !in existingHashes)
        }
        if (uniqueToInsert.isEmpty()) return@runCatchingRoom 0

        val entities = uniqueToInsert.map { shot ->
            val sId = shot.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            TradeScreenshotEntity.fromDomain(shot, sId, tradeId, now)
        }
        tradeScreenshotDao.upsertScreenshots(entities)

        val tradeEntity = tradeDao.getTradeById(tradeId)
        if (tradeEntity != null && tradeEntity.screenshotUri.isNullOrBlank()) {
            tradeDao.upsertTrade(
                tradeEntity.copy(
                    screenshotUri = entities.first().localPath,
                    updatedAtMillis = now,
                )
            )
        }
        entities.size
    }

    suspend fun removeScreenshot(screenshotId: String): Result<Unit> = runCatchingRoom {
        tradeScreenshotDao.deleteScreenshotById(screenshotId)
    }

    suspend fun findExistingTradeIdByScreenshotHash(sha256Hash: String): String? {
        if (sha256Hash.isBlank()) return null
        return tradeScreenshotDao.findByHash(sha256Hash)?.tradeId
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

    private fun normalizeTradeWithExits(trade: Trade): Trade {
        if (trade.exits.isEmpty()) return trade
        val inputs = trade.exits.sortedBy { it.sequenceOrder }.map { ex ->
            PartialExitEngine.ExitInput(
                id = ex.id,
                closedVolume = ex.closedVolume,
                exitPrice = ex.exitPrice,
                exitEpochMillis = ex.exitEpochMillis,
                exitDateIst = ex.exitDateIst,
                exitTimeIst = ex.exitTimeIst,
                explicitIndividualR = ex.individualExitR,
                explicitRealizedPnl = ex.realizedPnl,
                exitReason = ex.exitReason,
                auditNote = ex.auditNote,
                isBreakEvenExit = ex.isBreakEvenExit,
                exitType = ex.exitType,
            )
        }
        return PartialExitEngine.applyExitsToTrade(trade, inputs).getOrElse { trade }
    }

    private suspend fun persistChildCollections(
        tradeId: String,
        exits: List<TradeExit>,
        screenshots: List<TradeScreenshot>,
        extractionRecords: List<ExtractionRecord>,
        tradeNotes: List<TradeNoteItem>,
        now: Long,
    ) {
        val exitEntities = exits.mapIndexed { idx, ex ->
            val eId = ex.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            TradeExitEntity.fromDomain(ex.copy(sequenceOrder = idx + 1), eId, tradeId, now)
        }
        tradeExitDao.replaceExitsForTrade(tradeId, exitEntities)

        val shotEntities = screenshots.map { shot ->
            val sId = shot.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            TradeScreenshotEntity.fromDomain(shot, sId, tradeId, now)
        }
        tradeScreenshotDao.replaceScreenshotsForTrade(tradeId, shotEntities)

        if (extractionRecords.isNotEmpty()) {
            val recEntities = extractionRecords.map { rec ->
                val rId = rec.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                ExtractionRecordEntity.fromDomain(rec, rId, tradeId, now)
            }
            extractionRecordDao?.upsertExtractionRecords(recEntities)
        }

        if (tradeNotes.isNotEmpty()) {
            val noteEntities = tradeNotes.map { note ->
                val nId = note.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                TradeNoteEntity.fromDomain(note, nId, tradeId, now)
            }
            tradeNoteDao?.replaceNotesForTrade(tradeId, noteEntities)
        }
    }

    private inline fun <T> runCatchingRoom(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
