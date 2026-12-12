package com.example.data.remote

import androidx.annotation.Keep
import com.example.data.local.AuditLogEntity
import com.example.data.local.BusinessEntity
import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.PartyEntity
import com.example.data.local.ProductEntity
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SyncStatus
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class ShopDirectoryEntry(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val businessId: String = "",
    val shopName: String = "",
    val phoneNormalized: String = "",
    val address: String? = null,
    val qrToken: String = "",
    val discoverable: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

object FirestoreMappers {

    @Suppress("UNCHECKED_CAST")
    private fun nonNullMap(vararg pairs: Pair<String, Any?>): Map<String, Any> =
        pairs.toMap().filterValues { it != null } as Map<String, Any>

    fun BusinessEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "name" to name.take(80),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(24),
        "address" to address?.takeIf { it.isNotBlank() }?.take(200),
        "defaultBusiness" to defaultBusiness,
        "discoverable" to discoverable,
        "qrToken" to qrToken.take(128),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun BusinessEntity.toUpdateMap(): Map<String, Any> = nonNullMap(
        "name" to name.take(80),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(24),
        "address" to address?.takeIf { it.isNotBlank() }?.take(200),
        "defaultBusiness" to defaultBusiness,
        "discoverable" to discoverable,
        "qrToken" to qrToken.take(128),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun PartyEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "businessId" to businessId,
        "name" to name.take(80),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(24),
        "address" to address?.takeIf { it.isNotBlank() }?.take(200),
        "note" to note?.takeIf { it.isNotBlank() }?.take(300),
        "partyType" to partyType,
        "counterpartyUid" to counterpartyUid?.takeIf { it.isNotBlank() },
        "linkedShopId" to linkedShopId?.takeIf { it.isNotBlank() },
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun PartyEntity.toUpdateMap(): Map<String, Any> = nonNullMap(
        "name" to name.take(80),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(24),
        "address" to address?.takeIf { it.isNotBlank() }?.take(200),
        "note" to note?.takeIf { it.isNotBlank() }?.take(300),
        "partyType" to partyType,
        "counterpartyUid" to counterpartyUid?.takeIf { it.isNotBlank() },
        "linkedShopId" to linkedShopId?.takeIf { it.isNotBlank() },
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun LedgerTransactionEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "businessId" to businessId,
        "partyId" to partyId?.takeIf { it.isNotBlank() },
        "txType" to txType,
        "amountPaisa" to amountPaisa,
        "paidPaisa" to paidPaisa,
        "duePaisa" to duePaisa,
        "txDateEpochMs" to txDateEpochMs,
        "note" to note?.takeIf { it.isNotBlank() }?.take(300),
        "productSummary" to productSummary?.takeIf { it.isNotBlank() }?.take(200),
        "version" to version,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun LedgerTransactionEntity.toUpdateMap(): Map<String, Any> = nonNullMap(
        "partyId" to partyId?.takeIf { it.isNotBlank() },
        "txType" to txType,
        "amountPaisa" to amountPaisa,
        "paidPaisa" to paidPaisa,
        "duePaisa" to duePaisa,
        "txDateEpochMs" to txDateEpochMs,
        "note" to note?.takeIf { it.isNotBlank() }?.take(300),
        "productSummary" to productSummary?.takeIf { it.isNotBlank() }?.take(200),
        "version" to version,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun ProductEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "businessId" to businessId,
        "name" to name.take(80),
        "sku" to sku?.takeIf { it.isNotBlank() }?.take(40),
        "unit" to unit.take(20),
        "buyPricePaisa" to buyPricePaisa,
        "sellPricePaisa" to sellPricePaisa,
        "stockQty" to stockQty,
        "lowStockThreshold" to lowStockThreshold,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun ProductEntity.toUpdateMap(): Map<String, Any> = nonNullMap(
        "name" to name.take(80),
        "sku" to sku?.takeIf { it.isNotBlank() }?.take(40),
        "unit" to unit.take(20),
        "buyPricePaisa" to buyPricePaisa,
        "sellPricePaisa" to sellPricePaisa,
        "stockQty" to stockQty,
        "lowStockThreshold" to lowStockThreshold,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun StockMovementEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "businessId" to businessId,
        "productId" to productId,
        "movementType" to movementType,
        "qtyDelta" to qtyDelta,
        "note" to note?.takeIf { it.isNotBlank() }?.take(200),
        "occurredAtEpochMs" to occurredAtEpochMs,
        "createdAt" to FieldValue.serverTimestamp()
    )

    fun AuditLogEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "targetUuid" to targetUuid,
        "entityType" to entityType,
        "action" to action.take(40),
        "previousSummary" to previousSummary.take(400),
        "newSummary" to newSummary.take(400),
        "actorUid" to actorUid,
        "occurredAtEpochMs" to occurredAtEpochMs,
        "createdAt" to FieldValue.serverTimestamp()
    )

    fun SharedTransactionEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "merchantUid" to merchantUid,
        "merchantBusinessId" to merchantBusinessId,
        "merchantName" to merchantName.take(80),
        "customerUid" to customerUid,
        "customerName" to customerName.take(80),
        "customerPhone" to customerPhone?.takeIf { it.isNotBlank() }?.take(24),
        "createdByUid" to createdByUid,
        "entryDirection" to entryDirection,
        "amountPaisa" to amountPaisa,
        "paidPaisa" to paidPaisa,
        "itemDescription" to itemDescription?.takeIf { it.isNotBlank() }?.take(240),
        "note" to note?.takeIf { it.isNotBlank() }?.take(300),
        "txDateEpochMs" to txDateEpochMs,
        "status" to "PENDING_APPROVAL",
        "version" to 1L,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun mapBusinessFromDoc(id: String, data: Map<String, Any?>): BusinessEntity {
        val created = (data["createdAt"] as? Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        val updated = (data["updatedAt"] as? Timestamp)?.toDate()?.time ?: created
        return BusinessEntity(
            id = id,
            ownerUid = data["ownerUid"] as? String ?: "",
            name = data["name"] as? String ?: "",
            phone = data["phone"] as? String,
            address = data["address"] as? String,
            defaultBusiness = data["defaultBusiness"] as? Boolean ?: false,
            discoverable = data["discoverable"] as? Boolean ?: false,
            qrToken = data["qrToken"] as? String ?: id,
            syncStatus = SyncStatus.SYNCED.name,
            createdAtMs = created,
            updatedAtMs = updated
        )
    }

    fun mapPartyFromDoc(id: String, data: Map<String, Any?>): PartyEntity {
        val created = (data["createdAt"] as? Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        val updated = (data["updatedAt"] as? Timestamp)?.toDate()?.time ?: created
        return PartyEntity(
            id = id,
            ownerUid = data["ownerUid"] as? String ?: "",
            businessId = data["businessId"] as? String ?: "",
            name = data["name"] as? String ?: "",
            phone = data["phone"] as? String,
            address = data["address"] as? String,
            note = data["note"] as? String,
            partyType = data["partyType"] as? String ?: "CUSTOMER",
            counterpartyUid = data["counterpartyUid"] as? String,
            linkedShopId = data["linkedShopId"] as? String,
            syncStatus = SyncStatus.SYNCED.name,
            createdAtMs = created,
            updatedAtMs = updated
        )
    }

    fun mapLedgerTxFromDoc(uuid: String, data: Map<String, Any?>): LedgerTransactionEntity {
        val created = (data["createdAt"] as? Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        val updated = (data["updatedAt"] as? Timestamp)?.toDate()?.time ?: created
        return LedgerTransactionEntity(
            uuid = uuid,
            ownerUid = data["ownerUid"] as? String ?: "",
            businessId = data["businessId"] as? String ?: "",
            partyId = data["partyId"] as? String,
            txType = data["txType"] as? String ?: "CREDIT_SALE",
            amountPaisa = (data["amountPaisa"] as? Number)?.toLong() ?: 0L,
            paidPaisa = (data["paidPaisa"] as? Number)?.toLong() ?: 0L,
            duePaisa = (data["duePaisa"] as? Number)?.toLong() ?: 0L,
            txDateEpochMs = (data["txDateEpochMs"] as? Number)?.toLong() ?: created,
            note = data["note"] as? String,
            productSummary = data["productSummary"] as? String,
            version = (data["version"] as? Number)?.toLong() ?: 1L,
            syncStatus = SyncStatus.SYNCED.name,
            createdAtMs = created,
            updatedAtMs = updated
        )
    }

    fun mapProductFromDoc(uuid: String, data: Map<String, Any?>): ProductEntity {
        val created = (data["createdAt"] as? Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        val updated = (data["updatedAt"] as? Timestamp)?.toDate()?.time ?: created
        return ProductEntity(
            uuid = uuid,
            ownerUid = data["ownerUid"] as? String ?: "",
            businessId = data["businessId"] as? String ?: "",
            name = data["name"] as? String ?: "",
            sku = data["sku"] as? String,
            unit = data["unit"] as? String ?: "pcs",
            buyPricePaisa = (data["buyPricePaisa"] as? Number)?.toLong() ?: 0L,
            sellPricePaisa = (data["sellPricePaisa"] as? Number)?.toLong() ?: 0L,
            stockQty = (data["stockQty"] as? Number)?.toLong() ?: 0L,
            lowStockThreshold = (data["lowStockThreshold"] as? Number)?.toLong() ?: 5L,
            syncStatus = SyncStatus.SYNCED.name,
            createdAtMs = created,
            updatedAtMs = updated
        )
    }

    fun mapSharedTxFromDoc(txUuid: String, data: Map<String, Any?>): SharedTransactionEntity {
        val created = (data["createdAt"] as? Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        val updated = (data["updatedAt"] as? Timestamp)?.toDate()?.time ?: created
        return SharedTransactionEntity(
            txUuid = txUuid,
            merchantUid = data["merchantUid"] as? String ?: "",
            merchantBusinessId = data["merchantBusinessId"] as? String ?: "",
            merchantName = data["merchantName"] as? String ?: "",
            customerUid = data["customerUid"] as? String ?: "",
            customerName = data["customerName"] as? String ?: "",
            customerPhone = data["customerPhone"] as? String,
            createdByUid = data["createdByUid"] as? String ?: "",
            entryDirection = data["entryDirection"] as? String ?: "CREDIT_PURCHASE",
            amountPaisa = (data["amountPaisa"] as? Number)?.toLong() ?: 0L,
            paidPaisa = (data["paidPaisa"] as? Number)?.toLong() ?: 0L,
            itemDescription = data["itemDescription"] as? String,
            note = data["note"] as? String,
            txDateEpochMs = (data["txDateEpochMs"] as? Number)?.toLong() ?: created,
            status = data["status"] as? String ?: "PENDING_APPROVAL",
            proposedAmountPaisa = (data["proposedAmountPaisa"] as? Number)?.toLong(),
            proposedPaidPaisa = (data["proposedPaidPaisa"] as? Number)?.toLong(),
            proposedNote = data["proposedNote"] as? String,
            editProposedByUid = data["editProposedByUid"] as? String,
            version = (data["version"] as? Number)?.toLong() ?: 1L,
            syncStatus = SyncStatus.SYNCED.name,
            createdAtMs = created,
            updatedAtMs = updated
        )
    }
}
