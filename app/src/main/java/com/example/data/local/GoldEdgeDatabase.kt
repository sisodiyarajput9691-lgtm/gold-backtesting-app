package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.model.AssetType
import com.example.model.AutoBacktestRetryEvent
import com.example.model.BreakevenMode
import com.example.model.CsvImportHistory
import com.example.model.ExtractionRecord
import com.example.model.PendingReviewTrade
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.TimeBucketMode
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeExit
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeNoteItem
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.model.WinRateDenominatorMode
import kotlinx.coroutines.flow.Flow

private const val TAG_DELIMITER = "\u001F"

class GoldEdgeTypeConverters {
    @TypeConverter
    fun fromStringList(tags: List<String>): String =
        tags.map { it.replace(TAG_DELIMITER, " ").trim() }
            .filter { it.isNotBlank() }
            .joinToString(TAG_DELIMITER)

    @TypeConverter
    fun toStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(TAG_DELIMITER).map { it.trim() }.filter { it.isNotBlank() }
    }
}

@Entity(
    tableName = "trades",
    indices = [
        Index(value = ["entryEpochMillis"]),
        Index(value = ["strategyName"]),
        Index(value = ["entryDateIst"]),
        Index(value = ["strategyId"]),
        Index(value = ["assetType"]),
        Index(value = ["uniqueFingerprint"]),
    ],
)
data class TradeEntity(
    @PrimaryKey val id: String,
    val tradeCode: String,
    val instrument: String,
    val strategyId: String,
    val strategyName: String,
    val setupName: String,
    val timeframe: String = "M15",
    val direction: String,
    val status: String,
    val lifecycleStatus: String = TradeLifecycleStatus.CLOSED.name,
    val tradeClassification: String = "",
    val entryEpochMillis: Long,
    val exitEpochMillis: Long,
    val entryDateIst: String,
    val entryTimeIst: String,
    val exitDateIst: String,
    val exitTimeIst: String,
    val holdingDurationSeconds: Long,
    val overnightTrade: Boolean,
    val entryPrice: Double,
    val exitPrice: Double,
    val stopLoss: Double?,
    val takeProfit: Double?,
    val initialPositionSize: Double = 1.0,
    val stopLossMovedToBe: Boolean = false,
    val breakEvenSlPrice: Double? = null,
    val trailingStopLoss: Double? = null,
    val mfe: Double?,
    val mae: Double?,
    val riskAmount: Double,
    val riskPercent: Double,
    val rewardAmount: Double,
    val actualPnl: Double,
    val grossRealizedPnl: Double? = null,
    val commission: Double = 0.0,
    val swap: Double = 0.0,
    val otherCosts: Double = 0.0,
    val netRealizedPnl: Double? = null,
    val rMultiple: Double,
    val netRMultiple: Double? = null,
    val plannedRR: Double,
    val realizedRR: Double,
    val sessionName: String,
    val entryReason: String,
    val exitReason: String,
    val marketConditions: String = "",
    val screenshotTimezoneConfirmed: Boolean = true,
    val notes: String,
    val mistakes: String = "",
    val tradeQuality: String = "A",
    val emotionalState: String = "Calm",
    val ruleFollowed: Boolean,
    val screenshotUri: String?,
    val tags: List<String>,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val achievedRrRaw: String = "",
    val achievedRrValue: Double? = null,
    val achievedRrStatus: String = "",
    val netRValue: Double? = null,
    val hasMonetaryPnl: Boolean = true,
    val originalResultText: String = "",
    val importBatchId: String = "",
    val assetType: String = "GOLD",
    val targetPrice: Double? = null,
    val riskRewardDisplay: String = "",
    val uniqueFingerprint: String = "",
    val sourceType: String = "MANUAL",
) {
    fun toDomain(
        exits: List<TradeExit> = emptyList(),
        screenshots: List<TradeScreenshot> = emptyList(),
        extractionRecords: List<ExtractionRecord> = emptyList(),
        tradeNoteItems: List<TradeNoteItem> = emptyList(),
    ): Trade = Trade(
        id = id,
        tradeCode = tradeCode,
        instrument = instrument,
        strategyId = strategyId,
        strategyName = strategyName,
        setupName = setupName,
        timeframe = timeframe,
        direction = direction,
        status = status,
        lifecycleStatus = lifecycleStatus,
        tradeClassification = tradeClassification,
        entryEpochMillis = entryEpochMillis,
        exitEpochMillis = exitEpochMillis,
        entryDateIst = entryDateIst,
        entryTimeIst = entryTimeIst,
        exitDateIst = exitDateIst,
        exitTimeIst = exitTimeIst,
        holdingDurationSeconds = holdingDurationSeconds,
        overnightTrade = overnightTrade,
        entryPrice = entryPrice,
        exitPrice = exitPrice,
        stopLoss = stopLoss,
        takeProfit = takeProfit,
        initialPositionSize = initialPositionSize,
        stopLossMovedToBe = stopLossMovedToBe,
        breakEvenSlPrice = breakEvenSlPrice,
        trailingStopLoss = trailingStopLoss,
        mfe = mfe,
        mae = mae,
        riskAmount = riskAmount,
        riskPercent = riskPercent,
        rewardAmount = rewardAmount,
        actualPnl = actualPnl,
        grossRealizedPnl = grossRealizedPnl,
        commission = commission,
        swap = swap,
        otherCosts = otherCosts,
        netRealizedPnl = netRealizedPnl,
        rMultiple = rMultiple,
        netRMultiple = netRMultiple,
        plannedRR = plannedRR,
        realizedRR = realizedRR,
        sessionName = sessionName,
        entryReason = entryReason,
        exitReason = exitReason,
        marketConditions = marketConditions,
        screenshotTimezoneConfirmed = screenshotTimezoneConfirmed,
        notes = notes,
        mistakes = mistakes,
        tradeQuality = tradeQuality,
        emotionalState = emotionalState,
        ruleFollowed = ruleFollowed,
        screenshotUri = screenshotUri ?: screenshots.firstOrNull()?.localPath,
        tags = tags,
        exits = exits.sortedBy { it.sequenceOrder },
        screenshots = screenshots.sortedBy { it.createdAtMillis },
        extractionRecords = extractionRecords.sortedBy { it.createdAtMillis },
        tradeNoteItems = tradeNoteItems.sortedBy { it.createdAtMillis },
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        achievedRrRaw = achievedRrRaw,
        achievedRrValue = achievedRrValue,
        achievedRrStatus = achievedRrStatus,
        netRValue = netRValue,
        hasMonetaryPnl = hasMonetaryPnl,
        originalResultText = originalResultText,
        importBatchId = importBatchId,
        assetType = assetType,
        targetPrice = targetPrice,
        riskRewardDisplay = riskRewardDisplay,
        uniqueFingerprint = uniqueFingerprint,
        sourceType = sourceType,
    )

    companion object {
        fun fromDomain(
            trade: Trade,
            resolvedId: String,
            createdAt: Long,
            updatedAt: Long,
        ): TradeEntity {
            val safeEntry = trade.entryEpochMillis.coerceAtLeast(0L)
            val safeExit = trade.exitEpochMillis.coerceAtLeast(safeEntry)
            val primaryShot = trade.screenshotUri?.trim()?.take(1000)?.takeIf { it.isNotBlank() }
                ?: trade.screenshots.firstOrNull()?.localPath?.takeIf { it.isNotBlank() }
            return TradeEntity(
                id = resolvedId,
                tradeCode = trade.tradeCode.trim().take(40).ifBlank { "GE-0001" },
                instrument = trade.instrument.trim().take(20).ifBlank { "XAUUSD" },
                strategyId = trade.strategyId.trim().take(128),
                strategyName = trade.strategyName.trim().take(80).ifBlank { "Trader Casa" },
                setupName = trade.setupName.trim().take(100),
                timeframe = trade.timeframe.trim().take(20).ifBlank { "M15" },
                direction = TradeDirection.fromString(trade.direction).name,
                status = TradeStatus.fromString(trade.status).name,
                lifecycleStatus = TradeLifecycleStatus.fromString(trade.lifecycleStatus).name,
                tradeClassification = trade.tradeClassification.trim().take(40)
                    .ifBlank { trade.classificationEnum().name },
                entryEpochMillis = safeEntry,
                exitEpochMillis = safeExit,
                entryDateIst = trade.entryDateIst,
                entryTimeIst = trade.entryTimeIst,
                exitDateIst = trade.exitDateIst,
                exitTimeIst = trade.exitTimeIst,
                holdingDurationSeconds = trade.holdingDurationSeconds.coerceAtLeast(0L),
                overnightTrade = trade.overnightTrade,
                entryPrice = trade.entryPrice.coerceAtLeast(0.0),
                exitPrice = trade.exitPrice.coerceAtLeast(0.0),
                stopLoss = trade.stopLoss?.coerceAtLeast(0.0),
                takeProfit = trade.takeProfit?.coerceAtLeast(0.0),
                initialPositionSize = trade.initialPositionSize.coerceAtLeast(0.0001),
                stopLossMovedToBe = trade.stopLossMovedToBe,
                breakEvenSlPrice = trade.breakEvenSlPrice?.coerceAtLeast(0.0),
                trailingStopLoss = trade.trailingStopLoss?.coerceAtLeast(0.0),
                mfe = trade.mfe,
                mae = trade.mae,
                riskAmount = trade.riskAmount.coerceAtLeast(0.0),
                riskPercent = trade.riskPercent.coerceIn(0.0, 100.0),
                rewardAmount = trade.rewardAmount.coerceAtLeast(0.0),
                actualPnl = trade.actualPnl,
                grossRealizedPnl = trade.grossRealizedPnl,
                commission = trade.commission,
                swap = trade.swap,
                otherCosts = trade.otherCosts,
                netRealizedPnl = trade.netRealizedPnl,
                rMultiple = trade.rMultiple,
                netRMultiple = trade.netRMultiple,
                plannedRR = trade.plannedRR.coerceAtLeast(0.0),
                realizedRR = trade.realizedRR,
                sessionName = trade.sessionName.trim().take(40).ifBlank { SessionKey.CUSTOM.code },
                entryReason = trade.entryReason.trim().take(500),
                exitReason = trade.exitReason.trim().take(500),
                marketConditions = trade.marketConditions.trim().take(500),
                screenshotTimezoneConfirmed = trade.screenshotTimezoneConfirmed,
                notes = trade.notes.trim().take(2000),
                mistakes = trade.mistakes.trim().take(1000),
                tradeQuality = trade.tradeQuality.trim().take(16).ifBlank { "A" },
                emotionalState = trade.emotionalState.trim().take(40).ifBlank { "Calm" },
                ruleFollowed = trade.ruleFollowed,
                screenshotUri = primaryShot,
                tags = trade.tags.map { it.trim() }.filter { it.isNotBlank() }.take(15),
                createdAtMillis = createdAt,
                updatedAtMillis = updatedAt,
                achievedRrRaw = trade.achievedRrRaw.trim().take(80),
                achievedRrValue = trade.achievedRrValue?.takeIf { it.isFinite() },
                achievedRrStatus = trade.achievedRrStatus.trim().take(24),
                netRValue = trade.netRValue?.takeIf { it.isFinite() },
                hasMonetaryPnl = trade.hasMonetaryPnl,
                originalResultText = trade.originalResultText.trim().take(60),
                importBatchId = trade.importBatchId.trim().take(128),
                assetType = trade.assetTypeEnum().code,
                targetPrice = trade.targetPrice?.takeIf { it.isFinite() && it >= 0.0 },
                riskRewardDisplay = trade.riskRewardDisplay.trim().take(32),
                uniqueFingerprint = trade.uniqueFingerprint.trim().take(240),
                sourceType = trade.sourceType.trim().take(32).ifBlank { "MANUAL" },
            )
        }
    }
}

@Entity(
    tableName = "trade_exits",
    foreignKeys = [
        ForeignKey(
            entity = TradeEntity::class,
            parentColumns = ["id"],
            childColumns = ["tradeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["tradeId"]),
    ],
)
data class TradeExitEntity(
    @PrimaryKey val id: String,
    val tradeId: String,
    val sequenceOrder: Int,
    val closedVolume: Double,
    val closedFraction: Double,
    val exitPrice: Double,
    val exitEpochMillis: Long,
    val exitDateIst: String,
    val exitTimeIst: String,
    val individualExitR: Double,
    val weightedRContribution: Double,
    val realizedPnl: Double,
    val exitReason: String,
    val auditNote: String,
    val isBreakEvenExit: Boolean = false,
    val exitType: String = "",
    val createdAtMillis: Long,
) {
    fun toDomain(): TradeExit = TradeExit(
        id = id,
        tradeId = tradeId,
        sequenceOrder = sequenceOrder,
        closedVolume = closedVolume,
        closedFraction = closedFraction,
        exitPrice = exitPrice,
        exitEpochMillis = exitEpochMillis,
        exitDateIst = exitDateIst,
        exitTimeIst = exitTimeIst,
        individualExitR = individualExitR,
        weightedRContribution = weightedRContribution,
        realizedPnl = realizedPnl,
        exitReason = exitReason,
        auditNote = auditNote,
        isBreakEvenExit = isBreakEvenExit,
        exitType = exitType,
        createdAtMillis = createdAtMillis,
    )

    companion object {
        fun fromDomain(exit: TradeExit, resolvedId: String, tradeId: String, now: Long): TradeExitEntity =
            TradeExitEntity(
                id = resolvedId,
                tradeId = tradeId,
                sequenceOrder = exit.sequenceOrder.coerceAtLeast(1),
                closedVolume = exit.closedVolume.coerceAtLeast(0.0),
                closedFraction = exit.closedFraction.coerceIn(0.0, 1.0),
                exitPrice = exit.exitPrice.coerceAtLeast(0.0),
                exitEpochMillis = exit.exitEpochMillis.coerceAtLeast(0L),
                exitDateIst = exit.exitDateIst,
                exitTimeIst = exit.exitTimeIst,
                individualExitR = exit.individualExitR,
                weightedRContribution = exit.weightedRContribution,
                realizedPnl = exit.realizedPnl,
                exitReason = exit.exitReason.trim().take(200),
                auditNote = exit.auditNote.trim().take(500),
                isBreakEvenExit = exit.isBreakEvenExit,
                exitType = exit.exitType.trim().take(40),
                createdAtMillis = exit.createdAtMillis.takeIf { it > 0L } ?: now,
            )
    }
}

@Entity(
    tableName = "trade_screenshots",
    foreignKeys = [
        ForeignKey(
            entity = TradeEntity::class,
            parentColumns = ["id"],
            childColumns = ["tradeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["tradeId"]),
        Index(value = ["sha256Hash"]),
    ],
)
data class TradeScreenshotEntity(
    @PrimaryKey val id: String,
    val tradeId: String,
    val localPath: String,
    val stage: String,
    val sha256Hash: String,
    val mimeType: String,
    val widthPx: Int,
    val heightPx: Int,
    val fileSizeBytes: Long,
    val caption: String,
    val createdAtMillis: Long,
) {
    fun toDomain(): TradeScreenshot = TradeScreenshot(
        id = id,
        tradeId = tradeId,
        localPath = localPath,
        stage = stage,
        sha256Hash = sha256Hash,
        mimeType = mimeType,
        widthPx = widthPx,
        heightPx = heightPx,
        fileSizeBytes = fileSizeBytes,
        caption = caption,
        createdAtMillis = createdAtMillis,
    )

    companion object {
        fun fromDomain(shot: TradeScreenshot, resolvedId: String, tradeId: String, now: Long): TradeScreenshotEntity =
            TradeScreenshotEntity(
                id = resolvedId,
                tradeId = tradeId,
                localPath = shot.localPath.trim().take(1000),
                stage = ScreenshotStage.fromString(shot.stage).name,
                sha256Hash = shot.sha256Hash.trim().take(128),
                mimeType = shot.mimeType.trim().take(60).ifBlank { "image/png" },
                widthPx = shot.widthPx.coerceAtLeast(0),
                heightPx = shot.heightPx.coerceAtLeast(0),
                fileSizeBytes = shot.fileSizeBytes.coerceAtLeast(0L),
                caption = shot.caption.trim().take(300),
                createdAtMillis = shot.createdAtMillis.takeIf { it > 0L } ?: now,
            )
    }
}

@Entity(
    tableName = "extraction_records",
    foreignKeys = [
        ForeignKey(
            entity = TradeEntity::class,
            parentColumns = ["id"],
            childColumns = ["tradeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["tradeId"]),
    ],
)
data class ExtractionRecordEntity(
    @PrimaryKey val id: String,
    val tradeId: String,
    val screenshotId: String,
    val modelUsed: String,
    val passCount: Int,
    val rawJsonPayload: String,
    val extractedFieldsCount: Int,
    val calculatedFieldsCount: Int,
    val missingFieldsCount: Int,
    val conflictCount: Int,
    val createdAtMillis: Long,
) {
    fun toDomain(): ExtractionRecord = ExtractionRecord(
        id = id,
        tradeId = tradeId,
        screenshotId = screenshotId,
        modelUsed = modelUsed,
        passCount = passCount,
        rawJsonPayload = rawJsonPayload,
        extractedFieldsCount = extractedFieldsCount,
        calculatedFieldsCount = calculatedFieldsCount,
        missingFieldsCount = missingFieldsCount,
        conflictCount = conflictCount,
        createdAtMillis = createdAtMillis,
    )

    companion object {
        fun fromDomain(rec: ExtractionRecord, resolvedId: String, tradeId: String, now: Long): ExtractionRecordEntity =
            ExtractionRecordEntity(
                id = resolvedId,
                tradeId = tradeId,
                screenshotId = rec.screenshotId.trim().take(128),
                modelUsed = rec.modelUsed.trim().take(120),
                passCount = rec.passCount.coerceAtLeast(1),
                rawJsonPayload = rec.rawJsonPayload.take(32_000),
                extractedFieldsCount = rec.extractedFieldsCount.coerceAtLeast(0),
                calculatedFieldsCount = rec.calculatedFieldsCount.coerceAtLeast(0),
                missingFieldsCount = rec.missingFieldsCount.coerceAtLeast(0),
                conflictCount = rec.conflictCount.coerceAtLeast(0),
                createdAtMillis = rec.createdAtMillis.takeIf { it > 0L } ?: now,
            )
    }
}

@Entity(
    tableName = "trade_notes",
    foreignKeys = [
        ForeignKey(
            entity = TradeEntity::class,
            parentColumns = ["id"],
            childColumns = ["tradeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["tradeId"]),
    ],
)
data class TradeNoteEntity(
    @PrimaryKey val id: String,
    val tradeId: String,
    val category: String,
    val content: String,
    val createdAtMillis: Long,
) {
    fun toDomain(): TradeNoteItem = TradeNoteItem(
        id = id,
        tradeId = tradeId,
        category = category,
        content = content,
        createdAtMillis = createdAtMillis,
    )

    companion object {
        fun fromDomain(note: TradeNoteItem, resolvedId: String, tradeId: String, now: Long): TradeNoteEntity =
            TradeNoteEntity(
                id = resolvedId,
                tradeId = tradeId,
                category = note.category.trim().take(40).ifBlank { "GENERAL" },
                content = note.content.trim().take(4000),
                createdAtMillis = note.createdAtMillis.takeIf { it > 0L } ?: now,
            )
    }
}

@Entity(tableName = "strategies")
data class StrategyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val setupRules: String,
    val exitRules: String = "",
    val riskParameters: String,
    val notes: String = "",
    val defaultRiskPercent: Double,
    val defaultPlannedRR: Double,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val assetType: String = "GOLD",
) {
    fun toDomain(): Strategy = Strategy(
        id = id,
        name = name,
        description = description,
        setupRules = setupRules,
        exitRules = exitRules,
        riskParameters = riskParameters,
        notes = notes,
        defaultRiskPercent = defaultRiskPercent,
        defaultPlannedRR = defaultPlannedRR,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        assetType = assetType,
    )

    companion object {
        fun fromDomain(
            strategy: Strategy,
            resolvedId: String,
            createdAt: Long,
            updatedAt: Long,
        ): StrategyEntity = StrategyEntity(
            id = resolvedId,
            name = strategy.name.trim().take(80).ifBlank { "Untitled Strategy" },
            description = strategy.description.trim().take(1000),
            setupRules = strategy.setupRules.trim().take(2000),
            exitRules = strategy.exitRules.trim().take(2000),
            riskParameters = strategy.riskParameters.trim().take(500),
            notes = strategy.notes.trim().take(2000),
            defaultRiskPercent = strategy.defaultRiskPercent.coerceIn(0.0, 100.0),
            defaultPlannedRR = strategy.defaultPlannedRR.coerceIn(0.0, 100.0),
            createdAtMillis = createdAt,
            updatedAtMillis = updatedAt,
            assetType = strategy.assetTypeEnum().code,
        )
    }
}

@Entity(tableName = "user_settings")
data class UserSettingsEntity(
    @PrimaryKey val id: String = PREFERENCES_ID,
    val initialBalance: Double = 10000.0,
    val defaultInstrument: String = "XAUUSD",
    val defaultCurrency: String = "USD",
    val timezone: String = "Asia/Kolkata",
    val defaultRiskPercent: Double = 1.0,
    val contractMultiplier: Double = 100.0,
    val asiaStartMinute: Long = 210L,
    val asiaEndMinute: Long = 750L,
    val londonStartMinute: Long = 750L,
    val londonEndMinute: Long = 1110L,
    val newYorkStartMinute: Long = 1050L,
    val newYorkEndMinute: Long = 180L,
    val customSessionName: String = "London-NY Overlap",
    val customStartMinute: Long = 1050L,
    val customEndMinute: Long = 1290L,
    val timeBucketMode: String = TimeBucketMode.HOURLY.name,
    val customIntervalMinutes: Long = 60L,
    val breakevenMode: String = BreakevenMode.IGNORE.name,
    val winRateDenominatorMode: String = WinRateDenominatorMode.EXCLUDE_BREAKEVEN.name,
    val darkThemeEnabled: Boolean = true,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    fun toDomain(): UserSettings = UserSettings(
        id = id,
        initialBalance = initialBalance,
        defaultInstrument = defaultInstrument,
        defaultCurrency = defaultCurrency,
        timezone = "Asia/Kolkata",
        defaultRiskPercent = defaultRiskPercent,
        contractMultiplier = contractMultiplier,
        asiaStartMinute = asiaStartMinute,
        asiaEndMinute = asiaEndMinute,
        londonStartMinute = londonStartMinute,
        londonEndMinute = londonEndMinute,
        newYorkStartMinute = newYorkStartMinute,
        newYorkEndMinute = newYorkEndMinute,
        customSessionName = customSessionName,
        customStartMinute = customStartMinute,
        customEndMinute = customEndMinute,
        timeBucketMode = timeBucketMode,
        customIntervalMinutes = customIntervalMinutes,
        breakevenMode = breakevenMode,
        winRateDenominatorMode = winRateDenominatorMode,
        darkThemeEnabled = darkThemeEnabled,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
    )

    companion object {
        const val PREFERENCES_ID = "preferences"

        fun fromDomain(
            settings: UserSettings,
            createdAt: Long,
            updatedAt: Long,
        ): UserSettingsEntity = UserSettingsEntity(
            id = PREFERENCES_ID,
            initialBalance = settings.initialBalance.coerceAtLeast(1.0),
            defaultInstrument = settings.defaultInstrument.trim().take(20).ifBlank { "XAUUSD" },
            defaultCurrency = settings.defaultCurrency.trim().take(10).ifBlank { "USD" },
            timezone = "Asia/Kolkata",
            defaultRiskPercent = settings.defaultRiskPercent.coerceIn(0.0, 100.0),
            contractMultiplier = settings.contractMultiplier.coerceAtLeast(0.0001),
            asiaStartMinute = settings.asiaStartMinute.coerceIn(0L, 1439L),
            asiaEndMinute = settings.asiaEndMinute.coerceIn(0L, 1439L),
            londonStartMinute = settings.londonStartMinute.coerceIn(0L, 1439L),
            londonEndMinute = settings.londonEndMinute.coerceIn(0L, 1439L),
            newYorkStartMinute = settings.newYorkStartMinute.coerceIn(0L, 1439L),
            newYorkEndMinute = settings.newYorkEndMinute.coerceIn(0L, 1439L),
            customSessionName = settings.customSessionName.trim().take(40).ifBlank { "Custom" },
            customStartMinute = settings.customStartMinute.coerceIn(0L, 1439L),
            customEndMinute = settings.customEndMinute.coerceIn(0L, 1439L),
            timeBucketMode = settings.timeBucketModeEnum().name,
            customIntervalMinutes = settings.customIntervalMinutes.coerceIn(15L, 240L),
            breakevenMode = settings.breakevenModeEnum().name,
            winRateDenominatorMode = settings.winRateDenominatorEnum().name,
            darkThemeEnabled = settings.darkThemeEnabled,
            createdAtMillis = createdAt,
            updatedAtMillis = updatedAt,
        )
    }
}

@Dao
interface TradeDao {
    @Query("SELECT * FROM trades ORDER BY entryEpochMillis DESC")
    fun observeAllTrades(): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades WHERE id = :id LIMIT 1")
    suspend fun getTradeById(id: String): TradeEntity?

    @Query("SELECT * FROM trades WHERE uniqueFingerprint = :fingerprint AND uniqueFingerprint != '' LIMIT 1")
    suspend fun findTradeByFingerprint(fingerprint: String): TradeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrade(trade: TradeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrades(trades: List<TradeEntity>)

    @Query("DELETE FROM trades WHERE id = :id")
    suspend fun deleteTradeById(id: String)
}

@Dao
interface TradeExitDao {
    @Query("SELECT * FROM trade_exits ORDER BY sequenceOrder ASC")
    fun observeAllExits(): Flow<List<TradeExitEntity>>

    @Query("SELECT * FROM trade_exits WHERE tradeId = :tradeId ORDER BY sequenceOrder ASC")
    suspend fun getExitsForTrade(tradeId: String): List<TradeExitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExits(exits: List<TradeExitEntity>)

    @Query("DELETE FROM trade_exits WHERE tradeId = :tradeId")
    suspend fun deleteExitsForTrade(tradeId: String)

    @Query("DELETE FROM trade_exits WHERE id = :exitId")
    suspend fun deleteExitById(exitId: String)

    @Transaction
    suspend fun replaceExitsForTrade(tradeId: String, exits: List<TradeExitEntity>) {
        deleteExitsForTrade(tradeId)
        if (exits.isNotEmpty()) {
            upsertExits(exits)
        }
    }
}

@Dao
interface TradeScreenshotDao {
    @Query("SELECT * FROM trade_screenshots ORDER BY createdAtMillis ASC")
    fun observeAllScreenshots(): Flow<List<TradeScreenshotEntity>>

    @Query("SELECT * FROM trade_screenshots WHERE tradeId = :tradeId ORDER BY createdAtMillis ASC")
    suspend fun getScreenshotsForTrade(tradeId: String): List<TradeScreenshotEntity>

    @Query("SELECT * FROM trade_screenshots WHERE sha256Hash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): TradeScreenshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScreenshots(screenshots: List<TradeScreenshotEntity>)

    @Query("DELETE FROM trade_screenshots WHERE tradeId = :tradeId")
    suspend fun deleteScreenshotsForTrade(tradeId: String)

    @Query("DELETE FROM trade_screenshots WHERE id = :screenshotId")
    suspend fun deleteScreenshotById(screenshotId: String)

    @Transaction
    suspend fun replaceScreenshotsForTrade(tradeId: String, screenshots: List<TradeScreenshotEntity>) {
        deleteScreenshotsForTrade(tradeId)
        if (screenshots.isNotEmpty()) {
            upsertScreenshots(screenshots)
        }
    }
}

@Dao
interface ExtractionRecordDao {
    @Query("SELECT * FROM extraction_records ORDER BY createdAtMillis ASC")
    fun observeAllExtractionRecords(): Flow<List<ExtractionRecordEntity>>

    @Query("SELECT * FROM extraction_records WHERE tradeId = :tradeId ORDER BY createdAtMillis ASC")
    suspend fun getExtractionRecordsForTrade(tradeId: String): List<ExtractionRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtractionRecords(records: List<ExtractionRecordEntity>)

    @Query("DELETE FROM extraction_records WHERE tradeId = :tradeId")
    suspend fun deleteExtractionRecordsForTrade(tradeId: String)
}

@Dao
interface TradeNoteDao {
    @Query("SELECT * FROM trade_notes ORDER BY createdAtMillis ASC")
    fun observeAllTradeNotes(): Flow<List<TradeNoteEntity>>

    @Query("SELECT * FROM trade_notes WHERE tradeId = :tradeId ORDER BY createdAtMillis ASC")
    suspend fun getNotesForTrade(tradeId: String): List<TradeNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTradeNotes(notes: List<TradeNoteEntity>)

    @Query("DELETE FROM trade_notes WHERE tradeId = :tradeId")
    suspend fun deleteNotesForTrade(tradeId: String)

    @Transaction
    suspend fun replaceNotesForTrade(tradeId: String, notes: List<TradeNoteEntity>) {
        deleteNotesForTrade(tradeId)
        if (notes.isNotEmpty()) {
            upsertTradeNotes(notes)
        }
    }
}

@Dao
interface StrategyDao {
    @Query("SELECT * FROM strategies ORDER BY name ASC")
    fun observeAllStrategies(): Flow<List<StrategyEntity>>

    @Query("SELECT * FROM strategies WHERE id = :id LIMIT 1")
    suspend fun getStrategyById(id: String): StrategyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStrategy(strategy: StrategyEntity)

    @Query("DELETE FROM strategies WHERE id = :id")
    suspend fun deleteStrategyById(id: String)
}

@Dao
interface UserSettingsDao {
    @Query("SELECT * FROM user_settings WHERE id = :id LIMIT 1")
    fun observeSettings(id: String = UserSettingsEntity.PREFERENCES_ID): Flow<UserSettingsEntity?>

    @Query("SELECT * FROM user_settings WHERE id = :id LIMIT 1")
    suspend fun getSettings(id: String = UserSettingsEntity.PREFERENCES_ID): UserSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: UserSettingsEntity)
}

@Entity(
    tableName = "screenshot_extraction_cache",
    indices = [
        Index(value = ["sha256Hash"]),
        Index(value = ["createdAtMillis"]),
    ],
)
data class ScreenshotExtractionCacheEntity(
    @PrimaryKey val cacheKey: String,
    val sha256Hash: String,
    val stage: String,
    val modelUsed: String,
    val passCount: Int,
    val rawJsonPayload: String,
    val createdAtMillis: Long,
)

@Dao
interface ScreenshotExtractionCacheDao {
    @Query("SELECT * FROM screenshot_extraction_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getByKey(cacheKey: String): ScreenshotExtractionCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ScreenshotExtractionCacheEntity)

    @Query("DELETE FROM screenshot_extraction_cache WHERE cacheKey = :cacheKey")
    suspend fun deleteByKey(cacheKey: String)

    @Query("DELETE FROM screenshot_extraction_cache")
    suspend fun clearAll()
}

@Entity(
    tableName = "csv_import_history",
    indices = [
        Index(value = ["importedAtEpochMillis"]),
    ],
)
data class CsvImportHistoryEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val importedAtEpochMillis: Long,
    val importedDateIst: String,
    val importedTimeIst: String,
    val totalRowsFound: Int,
    val importedCount: Int,
    val skippedDuplicatesCount: Int,
    val invalidCount: Int,
    val status: String,
    val notes: String,
) {
    fun toDomain(): CsvImportHistory = CsvImportHistory(
        id = id,
        fileName = fileName,
        importedAtEpochMillis = importedAtEpochMillis,
        importedDateIst = importedDateIst,
        importedTimeIst = importedTimeIst,
        totalRowsFound = totalRowsFound,
        importedCount = importedCount,
        skippedDuplicatesCount = skippedDuplicatesCount,
        invalidCount = invalidCount,
        status = status,
        notes = notes,
    )

    companion object {
        fun fromDomain(history: CsvImportHistory, resolvedId: String, now: Long): CsvImportHistoryEntity =
            CsvImportHistoryEntity(
                id = resolvedId,
                fileName = history.fileName.trim().take(240).ifBlank { "import.csv" },
                importedAtEpochMillis = history.importedAtEpochMillis.takeIf { it > 0L } ?: now,
                importedDateIst = history.importedDateIst.trim().take(20),
                importedTimeIst = history.importedTimeIst.trim().take(20),
                totalRowsFound = history.totalRowsFound.coerceAtLeast(0),
                importedCount = history.importedCount.coerceAtLeast(0),
                skippedDuplicatesCount = history.skippedDuplicatesCount.coerceAtLeast(0),
                invalidCount = history.invalidCount.coerceAtLeast(0),
                status = history.status.trim().take(32).ifBlank { "COMPLETED" },
                notes = history.notes.trim().take(500),
            )
    }
}

@Dao
interface CsvImportHistoryDao {
    @Query("SELECT * FROM csv_import_history ORDER BY importedAtEpochMillis DESC")
    fun observeAllHistory(): Flow<List<CsvImportHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: CsvImportHistoryEntity)

    @Query("SELECT COUNT(*) FROM csv_import_history")
    suspend fun getHistoryCount(): Int
}

@Entity(
    tableName = "pending_review_trades",
    indices = [
        Index(value = ["detectedAtMillis"]),
        Index(value = ["uniqueFingerprint"]),
        Index(value = ["reviewStatus"]),
    ],
)
data class PendingReviewTradeEntity(
    @PrimaryKey val id: String,
    val uniqueFingerprint: String,
    val assetType: String,
    val instrument: String,
    val strategyId: String,
    val strategyName: String,
    val direction: String,
    val status: String,
    val entryPrice: Double?,
    val exitPrice: Double?,
    val targetPrice: Double?,
    val stopLoss: Double?,
    val entryDateIst: String,
    val entryTimeIst: String,
    val exitDateIst: String,
    val exitTimeIst: String,
    val holdingDurationSeconds: Long,
    val riskRewardDisplay: String,
    val actualPnl: Double?,
    val achievedRrRaw: String,
    val confidence: Double,
    val fieldProvenanceSummary: String,
    val missingFields: List<String>,
    val conflictNotes: List<String>,
    val rawAiPayload: String,
    val screenshotPath: String?,
    val reviewReason: String,
    val reviewStatus: String,
    val detectedAtMillis: Long,
    val detectedDateIst: String,
    val detectedTimeIst: String,
    val sourceModel: String,
) {
    fun toDomain(): PendingReviewTrade = PendingReviewTrade(
        id = id,
        uniqueFingerprint = uniqueFingerprint,
        assetType = assetType,
        instrument = instrument,
        strategyId = strategyId,
        strategyName = strategyName,
        direction = direction,
        status = status,
        entryPrice = entryPrice,
        exitPrice = exitPrice,
        targetPrice = targetPrice,
        stopLoss = stopLoss,
        entryDateIst = entryDateIst,
        entryTimeIst = entryTimeIst,
        exitDateIst = exitDateIst,
        exitTimeIst = exitTimeIst,
        holdingDurationSeconds = holdingDurationSeconds,
        riskRewardDisplay = riskRewardDisplay,
        actualPnl = actualPnl,
        achievedRrRaw = achievedRrRaw,
        confidence = confidence,
        fieldProvenanceSummary = fieldProvenanceSummary,
        missingFields = missingFields,
        conflictNotes = conflictNotes,
        rawAiPayload = rawAiPayload,
        screenshotPath = screenshotPath,
        reviewReason = reviewReason,
        reviewStatus = reviewStatus,
        detectedAtMillis = detectedAtMillis,
        detectedDateIst = detectedDateIst,
        detectedTimeIst = detectedTimeIst,
        sourceModel = sourceModel,
    )

    companion object {
        fun fromDomain(item: PendingReviewTrade, resolvedId: String, now: Long): PendingReviewTradeEntity =
            PendingReviewTradeEntity(
                id = resolvedId,
                uniqueFingerprint = item.uniqueFingerprint.trim().take(240),
                assetType = AssetType.fromString(item.assetType).code,
                instrument = item.instrument.trim().take(20).ifBlank { if (item.assetType == AssetType.BTC.code) "BTCUSDT" else "XAUUSD" },
                strategyId = item.strategyId.trim().take(128),
                strategyName = item.strategyName.trim().take(80),
                direction = item.direction.trim().take(12),
                status = item.status.trim().take(20),
                entryPrice = item.entryPrice?.takeIf { it.isFinite() },
                exitPrice = item.exitPrice?.takeIf { it.isFinite() },
                targetPrice = item.targetPrice?.takeIf { it.isFinite() },
                stopLoss = item.stopLoss?.takeIf { it.isFinite() },
                entryDateIst = item.entryDateIst.trim().take(20),
                entryTimeIst = item.entryTimeIst.trim().take(20),
                exitDateIst = item.exitDateIst.trim().take(20),
                exitTimeIst = item.exitTimeIst.trim().take(20),
                holdingDurationSeconds = item.holdingDurationSeconds.coerceAtLeast(0L),
                riskRewardDisplay = item.riskRewardDisplay.trim().take(32),
                actualPnl = item.actualPnl?.takeIf { it.isFinite() },
                achievedRrRaw = item.achievedRrRaw.trim().take(60),
                confidence = item.confidence.coerceIn(0.0, 1.0),
                fieldProvenanceSummary = item.fieldProvenanceSummary.take(4000),
                missingFields = item.missingFields.take(30),
                conflictNotes = item.conflictNotes.take(20),
                rawAiPayload = item.rawAiPayload.take(32_000),
                screenshotPath = item.screenshotPath?.take(1000)?.takeIf { it.isNotBlank() },
                reviewReason = item.reviewReason.trim().take(500),
                reviewStatus = item.reviewStatus.trim().take(20).ifBlank { "PENDING" },
                detectedAtMillis = item.detectedAtMillis.takeIf { it > 0L } ?: now,
                detectedDateIst = item.detectedDateIst.trim().take(20),
                detectedTimeIst = item.detectedTimeIst.trim().take(20),
                sourceModel = item.sourceModel.trim().take(120),
            )
    }
}

@Dao
interface PendingReviewTradeDao {
    @Query("SELECT * FROM pending_review_trades WHERE reviewStatus = 'PENDING' ORDER BY detectedAtMillis DESC")
    fun observePendingReviews(): Flow<List<PendingReviewTradeEntity>>

    @Query("SELECT * FROM pending_review_trades WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PendingReviewTradeEntity?

    @Query("SELECT * FROM pending_review_trades WHERE uniqueFingerprint = :fingerprint AND uniqueFingerprint != '' AND reviewStatus = 'PENDING' LIMIT 1")
    suspend fun findPendingByFingerprint(fingerprint: String): PendingReviewTradeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingReviewTradeEntity)

    @Query("UPDATE pending_review_trades SET reviewStatus = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("DELETE FROM pending_review_trades WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Entity(
    tableName = "auto_backtest_retry_queue",
    indices = [
        Index(value = ["frameSha256"]),
        Index(value = ["createdAtMillis"]),
    ],
)
data class AutoBacktestRetryEntity(
    @PrimaryKey val id: String,
    val frameSha256: String,
    val assetType: String,
    val strategyId: String,
    val strategyName: String,
    val screenshotLocalPath: String,
    val sessionContextSummary: String,
    val attemptCount: Int,
    val lastError: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toDomain(): AutoBacktestRetryEvent = AutoBacktestRetryEvent(
        id = id,
        frameSha256 = frameSha256,
        assetType = assetType,
        strategyId = strategyId,
        strategyName = strategyName,
        screenshotLocalPath = screenshotLocalPath,
        sessionContextSummary = sessionContextSummary,
        attemptCount = attemptCount,
        lastError = lastError,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
    )

    companion object {
        fun fromDomain(event: AutoBacktestRetryEvent, resolvedId: String, now: Long): AutoBacktestRetryEntity =
            AutoBacktestRetryEntity(
                id = resolvedId,
                frameSha256 = event.frameSha256.trim().take(128),
                assetType = AssetType.fromString(event.assetType).code,
                strategyId = event.strategyId.trim().take(128),
                strategyName = event.strategyName.trim().take(80),
                screenshotLocalPath = event.screenshotLocalPath.trim().take(1000),
                sessionContextSummary = event.sessionContextSummary.take(2000),
                attemptCount = event.attemptCount.coerceAtLeast(0),
                lastError = event.lastError.take(500),
                createdAtMillis = event.createdAtMillis.takeIf { it > 0L } ?: now,
                updatedAtMillis = now,
            )
    }
}

@Dao
interface AutoBacktestRetryDao {
    @Query("SELECT * FROM auto_backtest_retry_queue ORDER BY createdAtMillis ASC")
    fun observeAll(): Flow<List<AutoBacktestRetryEntity>>

    @Query("SELECT * FROM auto_backtest_retry_queue ORDER BY createdAtMillis ASC")
    suspend fun getAll(): List<AutoBacktestRetryEntity>

    @Query("SELECT * FROM auto_backtest_retry_queue WHERE frameSha256 = :sha LIMIT 1")
    suspend fun findBySha(sha: String): AutoBacktestRetryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AutoBacktestRetryEntity)

    @Query("DELETE FROM auto_backtest_retry_queue WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [
        TradeEntity::class,
        TradeExitEntity::class,
        TradeScreenshotEntity::class,
        ExtractionRecordEntity::class,
        TradeNoteEntity::class,
        StrategyEntity::class,
        UserSettingsEntity::class,
        ScreenshotExtractionCacheEntity::class,
        CsvImportHistoryEntity::class,
        PendingReviewTradeEntity::class,
        AutoBacktestRetryEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
@TypeConverters(GoldEdgeTypeConverters::class)
abstract class GoldEdgeDatabase : RoomDatabase() {
    abstract fun tradeDao(): TradeDao
    abstract fun tradeExitDao(): TradeExitDao
    abstract fun tradeScreenshotDao(): TradeScreenshotDao
    abstract fun extractionRecordDao(): ExtractionRecordDao
    abstract fun tradeNoteDao(): TradeNoteDao
    abstract fun strategyDao(): StrategyDao
    abstract fun userSettingsDao(): UserSettingsDao
    abstract fun screenshotExtractionCacheDao(): ScreenshotExtractionCacheDao
    abstract fun csvImportHistoryDao(): CsvImportHistoryDao
    abstract fun pendingReviewTradeDao(): PendingReviewTradeDao
    abstract fun autoBacktestRetryDao(): AutoBacktestRetryDao

    companion object {
        private const val DATABASE_NAME = "gold_edge_backtesting.db"

        /**
         * Safe non-destructive migration from v1 to v2.
         * Preserves 100% of existing trades, strategies, and user settings.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN timeframe TEXT NOT NULL DEFAULT 'M15'")
                db.execSQL("ALTER TABLE trades ADD COLUMN lifecycleStatus TEXT NOT NULL DEFAULT 'CLOSED'")
                db.execSQL("ALTER TABLE trades ADD COLUMN initialPositionSize REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE trades ADD COLUMN mistakes TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN tradeQuality TEXT NOT NULL DEFAULT 'A'")
                db.execSQL("ALTER TABLE trades ADD COLUMN emotionalState TEXT NOT NULL DEFAULT 'Calm'")

                db.execSQL("ALTER TABLE strategies ADD COLUMN exitRules TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE strategies ADD COLUMN notes TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trade_exits` (
                        `id` TEXT NOT NULL,
                        `tradeId` TEXT NOT NULL,
                        `sequenceOrder` INTEGER NOT NULL,
                        `closedVolume` REAL NOT NULL,
                        `closedFraction` REAL NOT NULL,
                        `exitPrice` REAL NOT NULL,
                        `exitEpochMillis` INTEGER NOT NULL,
                        `exitDateIst` TEXT NOT NULL,
                        `exitTimeIst` TEXT NOT NULL,
                        `individualExitR` REAL NOT NULL,
                        `weightedRContribution` REAL NOT NULL,
                        `realizedPnl` REAL NOT NULL,
                        `exitReason` TEXT NOT NULL,
                        `auditNote` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`tradeId`) REFERENCES `trades`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trade_exits_tradeId` ON `trade_exits` (`tradeId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trade_screenshots` (
                        `id` TEXT NOT NULL,
                        `tradeId` TEXT NOT NULL,
                        `localPath` TEXT NOT NULL,
                        `stage` TEXT NOT NULL,
                        `sha256Hash` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `widthPx` INTEGER NOT NULL,
                        `heightPx` INTEGER NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `caption` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`tradeId`) REFERENCES `trades`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trade_screenshots_tradeId` ON `trade_screenshots` (`tradeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trade_screenshots_sha256Hash` ON `trade_screenshots` (`sha256Hash`)")
            }
        }

        /**
         * Safe non-destructive migration from v2 to v3 (Part 12).
         * Adds 9-category tradeClassification, Break Even / Trailing SL tracking,
         * Gross/Costs/Net P&L and Net R fields, extraction_records audit table, and trade_notes table
         * while preserving 100% of existing trades, partial exits, screenshots, strategies, and settings.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN tradeClassification TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN stopLossMovedToBe INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE trades ADD COLUMN breakEvenSlPrice REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN trailingStopLoss REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN grossRealizedPnl REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN commission REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE trades ADD COLUMN swap REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE trades ADD COLUMN otherCosts REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE trades ADD COLUMN netRealizedPnl REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN netRMultiple REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN marketConditions TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN screenshotTimezoneConfirmed INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trades_strategyId` ON `trades` (`strategyId`)")

                db.execSQL("ALTER TABLE trade_exits ADD COLUMN isBreakEvenExit INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE trade_exits ADD COLUMN exitType TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `extraction_records` (
                        `id` TEXT NOT NULL,
                        `tradeId` TEXT NOT NULL,
                        `screenshotId` TEXT NOT NULL,
                        `modelUsed` TEXT NOT NULL,
                        `passCount` INTEGER NOT NULL,
                        `rawJsonPayload` TEXT NOT NULL,
                        `extractedFieldsCount` INTEGER NOT NULL,
                        `calculatedFieldsCount` INTEGER NOT NULL,
                        `missingFieldsCount` INTEGER NOT NULL,
                        `conflictCount` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`tradeId`) REFERENCES `trades`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_extraction_records_tradeId` ON `extraction_records` (`tradeId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trade_notes` (
                        `id` TEXT NOT NULL,
                        `tradeId` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`tradeId`) REFERENCES `trades`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trade_notes_tradeId` ON `trade_notes` (`tradeId`)")
            }
        }

        /**
         * Safe non-destructive migration from v3 to v4 (Quantum Titanium X).
         * Adds SHA-256 verified Gemini screenshot extraction cache table to avoid redundant network
         * calls while preserving 100% of existing trades, partial exits, screenshots, strategies, and settings.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `screenshot_extraction_cache` (
                        `cacheKey` TEXT NOT NULL,
                        `sha256Hash` TEXT NOT NULL,
                        `stage` TEXT NOT NULL,
                        `modelUsed` TEXT NOT NULL,
                        `passCount` INTEGER NOT NULL,
                        `rawJsonPayload` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_screenshot_extraction_cache_sha256Hash` ON `screenshot_extraction_cache` (`sha256Hash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_screenshot_extraction_cache_createdAtMillis` ON `screenshot_extraction_cache` (`createdAtMillis`)")
            }
        }

        /**
         * Safe non-destructive migration from v4 to v5.
         * Adds achieved R:R status/raw tracking, non-monetary CSV flag, and csv_import_history audit log
         * while preserving 100% of existing trades, partial exits, screenshots, strategies, and settings.
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN achievedRrRaw TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN achievedRrValue REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN achievedRrStatus TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN netRValue REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN hasMonetaryPnl INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE trades ADD COLUMN originalResultText TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `csv_import_history` (
                        `id` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `importedAtEpochMillis` INTEGER NOT NULL,
                        `importedDateIst` TEXT NOT NULL,
                        `importedTimeIst` TEXT NOT NULL,
                        `totalRowsFound` INTEGER NOT NULL,
                        `importedCount` INTEGER NOT NULL,
                        `skippedDuplicatesCount` INTEGER NOT NULL,
                        `invalidCount` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_csv_import_history_importedAtEpochMillis` ON `csv_import_history` (`importedAtEpochMillis`)")
            }
        }

        /**
         * Safe non-destructive migration from v5 to v6 (AI Auto Backtesting + BTC Asset Isolation).
         * Adds assetType, targetPrice, riskRewardDisplay, uniqueFingerprint, and sourceType on trades,
         * assetType on strategies, pending_review_trades table, and auto_backtest_retry_queue table
         * while preserving 100% of existing Gold/XAUUSD trades, exits, screenshots, strategies, and settings.
         */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN assetType TEXT NOT NULL DEFAULT 'GOLD'")
                db.execSQL("ALTER TABLE trades ADD COLUMN targetPrice REAL")
                db.execSQL("ALTER TABLE trades ADD COLUMN riskRewardDisplay TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN uniqueFingerprint TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE trades ADD COLUMN sourceType TEXT NOT NULL DEFAULT 'MANUAL'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trades_assetType` ON `trades` (`assetType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trades_uniqueFingerprint` ON `trades` (`uniqueFingerprint`)")

                db.execSQL("ALTER TABLE strategies ADD COLUMN assetType TEXT NOT NULL DEFAULT 'GOLD'")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_review_trades` (
                        `id` TEXT NOT NULL,
                        `uniqueFingerprint` TEXT NOT NULL,
                        `assetType` TEXT NOT NULL,
                        `instrument` TEXT NOT NULL,
                        `strategyId` TEXT NOT NULL,
                        `strategyName` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `entryPrice` REAL,
                        `exitPrice` REAL,
                        `targetPrice` REAL,
                        `stopLoss` REAL,
                        `entryDateIst` TEXT NOT NULL,
                        `entryTimeIst` TEXT NOT NULL,
                        `exitDateIst` TEXT NOT NULL,
                        `exitTimeIst` TEXT NOT NULL,
                        `holdingDurationSeconds` INTEGER NOT NULL,
                        `riskRewardDisplay` TEXT NOT NULL,
                        `actualPnl` REAL,
                        `achievedRrRaw` TEXT NOT NULL,
                        `confidence` REAL NOT NULL,
                        `fieldProvenanceSummary` TEXT NOT NULL,
                        `missingFields` TEXT NOT NULL,
                        `conflictNotes` TEXT NOT NULL,
                        `rawAiPayload` TEXT NOT NULL,
                        `screenshotPath` TEXT,
                        `reviewReason` TEXT NOT NULL,
                        `reviewStatus` TEXT NOT NULL,
                        `detectedAtMillis` INTEGER NOT NULL,
                        `detectedDateIst` TEXT NOT NULL,
                        `detectedTimeIst` TEXT NOT NULL,
                        `sourceModel` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_review_trades_detectedAtMillis` ON `pending_review_trades` (`detectedAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_review_trades_uniqueFingerprint` ON `pending_review_trades` (`uniqueFingerprint`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_review_trades_reviewStatus` ON `pending_review_trades` (`reviewStatus`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `auto_backtest_retry_queue` (
                        `id` TEXT NOT NULL,
                        `frameSha256` TEXT NOT NULL,
                        `assetType` TEXT NOT NULL,
                        `strategyId` TEXT NOT NULL,
                        `strategyName` TEXT NOT NULL,
                        `screenshotLocalPath` TEXT NOT NULL,
                        `sessionContextSummary` TEXT NOT NULL,
                        `attemptCount` INTEGER NOT NULL,
                        `lastError` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_auto_backtest_retry_queue_frameSha256` ON `auto_backtest_retry_queue` (`frameSha256`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_auto_backtest_retry_queue_createdAtMillis` ON `auto_backtest_retry_queue` (`createdAtMillis`)")
            }
        }

        @Volatile
        private var instance: GoldEdgeDatabase? = null

        fun getInstance(context: Context): GoldEdgeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GoldEdgeDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}
