package com.example.data

import android.content.Context
import com.example.R
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class GoldEdgeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "User must be signed in with Google before accessing Firestore."
        }
        return uid
    }

    private fun tradesCollection(uid: String) =
        db.collection("users").document(uid).collection("trades")

    private fun strategiesCollection(uid: String) =
        db.collection("users").document(uid).collection("strategies")

    private fun settingsDocument(uid: String) =
        db.collection("users").document(uid).collection("settings").document("preferences")

    // --- Real-Time Observations ---

    fun observeTrades(userId: String): Flow<List<Trade>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/trades"
        emitAll(
            tradesCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Trade::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeStrategies(userId: String): Flow<List<Strategy>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/strategies"
        emitAll(
            strategiesCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Strategy::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSettings(userId: String): Flow<UserSettings> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/settings/preferences"
        emitAll(
            settingsDocument(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        ) ?: UserSettings(userId = uid)
                    } else {
                        UserSettings(userId = uid)
                    }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    // --- Trade CRUD ---

    suspend fun addTrade(trade: Trade): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trades"
        return try {
            val uid = requireUserId()
            require(trade.exitEpochMillis >= trade.entryEpochMillis) {
                "Exit timestamp cannot be earlier than entry timestamp."
            }
            val docRef = tradesCollection(uid).document()
            docPath = docRef.path
            docRef.set(trade.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTrade(tradeId: String, trade: Trade): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trades/$tradeId"
        return try {
            val uid = requireUserId()
            require(tradeId.isNotBlank()) { "Trade ID cannot be blank." }
            require(trade.exitEpochMillis >= trade.entryEpochMillis) {
                "Exit timestamp cannot be earlier than entry timestamp."
            }
            val docRef = tradesCollection(uid).document(tradeId)
            docPath = docRef.path
            docRef.update(trade.toUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTrade(tradeId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trades/$tradeId"
        return try {
            val uid = requireUserId()
            require(tradeId.isNotBlank()) { "Trade ID cannot be blank." }
            val docRef = tradesCollection(uid).document(tradeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun batchImportTrades(trades: List<Trade>): Result<Int> {
        val uidPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/trades"
        return try {
            val uid = requireUserId()
            var imported = 0
            // Chunk in groups of 400 to stay strictly within Firestore 500-write batch limit
            trades.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { trade ->
                    val docRef = tradesCollection(uid).document()
                    batch.set(docRef, trade.toCreateMap(uid))
                    imported++
                }
                batch.commit().await()
            }
            Result.success(imported)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, uidPath)
            Result.failure(e)
        }
    }

    // --- Strategy CRUD ---

    suspend fun addStrategy(strategy: Strategy): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/strategies"
        return try {
            val uid = requireUserId()
            require(strategy.name.isNotBlank()) { "Strategy name is required." }
            val docRef = strategiesCollection(uid).document()
            docPath = docRef.path
            docRef.set(strategy.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateStrategy(strategyId: String, strategy: Strategy): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/strategies/$strategyId"
        return try {
            val uid = requireUserId()
            require(strategyId.isNotBlank()) { "Strategy ID cannot be blank." }
            require(strategy.name.isNotBlank()) { "Strategy name is required." }
            val docRef = strategiesCollection(uid).document(strategyId)
            docPath = docRef.path
            docRef.update(strategy.toUpdateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteStrategy(strategyId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/strategies/$strategyId"
        return try {
            val uid = requireUserId()
            require(strategyId.isNotBlank()) { "Strategy ID cannot be blank." }
            val docRef = strategiesCollection(uid).document(strategyId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- Settings Save (Create or Partial Update preserving createdAt) ---

    suspend fun saveSettings(settings: UserSettings): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/preferences"
        return try {
            val uid = requireUserId()
            val docRef = settingsDocument(uid)
            docPath = docRef.path
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(settings.toUpdateMap()).await()
            } else {
                docRef.set(settings.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
