package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.analytics.AchievedRrStatus
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.analytics.RiskRewardParser
import com.example.data.CsvBackupManager
import com.example.data.GoldEdgeRepository
import com.example.data.local.CsvImportHistoryDao
import com.example.data.local.CsvImportHistoryEntity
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
import com.example.model.CsvImportHistory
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Comprehensive verification of:
 * 1. Achieved Risk-to-Reward analytics (Average, Highest, Lowest, Valid Count, Missing/Invalid Count,
 *    Valid %, Average Net R strict gate -> "Insufficient Data", Planned vs Achieved separation, > 1:20 outliers).
 * 2. Flexible CSV Backtest Importer (delimiters, BOM, quotes, manual column mapping, IST 2-digit/4-digit dates,
 *    dot-decimal times 7.5/7.34, hold durations, PROFIT/LOSS/BREAKEVEN normalization, malformed R:R preservation,
 *    duplicate detection on non-monetary & monetary trades, large 2500-row CSV throughput).
 * 3. Non-destructive Room v4 -> v5 migration contract, entity round-trip, and repository CSV batch + history persistence.
 */
class RiskRewardAndCsvImportTest {

    private val xauusdPdfRepresentativeCsv = """
        DATE,DAY,RESULT,ENTRY TIME,HOLD TIME,EXIT TIME,RTR ACHIVE
        30/09/25,TUESDAY,PROFIT,7.34,15m,7.49,1:2.64
        03/10/25,FRIDAY,PROFIT,7.5,94m,9.24,1:2
        15/10/25,WEDNESDAY,LOSS,8.15,10m,8.25,
        06/11/2025,THURSDAY,PROFIT,8.11,23m,8.34,1:2.38
        05/12/25,FRIDAY,BREAKEVEN,7.2,40m,8,
        05/12/25,FRIDAY,PROFIT,8.05,19m,8.24,1:2.3
        30/01/26,FRIDAY,PROFIT,8.12,20m,8.32,1.:2.85
        12/02/26,THURSDAY,PROFIT,9.28,28m,9.56,1:25.5
        17/02/26,TUESDAY,PROFIT,8.08,21m,8.29,1:2.
        03/08/2026,MONDAY,PROFIT,6.31,24m,6.55,1.3.8
        28/09/26,MONDAY,PROFIT,7.31,46m,8.17,1.4.75
        01/10/2026,THURSDAY,BREAKEVEN,8.16,81m,9.37,
    """.trimIndent()

    @Test
    fun `dot decimal times, 2-digit years, and hold durations parse accurately in IST`() {
        assertEquals("2025-09-30", IstTimeEngine.normalizeDateString("30/09/25"))
        assertEquals("2025-11-06", IstTimeEngine.normalizeDateString("06/11/2025"))
        assertEquals("2026-08-03", IstTimeEngine.normalizeDateString("03/08/2026"))

        // Excel/Sheets trailing-zero drop: 7.5 = 07:50:00, 7.2 = 07:20:00, 8 = 08:00:00, 7.34 = 07:34:00
        assertEquals(Triple(7, 50, 0), IstTimeEngine.parseFlexibleCsvTimeToHms("7.5"))
        assertEquals(Triple(7, 20, 0), IstTimeEngine.parseFlexibleCsvTimeToHms("7.2"))
        assertEquals(Triple(8, 0, 0), IstTimeEngine.parseFlexibleCsvTimeToHms("8"))
        assertEquals(Triple(7, 34, 0), IstTimeEngine.parseFlexibleCsvTimeToHms("7.34"))
        assertEquals(Triple(6, 8, 0), IstTimeEngine.parseFlexibleCsvTimeToHms("6.08"))
        assertEquals(Triple(10, 8, 0), IstTimeEngine.parseFlexibleCsvTimeToHms("10.08"))

        assertEquals(94L * 60L, IstTimeEngine.parseHoldDurationSeconds("94m"))
        assertEquals(5400L, IstTimeEngine.parseHoldDurationSeconds("1h 30m"))
        assertEquals(45L, IstTimeEngine.parseHoldDurationSeconds("45s"))
    }

    @Test
    fun `risk reward parser flags malformed values without coercing and detects outliers`() {
        val valid = RiskRewardParser.parseAchievedRr("1:2.64")
        assertEquals(AchievedRrStatus.VALID, valid.status)
        assertEquals(2.64, valid.value!!, 1e-6)
        assertFalse(valid.isOutlier)

        val outlier = RiskRewardParser.parseAchievedRr("1:25.5")
        assertEquals(AchievedRrStatus.VALID, outlier.status)
        assertEquals(25.5, outlier.value!!, 1e-6)
        assertTrue(outlier.isOutlier)

        val missing = RiskRewardParser.parseAchievedRr("  ")
        assertEquals(AchievedRrStatus.MISSING, missing.status)
        assertNull(missing.value)

        listOf("1.:2.85", "1:2.", "1.3.8", "1.4.75", "1:0", "abc").forEach { bad ->
            val parsed = RiskRewardParser.parseAchievedRr(bad)
            assertEquals("Expected INVALID for '$bad'", AchievedRrStatus.INVALID, parsed.status)
            assertNull("Expected null value for '$bad'", parsed.value)
            assertEquals(bad, parsed.rawText)
        }
    }

    @Test
    fun `CSV preview and Risk-to-Reward analytics handle real XAUUSD dataset with honest Net R gate`() {
        val settings = UserSettings()
        val preview = CsvBackupManager.parseCsvForPreview(
            csvContent = xauusdPdfRepresentativeCsv,
            existingTrades = emptyList(),
            settings = settings,
            fileName = "xauusd_strategy.csv",
        )

        assertEquals(12, preview.totalRecordsFound)
        assertEquals(12, preview.validNonDuplicateTrades.size)
        assertEquals(0, preview.duplicateCount)
        assertEquals(0, preview.invalidCount)
        assertEquals(4, preview.invalidRrCount)

        val importedTrades = preview.validNonDuplicateTrades
        assertEquals(12, importedTrades.size)

        val lossRow = importedTrades[2]
        assertEquals(TradeStatus.LOSS.name, lossRow.status)
        assertEquals("LOSS", lossRow.originalResultText)
        assertFalse(lossRow.hasMonetaryPnl)
        assertEquals(0.0, lossRow.actualPnl, 1e-6)

        val beRow = importedTrades[4]
        assertEquals(TradeStatus.BREAKEVEN.name, beRow.status)
        assertEquals("07:20:00", beRow.entryTimeIst)
        assertEquals("08:00:00", beRow.exitTimeIst)

        val profitSameDayRow = importedTrades[5]
        assertEquals(TradeStatus.WIN.name, profitSameDayRow.status)
        assertEquals("PROFIT", profitSameDayRow.originalResultText)

        val malformedRow = importedTrades[6]
        assertEquals("1.:2.85", malformedRow.achievedRrRaw)
        assertEquals(AchievedRrStatus.INVALID.name, malformedRow.achievedRrStatus)
        assertNull(malformedRow.achievedRrValue)

        val snapshot = AnalyticsEngine.computeFullAnalytics(importedTrades, settings)
        val rr = snapshot.riskRewardAnalytics

        assertEquals(12, rr.totalTradesCount)
        assertEquals(5, rr.validRrCount)
        assertEquals(3, rr.missingRrCount)
        assertEquals(4, rr.invalidRrCount)
        assertEquals(7, rr.missingRrCount + rr.invalidRrCount)
        assertEquals((5.0 / 12.0) * 100.0, rr.validRrPercentage, 1e-4)

        val expectedAvg = (2.64 + 2.0 + 2.38 + 2.3 + 25.5) / 5.0
        assertEquals(expectedAvg, rr.averageAchievedRR!!, 1e-6)
        assertEquals(25.5, rr.highestAchievedRR!!, 1e-6)
        assertEquals(2.0, rr.lowestAchievedRR!!, 1e-6)
        assertEquals(1, rr.outlierTradesCount)
        assertEquals(5, rr.flaggedTrades.size)

        // Strict Net R integrity gate: LOSS and BREAKEVEN rows have NO confirmed Net R -> Insufficient Data!
        assertFalse(rr.netRSufficientData)
        assertNull(rr.averageNetR)

        // Planned R:R is completely separate (0 on these CSV rows -> null, not leaking into Achieved R:R)
        assertNull(rr.averagePlannedRR)
    }

    @Test
    fun `Average Net R displays only when all resolved trades confirm Net R and reacts to edit and delete`() {
        val e1 = IstTimeEngine.parseIstDateTime("2026-05-01", "10:00:00")!!
        val x1 = IstTimeEngine.parseIstDateTime("2026-05-01", "10:30:00")!!
        val baseTrades = listOf(
            Trade(
                id = "T1", tradeCode = "T1", direction = TradeDirection.BUY.name,
                status = TradeStatus.WIN.name,
                entryEpochMillis = e1.epochMillis, exitEpochMillis = x1.epochMillis,
                entryDateIst = e1.dateString, entryTimeIst = e1.timeString,
                exitDateIst = x1.dateString, exitTimeIst = x1.timeString,
                riskAmount = 100.0, actualPnl = 250.0, rMultiple = 2.5,
                plannedRR = 3.0, realizedRR = 2.5, hasMonetaryPnl = true,
            ),
            Trade(
                id = "T2", tradeCode = "T2", direction = TradeDirection.SELL.name,
                status = TradeStatus.LOSS.name,
                entryEpochMillis = e1.epochMillis + 3600_000L, exitEpochMillis = x1.epochMillis + 3600_000L,
                entryDateIst = e1.dateString, entryTimeIst = "11:00:00",
                exitDateIst = x1.dateString, exitTimeIst = "11:30:00",
                riskAmount = 100.0, actualPnl = -100.0, rMultiple = -1.0,
                plannedRR = 2.0, realizedRR = -1.0, hasMonetaryPnl = true,
            ),
            Trade(
                id = "T3", tradeCode = "T3", direction = TradeDirection.BUY.name,
                status = TradeStatus.BREAKEVEN.name,
                entryEpochMillis = e1.epochMillis + 7200_000L, exitEpochMillis = x1.epochMillis + 7200_000L,
                entryDateIst = e1.dateString, entryTimeIst = "12:00:00",
                exitDateIst = x1.dateString, exitTimeIst = "12:30:00",
                riskAmount = 100.0, actualPnl = 0.0, rMultiple = 0.0,
                plannedRR = 2.0, realizedRR = 0.0, hasMonetaryPnl = true,
            ),
        )

        val settings = UserSettings()
        val rrFull = AnalyticsEngine.computeFullAnalytics(baseTrades, settings).riskRewardAnalytics
        assertTrue(rrFull.netRSufficientData)
        assertEquals(0.5, rrFull.averageNetR!!, 1e-6)
        assertEquals(2.5, rrFull.averageAchievedRR!!, 1e-6)
        assertEquals((3.0 + 2.0 + 2.0) / 3.0, rrFull.averagePlannedRR!!, 1e-6)

        val edited = baseTrades.filterNot { it.id == "T2" }.map {
            if (it.id == "T1") it.copy(realizedRR = 4.0, rMultiple = 4.0, actualPnl = 400.0) else it
        }
        val rrAfter = AnalyticsEngine.computeFullAnalytics(edited, settings).riskRewardAnalytics
        assertEquals(4.0, rrAfter.averageAchievedRR!!, 1e-6)
        assertEquals(2.0, rrAfter.averageNetR!!, 1e-6)
    }

    @Test
    fun `CSV importer handles BOM, semicolon, tab, quotes, manual mapping, and duplicate detection`() {
        val settings = UserSettings()

        val semiCsv = "\uFEFFDATE;DAY;RESULT;\"ENTRY TIME\";HOLD TIME;EXIT TIME;RTR ACHIVE\n" +
            "30/09/25;TUESDAY;PROFIT;7.34;15m;7.49;1:2.64\n" +
            "03/10/25;FRIDAY;PROFIT;7.5;94m;9.24;1:2\n"
        val pSemi = CsvBackupManager.parseCsvForPreview(semiCsv, emptyList(), settings)
        assertEquals(';', pSemi.delimiterUsed)
        assertEquals(2, pSemi.validNonDuplicateTrades.size)

        val existing = pSemi.validNonDuplicateTrades
        val pReimport = CsvBackupManager.parseCsvForPreview(semiCsv, existing, settings)
        assertEquals(2, pReimport.duplicateCount)
        assertEquals(0, pReimport.validNonDuplicateTrades.size)

        val customCsv = "DATE\tOUTCOME\tIN\tOUT\tCUSTOM_RATIO\n12/02/26\tPROFIT\t9.28\t9.56\t1:3.5\n"
        val autoParsed = CsvBackupManager.parseCsvForPreview(customCsv, emptyList(), settings)
        assertEquals('\t', autoParsed.delimiterUsed)
        val remapped = CsvBackupManager.parseCsvForPreview(
            csvContent = customCsv,
            existingTrades = emptyList(),
            settings = settings,
            customMapping = mapOf(
                CsvBackupManager.CsvTargetField.DATE to 0,
                CsvBackupManager.CsvTargetField.RESULT to 1,
                CsvBackupManager.CsvTargetField.ENTRY_TIME to 2,
                CsvBackupManager.CsvTargetField.EXIT_TIME to 3,
                CsvBackupManager.CsvTargetField.RTR_ACHIEVE to 4,
            ),
        )
        assertEquals(1, remapped.validNonDuplicateTrades.size)
        assertEquals(3.5, remapped.validNonDuplicateTrades.first().achievedRrValue!!, 1e-6)
    }

    @Test
    fun `CSV importer handles invalid dates, missing headers, empty files, and 2500 rows cleanly`() {
        val settings = UserSettings()

        val emptyPreview = CsvBackupManager.parseCsvForPreview("   \n  ", emptyList(), settings)
        assertEquals(0, emptyPreview.totalRecordsFound)

        val badDatesCsv = "DATE,RESULT,ENTRY TIME,EXIT TIME,RTR ACHIVE\n" +
            "99/99/99,PROFIT,7.34,7.49,1:2\n" +
            ",LOSS,8.15,8.25,\n"
        val badPreview = CsvBackupManager.parseCsvForPreview(badDatesCsv, emptyList(), settings)
        assertEquals(2, badPreview.invalidCount)
        assertEquals(2, badPreview.invalidDateCount)
        assertEquals(0, badPreview.validNonDuplicateTrades.size)

        val sb = StringBuilder("DATE,DAY,RESULT,ENTRY TIME,HOLD TIME,EXIT TIME,RTR ACHIVE\n")
        for (i in 0 until 2500) {
            val day = (i % 28) + 1
            val month = ((i / 28) % 12) + 1
            val year = 2020 + (i / (28 * 12))
            val dd = day.toString().padStart(2, '0')
            val mm = month.toString().padStart(2, '0')
            val min = (i % 40) + 10
            sb.append("$dd/$mm/$year,MONDAY,PROFIT,08:$min,10m,08:${min + 10},1:2.5\n")
        }
        val largePreview = CsvBackupManager.parseCsvForPreview(sb.toString(), emptyList(), settings)
        assertEquals(2500, largePreview.totalRecordsFound)
        assertEquals(2500, largePreview.validNonDuplicateTrades.size)
    }

    @Test
    fun `Room v4 to v5 migration SQL is non-destructive and repository persists CSV batch and history`() = runTest {
        // 1. Verify MIGRATION_4_5 SQL statements are strictly non-destructive additive DDL
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        assertEquals(4, GoldEdgeDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, GoldEdgeDatabase.MIGRATION_4_5.endVersion)
        GoldEdgeDatabase.MIGRATION_4_5.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ALTER TABLE trades ADD COLUMN achievedRrRaw") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE trades ADD COLUMN achievedRrValue") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE trades ADD COLUMN achievedRrStatus") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE trades ADD COLUMN netRValue") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE trades ADD COLUMN hasMonetaryPnl") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE trades ADD COLUMN originalResultText") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE trades ADD COLUMN importBatchId") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `csv_import_history`") })
        assertFalse(executedSql.any { it.contains("DROP TABLE", ignoreCase = true) || it.contains("DELETE FROM", ignoreCase = true) })

        // 2. Verify repository batch import & CSV history persistence using in-memory DAOs
        val tradeDao = InMemoryTradeDao()
        val historyDao = InMemoryCsvImportHistoryDao()
        val repo = GoldEdgeRepository(
            tradeDao = tradeDao,
            tradeExitDao = InMemoryTradeExitDao(),
            tradeScreenshotDao = InMemoryTradeScreenshotDao(),
            strategyDao = InMemoryStrategyDao(),
            userSettingsDao = InMemoryUserSettingsDao(),
            csvImportHistoryDao = historyDao,
        )

        val preview = CsvBackupManager.parseCsvForPreview(xauusdPdfRepresentativeCsv, emptyList(), UserSettings())
        val history = CsvImportHistory(
            id = "batch_1",
            fileName = "xauusd.csv",
            importedAtEpochMillis = 1760100000000L,
            importedDateIst = "2025-10-10",
            importedTimeIst = "10:00:00",
            totalRowsFound = preview.totalRecordsFound,
            importedCount = preview.validNonDuplicateTrades.size,
            skippedDuplicatesCount = preview.duplicateCount,
            invalidCount = preview.invalidCount,
            status = "IMPORTED WITH WARNINGS",
            notes = "${preview.invalidRrCount} invalid R:R flagged",
        )
        val res = repo.importCsvBatchWithHistory(preview.validNonDuplicateTrades, history)
        assertTrue(res.isSuccess)
        assertEquals(12, res.getOrThrow())

        val storedTrades = repo.observeTrades().first()
        assertEquals(12, storedTrades.size)
        assertTrue(storedTrades.none { it.hasMonetaryPnl })
        assertTrue(storedTrades.any { it.achievedRrRaw == "1.:2.85" && it.achievedRrStatus == AchievedRrStatus.INVALID.name })

        val storedHistory = repo.observeImportHistory().first()
        assertEquals(1, storedHistory.size)
        assertEquals("xauusd.csv", storedHistory.first().fileName)
        assertEquals(12, storedHistory.first().importedCount)
    }

    // --- Minimal In-Memory DAOs ---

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

    private class InMemoryCsvImportHistoryDao : CsvImportHistoryDao {
        private val store = MutableStateFlow<Map<String, CsvImportHistoryEntity>>(emptyMap())
        override fun observeAllHistory(): Flow<List<CsvImportHistoryEntity>> = store.map { it.values.sortedByDescending { h -> h.importedAtEpochMillis } }
        override suspend fun upsertHistory(entry: CsvImportHistoryEntity) { store.value = store.value + (entry.id to entry) }
        override suspend fun getHistoryCount(): Int = store.value.size
    }
}
