package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BusinessEntity::class,
        PartyEntity::class,
        LedgerTransactionEntity::class,
        SharedTransactionEntity::class,
        ProductEntity::class,
        StockMovementEntity::class,
        AuditLogEntity::class,
        SyncQueueEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HisabDatabase : RoomDatabase() {
    abstract fun businessDao(): BusinessDao
    abstract fun partyDao(): PartyDao
    abstract fun ledgerTxDao(): LedgerTxDao
    abstract fun sharedTxDao(): SharedTxDao
    abstract fun productDao(): ProductDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun syncQueueDao(): SyncQueueDao

    companion object {
        @Volatile
        private var INSTANCE: HisabDatabase? = null

        fun getInstance(context: Context): HisabDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HisabDatabase::class.java,
                    "hisabsathi_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
