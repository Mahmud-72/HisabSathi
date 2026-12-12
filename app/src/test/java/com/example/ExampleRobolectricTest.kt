package com.example

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.AppLockManager
import com.example.data.local.AuditLogEntity
import com.example.data.local.HisabDatabase
import com.example.data.local.SyncEntityType
import com.example.data.local.SyncOperation
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncQueueStatus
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
}
