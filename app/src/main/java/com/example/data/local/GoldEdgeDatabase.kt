package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.model.BreakevenMode
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.TimeBucketMode
import com.example.model.Trade
import com.example.model.TradeDirection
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
    ],
)
data class TradeEntity(
    @PrimaryKey val id: String,
    val tradeCode: String,
    val instrument: String,
    val strategyId: String,
    val strategyName: String,
    val setupName: String,
    val direction: String,
    val status: String,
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
    val mfe: Double?,
    val mae: Double?,
    val riskAmount: Double,
    val riskPercent: Double,
    val rewardAmount: Double,
    val actualPnl: Double,
    val rMultiple: Double,
    val plannedRR: Double,
    val realizedRR: Double,
    val sessionName: String,
    val entryReason: String,
    val exitReason: String,
    val notes: String,
    val ruleFollowed: Boolean,
    val screenshotUri: String?,
    val tags: List<String>,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toDomain(): Trade = Trade(
        id = id,
        tradeCode = tradeCode,
        instrument = instrument,
        strategyId = strategyId,
        strategyName = strategyName,
        setupName = setupName,
        direction = direction,
        status = status,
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
        mfe = mfe,
        mae = mae,
        riskAmount = riskAmount,
        riskPercent = riskPercent,
        rewardAmount = rewardAmount,
        actualPnl = actualPnl,
        rMultiple = rMultiple,
        plannedRR = plannedRR,
        realizedRR = realizedRR,
        sessionName = sessionName,
        entryReason = entryReason,
        exitReason = exitReason,
        notes = notes,
        ruleFollowed = ruleFollowed,
        screenshotUri = screenshotUri,
        tags = tags,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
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
            return TradeEntity(
                id = resolvedId,
                tradeCode = trade.tradeCode.trim().take(40).ifBlank { "GE-0001" },
                instrument = trade.instrument.trim().take(20).ifBlank { "XAUUSD" },
                strategyId = trade.strategyId.trim().take(128),
                strategyName = trade.strategyName.trim().take(80).ifBlank { "Default Gold Strategy" },
                setupName = trade.setupName.trim().take(100),
                direction = TradeDirection.fromString(trade.direction).name,
                status = TradeStatus.fromString(trade.status).name,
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
                mfe = trade.mfe,
                mae = trade.mae,
                riskAmount = trade.riskAmount.coerceAtLeast(0.0),
                riskPercent = trade.riskPercent.coerceIn(0.0, 100.0),
                rewardAmount = trade.rewardAmount.coerceAtLeast(0.0),
                actualPnl = trade.actualPnl,
                rMultiple = trade.rMultiple,
                plannedRR = trade.plannedRR.coerceAtLeast(0.0),
                realizedRR = trade.realizedRR,
                sessionName = trade.sessionName.trim().take(40).ifBlank { SessionKey.CUSTOM.code },
                entryReason = trade.entryReason.trim().take(500),
                exitReason = trade.exitReason.trim().take(500),
                notes = trade.notes.trim().take(2000),
                ruleFollowed = trade.ruleFollowed,
                screenshotUri = trade.screenshotUri?.trim()?.take(1000)?.takeIf { it.isNotBlank() },
                tags = trade.tags.map { it.trim() }.filter { it.isNotBlank() }.take(15),
                createdAtMillis = createdAt,
                updatedAtMillis = updatedAt,
            )
        }
    }
}

@Entity(tableName = "strategies")
data class StrategyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val setupRules: String,
    val riskParameters: String,
    val defaultRiskPercent: Double,
    val defaultPlannedRR: Double,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toDomain(): Strategy = Strategy(
        id = id,
        name = name,
        description = description,
        setupRules = setupRules,
        riskParameters = riskParameters,
        defaultRiskPercent = defaultRiskPercent,
        defaultPlannedRR = defaultPlannedRR,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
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
            riskParameters = strategy.riskParameters.trim().take(500),
            defaultRiskPercent = strategy.defaultRiskPercent.coerceIn(0.0, 100.0),
            defaultPlannedRR = strategy.defaultPlannedRR.coerceIn(0.0, 100.0),
            createdAtMillis = createdAt,
            updatedAtMillis = updatedAt,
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
    val contractMultiplier: Double = 1.0,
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
    val winRateDenominatorMode: String = WinRateDenominatorMode.ALL_TRADES.name,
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrade(trade: TradeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrades(trades: List<TradeEntity>)

    @Query("DELETE FROM trades WHERE id = :id")
    suspend fun deleteTradeById(id: String)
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

@Database(
    entities = [
        TradeEntity::class,
        StrategyEntity::class,
        UserSettingsEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(GoldEdgeTypeConverters::class)
abstract class GoldEdgeDatabase : RoomDatabase() {
    abstract fun tradeDao(): TradeDao
    abstract fun strategyDao(): StrategyDao
    abstract fun userSettingsDao(): UserSettingsDao

    companion object {
        private const val DATABASE_NAME = "gold_edge_backtesting.db"

        @Volatile
        private var instance: GoldEdgeDatabase? = null

        fun getInstance(context: Context): GoldEdgeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GoldEdgeDatabase::class.java,
                    DATABASE_NAME,
                ).build().also { instance = it }
            }
        }
    }
}
