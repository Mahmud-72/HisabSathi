package com.example

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.AppLockManager
import com.example.core.security.AppRoleMode
import com.example.data.local.AuditLogEntity
import com.example.data.local.BusinessEntity
import com.example.data.local.HisabDatabase
import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.LedgerTxType
import com.example.data.local.MovementType
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.ProductEntity
import com.example.data.local.SmsLogEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SyncEntityType
import com.example.data.local.SyncOperation
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncQueueStatus
import com.example.data.repository.HisabRepository
import com.example.domain.BalanceCalculator
import com.example.util.QrCodeHelper
import com.example.util.SmsIntentHelper
import com.example.util.SmsRetentionHelper
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: HisabDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appNameMatchesHisabSathi() {
        val appName = context.getString(R.string.app_name)
        assertEquals("হিসাবসাথী", appName)
    }

    @Test
    fun syncQueueDeduplicatesActiveOperationsAndStoresAuditLogs() = runBlocking {
        val uid = "user_1"
        val now = System.currentTimeMillis()
        val firstOp = SyncQueueEntity(
            opId = "op_1",
            ownerUid = uid,
            entityType = SyncEntityType.LEDGER_TX.name,
            entityUuid = "tx_uuid_1",
            operation = SyncOperation.UPSERT.name,
            payloadJson = "{}",
            status = SyncQueueStatus.QUEUED.name,
            createdAtMs = now,
            updatedAtMs = now
        )
        db.syncQueueDao().upsert(firstOp)

        val existing = db.syncQueueDao().findActiveOp(uid, "tx_uuid_1", SyncOperation.UPSERT.name)
        assertNotNull(existing)
        assertEquals("op_1", existing?.opId)

        // Updating with reused opId keeps queue idempotent (only 1 row)
        db.syncQueueDao().upsert(firstOp.copy(updatedAtMs = now + 500L))
        val pending = db.syncQueueDao().getPendingItems(uid)
        assertEquals(1, pending.size)

        db.auditLogDao().insert(
            AuditLogEntity(
                id = "aud_1",
                ownerUid = uid,
                targetUuid = "tx_uuid_1",
                entityType = "LEDGER_TX",
                action = "EDIT",
                previousSummary = "amt=100",
                newSummary = "amt=150",
                actorUid = uid,
                occurredAtEpochMs = now
            )
        )
        val logs = db.auditLogDao().observeForTarget(uid, "tx_uuid_1").first()
        assertEquals(1, logs.size)
        assertEquals("EDIT", logs.first().action)
    }

    @Test
    fun smsIntentUsesActionSendToWithSmstoScheme() {
        val intent = SmsIntentHelper.createSmsSendToIntent("+8801711223344", "বকেয়া ৫০০ টাকা")
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("smsto", intent.data?.scheme)
        assertEquals("01711223344", intent.data?.schemeSpecificPart)
        assertEquals("বকেয়া ৫০০ টাকা", intent.getStringExtra("sms_body"))
    }

    @Test
    fun qrPayloadRoundTripPreservesBengaliShopName() {
        val raw = QrCodeHelper.buildShopQrPayload(
            businessId = "biz_123",
            ownerUid = "uid_abc",
            shopName = "রহিম স্টোর",
            phone = "01711223344",
            qrToken = "HS_TOKEN99"
        )
        val parsed = QrCodeHelper.parseShopQrPayload(raw)
        assertNotNull(parsed)
        assertEquals("biz_123", parsed?.businessId)
        assertEquals("uid_abc", parsed?.ownerUid)
        assertEquals("রহিম স্টোর", parsed?.shopName)
        assertEquals("01711223344", parsed?.phone)
        assertEquals("HS_TOKEN99", parsed?.qrToken)
    }

    @Test
    fun appLockVerifyPinChecksSaltedSha256Hash() {
        val manager = AppLockManager(context)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("HS_PIN_SALT_2580".toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertTrue(manager.verifyPin("2580", digest))
        assertFalse(manager.verifyPin("1234", digest))
    }

    @Test
    fun roomPartyAndLedgerUpdatesMatchDenaPaonaAndDashboardSummaries() = runBlocking {
        val uid = "uid_shop"
        val bizId = "biz_main"
        val now = System.currentTimeMillis()

        val customer = PartyEntity(
            id = "p_cust_1",
            ownerUid = uid,
            businessId = bizId,
            name = "Karim",
            phone = "01711112222",
            partyType = PartyType.CUSTOMER.name,
            createdAtMs = now,
            updatedAtMs = now
        )
        val supplier = PartyEntity(
            id = "p_sup_1",
            ownerUid = uid,
            businessId = bizId,
            name = "Jamuna Traders",
            phone = "01811112222",
            partyType = PartyType.SUPPLIER.name,
            createdAtMs = now,
            updatedAtMs = now
        )
        db.partyDao().upsertAll(listOf(customer, supplier))

        db.ledgerTxDao().upsertAll(
            listOf(
                LedgerTransactionEntity(
                    uuid = "tx_1",
                    ownerUid = uid,
                    businessId = bizId,
                    partyId = customer.id,
                    txType = LedgerTxType.CREDIT_SALE.name,
                    amountPaisa = 50000L,
                    paidPaisa = 10000L,
                    duePaisa = 40000L,
                    txDateEpochMs = now,
                    createdAtMs = now,
                    updatedAtMs = now
                ),
                LedgerTransactionEntity(
                    uuid = "tx_2",
                    ownerUid = uid,
                    businessId = bizId,
                    partyId = supplier.id,
                    txType = LedgerTxType.PURCHASE.name,
                    amountPaisa = 30000L,
                    paidPaisa = 5000L,
                    duePaisa = 25000L,
                    txDateEpochMs = now,
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
        )

        db.productDao().insertMovements(
            listOf(
                StockMovementEntity(
                    id = "stk_1",
                    ownerUid = uid,
                    businessId = bizId,
                    productId = "prod_1",
                    movementType = MovementType.IN.name,
                    qtyDelta = 10L,
                    note = "Opening stock",
                    occurredAtEpochMs = now
                )
            )
        )

        val parties = db.partyDao().getParties(uid)
        val txs = db.ledgerTxDao().getTransactions(uid)
        val movements = db.productDao().observeStockMovements(uid).first()
        assertEquals(1, movements.size)

        val balances = BalanceCalculator.calculatePartyBalances(uid, bizId, parties, txs, emptyList())
        val summary = BalanceCalculator.calculateDashboardSummary(
            currentUid = uid,
            activeBusinessId = bizId,
            parties = parties,
            ledgerTxs = txs,
            sharedTxs = emptyList(),
            products = emptyList(),
            startOfTodayMs = now - 60_000L,
            startOfMonthMs = now - 60_000L
        )

        assertEquals(40000L, balances.first { it.party.id == customer.id }.receivablePaisa)
        assertEquals(25000L, balances.first { it.party.id == supplier.id }.payablePaisa)
        assertEquals(40000L, summary.totalReceivablePaisa)
        assertEquals(25000L, summary.totalPayablePaisa)
        assertEquals(50000L, summary.todaySalesPaisa)
    }

    @Test
    fun smsLogDaoPreservesVerbatimMultilineBengaliTextAndMigrationCreatesTable(): Unit = runBlocking {
        val uid = "uid_sms"
        val now = System.currentTimeMillis()
        val exactText = "আসসালামু আলাইকুম করিম সাহেব,\nমোট বকেয়া: ৳ ১,২৫০.৫০\nধন্যবাদ — বিসমিল্লাহ স্টোর"
        val log = SmsLogEntity(
            id = "sms_test_1",
            ownerUid = uid,
            businessId = "biz_1",
            partyId = "party_1",
            partyName = "করিম সাহেব",
            phoneNumber = "01711223344",
            templateType = "DUE_REMINDER",
            messageBody = exactText,
            deliveryChannel = "SMS_APP",
            relatedAmountPaisa = 50000L,
            balanceDuePaisa = 125050L,
            sentAtEpochMs = now,
            createdAtMs = now
        )
        db.smsLogDao().upsert(log)
        val saved = db.smsLogDao().observeSmsLogs(uid).first()
        assertEquals(1, saved.size)
        assertEquals(exactText, saved.first().messageBody)

        // Verify MIGRATION_1_2 SQL executes cleanly on a real v1 SQLite database preserving v1 tables
        val dbName = "migration_test_${System.nanoTime()}.db"
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `businesses` (`id` TEXT NOT NULL PRIMARY KEY, `ownerUid` TEXT NOT NULL, `name` TEXT NOT NULL)")
                    db.execSQL("INSERT INTO `businesses` (`id`, `ownerUid`, `name`) VALUES ('b1', 'u1', 'Old Shop')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = helper.writableDatabase
        HisabDatabase.MIGRATION_1_2.migrate(rawDb)

        rawDb.query("SELECT `name` FROM `businesses` WHERE `id` = 'b1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Old Shop", cursor.getString(0))
        }
        rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='sms_logs'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("sms_logs", cursor.getString(0))
        }
        helper.close()
        context.deleteDatabase(dbName)
        Unit
    }

    @Test
    fun migration2To3AddsSmsExpiryColumnsAndDeleteQueueCancelsPendingUpserts(): Unit = runBlocking {
        val dbName = "migration_2_3_test_${System.nanoTime()}.db"
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    HisabDatabase.MIGRATION_1_2.migrate(db)
                    db.execSQL(
                        """
                        INSERT INTO `sms_logs`
                        (`id`, `ownerUid`, `businessId`, `partyId`, `partyName`, `phoneNumber`, `templateType`,
                         `messageBody`, `deliveryChannel`, `relatedAmountPaisa`, `balanceDuePaisa`, `sentAtEpochMs`, `syncStatus`, `createdAtMs`)
                        VALUES ('s1', 'u1', 'b1', 'p1', 'Karim', '01711000000', 'DUE_REMINDER', 'Hello', 'SMS_APP', 1000, 1000, 1700000000000, 'SYNCED', 1700000000000)
                        """.trimIndent()
                    )
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = helper.writableDatabase
        HisabDatabase.MIGRATION_2_3.migrate(rawDb)

        rawDb.query("SELECT `expiresAtEpochMs`, `senderRole` FROM `sms_logs` WHERE `id` = 's1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0L, cursor.getLong(0))
            assertEquals("MERCHANT_TO_CUSTOMER", cursor.getString(1))
        }
        helper.close()
        context.deleteDatabase(dbName)

        // Verify deleteNonDeleteOpsForEntity prevents UPSERT vs DELETE race
        val uid = "u_sync"
        val now = System.currentTimeMillis()
        db.syncQueueDao().upsert(
            SyncQueueEntity(
                opId = "op_upsert",
                ownerUid = uid,
                entityType = SyncEntityType.PARTY.name,
                entityUuid = "party_99",
                operation = SyncOperation.UPSERT.name,
                payloadJson = "{}",
                status = SyncQueueStatus.QUEUED.name,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
        db.syncQueueDao().deleteNonDeleteOpsForEntity(uid, "party_99")
        db.syncQueueDao().upsert(
            SyncQueueEntity(
                opId = "op_delete",
                ownerUid = uid,
                entityType = SyncEntityType.PARTY.name,
                entityUuid = "party_99",
                operation = SyncOperation.DELETE.name,
                payloadJson = "{}",
                status = SyncQueueStatus.QUEUED.name,
                createdAtMs = now + 1,
                updatedAtMs = now + 1
            )
        )
        val pending = db.syncQueueDao().getPendingItems(uid)
        assertEquals(1, pending.size)
        assertEquals(SyncOperation.DELETE.name, pending.first().operation)
        assertEquals(listOf("party_99"), db.syncQueueDao().getPendingDeleteEntityUuids(uid))
        Unit
    }

    private fun createTestRepo(): HisabRepository {
        val appName = "test_app_${System.nanoTime()}"
        val options = FirebaseOptions.Builder()
            .setProjectId("test-project")
            .setApplicationId("1:123456:android:abcdef")
            .setApiKey("AIzaSyTestKeyForRobolectricOnly123456")
            .build()
        val app = FirebaseApp.initializeApp(context, options, appName)
        return HisabRepository(
            localDb = db,
            firestore = FirebaseFirestore.getInstance(app, "hisab-sathi"),
            auth = FirebaseAuth.getInstance(app),
            autoSyncOnMutation = false
        )
    }

    @Test
    fun repositoryCascadeDeletePreservesSmsAndEnforcesLastBusinessProtection(): Unit = runBlocking {
        val repo = createTestRepo()
        val uid = "uid_del_test"
        val now = 1_700_000_000_000L

        val biz1 = BusinessEntity("b1", uid, "Main Shop", defaultBusiness = true, qrToken = "Q1", createdAtMs = now, updatedAtMs = now)
        val biz2 = BusinessEntity("b2", uid, "Extra Shop", defaultBusiness = false, qrToken = "Q2", createdAtMs = now, updatedAtMs = now)
        db.businessDao().upsertAll(listOf(biz1, biz2))

        // Cannot delete when only 1 business or deleting works for >1
        val party = PartyEntity("p_del", uid, "b2", "Rafiq", partyType = PartyType.CUSTOMER.name, createdAtMs = now, updatedAtMs = now)
        val tx = LedgerTransactionEntity("t_del", uid, "b2", "p_del", LedgerTxType.CREDIT_SALE.name, 20000L, 0L, 20000L, now, createdAtMs = now, updatedAtMs = now)
        val prod = ProductEntity("pr_del", uid, "b2", "Oil", buyPricePaisa = 1000L, sellPricePaisa = 1200L, stockQty = 5L, createdAtMs = now, updatedAtMs = now)
        val sms = SmsLogEntity(
            id = "sms_keep",
            ownerUid = uid,
            businessId = "b2",
            partyId = "p_del",
            partyName = "Rafiq",
            phoneNumber = "01711000111",
            templateType = "DUE_REMINDER",
            messageBody = "Keep me 3 months",
            sentAtEpochMs = now,
            expiresAtEpochMs = SmsRetentionHelper.computeExpiryEpochMs(now),
            createdAtMs = now
        )
        db.partyDao().upsert(party)
        db.ledgerTxDao().upsert(tx)
        db.productDao().upsert(prod)
        db.smsLogDao().upsert(sms)

        // Delete party -> wipes party & private tx, logs audit, UNLINKS SMS (keeps it intact!)
        val partyDelRes = repo.deletePartyCascade("p_del", uidOverride = uid)
        assertTrue(partyDelRes.isSuccess)
        assertEquals(null, db.partyDao().getById("p_del"))
        assertEquals(null, db.ledgerTxDao().getByUuid("t_del"))
        val keptSmsAfterPartyDelete = db.smsLogDao().getById("sms_keep")
        assertNotNull(keptSmsAfterPartyDelete)
        assertEquals(null, keptSmsAfterPartyDelete?.partyId)

        // Delete extra business b2 -> deletes b2 + prod, reassigns SMS to surviving default business b1
        val bizDelRes = repo.deleteBusinessCascade("b2", uidOverride = uid)
        assertTrue(bizDelRes.isSuccess)
        assertEquals("b1", bizDelRes.getOrNull())
        assertEquals(null, db.businessDao().getById("b2"))
        assertEquals(null, db.productDao().getByUuid("pr_del"))
        val keptSmsAfterBizDelete = db.smsLogDao().getById("sms_keep")
        assertNotNull(keptSmsAfterBizDelete)
        assertEquals("b1", keptSmsAfterBizDelete?.businessId)

        // Cannot delete the last remaining business b1
        val lastBizRes = repo.deleteBusinessCascade("b1", uidOverride = uid)
        assertTrue(lastBizRes.isFailure)
        assertNotNull(db.businessDao().getById("b1"))
        Unit
    }

    @Test
    fun repositoryAutoPurgesOnlyIndividuallyExpiredSmsLogsAndRespectsClockGuard(): Unit = runBlocking {
        val repo = createTestRepo()
        val uid = "uid_purge"
        val day1 = Calendar.getInstance().apply { set(2026, Calendar.JANUARY, 10, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val day2 = Calendar.getInstance().apply { set(2026, Calendar.FEBRUARY, 10, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val checkTime = Calendar.getInstance().apply { set(2026, Calendar.APRIL, 15, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

        val smsOld = SmsLogEntity(
            id = "sms_old",
            ownerUid = uid,
            businessId = "b1",
            partyName = "Old",
            phoneNumber = "01711000001",
            templateType = "DUE_REMINDER",
            messageBody = "Old SMS",
            sentAtEpochMs = day1,
            expiresAtEpochMs = SmsRetentionHelper.computeExpiryEpochMs(day1),
            createdAtMs = day1
        )
        val smsFresh = SmsLogEntity(
            id = "sms_fresh",
            ownerUid = uid,
            businessId = "b1",
            partyName = "Fresh",
            phoneNumber = "01711000002",
            templateType = "PAYMENT_RECEIPT",
            messageBody = "Fresh SMS",
            sentAtEpochMs = day2,
            expiresAtEpochMs = SmsRetentionHelper.computeExpiryEpochMs(day2),
            createdAtMs = day2
        )
        db.smsLogDao().upsertAll(listOf(smsOld, smsFresh))

        // Offline clock jump > 7 days without server verification must defer safely (purges 0)
        val offlineJumpRes = repo.purgeExpiredSmsLogs(uid = uid, nowMs = checkTime, lastTrustedEpochMs = day2)
        assertEquals(0, offlineJumpRes.getOrNull())
        assertEquals(2, db.smsLogDao().getSmsLogs(uid).size)

        // Verified purge deletes ONLY sms_old (Jan 10 -> expired Apr 10) and preserves sms_fresh (Feb 10 -> expires May 10)
        val purged = repo.purgeExpiredSmsLogsAtVerifiedTime(uid, checkTime)
        assertEquals(1, purged)
        val remaining = db.smsLogDao().getSmsLogs(uid)
        assertEquals(1, remaining.size)
        assertEquals("sms_fresh", remaining.first().id)

        val queuedDeletes = db.syncQueueDao().getPendingDeleteEntityUuids(uid)
        assertTrue("sms_old" in queuedDeletes)
        Unit
    }

    @Test
    fun appLockManagerPersistsRolePhoneAndArchivedSharedIds(): Unit = runBlocking {
        val manager = AppLockManager(context)
        manager.setPreferredRoleMode(AppRoleMode.CUSTOMER)
        manager.setPersonalPhone("01712345678")
        manager.archiveSharedTx("stx_123")

        val prefs = manager.preferencesFlow.first()
        assertEquals(AppRoleMode.CUSTOMER, prefs.preferredRoleMode)
        assertEquals("01712345678", prefs.personalPhone)
        assertTrue("stx_123" in prefs.archivedSharedTxIds)

        manager.unarchiveSharedTx("stx_123")
        val prefsAfter = manager.preferencesFlow.first()
        assertFalse("stx_123" in prefsAfter.archivedSharedTxIds)
        Unit
    }
}
