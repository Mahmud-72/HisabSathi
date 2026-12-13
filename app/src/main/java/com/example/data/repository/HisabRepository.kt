package com.example.data.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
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
import com.example.data.local.SmsLogEntity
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
import com.example.domain.BalanceCalculator
import com.example.util.SmsRetentionHelper
import com.example.util.SmsRole
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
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
import kotlinx.coroutines.withTimeoutOrNull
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
    val products: List<BackupProduct> = emptyList(),
    val smsLogs: List<BackupSmsLog> = emptyList()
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

@Serializable
data class BackupSmsLog(
    val id: String,
    val businessId: String,
    val partyId: String? = null,
    val partyName: String,
    val phoneNumber: String,
    val templateType: String,
    val messageBody: String,
    val deliveryChannel: String = "SMS_APP",
    val relatedAmountPaisa: Long = 0L,
    val balanceDuePaisa: Long = 0L,
    val sentAtEpochMs: Long,
    val expiresAtEpochMs: Long = 0L,
    val senderRole: String = "MERCHANT_TO_CUSTOMER"
)

data class PartyDeleteStats(
    val privateTxCount: Int,
    val netSignedPaisa: Long,
    val hasLinkedSharedTxs: Boolean
)

class HisabRepository(
    private val localDb: HisabDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val autoSyncOnMutation: Boolean = true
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

    fun observeSmsLogs(uid: String): Flow<List<SmsLogEntity>> =
        localDb.smsLogDao().observeSmsLogs(uid)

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

    suspend fun updateUserPersonalProfile(uid: String, phone: String?): Result<Unit> {
        return try {
            require(uid.isNotBlank()) { "Blank user id" }
            val cleanPhone = phone?.let { MoneyFormatter.normalizeBdPhone(it) }?.takeIf { it.isNotBlank() }?.take(40)
            val userRef = firestore.collection("users").document(uid)
            val updateMap = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            updateMap["phone"] = cleanPhone ?: FieldValue.delete()
            userRef.update(updateMap).await()
            Result.success(Unit)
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
                address = address?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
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
            val cleanName = name.trim().take(200)
            require(cleanName.isNotEmpty()) { "Name is required" }
            val now = System.currentTimeMillis()
            val existing = if (!id.isNullOrBlank()) localDb.partyDao().getById(id) else null
            val partyId = existing?.id ?: "pty_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val entity = PartyEntity(
                id = partyId,
                ownerUid = uid,
                businessId = existing?.businessId ?: businessId,
                name = cleanName,
                phone = phone?.let { MoneyFormatter.normalizeBdPhone(it) }?.takeIf { it.isNotBlank() }?.take(40),
                address = address?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
                note = note?.trim()?.takeIf { it.isNotBlank() }?.take(2000),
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
                note = note?.trim()?.takeIf { it.isNotBlank() }?.take(2000),
                productSummary = productSummary?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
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
                note = newNote?.trim()?.takeIf { it.isNotBlank() }?.take(2000),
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
                merchantName = merchantName.take(200),
                customerUid = customerUid,
                customerName = customerName.take(200),
                customerPhone = customerPhone?.let { MoneyFormatter.normalizeBdPhone(it) }?.takeIf { it.isNotBlank() }?.take(40),
                createdByUid = uid,
                entryDirection = direction.name,
                amountPaisa = amountPaisa,
                paidPaisa = paidPaisa,
                itemDescription = itemDescription?.trim()?.takeIf { it.isNotBlank() }?.take(1000),
                note = note?.trim()?.takeIf { it.isNotBlank() }?.take(2000),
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
            val updated = existing.copy(
                status = nextStatus,
                version = existing.version + 1L,
                syncStatus = SyncStatus.PENDING_UPDATE.name,
                updatedAtMs = System.currentTimeMillis()
            )
            localDb.sharedTxDao().upsert(updated)
            if (accept) {
                ensurePartnerPartyForSharedTx(uid, updated)
            }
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

            val cleanNote = proposedNote?.trim()?.takeIf { it.isNotBlank() }?.take(2000)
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
            note = note?.trim()?.takeIf { it.isNotBlank() }?.take(2000),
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
            previousSummary = previousSummary.take(2000),
            newSummary = newSummary.take(2000),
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

    suspend fun getPartyDeleteStats(uid: String, partyId: String, businessId: String): PartyDeleteStats {
        val party = localDb.partyDao().getById(partyId)
        val partyTxs = localDb.ledgerTxDao().getByPartyId(partyId)
        val allShared = localDb.sharedTxDao().getForUser(uid)
        val hasShared = if (party != null) {
            val type = PartyType.safeParse(party.partyType)
            allShared.any { stx ->
                when (type) {
                    PartyType.LINKED_SHOP -> stx.customerUid == uid &&
                        (stx.merchantBusinessId == party.linkedShopId || stx.merchantUid == party.counterpartyUid)
                    PartyType.CUSTOMER -> stx.merchantUid == uid &&
                        stx.merchantBusinessId == businessId &&
                        party.counterpartyUid != null &&
                        stx.customerUid == party.counterpartyUid
                    PartyType.SUPPLIER, PartyType.SHOPKEEPER -> false
                }
            }
        } else false
        val summary = if (party != null) {
            BalanceCalculator.calculatePartyBalances(uid, businessId, listOf(party), partyTxs, allShared).firstOrNull()
        } else null
        val netSigned = (summary?.receivablePaisa ?: 0L) - (summary?.payablePaisa ?: 0L)
        return PartyDeleteStats(
            privateTxCount = partyTxs.size,
            netSignedPaisa = netSigned,
            hasLinkedSharedTxs = hasShared
        )
    }

    suspend fun deleteLedgerTransaction(txUuid: String, uidOverride: String? = null): Result<Unit> {
        return try {
            val uid = uidOverride ?: requireUserId()
            val existing = localDb.ledgerTxDao().getByUuid(txUuid)
                ?: return Result.failure(IllegalArgumentException("Transaction not found"))
            val prevSummary = "type=${existing.txType} amt=${MoneyFormatter.formatPaisaEditable(existing.amountPaisa)} paid=${MoneyFormatter.formatPaisaEditable(existing.paidPaisa)}"
            localDb.withTransaction {
                appendAuditLog(
                    ownerUid = uid,
                    targetUuid = txUuid,
                    entityType = "LEDGER_TX",
                    action = "DELETE",
                    previousSummary = prevSummary,
                    newSummary = "DELETED"
                )
                localDb.ledgerTxDao().deleteByUuid(txUuid)
                syncEngine.enqueue(uid, SyncEntityType.LEDGER_TX, txUuid, SyncOperation.DELETE)
            }
            if (autoSyncOnMutation) runCatching { syncEngine.processQueue(uid) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePartyCascade(partyId: String, uidOverride: String? = null): Result<Unit> {
        return try {
            val uid = uidOverride ?: requireUserId()
            val party = localDb.partyDao().getById(partyId)
                ?: return Result.failure(IllegalArgumentException("Party not found"))
            val partyTxs = localDb.ledgerTxDao().getByPartyId(partyId)
            val linkedSms = localDb.smsLogDao().getByPartyId(partyId)

            localDb.withTransaction {
                appendAuditLog(
                    ownerUid = uid,
                    targetUuid = partyId,
                    entityType = "PARTY",
                    action = "DELETE",
                    previousSummary = "${party.name} (${party.partyType}, txs=${partyTxs.size})",
                    newSummary = "DELETED (SMS preserved=${linkedSms.size})"
                )
                // Preserve sent SMS history cleanly — only clear party link; NEVER delete SMS logs manually
                localDb.smsLogDao().unlinkParty(partyId)
                for (sms in linkedSms) {
                    syncEngine.enqueue(uid, SyncEntityType.SMS_LOG, sms.id, SyncOperation.UPSERT)
                }
                localDb.ledgerTxDao().deleteByPartyId(partyId)
                for (tx in partyTxs) {
                    syncEngine.enqueue(uid, SyncEntityType.LEDGER_TX, tx.uuid, SyncOperation.DELETE)
                }
                localDb.partyDao().deleteById(partyId)
                syncEngine.enqueue(uid, SyncEntityType.PARTY, partyId, SyncOperation.DELETE)
            }
            if (autoSyncOnMutation) runCatching { syncEngine.processQueue(uid) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(productUuid: String, uidOverride: String? = null): Result<Unit> {
        return try {
            val uid = uidOverride ?: requireUserId()
            val product = localDb.productDao().getByUuid(productUuid)
                ?: return Result.failure(IllegalArgumentException("Product not found"))
            localDb.withTransaction {
                appendAuditLog(
                    ownerUid = uid,
                    targetUuid = productUuid,
                    entityType = "PRODUCT",
                    action = "DELETE",
                    previousSummary = "${product.name} qty=${product.stockQty}",
                    newSummary = "DELETED"
                )
                localDb.productDao().deleteByUuid(productUuid)
                syncEngine.enqueue(uid, SyncEntityType.PRODUCT, productUuid, SyncOperation.DELETE)
            }
            if (autoSyncOnMutation) runCatching { syncEngine.processQueue(uid) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteBusinessCascade(businessId: String, uidOverride: String? = null): Result<String> {
        return try {
            val uid = uidOverride ?: requireUserId()
            val businesses = localDb.businessDao().getBusinesses(uid)
            require(businesses.size > 1) { "At least one business must remain" }
            val target = businesses.firstOrNull { it.id == businessId }
                ?: return Result.failure(IllegalArgumentException("Business not found"))
            val fallback = businesses.firstOrNull { it.id != businessId && it.defaultBusiness }
                ?: businesses.first { it.id != businessId }

            val parties = localDb.partyDao().getByBusinessId(businessId)
            val txs = localDb.ledgerTxDao().getByBusinessId(businessId)
            val products = localDb.productDao().getByBusinessId(businessId)
            val smsLogs = localDb.smsLogDao().getByBusinessId(businessId)

            localDb.withTransaction {
                if (target.defaultBusiness && !fallback.defaultBusiness) {
                    localDb.businessDao().upsert(
                        fallback.copy(
                            defaultBusiness = true,
                            syncStatus = SyncStatus.PENDING_UPDATE.name,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    syncEngine.enqueue(uid, SyncEntityType.BUSINESS, fallback.id, SyncOperation.UPSERT)
                }

                // Reassign sent SMS history to surviving business so 3-month retention stays 100% intact
                if (smsLogs.isNotEmpty()) {
                    localDb.smsLogDao().reassignBusiness(businessId, fallback.id)
                    for (sms in smsLogs) {
                        syncEngine.enqueue(uid, SyncEntityType.SMS_LOG, sms.id, SyncOperation.UPSERT)
                    }
                }

                localDb.ledgerTxDao().deleteByBusinessId(businessId)
                for (tx in txs) {
                    syncEngine.enqueue(uid, SyncEntityType.LEDGER_TX, tx.uuid, SyncOperation.DELETE)
                }

                localDb.partyDao().deleteByBusinessId(businessId)
                for (p in parties) {
                    syncEngine.enqueue(uid, SyncEntityType.PARTY, p.id, SyncOperation.DELETE)
                }

                localDb.productDao().deleteByBusinessId(businessId)
                for (pr in products) {
                    syncEngine.enqueue(uid, SyncEntityType.PRODUCT, pr.uuid, SyncOperation.DELETE)
                }

                localDb.productDao().deleteMovementsByBusinessId(businessId)
                localDb.businessDao().deleteById(businessId)
                syncEngine.enqueue(uid, SyncEntityType.BUSINESS, businessId, SyncOperation.DELETE)
                syncEngine.enqueue(uid, SyncEntityType.SHOP_DIRECTORY, businessId, SyncOperation.DELETE)

                appendAuditLog(
                    ownerUid = uid,
                    targetUuid = businessId,
                    entityType = "BUSINESS",
                    action = "DELETE",
                    previousSummary = "${target.name} (parties=${parties.size}, txs=${txs.size}, products=${products.size})",
                    newSummary = "DELETED; SMS reassigned=${smsLogs.size} -> ${fallback.name}"
                )
            }
            if (autoSyncOnMutation) runCatching { syncEngine.processQueue(uid) }
            Result.success(fallback.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordSmsLog(
        businessId: String,
        partyId: String?,
        partyName: String,
        phoneNumber: String,
        templateType: String,
        messageBody: String,
        deliveryChannel: String = "SMS_APP",
        relatedAmountPaisa: Long = 0L,
        balanceDuePaisa: Long = 0L,
        senderRole: SmsRole = SmsRole.MERCHANT_TO_CUSTOMER
    ): Result<SmsLogEntity> {
        return try {
            val uid = requireUserId()
            val cleanBody = messageBody.trimEnd().take(4000)
            require(cleanBody.isNotBlank()) { "SMS body cannot be blank" }
            val now = System.currentTimeMillis()
            val expiresAt = SmsRetentionHelper.computeExpiryEpochMs(now)
            val id = "sms_${UUID.randomUUID().toString().replace("-", "").take(18)}"
            val cleanPhone = MoneyFormatter.normalizeBdPhone(phoneNumber).ifBlank { phoneNumber.trim() }.take(40)
            val entity = SmsLogEntity(
                id = id,
                ownerUid = uid,
                businessId = businessId,
                partyId = partyId,
                partyName = partyName.trim().ifEmpty { cleanPhone }.take(200),
                phoneNumber = cleanPhone,
                templateType = templateType,
                messageBody = cleanBody,
                deliveryChannel = deliveryChannel,
                relatedAmountPaisa = max(0L, relatedAmountPaisa),
                balanceDuePaisa = balanceDuePaisa,
                sentAtEpochMs = now,
                expiresAtEpochMs = expiresAt,
                senderRole = senderRole.name,
                syncStatus = SyncStatus.PENDING_CREATE.name,
                createdAtMs = now
            )
            localDb.smsLogDao().upsert(entity)
            syncEngine.enqueue(uid, SyncEntityType.SMS_LOG, id, SyncOperation.UPSERT)
            syncEngine.processQueue(uid)
            Result.success(entity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun purgeExpiredSmsLogs(
        uid: String,
        nowMs: Long = System.currentTimeMillis(),
        lastTrustedEpochMs: Long = 0L,
        onTrustedTimeObserved: suspend (Long) -> Unit = {}
    ): Result<Int> {
        return try {
            if (uid.isBlank()) return Result.success(0)
            val effectiveNow = if (SmsRetentionHelper.isClockForwardJumpSuspicious(nowMs, lastTrustedEpochMs)) {
                val serverMs = fetchFirestoreServerTimeMs(uid) ?: return Result.success(0)
                onTrustedTimeObserved(serverMs)
                serverMs
            } else {
                if (nowMs > lastTrustedEpochMs) {
                    onTrustedTimeObserved(nowMs)
                }
                nowMs
            }
            val purged = purgeExpiredSmsLogsAtVerifiedTime(uid, effectiveNow)
            Result.success(purged)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun purgeExpiredSmsLogsAtVerifiedTime(uid: String, verifiedNowMs: Long): Int {
        if (uid.isBlank()) return 0
        val logs = localDb.smsLogDao().getSmsLogs(uid)
        var purgedCount = 0
        for (log in logs) {
            val resolvedExpiry = SmsRetentionHelper.resolveExpiryEpochMs(log.sentAtEpochMs, log.expiresAtEpochMs)
            if (log.expiresAtEpochMs <= 0L) {
                localDb.smsLogDao().upsert(log.copy(expiresAtEpochMs = resolvedExpiry))
            }
            if (verifiedNowMs >= resolvedExpiry) {
                localDb.smsLogDao().deleteExpiredById(log.id)
                syncEngine.enqueue(uid, SyncEntityType.SMS_LOG, log.id, SyncOperation.DELETE)
                purgedCount++
            }
        }
        if (purgedCount > 0 && autoSyncOnMutation) {
            runCatching { syncEngine.processQueue(uid) }
        }
        return purgedCount
    }

    private suspend fun fetchFirestoreServerTimeMs(uid: String): Long? {
        if (!autoSyncOnMutation) return null
        return withTimeoutOrNull(4_000L) {
            runCatching {
                val userRef = firestore.collection("users").document(uid)
                userRef.update("updatedAt", FieldValue.serverTimestamp()).await()
                val snap = userRef.get().await()
                snap.getTimestamp("updatedAt")?.toDate()?.time
            }.getOrNull()
        }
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
                    val pendingDeletes = localDb.syncQueueDao().getPendingDeleteEntityUuids(uid).toSet()
                    val localMap = localDb.businessDao().getBusinesses(uid).associateBy { it.id }
                    val merged = snap.documents.mapNotNull { doc ->
                        if (doc.id in pendingDeletes) return@mapNotNull null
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
                    val pendingDeletes = localDb.syncQueueDao().getPendingDeleteEntityUuids(uid).toSet()
                    val localMap = localDb.partyDao().getParties(uid).associateBy { it.id }
                    val merged = snap.documents.mapNotNull { doc ->
                        if (doc.id in pendingDeletes) return@mapNotNull null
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
                    val pendingDeletes = localDb.syncQueueDao().getPendingDeleteEntityUuids(uid).toSet()
                    val localMap = localDb.ledgerTxDao().getTransactions(uid).associateBy { it.uuid }
                    val merged = snap.documents.mapNotNull { doc ->
                        if (doc.id in pendingDeletes) return@mapNotNull null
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
                    val pendingDeletes = localDb.syncQueueDao().getPendingDeleteEntityUuids(uid).toSet()
                    val localMap = localDb.productDao().getProducts(uid).associateBy { it.uuid }
                    val merged = snap.documents.mapNotNull { doc ->
                        if (doc.id in pendingDeletes) return@mapNotNull null
                        val data = doc.data ?: return@mapNotNull null
                        val local = localMap[doc.id]
                        if (local != null && local.syncStatus != SyncStatus.SYNCED.name) local
                        else FirestoreMappers.mapProductFromDoc(doc.id, data)
                    }
                    if (merged.isNotEmpty()) localDb.productDao().upsertAll(merged)
                }
        }

        childScope.launch {
            userDoc.collection("stock_movements").snapshots()
                .catch { e -> handleListenerError(e, uid, "users/$uid/stock_movements") }
                .collect { snap ->
                    val merged = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        FirestoreMappers.mapStockMovementFromDoc(doc.id, data)
                    }
                    if (merged.isNotEmpty()) localDb.productDao().insertMovements(merged)
                }
        }

        childScope.launch {
            userDoc.collection("audit_logs").snapshots()
                .catch { e -> handleListenerError(e, uid, "users/$uid/audit_logs") }
                .collect { snap ->
                    val merged = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        FirestoreMappers.mapAuditLogFromDoc(doc.id, data)
                    }
                    if (merged.isNotEmpty()) localDb.auditLogDao().insertAll(merged)
                }
        }

        childScope.launch {
            userDoc.collection("sms_logs").snapshots()
                .catch { e -> handleListenerError(e, uid, "users/$uid/sms_logs") }
                .collect { snap ->
                    val pendingDeletes = localDb.syncQueueDao().getPendingDeleteEntityUuids(uid).toSet()
                    val localMap = localDb.smsLogDao().getSmsLogs(uid).associateBy { it.id }
                    val now = System.currentTimeMillis()
                    val merged = snap.documents.mapNotNull { doc ->
                        if (doc.id in pendingDeletes) return@mapNotNull null
                        val data = doc.data ?: return@mapNotNull null
                        val local = localMap[doc.id]
                        val mapped = if (local != null && local.syncStatus != SyncStatus.SYNCED.name) local
                        else FirestoreMappers.mapSmsLogFromDoc(doc.id, data)
                        if (SmsRetentionHelper.isExpired(mapped.sentAtEpochMs, mapped.expiresAtEpochMs, now)) {
                            syncEngine.enqueue(uid, SyncEntityType.SMS_LOG, doc.id, SyncOperation.DELETE)
                            null
                        } else {
                            mapped
                        }
                    }
                    if (merged.isNotEmpty()) localDb.smsLogDao().upsertAll(merged)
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
            for (stx in toSave) {
                val status = SharedTxStatus.safeParse(stx.status)
                if (status == SharedTxStatus.APPROVED ||
                    status == SharedTxStatus.EDIT_PENDING ||
                    status == SharedTxStatus.PENDING_APPROVAL
                ) {
                    ensurePartnerPartyForSharedTx(uid, stx)
                }
            }
        }
    }

    /**
     * Ensures a counterparty from a shared transaction is represented as a PartyEntity locally
     * so Dena-Paona and PartyLedger stay consistent with Dashboard totals.
     */
    suspend fun ensurePartnerPartyForSharedTx(
        uid: String,
        stx: SharedTransactionEntity
    ) {
        val existingParties = localDb.partyDao().getParties(uid)
        val now = System.currentTimeMillis()
        if (uid == stx.merchantUid) {
            val alreadyExists = existingParties.any {
                it.businessId == stx.merchantBusinessId &&
                    it.counterpartyUid == stx.customerUid &&
                    PartyType.safeParse(it.partyType) != PartyType.LINKED_SHOP
            }
            if (!alreadyExists && stx.customerUid.isNotBlank()) {
                val party = PartyEntity(
                    id = "pty_sh_${stx.customerUid.take(10)}_${stx.merchantBusinessId.take(8)}",
                    ownerUid = uid,
                    businessId = stx.merchantBusinessId,
                    name = stx.customerName.ifBlank { "Customer" }.take(200),
                    phone = stx.customerPhone?.takeIf { it.isNotBlank() }?.take(40),
                    partyType = PartyType.CUSTOMER.name,
                    counterpartyUid = stx.customerUid,
                    syncStatus = SyncStatus.PENDING_CREATE.name,
                    createdAtMs = now,
                    updatedAtMs = now
                )
                localDb.partyDao().upsert(party)
                syncEngine.enqueue(uid, SyncEntityType.PARTY, party.id, SyncOperation.UPSERT)
            }
        } else if (uid == stx.customerUid) {
            val alreadyExists = existingParties.any {
                PartyType.safeParse(it.partyType) == PartyType.LINKED_SHOP &&
                    (it.linkedShopId == stx.merchantBusinessId || it.counterpartyUid == stx.merchantUid)
            }
            if (!alreadyExists && stx.merchantUid.isNotBlank()) {
                val businesses = localDb.businessDao().getBusinesses(uid)
                val targetBizId = businesses.firstOrNull { it.defaultBusiness }?.id
                    ?: businesses.firstOrNull()?.id
                    ?: return
                val party = PartyEntity(
                    id = "pty_shop_${stx.merchantBusinessId.take(16)}",
                    ownerUid = uid,
                    businessId = targetBizId,
                    name = stx.merchantName.ifBlank { "Shop" }.take(200),
                    partyType = PartyType.LINKED_SHOP.name,
                    counterpartyUid = stx.merchantUid,
                    linkedShopId = stx.merchantBusinessId,
                    syncStatus = SyncStatus.PENDING_CREATE.name,
                    createdAtMs = now,
                    updatedAtMs = now
                )
                localDb.partyDao().upsert(party)
                syncEngine.enqueue(uid, SyncEntityType.PARTY, party.id, SyncOperation.UPSERT)
            }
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
                },
                smsLogs = localDb.smsLogDao().getSmsLogs(uid).map {
                    BackupSmsLog(
                        id = it.id,
                        businessId = it.businessId,
                        partyId = it.partyId,
                        partyName = it.partyName,
                        phoneNumber = it.phoneNumber,
                        templateType = it.templateType,
                        messageBody = it.messageBody,
                        deliveryChannel = it.deliveryChannel,
                        relatedAmountPaisa = it.relatedAmountPaisa,
                        balanceDuePaisa = it.balanceDuePaisa,
                        sentAtEpochMs = it.sentAtEpochMs,
                        expiresAtEpochMs = SmsRetentionHelper.resolveExpiryEpochMs(it.sentAtEpochMs, it.expiresAtEpochMs),
                        senderRole = it.senderRole
                    )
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
            bundle.smsLogs.forEach { s ->
                val resolvedExpiry = SmsRetentionHelper.resolveExpiryEpochMs(s.sentAtEpochMs, s.expiresAtEpochMs)
                if (!SmsRetentionHelper.isExpired(s.sentAtEpochMs, resolvedExpiry, now)) {
                    val entity = SmsLogEntity(
                        id = s.id,
                        ownerUid = uid,
                        businessId = s.businessId,
                        partyId = s.partyId,
                        partyName = s.partyName,
                        phoneNumber = s.phoneNumber,
                        templateType = s.templateType,
                        messageBody = s.messageBody,
                        deliveryChannel = s.deliveryChannel,
                        relatedAmountPaisa = s.relatedAmountPaisa,
                        balanceDuePaisa = s.balanceDuePaisa,
                        sentAtEpochMs = s.sentAtEpochMs,
                        expiresAtEpochMs = resolvedExpiry,
                        senderRole = s.senderRole,
                        syncStatus = SyncStatus.PENDING_CREATE.name,
                        createdAtMs = now
                    )
                    localDb.smsLogDao().upsert(entity)
                    syncEngine.enqueue(uid, SyncEntityType.SMS_LOG, entity.id, SyncOperation.UPSERT)
                    count++
                }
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
            val subcollections = listOf("businesses", "parties", "ledger_transactions", "products", "stock_movements", "audit_logs", "sms_logs")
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
            localDb.smsLogDao().deleteAllForUser(uid)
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
