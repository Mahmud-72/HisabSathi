package com.example

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.AppLockManager
import com.example.data.local.AuditLogEntity
import com.example.data.local.HisabDatabase
import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.LedgerTxType
import com.example.data.local.MovementType
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.SmsLogEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SyncEntityType
import com.example.data.local.SyncOperation
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncQueueStatus
import com.example.domain.BalanceCalculator
import com.example.util.QrCodeHelper
import com.example.util.SmsIntentHelper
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
}
