package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SyncStatus {
    PENDING_CREATE,
    PENDING_UPDATE,
    SYNCED,
    CONFLICT,
    FAILED;

    companion object {
        fun safeParse(raw: String?): SyncStatus =
            entries.firstOrNull { it.name == raw } ?: SYNCED
    }
}

enum class PartyType {
    CUSTOMER,
    SUPPLIER,
    LINKED_SHOP,
    SHOPKEEPER;

    companion object {
        fun safeParse(raw: String?): PartyType =
            entries.firstOrNull { it.name == raw } ?: CUSTOMER
    }
}

enum class LedgerTxType {
    CREDIT_SALE,
    CASH_SALE,
    CASH_RECEIVED,
    SUPPLIER_PAYMENT,
    PURCHASE,
    OTHER_INCOME,
    OTHER_EXPENSE;

    companion object {
        fun safeParse(raw: String?): LedgerTxType =
            entries.firstOrNull { it.name == raw } ?: CREDIT_SALE
    }
}

enum class SharedTxDirection {
    CREDIT_PURCHASE,
    PAYMENT_MADE;

    companion object {
        fun safeParse(raw: String?): SharedTxDirection =
            entries.firstOrNull { it.name == raw } ?: CREDIT_PURCHASE
    }
}

enum class SharedTxStatus {
    PENDING_APPROVAL,
    APPROVED,
    REJECTED,
    EDIT_PENDING,
    CANCELLED;

    companion object {
        fun safeParse(raw: String?): SharedTxStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_APPROVAL
    }
}

enum class MovementType {
    IN,
    OUT;

    companion object {
        fun safeParse(raw: String?): MovementType =
            entries.firstOrNull { it.name == raw } ?: IN
    }
}

enum class SyncEntityType {
    BUSINESS,
    PARTY,
    LEDGER_TX,
    SHARED_TX,
    PRODUCT,
    STOCK_MOVEMENT,
    AUDIT_LOG,
    SHOP_DIRECTORY,
    SMS_LOG
}

enum class SyncOperation {
    UPSERT,
    SHARED_CREATE,
    SHARED_DECIDE,
    SHARED_CANCEL,
    SHARED_PROPOSE_EDIT,
    SHARED_ACCEPT_EDIT,
    SHARED_REJECT_EDIT,
    DELETE
}

enum class SyncQueueStatus {
    QUEUED,
    SYNCING,
    FAILED,
    CONFLICT
}

@Entity(tableName = "businesses")
data class BusinessEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val defaultBusiness: Boolean = false,
    val discoverable: Boolean = false,
    val qrToken: String,
    val syncStatus: String = SyncStatus.PENDING_CREATE.name,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "parties",
    indices = [Index("ownerUid"), Index("businessId")]
)
data class PartyEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val businessId: String,
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val note: String? = null,
    val partyType: String = PartyType.CUSTOMER.name,
    val counterpartyUid: String? = null,
    val linkedShopId: String? = null,
    val syncStatus: String = SyncStatus.PENDING_CREATE.name,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "ledger_transactions",
    indices = [Index("ownerUid"), Index("businessId"), Index("partyId")]
)
data class LedgerTransactionEntity(
    @PrimaryKey val uuid: String,
    val ownerUid: String,
    val businessId: String,
    val partyId: String? = null,
    val txType: String,
    val amountPaisa: Long,
    val paidPaisa: Long,
    val duePaisa: Long,
    val txDateEpochMs: Long,
    val note: String? = null,
    val productSummary: String? = null,
    val version: Long = 1L,
    val syncStatus: String = SyncStatus.PENDING_CREATE.name,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "shared_transactions",
    indices = [Index("merchantUid"), Index("customerUid"), Index("status")]
)
data class SharedTransactionEntity(
    @PrimaryKey val txUuid: String,
    val merchantUid: String,
    val merchantBusinessId: String,
    val merchantName: String,
    val customerUid: String,
    val customerName: String,
    val customerPhone: String? = null,
    val createdByUid: String,
    val entryDirection: String,
    val amountPaisa: Long,
    val paidPaisa: Long,
    val itemDescription: String? = null,
    val note: String? = null,
    val txDateEpochMs: Long,
    val status: String = SharedTxStatus.PENDING_APPROVAL.name,
    val proposedAmountPaisa: Long? = null,
    val proposedPaidPaisa: Long? = null,
    val proposedNote: String? = null,
    val editProposedByUid: String? = null,
    val version: Long = 1L,
    val syncStatus: String = SyncStatus.PENDING_CREATE.name,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "products",
    indices = [Index("ownerUid"), Index("businessId")]
)
data class ProductEntity(
    @PrimaryKey val uuid: String,
    val ownerUid: String,
    val businessId: String,
    val name: String,
    val sku: String? = null,
    val unit: String = "pcs",
    val buyPricePaisa: Long,
    val sellPricePaisa: Long,
    val stockQty: Long,
    val lowStockThreshold: Long = 5L,
    val syncStatus: String = SyncStatus.PENDING_CREATE.name,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "stock_movements",
    indices = [Index("ownerUid"), Index("productId")]
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val businessId: String,
    val productId: String,
    val movementType: String,
    val qtyDelta: Long,
    val note: String? = null,
    val occurredAtEpochMs: Long,
    val syncStatus: String = SyncStatus.PENDING_CREATE.name
)

@Entity(
    tableName = "audit_logs",
    indices = [Index("ownerUid"), Index("targetUuid")]
)
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val targetUuid: String,
    val entityType: String,
    val action: String,
    val previousSummary: String,
    val newSummary: String,
    val actorUid: String,
    val occurredAtEpochMs: Long,
    val syncStatus: String = SyncStatus.PENDING_CREATE.name
)

@Entity(
    tableName = "sync_queue",
    indices = [Index("ownerUid"), Index("status"), Index("entityUuid")]
)
data class SyncQueueEntity(
    @PrimaryKey val opId: String,
    val ownerUid: String,
    val entityType: String,
    val entityUuid: String,
    val operation: String,
    val payloadJson: String,
    val status: String = SyncQueueStatus.QUEUED.name,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "sms_logs",
    indices = [Index("ownerUid"), Index("businessId"), Index("partyId"), Index("sentAtEpochMs")]
)
data class SmsLogEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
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
    val senderRole: String = "MERCHANT_TO_CUSTOMER",
    val syncStatus: String = SyncStatus.PENDING_CREATE.name,
    val createdAtMs: Long
)
