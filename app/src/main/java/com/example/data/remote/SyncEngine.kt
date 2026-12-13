package com.example.data.remote

import com.example.core.i18n.MoneyFormatter
import com.example.data.local.HisabDatabase
import com.example.data.local.SyncEntityType
import com.example.data.local.SyncOperation
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncQueueStatus
import com.example.data.local.SyncStatus
import com.example.data.remote.FirestoreMappers.toCreateMap
import com.example.data.remote.FirestoreMappers.toUpdateMap
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class SharedDecisionPayload(
    val nextStatus: String,
    val expectedVersion: Long,
    val proposedAmountPaisa: Long? = null,
    val proposedPaidPaisa: Long? = null,
    val proposedNote: String? = null
)

class SyncConflictException(message: String) : Exception(message)

/**
 * Processes offline Room mutations idempotently into Firestore.
 * Uses deterministic document IDs (UUIDs) so retries never create duplicate records,
 * and checks version/state preconditions on shared transactions to surface conflicts.
 */
class SyncEngine(
    private val localDb: HisabDatabase,
    private val firestore: FirebaseFirestore
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val syncMutex = Mutex()

    suspend fun enqueue(
        ownerUid: String,
        entityType: SyncEntityType,
        entityUuid: String,
        operation: SyncOperation,
        payloadJson: String = "{}"
    ) {
        val now = System.currentTimeMillis()
        if (operation == SyncOperation.DELETE) {
            localDb.syncQueueDao().deleteNonDeleteOpsForEntity(ownerUid, entityUuid)
        }
        val existing = localDb.syncQueueDao().findActiveOp(ownerUid, entityUuid, operation.name)
        val entry = SyncQueueEntity(
            opId = existing?.opId ?: UUID.randomUUID().toString(),
            ownerUid = ownerUid,
            entityType = entityType.name,
            entityUuid = entityUuid,
            operation = operation.name,
            payloadJson = payloadJson,
            status = SyncQueueStatus.QUEUED.name,
            retryCount = existing?.retryCount ?: 0,
            lastError = null,
            createdAtMs = existing?.createdAtMs ?: now,
            updatedAtMs = now
        )
        localDb.syncQueueDao().upsert(entry)
    }

    suspend fun processQueue(ownerUid: String): Result<Int> = syncMutex.withLock {
        if (ownerUid.isBlank()) return Result.success(0)
        val pending = localDb.syncQueueDao().getPendingItems(ownerUid)
        var syncedCount = 0

        for (item in pending) {
            val now = System.currentTimeMillis()
            localDb.syncQueueDao().upsert(item.copy(status = SyncQueueStatus.SYNCING.name, updatedAtMs = now))
            try {
                withTimeout(10_000L) {
                    executeQueueItem(ownerUid, item)
                }
                localDb.syncQueueDao().deleteById(item.opId)
                markLocalEntityStatus(item.entityType, item.entityUuid, SyncStatus.SYNCED)
                syncedCount++
            } catch (e: TimeoutCancellationException) {
                localDb.syncQueueDao().upsert(
                    item.copy(
                        status = SyncQueueStatus.FAILED.name,
                        retryCount = item.retryCount + 1,
                        lastError = "Sync timed out (offline)",
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                markLocalEntityStatus(item.entityType, item.entityUuid, SyncStatus.FAILED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncConflictException) {
                localDb.syncQueueDao().upsert(
                    item.copy(
                        status = SyncQueueStatus.CONFLICT.name,
                        retryCount = item.retryCount + 1,
                        lastError = e.message,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                markLocalEntityStatus(item.entityType, item.entityUuid, SyncStatus.CONFLICT)
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "${item.entityType}/${item.entityUuid}")
                localDb.syncQueueDao().upsert(
                    item.copy(
                        status = SyncQueueStatus.FAILED.name,
                        retryCount = item.retryCount + 1,
                        lastError = e.localizedMessage ?: "Sync error",
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                markLocalEntityStatus(item.entityType, item.entityUuid, SyncStatus.FAILED)
            }
        }
        return Result.success(syncedCount)
    }

    suspend fun retryFailed(ownerUid: String): Result<Int> {
        localDb.syncQueueDao().resetFailedToQueued(ownerUid, System.currentTimeMillis())
        return processQueue(ownerUid)
    }

    suspend fun resolveConflictAcceptRemote(ownerUid: String, queueItem: SyncQueueEntity): Result<Unit> {
        return try {
            if (queueItem.entityType == SyncEntityType.SHARED_TX.name) {
                val snap = firestore.collection("shared_transactions").document(queueItem.entityUuid).get().await()
                val data = snap.data
                if (data != null) {
                    val remote = FirestoreMappers.mapSharedTxFromDoc(snap.id, data)
                    localDb.sharedTxDao().upsert(remote)
                }
            }
            localDb.syncQueueDao().deleteById(queueItem.opId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "shared_transactions/${queueItem.entityUuid}")
            Result.failure(e)
        }
    }

    private suspend fun executeQueueItem(ownerUid: String, item: SyncQueueEntity) {
        val entityType = SyncEntityType.valueOf(item.entityType)
        val operation = SyncOperation.valueOf(item.operation)
        val userDoc = firestore.collection("users").document(ownerUid)

        when (entityType) {
            SyncEntityType.BUSINESS -> {
                val biz = localDb.businessDao().getById(item.entityUuid)
                val docRef = userDoc.collection("businesses").document(item.entityUuid)
                if (operation == SyncOperation.DELETE || biz == null) {
                    docRef.delete().await()
                    val dirRef = firestore.collection("shop_directory").document(item.entityUuid)
                    if (dirRef.get().await().exists()) {
                        dirRef.delete().await()
                    }
                } else {
                    val snap = docRef.get().await()
                    if (snap.exists()) docRef.update(biz.toUpdateMap()).await()
                    else docRef.set(biz.toCreateMap()).await()
                }
            }

            SyncEntityType.SHOP_DIRECTORY -> {
                val biz = localDb.businessDao().getById(item.entityUuid)
                val dirRef = firestore.collection("shop_directory").document(item.entityUuid)
                val normalizedPhone = MoneyFormatter.normalizeBdPhone(biz?.phone ?: "")
                if (operation == SyncOperation.DELETE || biz == null || !biz.discoverable || normalizedPhone.length < 6) {
                    val snap = dirRef.get().await()
                    if (snap.exists()) dirRef.delete().await()
                } else {
                    val snap = dirRef.get().await()
                    val payload = mapOf(
                        "ownerUid" to biz.ownerUid,
                        "businessId" to biz.id,
                        "shopName" to biz.name.take(200),
                        "phoneNormalized" to normalizedPhone.take(40),
                        "address" to biz.address?.takeIf { it.isNotBlank() }?.take(1000),
                        "qrToken" to biz.qrToken.take(200),
                        "discoverable" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null } as Map<String, Any>
                    if (snap.exists()) {
                        dirRef.update(payload - "ownerUid" - "businessId").await()
                    } else {
                        dirRef.set(payload + ("createdAt" to FieldValue.serverTimestamp())).await()
                    }
                }
            }

            SyncEntityType.PARTY -> {
                val party = localDb.partyDao().getById(item.entityUuid)
                val docRef = userDoc.collection("parties").document(item.entityUuid)
                if (operation == SyncOperation.DELETE || party == null) {
                    docRef.delete().await()
                } else {
                    val snap = docRef.get().await()
                    if (snap.exists()) docRef.update(party.toUpdateMap()).await()
                    else docRef.set(party.toCreateMap()).await()
                }
            }

            SyncEntityType.LEDGER_TX -> {
                val tx = localDb.ledgerTxDao().getByUuid(item.entityUuid)
                val docRef = userDoc.collection("ledger_transactions").document(item.entityUuid)
                if (operation == SyncOperation.DELETE || tx == null) {
                    docRef.delete().await()
                } else {
                    val snap = docRef.get().await()
                    if (snap.exists()) {
                        val remoteVer = (snap.get("version") as? Number)?.toLong() ?: 1L
                        if (remoteVer > tx.version) {
                            throw SyncConflictException("Remote ledger entry has newer version ($remoteVer)")
                        }
                        docRef.update(tx.toUpdateMap()).await()
                    } else {
                        docRef.set(tx.toCreateMap()).await()
                    }
                }
            }

            SyncEntityType.PRODUCT -> {
                val product = localDb.productDao().getByUuid(item.entityUuid)
                val docRef = userDoc.collection("products").document(item.entityUuid)
                if (operation == SyncOperation.DELETE || product == null) {
                    docRef.delete().await()
                } else {
                    val snap = docRef.get().await()
                    if (snap.exists()) docRef.update(product.toUpdateMap()).await()
                    else docRef.set(product.toCreateMap()).await()
                }
            }

            SyncEntityType.STOCK_MOVEMENT -> {
                // Stock movements are stored via direct payloadJson for reliable idempotent replay
                val docRef = userDoc.collection("stock_movements").document(item.entityUuid)
                if (!docRef.get().await().exists()) {
                    val decoded = json.decodeFromString<StockMovementSyncPayload>(item.payloadJson)
                    val map = mapOf(
                        "ownerUid" to ownerUid,
                        "businessId" to decoded.businessId,
                        "productId" to decoded.productId,
                        "movementType" to decoded.movementType,
                        "qtyDelta" to decoded.qtyDelta,
                        "note" to decoded.note?.takeIf { it.isNotBlank() }?.take(2000),
                        "occurredAtEpochMs" to decoded.occurredAtEpochMs,
                        "createdAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null } as Map<String, Any>
                    docRef.set(map).await()
                }
            }

            SyncEntityType.AUDIT_LOG -> {
                val docRef = userDoc.collection("audit_logs").document(item.entityUuid)
                if (!docRef.get().await().exists()) {
                    val decoded = json.decodeFromString<AuditLogSyncPayload>(item.payloadJson)
                    val map = mapOf(
                        "ownerUid" to ownerUid,
                        "targetUuid" to decoded.targetUuid,
                        "entityType" to decoded.entityType,
                        "action" to decoded.action.take(80),
                        "previousSummary" to decoded.previousSummary.take(2000),
                        "newSummary" to decoded.newSummary.take(2000),
                        "actorUid" to decoded.actorUid,
                        "occurredAtEpochMs" to decoded.occurredAtEpochMs,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    docRef.set(map).await()
                }
            }

            SyncEntityType.SHARED_TX -> {
                executeSharedTxOp(ownerUid, item, operation)
            }

            SyncEntityType.SMS_LOG -> {
                val smsLog = localDb.smsLogDao().getById(item.entityUuid)
                val docRef = userDoc.collection("sms_logs").document(item.entityUuid)
                if (operation == SyncOperation.DELETE || smsLog == null) {
                    docRef.delete().await()
                } else {
                    val snap = docRef.get().await()
                    if (snap.exists()) {
                        docRef.update(smsLog.toUpdateMap()).await()
                    } else {
                        docRef.set(smsLog.toCreateMap()).await()
                    }
                }
            }
        }
    }

    private suspend fun executeSharedTxOp(
        ownerUid: String,
        item: SyncQueueEntity,
        operation: SyncOperation
    ) {
        val docRef = firestore.collection("shared_transactions").document(item.entityUuid)
        val local = localDb.sharedTxDao().getByUuid(item.entityUuid) ?: return

        when (operation) {
            SyncOperation.SHARED_CREATE -> {
                val snap = docRef.get().await()
                if (!snap.exists()) {
                    docRef.set(local.toCreateMap()).await()
                }
            }

            SyncOperation.SHARED_DECIDE -> {
                val payload = json.decodeFromString<SharedDecisionPayload>(item.payloadJson)
                val snap = docRef.get().await()
                if (!snap.exists()) throw SyncConflictException("Remote shared transaction missing")
                val remoteVersion = (snap.get("version") as? Number)?.toLong() ?: 1L
                val remoteStatus = snap.getString("status") ?: ""
                if (remoteVersion != payload.expectedVersion || remoteStatus != "PENDING_APPROVAL") {
                    throw SyncConflictException("Counterparty already updated status to $remoteStatus")
                }
                docRef.update(
                    mapOf(
                        "status" to payload.nextStatus,
                        "version" to payload.expectedVersion + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            SyncOperation.SHARED_CANCEL -> {
                val payload = json.decodeFromString<SharedDecisionPayload>(item.payloadJson)
                val snap = docRef.get().await()
                val remoteVersion = (snap.get("version") as? Number)?.toLong() ?: 1L
                val remoteStatus = snap.getString("status") ?: ""
                if (remoteVersion != payload.expectedVersion || remoteStatus != "PENDING_APPROVAL") {
                    throw SyncConflictException("Cannot cancel; current cloud status is $remoteStatus")
                }
                docRef.update(
                    mapOf(
                        "status" to "CANCELLED",
                        "version" to payload.expectedVersion + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            SyncOperation.SHARED_PROPOSE_EDIT -> {
                val payload = json.decodeFromString<SharedDecisionPayload>(item.payloadJson)
                val snap = docRef.get().await()
                val remoteVersion = (snap.get("version") as? Number)?.toLong() ?: 1L
                val remoteStatus = snap.getString("status") ?: ""
                if (remoteVersion != payload.expectedVersion || remoteStatus != "APPROVED") {
                    throw SyncConflictException("Transaction state changed to $remoteStatus")
                }
                val updateMap = mutableMapOf<String, Any>(
                    "status" to "EDIT_PENDING",
                    "editProposedByUid" to ownerUid,
                    "proposedAmountPaisa" to (payload.proposedAmountPaisa ?: local.amountPaisa),
                    "proposedPaidPaisa" to (payload.proposedPaidPaisa ?: local.paidPaisa),
                    "version" to payload.expectedVersion + 1L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!payload.proposedNote.isNullOrBlank()) {
                    updateMap["proposedNote"] = payload.proposedNote.take(2000)
                }
                docRef.update(updateMap).await()
            }

            SyncOperation.SHARED_ACCEPT_EDIT -> {
                val payload = json.decodeFromString<SharedDecisionPayload>(item.payloadJson)
                val snap = docRef.get().await()
                val remoteVersion = (snap.get("version") as? Number)?.toLong() ?: 1L
                val remoteStatus = snap.getString("status") ?: ""
                if (remoteVersion != payload.expectedVersion || remoteStatus != "EDIT_PENDING") {
                    throw SyncConflictException("Edit proposal no longer pending ($remoteStatus)")
                }
                val proposedAmt = (snap.get("proposedAmountPaisa") as? Number)?.toLong() ?: local.amountPaisa
                val proposedPaid = (snap.get("proposedPaidPaisa") as? Number)?.toLong() ?: local.paidPaisa
                val proposedNote = snap.getString("proposedNote")
                val updateMap = mutableMapOf<String, Any>(
                    "status" to "APPROVED",
                    "amountPaisa" to proposedAmt,
                    "paidPaisa" to proposedPaid,
                    "editProposedByUid" to FieldValue.delete(),
                    "proposedAmountPaisa" to FieldValue.delete(),
                    "proposedPaidPaisa" to FieldValue.delete(),
                    "proposedNote" to FieldValue.delete(),
                    "version" to payload.expectedVersion + 1L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (proposedNote != null) {
                    updateMap["note"] = proposedNote
                }
                docRef.update(updateMap).await()
            }

            SyncOperation.SHARED_REJECT_EDIT -> {
                val payload = json.decodeFromString<SharedDecisionPayload>(item.payloadJson)
                val snap = docRef.get().await()
                val remoteVersion = (snap.get("version") as? Number)?.toLong() ?: 1L
                val remoteStatus = snap.getString("status") ?: ""
                if (remoteVersion != payload.expectedVersion || remoteStatus != "EDIT_PENDING") {
                    throw SyncConflictException("Edit proposal no longer pending ($remoteStatus)")
                }
                docRef.update(
                    mapOf(
                        "status" to "APPROVED",
                        "editProposedByUid" to FieldValue.delete(),
                        "proposedAmountPaisa" to FieldValue.delete(),
                        "proposedPaidPaisa" to FieldValue.delete(),
                        "proposedNote" to FieldValue.delete(),
                        "version" to payload.expectedVersion + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            else -> Unit
        }
    }

    private suspend fun markLocalEntityStatus(entityType: String, uuid: String, status: SyncStatus) {
        when (SyncEntityType.valueOf(entityType)) {
            SyncEntityType.BUSINESS -> {
                localDb.businessDao().getById(uuid)?.let {
                    localDb.businessDao().upsert(it.copy(syncStatus = status.name))
                }
            }
            SyncEntityType.PARTY -> {
                localDb.partyDao().getById(uuid)?.let {
                    localDb.partyDao().upsert(it.copy(syncStatus = status.name))
                }
            }
            SyncEntityType.LEDGER_TX -> {
                localDb.ledgerTxDao().getByUuid(uuid)?.let {
                    localDb.ledgerTxDao().upsert(it.copy(syncStatus = status.name))
                }
            }
            SyncEntityType.SHARED_TX -> {
                localDb.sharedTxDao().getByUuid(uuid)?.let {
                    localDb.sharedTxDao().upsert(it.copy(syncStatus = status.name))
                }
            }
            SyncEntityType.PRODUCT -> {
                localDb.productDao().getByUuid(uuid)?.let {
                    localDb.productDao().upsert(it.copy(syncStatus = status.name))
                }
            }
            SyncEntityType.SMS_LOG -> {
                localDb.smsLogDao().getById(uuid)?.let {
                    localDb.smsLogDao().upsert(it.copy(syncStatus = status.name))
                }
            }
            else -> Unit
        }
    }
}

@Serializable
data class StockMovementSyncPayload(
    val businessId: String,
    val productId: String,
    val movementType: String,
    val qtyDelta: Long,
    val note: String? = null,
    val occurredAtEpochMs: Long
)

@Serializable
data class AuditLogSyncPayload(
    val targetUuid: String,
    val entityType: String,
    val action: String,
    val previousSummary: String,
    val newSummary: String,
    val actorUid: String,
    val occurredAtEpochMs: Long
)
