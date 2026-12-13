package com.example.data.remote

import androidx.annotation.Keep
import com.example.data.local.AuditLogEntity
import com.example.data.local.BusinessEntity
import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.PartyEntity
import com.example.data.local.ProductEntity
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.SmsLogEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SyncStatus
import com.example.util.SmsRetentionHelper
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
        "name" to name.take(200),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(40),
        "address" to address?.takeIf { it.isNotBlank() }?.take(1000),
        "defaultBusiness" to defaultBusiness,
        "discoverable" to discoverable,
        "qrToken" to qrToken.take(200),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun BusinessEntity.toUpdateMap(): Map<String, Any> = nonNullMap(
        "name" to name.take(200),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(40),
        "address" to address?.takeIf { it.isNotBlank() }?.take(1000),
        "defaultBusiness" to defaultBusiness,
        "discoverable" to discoverable,
        "qrToken" to qrToken.take(200),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun PartyEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "businessId" to businessId,
        "name" to name.take(200),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(40),
        "address" to address?.takeIf { it.isNotBlank() }?.take(1000),
        "note" to note?.takeIf { it.isNotBlank() }?.take(2000),
        "partyType" to partyType,
        "counterpartyUid" to counterpartyUid?.takeIf { it.isNotBlank() },
        "linkedShopId" to linkedShopId?.takeIf { it.isNotBlank() },
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun PartyEntity.toUpdateMap(): Map<String, Any> = nonNullMap(
        "name" to name.take(200),
        "phone" to phone?.takeIf { it.isNotBlank() }?.take(40),
        "address" to address?.takeIf { it.isNotBlank() }?.take(1000),
        "note" to note?.takeIf { it.isNotBlank() }?.take(2000),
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
        "note" to note?.takeIf { it.isNotBlank() }?.take(2000),
        "productSummary" to productSummary?.takeIf { it.isNotBlank() }?.take(1000),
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
        "note" to note?.takeIf { it.isNotBlank() }?.take(2000),
        "productSummary" to productSummary?.takeIf { it.isNotBlank() }?.take(1000),
        "version" to version,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun ProductEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "businessId" to businessId,
        "name" to name.take(200),
        "sku" to sku?.takeIf { it.isNotBlank() }?.take(100),
        "unit" to unit.take(40),
        "buyPricePaisa" to buyPricePaisa,
        "sellPricePaisa" to sellPricePaisa,
        "stockQty" to stockQty,
        "lowStockThreshold" to lowStockThreshold,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun ProductEntity.toUpdateMap(): Map<String, Any> = nonNullMap(
        "name" to name.take(200),
        "sku" to sku?.takeIf { it.isNotBlank() }?.take(100),
        "unit" to unit.take(40),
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
        "note" to note?.takeIf { it.isNotBlank() }?.take(2000),
        "occurredAtEpochMs" to occurredAtEpochMs,
        "createdAt" to FieldValue.serverTimestamp()
    )

    fun AuditLogEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "targetUuid" to targetUuid,
        "entityType" to entityType,
        "action" to action.take(80),
        "previousSummary" to previousSummary.take(2000),
        "newSummary" to newSummary.take(2000),
        "actorUid" to actorUid,
        "occurredAtEpochMs" to occurredAtEpochMs,
        "createdAt" to FieldValue.serverTimestamp()
    )

    fun SmsLogEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "ownerUid" to ownerUid,
        "businessId" to businessId,
        "partyId" to partyId?.takeIf { it.isNotBlank() },
        "partyName" to partyName.take(200),
        "phoneNumber" to phoneNumber.take(40),
        "templateType" to templateType,
        "messageBody" to messageBody.take(4000),
        "deliveryChannel" to deliveryChannel,
        "relatedAmountPaisa" to relatedAmountPaisa,
        "balanceDuePaisa" to balanceDuePaisa,
        "sentAtEpochMs" to sentAtEpochMs,
        "expiresAtEpochMs" to SmsRetentionHelper.resolveExpiryEpochMs(sentAtEpochMs, expiresAtEpochMs),
        "senderRole" to senderRole,
        "createdAt" to FieldValue.serverTimestamp()
    )

    fun SmsLogEntity.toUpdateMap(): Map<String, Any> = mapOf(
        "businessId" to businessId,
        "partyId" to (partyId?.takeIf { it.isNotBlank() } ?: FieldValue.delete()),
        "expiresAtEpochMs" to SmsRetentionHelper.resolveExpiryEpochMs(sentAtEpochMs, expiresAtEpochMs),
        "senderRole" to senderRole
    )

    fun SharedTransactionEntity.toCreateMap(): Map<String, Any> = nonNullMap(
        "merchantUid" to merchantUid,
        "merchantBusinessId" to merchantBusinessId,
        "merchantName" to merchantName.take(200),
        "customerUid" to customerUid,
        "customerName" to customerName.take(200),
        "customerPhone" to customerPhone?.takeIf { it.isNotBlank() }?.take(40),
        "createdByUid" to createdByUid,
        "entryDirection" to entryDirection,
        "amountPaisa" to amountPaisa,
        "paidPaisa" to paidPaisa,
        "itemDescription" to itemDescription?.takeIf { it.isNotBlank() }?.take(1000),
        "note" to note?.takeIf { it.isNotBlank() }?.take(2000),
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

    fun mapStockMovementFromDoc(id: String, data: Map<String, Any?>): StockMovementEntity {
        val occurred = (data["occurredAtEpochMs"] as? Number)?.toLong()
            ?: (data["createdAt"] as? Timestamp)?.toDate()?.time
            ?: System.currentTimeMillis()
        return StockMovementEntity(
            id = id,
            ownerUid = data["ownerUid"] as? String ?: "",
            businessId = data["businessId"] as? String ?: "",
            productId = data["productId"] as? String ?: "",
            movementType = data["movementType"] as? String ?: "IN",
            qtyDelta = (data["qtyDelta"] as? Number)?.toLong() ?: 0L,
            note = data["note"] as? String,
            occurredAtEpochMs = occurred,
            syncStatus = SyncStatus.SYNCED.name
        )
    }

    fun mapAuditLogFromDoc(id: String, data: Map<String, Any?>): AuditLogEntity {
        val occurred = (data["occurredAtEpochMs"] as? Number)?.toLong()
            ?: (data["createdAt"] as? Timestamp)?.toDate()?.time
            ?: System.currentTimeMillis()
        return AuditLogEntity(
            id = id,
            ownerUid = data["ownerUid"] as? String ?: "",
            targetUuid = data["targetUuid"] as? String ?: "",
            entityType = data["entityType"] as? String ?: "",
            action = data["action"] as? String ?: "",
            previousSummary = data["previousSummary"] as? String ?: "",
            newSummary = data["newSummary"] as? String ?: "",
            actorUid = data["actorUid"] as? String ?: "",
            occurredAtEpochMs = occurred,
            syncStatus = SyncStatus.SYNCED.name
        )
    }

    fun mapSmsLogFromDoc(id: String, data: Map<String, Any?>): SmsLogEntity {
        val created = (data["createdAt"] as? Timestamp)?.toDate()?.time ?: System.currentTimeMillis()
        val sentAt = (data["sentAtEpochMs"] as? Number)?.toLong() ?: created
        val storedExpiry = (data["expiresAtEpochMs"] as? Number)?.toLong() ?: 0L
        return SmsLogEntity(
            id = id,
            ownerUid = data["ownerUid"] as? String ?: "",
            businessId = data["businessId"] as? String ?: "",
            partyId = data["partyId"] as? String,
            partyName = data["partyName"] as? String ?: "",
            phoneNumber = data["phoneNumber"] as? String ?: "",
            templateType = data["templateType"] as? String ?: "CUSTOM",
            messageBody = data["messageBody"] as? String ?: "",
            deliveryChannel = data["deliveryChannel"] as? String ?: "SMS_APP",
            relatedAmountPaisa = (data["relatedAmountPaisa"] as? Number)?.toLong() ?: 0L,
            balanceDuePaisa = (data["balanceDuePaisa"] as? Number)?.toLong() ?: 0L,
            sentAtEpochMs = sentAt,
            expiresAtEpochMs = SmsRetentionHelper.resolveExpiryEpochMs(sentAt, storedExpiry),
            senderRole = data["senderRole"] as? String ?: "MERCHANT_TO_CUSTOMER",
            syncStatus = SyncStatus.SYNCED.name,
            createdAtMs = created
        )
    }
}
