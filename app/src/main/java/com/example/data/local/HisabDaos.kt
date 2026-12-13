package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BusinessDao {
    @Query("SELECT * FROM businesses WHERE ownerUid = :uid ORDER BY defaultBusiness DESC, createdAtMs ASC")
    fun observeBusinesses(uid: String): Flow<List<BusinessEntity>>

    @Query("SELECT * FROM businesses WHERE ownerUid = :uid")
    suspend fun getBusinesses(uid: String): List<BusinessEntity>

    @Query("SELECT * FROM businesses WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BusinessEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(business: BusinessEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(businesses: List<BusinessEntity>)

    @Query("DELETE FROM businesses WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM businesses WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}

@Dao
interface PartyDao {
    @Query("SELECT * FROM parties WHERE ownerUid = :uid ORDER BY updatedAtMs DESC")
    fun observeParties(uid: String): Flow<List<PartyEntity>>

    @Query("SELECT * FROM parties WHERE ownerUid = :uid")
    suspend fun getParties(uid: String): List<PartyEntity>

    @Query("SELECT * FROM parties WHERE businessId = :businessId")
    suspend fun getByBusinessId(businessId: String): List<PartyEntity>

    @Query("SELECT * FROM parties WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PartyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(party: PartyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(parties: List<PartyEntity>)

    @Query("DELETE FROM parties WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM parties WHERE businessId = :businessId")
    suspend fun deleteByBusinessId(businessId: String)

    @Query("DELETE FROM parties WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}

@Dao
interface LedgerTxDao {
    @Query("SELECT * FROM ledger_transactions WHERE ownerUid = :uid ORDER BY txDateEpochMs DESC, createdAtMs DESC")
    fun observeTransactions(uid: String): Flow<List<LedgerTransactionEntity>>

    @Query("SELECT * FROM ledger_transactions WHERE ownerUid = :uid")
    suspend fun getTransactions(uid: String): List<LedgerTransactionEntity>

    @Query("SELECT * FROM ledger_transactions WHERE partyId = :partyId")
    suspend fun getByPartyId(partyId: String): List<LedgerTransactionEntity>

    @Query("SELECT * FROM ledger_transactions WHERE businessId = :businessId")
    suspend fun getByBusinessId(businessId: String): List<LedgerTransactionEntity>

    @Query("SELECT * FROM ledger_transactions WHERE uuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): LedgerTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tx: LedgerTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(txs: List<LedgerTransactionEntity>)

    @Query("DELETE FROM ledger_transactions WHERE uuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("DELETE FROM ledger_transactions WHERE partyId = :partyId")
    suspend fun deleteByPartyId(partyId: String)

    @Query("DELETE FROM ledger_transactions WHERE businessId = :businessId")
    suspend fun deleteByBusinessId(businessId: String)

    @Query("DELETE FROM ledger_transactions WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}

@Dao
interface SharedTxDao {
    @Query("SELECT * FROM shared_transactions WHERE merchantUid = :uid OR customerUid = :uid ORDER BY txDateEpochMs DESC, createdAtMs DESC")
    fun observeForUser(uid: String): Flow<List<SharedTransactionEntity>>

    @Query("SELECT * FROM shared_transactions WHERE merchantUid = :uid OR customerUid = :uid")
    suspend fun getForUser(uid: String): List<SharedTransactionEntity>

    @Query("SELECT * FROM shared_transactions WHERE txUuid = :txUuid LIMIT 1")
    suspend fun getByUuid(txUuid: String): SharedTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tx: SharedTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(txs: List<SharedTransactionEntity>)

    @Query("DELETE FROM shared_transactions WHERE merchantUid = :uid OR customerUid = :uid")
    suspend fun deleteLocalForUser(uid: String)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE ownerUid = :uid ORDER BY name ASC")
    fun observeProducts(uid: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE ownerUid = :uid")
    suspend fun getProducts(uid: String): List<ProductEntity>

    @Query("SELECT * FROM products WHERE businessId = :businessId")
    suspend fun getByBusinessId(businessId: String): List<ProductEntity>

    @Query("SELECT * FROM products WHERE uuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(product: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(products: List<ProductEntity>)

    @Query("DELETE FROM products WHERE uuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("DELETE FROM products WHERE businessId = :businessId")
    suspend fun deleteByBusinessId(businessId: String)

    @Query("DELETE FROM products WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)

    @Query("SELECT * FROM stock_movements WHERE ownerUid = :uid ORDER BY occurredAtEpochMs DESC")
    fun observeStockMovements(uid: String): Flow<List<StockMovementEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMovement(movement: StockMovementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMovements(movements: List<StockMovementEntity>)

    @Query("DELETE FROM stock_movements WHERE businessId = :businessId")
    suspend fun deleteMovementsByBusinessId(businessId: String)

    @Query("DELETE FROM stock_movements WHERE ownerUid = :uid")
    suspend fun deleteMovementsForUser(uid: String)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs WHERE ownerUid = :uid ORDER BY occurredAtEpochMs DESC")
    fun observeAuditLogs(uid: String): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs WHERE ownerUid = :uid AND targetUuid = :targetUuid ORDER BY occurredAtEpochMs DESC")
    fun observeForTarget(uid: String, targetUuid: String): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: AuditLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<AuditLogEntity>)

    @Query("DELETE FROM audit_logs WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}

@Dao
interface SyncQueueDao {
    @Query("SELECT * FROM sync_queue WHERE ownerUid = :uid ORDER BY createdAtMs ASC")
    fun observeQueue(uid: String): Flow<List<SyncQueueEntity>>

    @Query("SELECT * FROM sync_queue WHERE ownerUid = :uid AND status IN ('QUEUED', 'FAILED') ORDER BY createdAtMs ASC")
    suspend fun getPendingItems(uid: String): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue WHERE ownerUid = :uid AND entityUuid = :entityUuid AND operation = :operation AND status IN ('QUEUED', 'SYNCING') LIMIT 1")
    suspend fun findActiveOp(uid: String, entityUuid: String, operation: String): SyncQueueEntity?

    @Query("DELETE FROM sync_queue WHERE ownerUid = :uid AND entityUuid = :entityUuid AND operation != 'DELETE' AND status IN ('QUEUED', 'SYNCING', 'FAILED', 'CONFLICT')")
    suspend fun deleteNonDeleteOpsForEntity(uid: String, entityUuid: String)

    @Query("SELECT entityUuid FROM sync_queue WHERE ownerUid = :uid AND operation = 'DELETE' AND status IN ('QUEUED', 'SYNCING', 'FAILED')")
    suspend fun getPendingDeleteEntityUuids(uid: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SyncQueueEntity)

    @Query("DELETE FROM sync_queue WHERE opId = :opId")
    suspend fun deleteById(opId: String)

    @Query("UPDATE sync_queue SET status = 'QUEUED', updatedAtMs = :now WHERE ownerUid = :uid AND status = 'FAILED'")
    suspend fun resetFailedToQueued(uid: String, now: Long)

    @Query("DELETE FROM sync_queue WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}

@Dao
interface SmsLogDao {
    @Query("SELECT * FROM sms_logs WHERE ownerUid = :uid ORDER BY sentAtEpochMs DESC")
    fun observeSmsLogs(uid: String): Flow<List<SmsLogEntity>>

    @Query("SELECT * FROM sms_logs WHERE ownerUid = :uid ORDER BY sentAtEpochMs DESC")
    suspend fun getSmsLogs(uid: String): List<SmsLogEntity>

    @Query("SELECT * FROM sms_logs WHERE businessId = :businessId")
    suspend fun getByBusinessId(businessId: String): List<SmsLogEntity>

    @Query("SELECT * FROM sms_logs WHERE partyId = :partyId")
    suspend fun getByPartyId(partyId: String): List<SmsLogEntity>

    @Query("SELECT * FROM sms_logs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SmsLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: SmsLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(logs: List<SmsLogEntity>)

    @Query("UPDATE sms_logs SET partyId = NULL WHERE partyId = :partyId")
    suspend fun unlinkParty(partyId: String)

    @Query("UPDATE sms_logs SET businessId = :newBusinessId WHERE businessId = :oldBusinessId")
    suspend fun reassignBusiness(oldBusinessId: String, newBusinessId: String)

    @Query("DELETE FROM sms_logs WHERE id = :id")
    suspend fun deleteExpiredById(id: String)

    @Query("DELETE FROM sms_logs WHERE ownerUid = :uid")
    suspend fun deleteAllForUser(uid: String)
}
