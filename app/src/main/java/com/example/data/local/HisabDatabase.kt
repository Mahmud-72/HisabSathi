package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BusinessEntity::class,
        PartyEntity::class,
        LedgerTransactionEntity::class,
        SharedTransactionEntity::class,
        ProductEntity::class,
        StockMovementEntity::class,
        AuditLogEntity::class,
        SyncQueueEntity::class,
        SmsLogEntity::class
    ],
    version = 3,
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
    abstract fun smsLogDao(): SmsLogDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sms_logs` (
                        `id` TEXT NOT NULL,
                        `ownerUid` TEXT NOT NULL,
                        `businessId` TEXT NOT NULL,
                        `partyId` TEXT,
                        `partyName` TEXT NOT NULL,
                        `phoneNumber` TEXT NOT NULL,
                        `templateType` TEXT NOT NULL,
                        `messageBody` TEXT NOT NULL,
                        `deliveryChannel` TEXT NOT NULL,
                        `relatedAmountPaisa` INTEGER NOT NULL,
                        `balanceDuePaisa` INTEGER NOT NULL,
                        `sentAtEpochMs` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_logs_ownerUid` ON `sms_logs` (`ownerUid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_logs_businessId` ON `sms_logs` (`businessId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_logs_partyId` ON `sms_logs` (`partyId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_logs_sentAtEpochMs` ON `sms_logs` (`sentAtEpochMs`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sms_logs` ADD COLUMN `expiresAtEpochMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sms_logs` ADD COLUMN `senderRole` TEXT NOT NULL DEFAULT 'MERCHANT_TO_CUSTOMER'")
            }
        }

        @Volatile
        private var INSTANCE: HisabDatabase? = null

        fun getInstance(context: Context): HisabDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HisabDatabase::class.java,
                    "hisabsathi_offline.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build().also { INSTANCE = it }
            }
        }
    }
}
