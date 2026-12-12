package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.AuditLogEntity
import com.example.data.local.BusinessEntity
import com.example.data.local.HisabDatabase
import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.LedgerTxType
import com.example.data.local.MovementType
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.ProductEntity
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.SharedTxDirection
import com.example.data.local.SharedTxStatus
import com.example.data.local.StockMovementEntity
import com.example.data.local.SyncEntityType
import com.example.data.local.SyncOperation
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncStatus
import com.example.data.remote.AuditLogSyncPayload
import com.example.data.remote.FirestoreMappers
import com.example.data.remote.OperationType
import com.example.data.remote.SharedDecisionPayload
import com.example.data.remote.ShopDirectoryEntry
import com.example.data.remote.StockMovementSyncPayload
import com.example.data.remote.SyncEngine
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.max

@Serializable
data class HisabBackupBundle(
    val version: Int = 1,
    val exportedAtMs: Long,
    val ownerUid: String,
    val businesses: List<BackupBusiness> = emptyList(),
    val parties: List<BackupParty> = emptyList(),
    val transactions: List<BackupLedgerTx> = emptyList(),
    val products: List<BackupProduct> = emptyList()
)

@Serializable
data class BackupBusiness(
    val id: String,
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val defaultBusiness: Boolean = false,
    val discoverable: Boolean = false,
    val qrToken: String
)

@Serializable
data class BackupParty(
    val id: String,
    val businessId: String,
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val note: String? = null,
    val partyType: String,
    val counterpartyUid: String? = null,
    val linkedShopId: String? = null
)

@Serializable
data class BackupLedgerTx(
    val uuid: String,
    val businessId: String,
    val partyId: String? = null,
    val txType: String,
    val amountPaisa: Long,
    val paidPaisa: Long,
    val duePaisa: Long,
    val txDateEpochMs: Long,
    val note: String? = null,
    val productSummary: String? = null,
    val version: Long = 1L
)

@Serializable
data class BackupProduct(
    val uuid: String,
    val businessId: String,
    val name: String,
    val sku: String? = null,
    val unit: String = "pcs",
    val buyPricePaisa: Long,
    val sellPricePaisa: Long,
    val stockQty: Long,
    val lowStockThreshold: Long = 5L
)

class HisabRepository(
    private val localDb: HisabDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        localDb = HisabDatabase.getInstance(context),
        firestore = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val syncEngine = SyncEngine(localDb, firestore)
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google." }
        return uid
    }

    fun observeBusinesses(uid: String): Flow<List<BusinessEntity>> =
        localDb.businessDao().observeBusinesses(uid)

    fun observeParties(uid: String): Flow<List<PartyEntity>> =
        localDb.partyDao().observeParties(uid)

    fun observeLedgerTransactions(uid: String): Flow<List<LedgerTransactionEntity>> =
        localDb.ledgerTxDao().observeTransactions(uid)

    fun observeSharedTransactions(uid: String): Flow<List<SharedTransactionEntity>> =
        localDb.sharedTxDao().observeForUser(uid)

    fun observeProducts(uid: String): Flow<List<ProductEntity>> =
        localDb.productDao().observeProducts(uid)

    fun observeStockMovements(uid: String): Flow<List<StockMovementEntity>> =
        localDb.productDao().observeStockMovements(uid)

    fun observeAuditLogs(uid: String): Flow<List<AuditLogEntity>> =
        localDb.auditLogDao().observeAuditLogs(uid)

    fun observeSyncQueue(uid: String): Flow<List<SyncQueueEntity>> =
        localDb.syncQueueDao().observeQueue(uid)

    suspend fun ensureUserAndDefaultBusiness(
        uid: String,
        displayName: String,
        email: String?,
        preferredLang: String
    ): Result<String> {
        return try {
            require(uid.isNotBlank()) { "Blank user id" }
            val existingLocal = localDb.businessDao().getBusinesses(uid)
            val defaultBizId = if (existingLocal.isEmpty()) {
                val now = System.currentTimeMillis()
                val bizId = "biz_${uid.take(8)}_${UUID.randomUUID().toString().take(8)}"
                val biz = BusinessEntity(
                    id = bizId,
                    ownerUid = uid,
                    name = if (preferredLang == "bn") "আমার দোকান" else "My Shop",
                    phone = null,
                    address = null,
                    defaultBusiness = true,
                    discoverable = false,
                    qrToken = "HS_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                    syncStatus = SyncStatus.PENDING_CREATE.name,
                    createdAtMs = now,
                    updatedAtMs = now
                )
                localDb.businessDao().upsert(biz)
                syncEngine.enqueue(uid, SyncEntityType.BUSINESS, bizId, SyncOperation.UPSERT)
                bizId
            } else {
                existingLocal.firstOrNull { it.defaultBusiness }?.id ?: existingLocal.first().id
            }

            // Best-effort upsert user profile doc in Firestore (safe if offline)
            try {
                val userRef = firestore.collection("users").document(uid)
                val snap = userRef.get().await()
                val safeName = displayName.ifBlank { "HisabSathi User" }.take(80)
                if (!snap.exists()) {
                    val map = mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "email" to email?.take(120),
                        "preferredLanguage" to (if (preferredLang == "en") "en" else "bn"),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null } as Map<String, Any>
                    userRef.set(map).await()
                } else {
                    userRef.update(
                        mapOf(
                            "preferredLanguage" to (if (preferredLang == "en") "en" else "bn"),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("HisabRepo", "Deferred user profile sync (offline or pending): ${e.message}")
            }

            syncEngine.processQueue(uid)
            Result.success(defaultBizId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveBusiness(
        id: String?,
        name: String,
        phone: String?,
        address: String?,
        discoverable: Boolean
    ): Result<BusinessEntity> {
        return try {
            val uid = requireUserId()
            val trimmedName = name.trim().take(80)
            require(trimmedName.isNotEmpty()) { "Business name cannot be empty" }
            val now = System.currentTimeMillis()
            val existing = if (!id.isNullOrBlank()) localDb.businessDao().getById(id) else null
            val bizId = existing?.id ?: "biz_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val cleanPhone = phone?.let { MoneyFormatter.normalizeBdPhone(it) }?.takeIf { it.isNotBlank() }

            val biz = BusinessEntity(
                id = bizId,
                ownerUid = uid,
                name = trimmedName,
                phone = cleanPhone,
                address = address?.trim()?.takeIf { it.isNotBlank() }?.take(200),
                defaultBusiness = existing?.defaultBusiness ?: localDb.businessDao().getBusinesses(uid).isEmpty(),
                discoverable = discoverable && (cleanPhone?.length ?: 0) >= 6,
                qrToken = existing?.qrToken ?: "HS_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                syncStatus = if (existing == null) SyncStatus.PENDING_CREATE.name else SyncStatus.PENDING_UPDATE.name,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )
            localDb.businessDao().upsert(biz)
            syncEngine.enqueue(uid, SyncEntityType.BUSINESS, biz.id, SyncOperation.UPSERT)
            syncEngine.enqueue(uid, SyncEntityType.SHOP_DIRECTORY, biz.id, SyncOperation.UPSERT)
            syncEngine.processQueue(uid)
            Result.success(biz)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveParty(
        id: String?,
        businessId: String,
        name: String,
        phone: String?,
        address: String?,
        note: String?,
        partyType: PartyType,
        counterpartyUid: String? = null,
        linkedShopId: String? = null
    ): Result<PartyEntity> {
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Name is required" }
            val now = System.currentTimeMillis()
            val existing = if (!id.isNullOrBlank()) localDb.partyDao().getById(id) else null
            val partyId = existing?.id ?: "pty_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val entity = PartyEntity(
                id = partyId,
                ownerUid = uid,
                businessId = existing?.businessId ?: businessId,
                name = cleanName,
                phone = phone?.let { MoneyFormatter.normalizeBdPhone(it) }?.takeIf { it.isNotBlank() }?.take(24),
                address = address?.trim()?.takeIf { it.isNotBlank() }?.take(200),
                note = note?.trim()?.takeIf { it.isNotBlank() }?.take(300),
                partyType = partyType.name,
                counterpartyUid = counterpartyUid ?: existing?.counterpartyUid,
                linkedShopId = linkedShopId ?: existing?.linkedShopId,
                syncStatus = if (existing == null) SyncStatus.PENDING_CREATE.name else SyncStatus.PENDING_UPDATE.name,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )
            localDb.partyDao().upsert(entity)
            syncEngine.enqueue(uid, SyncEntityType.PARTY, entity.id, SyncOperation.UPSERT)
            syncEngine.processQueue(uid)
            Result.success(entity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun linkShopAsCustomer(businessId: String, shop: ShopDirectoryEntry): Result<PartyEntity> {
        val uid = requireUserId()
        require(shop.ownerUid != uid) { "Cannot add your own shop as a customer debt" }
        val existing = localDb.partyDao().getParties(uid).firstOrNull {
            it.linkedShopId == shop.businessId && it.partyType == PartyType.LINKED_SHOP.name
        }
        return saveParty(
            id = existing?.id,
            businessId = businessId,
            name = shop.shopName,
            phone = shop.phoneNormalized,
            address = shop.address,
            note = existing?.note,
            partyType = PartyType.LINKED_SHOP,
            counterpartyUid = shop.ownerUid,
            linkedShopId = shop.businessId
        )
    }

    suspend fun searchDiscoverableShops(queryRaw: String): Result<List<ShopDirectoryEntry>> {
        val path = "shop_directory"
        return try {
            requireUserId()
            val trimmed = queryRaw.trim()
            if (trimmed.isEmpty()) return Result.success(emptyList())
            val normalizedPhone = MoneyFormatter.normalizeBdPhone(trimmed)

            val byPhone = if (normalizedPhone.length >= 6) {
                firestore.collection(path)
                    .whereEqualTo("discoverable", true)
                    .whereEqualTo("phoneNormalized", normalizedPhone)
                    .get()
                    .await()
                    .toObjects(ShopDirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else emptyList()

            val byToken = if (byPhone.isEmpty()) {
                firestore.collection(path)
                    .whereEqualTo("discoverable", true)
                    .whereEqualTo("qrToken", trimmed)
                    .get()
                    .await()
                    .toObjects(ShopDirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else emptyList()

            Result.success((byPhone + byToken).distinctBy { it.businessId })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun recordLedgerTransaction(
        businessId: String,
        partyId: String?,
        txType: LedgerTxType,
        amountPaisa: Long,
        paidPaisa: Long,
        txDateEpochMs: Long,
        note: String?,
        productSummary: String?,
        linkedProductId: String? = null,
        stockQtyDelta: Long = 0L
    ): Result<LedgerTransactionEntity> {
        return try {
            val uid = requireUserId()
            require(amountPaisa >= 0L && paidPaisa >= 0L) { "Amounts must be non-negative" }
            val now = System.currentTimeMillis()
            val uuid = "tx_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            val duePaisa = max(0L, amountPaisa - paidPaisa)

            val entity = LedgerTransactionEntity(
                uuid = uuid,
                ownerUid = uid,
                businessId = businessId,
                partyId = partyId,
                txType = txType.name,
                amountPaisa = amountPaisa,
                paidPaisa = paidPaisa,
                duePaisa = duePaisa,
                txDateEpochMs = txDateEpochMs,
                note = note?.trim()?.takeIf { it.isNotBlank() }?.take(300),
                productSummary = productSummary?.trim()?.takeIf { it.isNotBlank() }?.take(200),
                version = 1L,
                syncStatus = SyncStatus.PENDING_CREATE.name,
                createdAtMs = now,
                updatedAtMs = now
            )
            localDb.ledgerTxDao().upsert(entity)
            syncEngine.enqueue(uid, SyncEntityType.LEDGER_TX, uuid, SyncOperation.UPSERT)

            if (!linkedProductId.isNullOrBlank() && stockQtyDelta > 0L) {
                val movementType = if (txType == LedgerTxType.PURCHASE) MovementType.IN else MovementType.OUT
                adjustStockInternal(uid, businessId, linkedProductId, movementType, stockQtyDelta, note)
            }

            appendAuditLog(
                ownerUid = uid,
                targetUuid = uuid,
                entityType = "LEDGER_TX",
                action = "CREATE",
                previousSummary = "-",
                newSummary = "${txType.name} amt=${MoneyFormatter.formatPaisaEditable(amountPaisa)} paid=${MoneyFormatter.formatPaisaEditable(paidPaisa)}"
            )

            syncEngine.processQueue(uid)
            Result.success(entity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun editLedgerTransaction(
        txUuid: String,
        newAmountPaisa: Long,
        newPaidPaisa: Long,
        newNote: String?
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val existing = localDb.ledgerTxDao().getByUuid(txUuid) ?: return Result.failure(IllegalArgumentException("Transaction not found"))
            val prevSummary = "amt=${MoneyFormatter.formatPaisaEditable(existing.amountPaisa)}, paid=${MoneyFormatter.formatPaisaEditable(existing.paidPaisa)}, note=${existing.note ?: ""}"
            val updated = existing.copy(
                amountPaisa = newAmountPaisa,
                paidPaisa = newPaidPaisa,
                duePaisa = max(0L, newAmountPaisa - newPaidPaisa),
                note = newNote?.trim()?.takeIf { it.isNotBlank() }?.take(300),
                version = existing.version + 1L,
                syncStatus = SyncStatus.PENDING_UPDATE.name,
                updatedAtMs = System.currentTimeMillis()
            )
            localDb.ledgerTxDao().upsert(updated)
            syncEngine.enqueue(uid, SyncEntityType.LEDGER_TX, txUuid, SyncOperation.UPSERT)
            appendAuditLog(
                ownerUid = uid,
                targetUuid = txUuid,
                entityType = "LEDGER_TX",
                action = "EDIT",
                previousSummary = prevSummary,
                newSummary = "amt=${MoneyFormatter.formatPaisaEditable(newAmountPaisa)}, paid=${MoneyFormatter.formatPaisaEditable(newPaidPaisa)}, note=${updated.note ?: ""}"
            )
            syncEngine.processQueue(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createSharedTransactionRequest(
        merchantUid: String,
        merchantBusinessId: String,
        merchantName: String,
        customerUid: String,
        customerName: String,
        customerPhone: String?,
        direction: SharedTxDirection,
        amountPaisa: Long,
        paidPaisa: Long,
        itemDescription: String?,
        note: String?,
        txDateEpochMs: Long
    ): Result<SharedTransactionEntity> {
        return try {
            val uid = requireUserId()
            require(merchantUid != customerUid) { "Merchant and customer must be different accounts" }
            require(uid == merchantUid || uid == customerUid) { "User must be one of the two parties" }
            val now = System.currentTimeMillis()
            val txUuid = "stx_${UUID.randomUUID().toString().replace("-", "").take(20)}"

            val entity = SharedTransactionEntity(
                txUuid = txUuid,
                merchantUid = merchantUid,
                merchantBusinessId = merchantBusinessId,
                merchantName = merchantName.take(80),
                customerUid = customerUid,
                customerName = customerName.take(80),
                customerPhone = customerPhone?.let { MoneyFormatter.normalizeBdPhone(it) }?.takeIf { it.isNotBlank() }?.take(24),
                createdByUid = uid,
                entryDirection = direction.name,
                amountPaisa = amountPaisa,
                paidPaisa = paidPaisa,
                itemDescription = itemDescription?.trim()?.takeIf { it.isNotBlank() }?.take(240),
                note = note?.trim()?.takeIf { it.isNotBlank() }?.take(300),
                txDateEpochMs = txDateEpochMs,
                status = SharedTxStatus.PENDING_APPROVAL.name,
                version = 1L,
                syncStatus = SyncStatus.PENDING_CREATE.name,
                createdAtMs = now,
                updatedAtMs = now
            )
            localDb.sharedTxDao().upsert(entity)
            syncEngine.enqueue(uid, SyncEntityType.SHARED_TX, txUuid, SyncOperation.SHARED_CREATE)
            appendAuditLog(
                ownerUid = uid,
                targetUuid = txUuid,
                entityType = "SHARED_TX",
                action = "REQUEST_CREATED",
                previousSummary = "-",
                newSummary = "${direction.name} amt=${MoneyFormatter.formatPaisaEditable(amountPaisa)} paid=${MoneyFormatter.formatPaisaEditable(paidPaisa)}"
            )
            syncEngine.processQueue(uid)
            Result.success(entity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun decideSharedRequest(txUuid: String, accept: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val existing = localDb.sharedTxDao().getByUuid(txUuid) ?: return Result.failure(IllegalArgumentException("Not found"))
            require(existing.status == SharedTxStatus.PENDING_APPROVAL.name) { "Request is not pending" }
            require(existing.createdByUid != uid) { "Only counterparty can approve or reject" }

            val nextStatus = if (accept) SharedTxStatus.APPROVED.name else SharedTxStatus.REJECTED.name
            val payload = json.encodeToString(
                SharedDecisionPayload(nextStatus = nextStatus, expectedVersion = existing.version)
            )
            localDb.sharedTxDao().upsert(
                existing.copy(
                    status = nextStatus,
                    version = existing.version + 1L,
                    syncStatus = SyncStatus.PENDING_UPDATE.name,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            syncEngine.enqueue(uid, SyncEntityType.SHARED_TX, txUuid, SyncOperation.SHARED_DECIDE, payload)
            appendAuditLog(
                ownerUid = uid,
                targetUuid = txUuid,
                entityType = "SHARED_TX",
                action = if (accept) "APPROVED" else "REJECTED",
                previousSummary = existing.status,
                newSummary = nextStatus
            )
            syncEngine.processQueue(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cancelSharedRequest(txUuid: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val existing = localDb.sharedTxDao().getByUuid(txUuid) ?: return Result.failure(IllegalArgumentException("Not found"))
            require(existing.status == SharedTxStatus.PENDING_APPROVAL.name) { "Only pending request can be cancelled" }
            require(existing.createdByUid == uid) { "Only creator can cancel" }

            val payload = json.encodeToString(
                SharedDecisionPayload(nextStatus = SharedTxStatus.CANCELLED.name, expectedVersion = existing.version)
            )
            localDb.sharedTxDao().upsert(
                existing.copy(
                    status = SharedTxStatus.CANCELLED.name,
                    version = existing.version + 1L,
                    syncStatus = SyncStatus.PENDING_UPDATE.name,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            syncEngine.enqueue(uid, SyncEntityType.SHARED_TX, txUuid, SyncOperation.SHARED_CANCEL, payload)
            appendAuditLog(uid, txUuid, "SHARED_TX", "CANCELLED", existing.status, SharedTxStatus.CANCELLED.name)
            syncEngine.processQueue(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun proposeSharedEdit(
        txUuid: String,
        proposedAmountPaisa: Long,
        proposedPaidPaisa: Long,
        proposedNote: String?
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val existing = localDb.sharedTxDao().getByUuid(txUuid) ?: return Result.failure(IllegalArgumentException("Not found"))
            require(existing.status == SharedTxStatus.APPROVED.name) { "Can only propose edit on approved transaction" }

            val cleanNote = proposedNote?.trim()?.takeIf { it.isNotBlank() }?.take(300)
            val payload = json.encodeToString(
                SharedDecisionPayload(
                    nextStatus = SharedTxStatus.EDIT_PENDING.name,
                    expectedVersion = existing.version,
                    proposedAmountPaisa = proposedAmountPaisa,
                    proposedPaidPaisa = proposedPaidPaisa,
                    proposedNote = cleanNote
                )
            )
            localDb.sharedTxDao().upsert(
                existing.copy(
                    status = SharedTxStatus.EDIT_PENDING.name,
                    editProposedByUid = uid,
                    proposedAmountPaisa = proposedAmountPaisa,
                    proposedPaidPaisa = proposedPaidPaisa,
                    proposedNote = cleanNote,
                    version = existing.version + 1L,
                    syncStatus = SyncStatus.PENDING_UPDATE.name,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            syncEngine.enqueue(uid, SyncEntityType.SHARED_TX, txUuid, SyncOperation.SHARED_PROPOSE_EDIT, payload)
            appendAuditLog(
                ownerUid = uid,
                targetUuid = txUuid,
                entityType = "SHARED_TX",
                action = "EDIT_PROPOSED",
                previousSummary = "amt=${MoneyFormatter.formatPaisaEditable(existing.amountPaisa)} paid=${MoneyFormatter.formatPaisaEditable(existing.paidPaisa)}",
                newSummary = "proposedAmt=${MoneyFormatter.formatPaisaEditable(proposedAmountPaisa)} proposedPaid=${MoneyFormatter.formatPaisaEditable(proposedPaidPaisa)}"
            )
            syncEngine.processQueue(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resolveSharedEdit(txUuid: String, accept: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val existing = localDb.sharedTxDao().getByUuid(txUuid) ?: return Result.failure(IllegalArgumentException("Not found"))
            require(existing.status == SharedTxStatus.EDIT_PENDING.name) { "No pending edit" }
            if (accept) {
                require(existing.editProposedByUid != uid) { "Only counterparty can accept proposed edit" }
            }

            val payload = json.encodeToString(
                SharedDecisionPayload(nextStatus = SharedTxStatus.APPROVED.name, expectedVersion = existing.version)
            )
            val updated = if (accept) {
                existing.copy(
                    status = SharedTxStatus.APPROVED.name,
                    amountPaisa = existing.proposedAmountPaisa ?: existing.amountPaisa,
                    paidPaisa = existing.proposedPaidPaisa ?: existing.paidPaisa,
                    note = existing.proposedNote ?: existing.note,
                    editProposedByUid = null,
                    proposedAmountPaisa = null,
                    proposedPaidPaisa = null,
                    proposedNote = null,
                    version = existing.version + 1L,
                    syncStatus = SyncStatus.PENDING_UPDATE.name,
                    updatedAtMs = System.currentTimeMillis()
                )
            } else {
                existing.copy(
                    status = SharedTxStatus.APPROVED.name,
                    editProposedByUid = null,
                    proposedAmountPaisa = null,
                    proposedPaidPaisa = null,
                    proposedNote = null,
                    version = existing.version + 1L,
                    syncStatus = SyncStatus.PENDING_UPDATE.name,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            localDb.sharedTxDao().upsert(updated)
            syncEngine.enqueue(
                uid,
                SyncEntityType.SHARED_TX,
                txUuid,
                if (accept) SyncOperation.SHARED_ACCEPT_EDIT else SyncOperation.SHARED_REJECT_EDIT,
                payload
            )
            appendAuditLog(
                ownerUid = uid,
                targetUuid = txUuid,
                entityType = "SHARED_TX",
                action = if (accept) "EDIT_ACCEPTED" else "EDIT_REJECTED",
                previousSummary = "amt=${MoneyFormatter.formatPaisaEditable(existing.amountPaisa)}",
                newSummary = "amt=${MoneyFormatter.formatPaisaEditable(updated.amountPaisa)}"
            )
            syncEngine.processQueue(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveProduct(
        uuid: String?,
        businessId: String,
        name: String,
        sku: String?,
        unit: String,
        buyPricePaisa: Long,
        sellPricePaisa: Long,
        stockQty: Long,
        lowStockThreshold: Long
    ): Result<ProductEntity> {
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Product name required" }
            val now = System.currentTimeMillis()
            val existing = if (!uuid.isNullOrBlank()) localDb.productDao().getByUuid(uuid) else null
            val prodId = existing?.uuid ?: "prd_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val entity = ProductEntity(
                uuid = prodId,
                ownerUid = uid,
                businessId = existing?.businessId ?: businessId,
                name = cleanName,
                sku = sku?.trim()?.takeIf { it.isNotBlank() }?.take(40),
                unit = unit.trim().ifEmpty { "pcs" }.take(20),
                buyPricePaisa = max(0L, buyPricePaisa),
                sellPricePaisa = max(0L, sellPricePaisa),
                stockQty = max(0L, stockQty),
                lowStockThreshold = max(0L, lowStockThreshold),
                syncStatus = if (existing == null) SyncStatus.PENDING_CREATE.name else SyncStatus.PENDING_UPDATE.name,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )
            localDb.productDao().upsert(entity)
            syncEngine.enqueue(uid, SyncEntityType.PRODUCT, prodId, SyncOperation.UPSERT)
            syncEngine.processQueue(uid)
            Result.success(entity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adjustStock(
        businessId: String,
        productId: String,
        movementType: MovementType,
        qtyDelta: Long,
        note: String?
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            require(qtyDelta > 0L) { "Quantity must be positive" }
            adjustStockInternal(uid, businessId, productId, movementType, qtyDelta, note)
            syncEngine.processQueue(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun adjustStockInternal(
        uid: String,
        businessId: String,
        productId: String,
        movementType: MovementType,
        qtyDelta: Long,
        note: String?
    ) {
        val product = localDb.productDao().getByUuid(productId) ?: return
        val newQty = if (movementType == MovementType.IN) {
            product.stockQty + qtyDelta
        } else {
            max(0L, product.stockQty - qtyDelta)
        }
        val now = System.currentTimeMillis()
        localDb.productDao().upsert(
            product.copy(
                stockQty = newQty,
                syncStatus = SyncStatus.PENDING_UPDATE.name,
                updatedAtMs = now
            )
        )
        syncEngine.enqueue(uid, SyncEntityType.PRODUCT, product.uuid, SyncOperation.UPSERT)

        val moveId = "stk_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val movement = StockMovementEntity(
            id = moveId,
            ownerUid = uid,
            businessId = businessId,
            productId = productId,
            movementType = movementType.name,
            qtyDelta = qtyDelta,
            note = note?.trim()?.takeIf { it.isNotBlank() }?.take(200),
            occurredAtEpochMs = now,
            syncStatus = SyncStatus.PENDING_CREATE.name
        )
        localDb.productDao().insertMovement(movement)
        val payload = json.encodeToString(
            StockMovementSyncPayload(
                businessId = businessId,
                productId = productId,
                movementType = movementType.name,
                qtyDelta = qtyDelta,
                note = movement.note,
                occurredAtEpochMs = now
            )
        )
        syncEngine.enqueue(uid, SyncEntityType.STOCK_MOVEMENT, moveId, SyncOperation.UPSERT, payload)
    }

    private suspend fun appendAuditLog(
        ownerUid: String,
        targetUuid: String,
        entityType: String,
        action: String,
        previousSummary: String,
        newSummary: String
    ) {
        val now = System.currentTimeMillis()
        val id = "aud_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val log = AuditLogEntity(
            id = id,
            ownerUid = ownerUid,
            targetUuid = targetUuid,
            entityType = entityType,
            action = action,
            previousSummary = previousSummary.take(400),
            newSummary = newSummary.take(400),
            actorUid = ownerUid,
            occurredAtEpochMs = now,
            syncStatus = SyncStatus.PENDING_CREATE.name
        )
        localDb.auditLogDao().insert(log)
        val payload = json.encodeToString(
            AuditLogSyncPayload(
                targetUuid = targetUuid,
                entityType = entityType,
                action = action,
                previousSummary = log.previousSummary,
                newSummary = log.newSummary,
                actorUid = ownerUid,
                occurredAtEpochMs = now
            )
        )
        syncEngine.enqueue(ownerUid, SyncEntityType.AUDIT_LOG, id, SyncOperation.UPSERT, payload)
    }

    suspend fun syncNow(): Result<Int> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return syncEngine.processQueue(uid)
    }

    suspend fun retryFailedSyncs(): Result<Int> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return syncEngine.retryFailed(uid)
    }

    suspend fun resolveConflictAcceptRemote(queueItem: SyncQueueEntity): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return syncEngine.resolveConflictAcceptRemote(uid, queueItem)
    }

    /**
     * Attaches realtime Firestore snapshot listeners while authenticated with [uid].
     * Never overwrites items that have unsynced local mutations or conflicts.
     */
    fun startCloudSyncListeners(scope: CoroutineScope, uid: String): Job {
        if (uid.isBlank()) return Job().apply { complete() }
        val job = Job()
        val childScope = CoroutineScope(scope.coroutineContext + job)
        val userDoc = firestore.collection("users").document(uid)

        childScope.launch {
            userDoc.collection("businesses").snapshots()
                .catch { e -> handleListenerError(e, uid, "users/$uid/businesses") }
                .collect { snap ->
                    val localMap = localDb.businessDao().getBusinesses(uid).associateBy { it.id }
                    val merged = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val local = localMap[doc.id]
                        if (local != null && local.syncStatus != SyncStatus.SYNCED.name) local
                        else FirestoreMappers.mapBusinessFromDoc(doc.id, data)
                    }
                    if (merged.isNotEmpty()) localDb.businessDao().upsertAll(merged)
                }
        }

        childScope.launch {
            userDoc.collection("parties").snapshots()
                .catch { e -> handleListenerError(e, uid, "users/$uid/parties") }
                .collect { snap ->
                    val localMap = localDb.partyDao().getParties(uid).associateBy { it.id }
                    val merged = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val local = localMap[doc.id]
                        if (local != null && local.syncStatus != SyncStatus.SYNCED.name) local
                        else FirestoreMappers.mapPartyFromDoc(doc.id, data)
                    }
                    if (merged.isNotEmpty()) localDb.partyDao().upsertAll(merged)
                }
        }

        childScope.launch {
            userDoc.collection("ledger_transactions").snapshots()
                .catch { e -> handleListenerError(e, uid, "users/$uid/ledger_transactions") }
                .collect { snap ->
                    val localMap = localDb.ledgerTxDao().getTransactions(uid).associateBy { it.uuid }
                    val merged = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val local = localMap[doc.id]
                        if (local != null && local.syncStatus != SyncStatus.SYNCED.name) local
                        else FirestoreMappers.mapLedgerTxFromDoc(doc.id, data)
                    }
                    if (merged.isNotEmpty()) localDb.ledgerTxDao().upsertAll(merged)
                }
        }

        childScope.launch {
            userDoc.collection("products").snapshots()
                .catch { e -> handleListenerError(e, uid, "users/$uid/products") }
                .collect { snap ->
                    val localMap = localDb.productDao().getProducts(uid).associateBy { it.uuid }
                    val merged = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val local = localMap[doc.id]
                        if (local != null && local.syncStatus != SyncStatus.SYNCED.name) local
                        else FirestoreMappers.mapProductFromDoc(doc.id, data)
                    }
                    if (merged.isNotEmpty()) localDb.productDao().upsertAll(merged)
                }
        }

        // Canonical shared_transactions: two aligned queries (merchantUid == uid and customerUid == uid)
        childScope.launch {
            firestore.collection("shared_transactions")
                .whereEqualTo("merchantUid", uid)
                .snapshots()
                .catch { e -> handleListenerError(e, uid, "shared_transactions(merchant)") }
                .collect { snap -> mergeSharedSnapshot(uid, snap.documents) }
        }

        childScope.launch {
            firestore.collection("shared_transactions")
                .whereEqualTo("customerUid", uid)
                .snapshots()
                .catch { e -> handleListenerError(e, uid, "shared_transactions(customer)") }
                .collect { snap -> mergeSharedSnapshot(uid, snap.documents) }
        }

        return job
    }

    private suspend fun mergeSharedSnapshot(uid: String, docs: List<DocumentSnapshot>) {
        val localMap = localDb.sharedTxDao().getForUser(uid).associateBy { it.txUuid }
        val toSave = docs.mapNotNull { doc ->
            val data = doc.data ?: return@mapNotNull null
            val remote = FirestoreMappers.mapSharedTxFromDoc(doc.id, data)
            val local = localMap[doc.id]
            if (local != null && local.syncStatus != SyncStatus.SYNCED.name && remote.version <= local.version) {
                local
            } else {
                remote
            }
        }
        if (toSave.isNotEmpty()) {
            localDb.sharedTxDao().upsertAll(toSave)
        }
    }

    private fun handleListenerError(error: Throwable, uid: String, path: String) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val ex = fsError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, OperationType.LIST, path)
        }
    }

    suspend fun exportBackupJson(uid: String): Result<String> {
        return try {
            val bundle = HisabBackupBundle(
                exportedAtMs = System.currentTimeMillis(),
                ownerUid = uid,
                businesses = localDb.businessDao().getBusinesses(uid).map {
                    BackupBusiness(it.id, it.name, it.phone, it.address, it.defaultBusiness, it.discoverable, it.qrToken)
                },
                parties = localDb.partyDao().getParties(uid).map {
                    BackupParty(it.id, it.businessId, it.name, it.phone, it.address, it.note, it.partyType, it.counterpartyUid, it.linkedShopId)
                },
                transactions = localDb.ledgerTxDao().getTransactions(uid).map {
                    BackupLedgerTx(it.uuid, it.businessId, it.partyId, it.txType, it.amountPaisa, it.paidPaisa, it.duePaisa, it.txDateEpochMs, it.note, it.productSummary, it.version)
                },
                products = localDb.productDao().getProducts(uid).map {
                    BackupProduct(it.uuid, it.businessId, it.name, it.sku, it.unit, it.buyPricePaisa, it.sellPricePaisa, it.stockQty, it.lowStockThreshold)
                }
            )
            Result.success(json.encodeToString(bundle))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun restoreFromBackupJson(uid: String, rawJson: String): Result<Int> {
        return try {
            val bundle = json.decodeFromString<HisabBackupBundle>(rawJson)
            val now = System.currentTimeMillis()
            var count = 0

            bundle.businesses.forEach { b ->
                val entity = BusinessEntity(b.id, uid, b.name, b.phone, b.address, b.defaultBusiness, b.discoverable, b.qrToken, SyncStatus.PENDING_CREATE.name, now, now)
                localDb.businessDao().upsert(entity)
                syncEngine.enqueue(uid, SyncEntityType.BUSINESS, entity.id, SyncOperation.UPSERT)
                count++
            }
            bundle.parties.forEach { p ->
                val entity = PartyEntity(p.id, uid, p.businessId, p.name, p.phone, p.address, p.note, p.partyType, p.counterpartyUid, p.linkedShopId, SyncStatus.PENDING_CREATE.name, now, now)
                localDb.partyDao().upsert(entity)
                syncEngine.enqueue(uid, SyncEntityType.PARTY, entity.id, SyncOperation.UPSERT)
                count++
            }
            bundle.transactions.forEach { t ->
                val entity = LedgerTransactionEntity(t.uuid, uid, t.businessId, t.partyId, t.txType, t.amountPaisa, t.paidPaisa, t.duePaisa, t.txDateEpochMs, t.note, t.productSummary, t.version, SyncStatus.PENDING_CREATE.name, now, now)
                localDb.ledgerTxDao().upsert(entity)
                syncEngine.enqueue(uid, SyncEntityType.LEDGER_TX, entity.uuid, SyncOperation.UPSERT)
                count++
            }
            bundle.products.forEach { pr ->
                val entity = ProductEntity(pr.uuid, uid, pr.businessId, pr.name, pr.sku, pr.unit, pr.buyPricePaisa, pr.sellPricePaisa, pr.stockQty, pr.lowStockThreshold, SyncStatus.PENDING_CREATE.name, now, now)
                localDb.productDao().upsert(entity)
                syncEngine.enqueue(uid, SyncEntityType.PRODUCT, entity.uuid, SyncOperation.UPSERT)
                count++
            }
            syncEngine.processQueue(uid)
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteAccountAndCloudData(uid: String): Result<Unit> {
        return try {
            requireUserId()
            val userDoc = firestore.collection("users").document(uid)
            val subcollections = listOf("businesses", "parties", "ledger_transactions", "products", "stock_movements", "audit_logs")
            for (sub in subcollections) {
                val docs = userDoc.collection(sub).get().await().documents
                for (doc in docs) {
                    if (sub == "businesses") {
                        runCatching { firestore.collection("shop_directory").document(doc.id).delete().await() }
                    }
                    doc.reference.delete().await()
                }
            }
            runCatching { userDoc.delete().await() }

            localDb.syncQueueDao().deleteAllForUser(uid)
            localDb.auditLogDao().deleteAllForUser(uid)
            localDb.productDao().deleteMovementsForUser(uid)
            localDb.productDao().deleteAllForUser(uid)
            localDb.ledgerTxDao().deleteAllForUser(uid)
            localDb.partyDao().deleteAllForUser(uid)
            localDb.businessDao().deleteAllForUser(uid)
            localDb.sharedTxDao().deleteLocalForUser(uid)

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }
}
