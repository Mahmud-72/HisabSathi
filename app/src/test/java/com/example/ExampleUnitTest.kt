package com.example

import com.example.core.i18n.AppLanguage
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.AuditLogEntity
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
import com.example.domain.BalanceCalculator
import com.example.domain.HistoryAggregator
import com.example.domain.HistoryCategory
import com.example.domain.HistoryDateRange
import com.example.util.SmsIntentHelper
import com.example.util.SmsRetentionHelper
import com.example.util.SmsRole
import com.example.util.SmsTemplateType
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun parseTakaToPaisa_handlesBanglaAndAsciiWithoutDoubleDrift() {
        assertEquals(125050L, MoneyFormatter.parseTakaToPaisa("1250.50"))
        assertEquals(125050L, MoneyFormatter.parseTakaToPaisa("১২৫০.৫০"))
        assertEquals(100000L, MoneyFormatter.parseTakaToPaisa("৳ ১,০০০"))
        assertEquals(1999L, MoneyFormatter.parseTakaToPaisa("19.99"))
        assertEquals(50L, MoneyFormatter.parseTakaToPaisa(".5"))
        assertNull(MoneyFormatter.parseTakaToPaisa("-100"))
        assertNull(MoneyFormatter.parseTakaToPaisa("abc"))
    }

    @Test
    fun formatPaisa_andNormalizeBdPhone_workCorrectly() {
        assertEquals("৳ ১,২৫০.৫০", MoneyFormatter.formatPaisa(125050L, AppLanguage.BN))
        assertEquals("৳ 1,250", MoneyFormatter.formatPaisa(125000L, AppLanguage.EN))
        assertEquals("01711223344", MoneyFormatter.normalizeBdPhone("+8801711223344"))
        assertEquals("01711223344", MoneyFormatter.normalizeBdPhone("880১৭১১-২২৩৩৪৪"))
    }

    @Test
    fun balanceCalculator_excludesPendingAndRejected_andReflectsApprovedOppositely() {
        val merchantUid = "uid_merchant"
        val customerUid = "uid_customer"
        val bizId = "biz_1"
        val now = 1_700_000_000_000L

        val merchantCustomerParty = PartyEntity(
            id = "p_cust",
            ownerUid = merchantUid,
            businessId = bizId,
            name = "Karim",
            partyType = PartyType.CUSTOMER.name,
            counterpartyUid = customerUid,
            createdAtMs = now,
            updatedAtMs = now
        )
        val customerShopParty = PartyEntity(
            id = "p_shop",
            ownerUid = customerUid,
            businessId = "biz_cust_personal",
            name = "Bismillah Store",
            partyType = PartyType.LINKED_SHOP.name,
            counterpartyUid = merchantUid,
            linkedShopId = bizId,
            createdAtMs = now,
            updatedAtMs = now
        )

        val sharedTxs = listOf(
            // Approved credit purchase: total 1000.00, paid 300.00 -> net 700.00 due
            SharedTransactionEntity(
                txUuid = "stx_approved",
                merchantUid = merchantUid,
                merchantBusinessId = bizId,
                merchantName = "Bismillah Store",
                customerUid = customerUid,
                customerName = "Karim",
                createdByUid = customerUid,
                entryDirection = SharedTxDirection.CREDIT_PURCHASE.name,
                amountPaisa = 100000L,
                paidPaisa = 30000L,
                txDateEpochMs = now,
                status = SharedTxStatus.APPROVED.name,
                createdAtMs = now,
                updatedAtMs = now
            ),
            // Pending approval: MUST NOT count in confirmed balance
            SharedTransactionEntity(
                txUuid = "stx_pending",
                merchantUid = merchantUid,
                merchantBusinessId = bizId,
                merchantName = "Bismillah Store",
                customerUid = customerUid,
                customerName = "Karim",
                createdByUid = customerUid,
                entryDirection = SharedTxDirection.CREDIT_PURCHASE.name,
                amountPaisa = 50000L,
                paidPaisa = 0L,
                txDateEpochMs = now,
                status = SharedTxStatus.PENDING_APPROVAL.name,
                createdAtMs = now,
                updatedAtMs = now
            ),
            // Rejected: MUST NOT count in confirmed balance
            SharedTransactionEntity(
                txUuid = "stx_rejected",
                merchantUid = merchantUid,
                merchantBusinessId = bizId,
                merchantName = "Bismillah Store",
                customerUid = customerUid,
                customerName = "Karim",
                createdByUid = customerUid,
                entryDirection = SharedTxDirection.PAYMENT_MADE.name,
                amountPaisa = 40000L,
                paidPaisa = 40000L,
                txDateEpochMs = now,
                status = SharedTxStatus.REJECTED.name,
                createdAtMs = now,
                updatedAtMs = now
            )
        )

        val merchantSummary = BalanceCalculator.calculateDashboardSummary(
            currentUid = merchantUid,
            activeBusinessId = bizId,
            parties = listOf(merchantCustomerParty),
            ledgerTxs = emptyList(),
            sharedTxs = sharedTxs,
            products = emptyList(),
            startOfTodayMs = now - 1000L,
            startOfMonthMs = now - 10000L
        )
        assertEquals(70000L, merchantSummary.totalReceivablePaisa)
        assertEquals(0L, merchantSummary.totalPayablePaisa)
        assertEquals(1, merchantSummary.pendingIncomingCount)

        val customerSummary = BalanceCalculator.calculateDashboardSummary(
            currentUid = customerUid,
            activeBusinessId = "biz_cust_personal",
            parties = listOf(customerShopParty),
            ledgerTxs = emptyList(),
            sharedTxs = sharedTxs,
            products = emptyList(),
            startOfTodayMs = now - 1000L,
            startOfMonthMs = now - 10000L
        )
        assertEquals(0L, customerSummary.totalReceivablePaisa)
        assertEquals(70000L, customerSummary.totalPayablePaisa)
        assertEquals(1, customerSummary.pendingOutgoingCount)
    }

    @Test
    fun balanceCalculator_handlesMerchantCreditPaymentAndProfit() {
        val uid = "uid_m"
        val bizId = "biz_m"
        val now = 1_700_000_000_000L
        val cust = PartyEntity("c1", uid, bizId, "Rahim", partyType = PartyType.CUSTOMER.name, createdAtMs = now, updatedAtMs = now)
        val sup = PartyEntity("s1", uid, bizId, "Wholesale", partyType = PartyType.SUPPLIER.name, createdAtMs = now, updatedAtMs = now)

        val txs = listOf(
            LedgerTransactionEntity("t1", uid, bizId, "c1", LedgerTxType.CREDIT_SALE.name, 50000L, 10000L, 40000L, now, createdAtMs = now, updatedAtMs = now),
            LedgerTransactionEntity("t2", uid, bizId, "c1", LedgerTxType.CASH_RECEIVED.name, 15000L, 15000L, 0L, now, createdAtMs = now, updatedAtMs = now),
            LedgerTransactionEntity("t3", uid, bizId, "s1", LedgerTxType.PURCHASE.name, 30000L, 5000L, 25000L, now, createdAtMs = now, updatedAtMs = now),
            LedgerTransactionEntity("t4", uid, bizId, null, LedgerTxType.CASH_SALE.name, 20000L, 20000L, 0L, now, createdAtMs = now, updatedAtMs = now)
        )
        val prod = ProductEntity("pr1", uid, bizId, "Rice", unit = "kg", buyPricePaisa = 6000L, sellPricePaisa = 7500L, stockQty = 10L, createdAtMs = now, updatedAtMs = now)

        val summary = BalanceCalculator.calculateDashboardSummary(
            currentUid = uid,
            activeBusinessId = bizId,
            parties = listOf(cust, sup),
            ledgerTxs = txs,
            sharedTxs = emptyList(),
            products = listOf(prod),
            startOfTodayMs = now - 1000L,
            startOfMonthMs = now - 1000L
        )

        assertEquals(25000L, summary.totalReceivablePaisa) // 40000 - 15000
        assertEquals(25000L, summary.totalPayablePaisa)    // 30000 - 5000
        assertEquals(70000L, summary.todaySalesPaisa)      // 50000 + 20000
        assertEquals(30000L, summary.monthExpensePaisa)    // 30000 purchase
        assertEquals(40000L, summary.monthProfitPaisa)     // 70000 - 30000
        assertEquals(60000L, summary.stockInventoryValuePaisa) // 6000 * 10
    }

    @Test
    fun balanceCalculator_todaySalesIncludesConfirmedSharedAndRespectsBusinessScope() {
        val uid = "uid_m"
        val biz1 = "biz_1"
        val biz2 = "biz_2"
        val now = 1_700_000_000_000L

        val biz1Cust = PartyEntity("c1", uid, biz1, "Cust 1", partyType = PartyType.CUSTOMER.name, counterpartyUid = "cust_1", createdAtMs = now, updatedAtMs = now)
        val biz2Cust = PartyEntity("c2", uid, biz2, "Cust 2", partyType = PartyType.CUSTOMER.name, counterpartyUid = "cust_2", createdAtMs = now, updatedAtMs = now)
        val biz1Sup = PartyEntity("s1", uid, biz1, "Sup 1", partyType = PartyType.SUPPLIER.name, createdAtMs = now, updatedAtMs = now)

        val ledger = listOf(
            LedgerTransactionEntity("t1", uid, biz1, null, LedgerTxType.CASH_SALE.name, 10000L, 10000L, 0L, now, createdAtMs = now, updatedAtMs = now),
            LedgerTransactionEntity("t2", uid, biz2, "c2", LedgerTxType.CREDIT_SALE.name, 90000L, 0L, 90000L, now, createdAtMs = now, updatedAtMs = now),
            LedgerTransactionEntity("t3", uid, biz1, "s1", LedgerTxType.PURCHASE.name, 40000L, 10000L, 30000L, now, createdAtMs = now, updatedAtMs = now)
        )

        val shared = listOf(
            SharedTransactionEntity(
                txUuid = "s_approved",
                merchantUid = uid,
                merchantBusinessId = biz1,
                merchantName = "Shop 1",
                customerUid = "cust_1",
                customerName = "Cust 1",
                createdByUid = "cust_1",
                entryDirection = SharedTxDirection.CREDIT_PURCHASE.name,
                amountPaisa = 25000L,
                paidPaisa = 5000L,
                txDateEpochMs = now,
                status = SharedTxStatus.APPROVED.name,
                createdAtMs = now,
                updatedAtMs = now
            ),
            SharedTransactionEntity(
                txUuid = "s_pending",
                merchantUid = uid,
                merchantBusinessId = biz1,
                merchantName = "Shop 1",
                customerUid = "cust_1",
                customerName = "Cust 1",
                createdByUid = "cust_1",
                entryDirection = SharedTxDirection.CREDIT_PURCHASE.name,
                amountPaisa = 80000L,
                paidPaisa = 0L,
                txDateEpochMs = now,
                status = SharedTxStatus.PENDING_APPROVAL.name,
                createdAtMs = now,
                updatedAtMs = now
            ),
            SharedTransactionEntity(
                txUuid = "s_biz2",
                merchantUid = uid,
                merchantBusinessId = biz2,
                merchantName = "Shop 2",
                customerUid = "cust_2",
                customerName = "Cust 2",
                createdByUid = "cust_2",
                entryDirection = SharedTxDirection.CREDIT_PURCHASE.name,
                amountPaisa = 60000L,
                paidPaisa = 0L,
                txDateEpochMs = now,
                status = SharedTxStatus.APPROVED.name,
                createdAtMs = now,
                updatedAtMs = now
            )
        )

        val summary = BalanceCalculator.calculateDashboardSummary(
            currentUid = uid,
            activeBusinessId = biz1,
            parties = listOf(biz1Cust, biz2Cust, biz1Sup),
            ledgerTxs = ledger,
            sharedTxs = shared,
            products = emptyList(),
            startOfTodayMs = now - 1000L,
            startOfMonthMs = now - 1000L
        )

        assertEquals(20000L, summary.totalReceivablePaisa) // 25000 - 5000 on biz1 only
        assertEquals(30000L, summary.totalPayablePaisa)    // 40000 - 10000 on biz1 only
        assertEquals(35000L, summary.todaySalesPaisa)      // 10000 cash + 25000 approved shared on biz1
        assertEquals(35000L, summary.monthSalesPaisa)
    }

    @Test
    fun historyAggregator_groupsByDateAndFiltersByCategoryDateAndSearch() {
        val uid = "uid_1"
        val bizId = "biz_1"
        val todayNoon = HistoryAggregator.dayStartEpochMs(1_700_050_000_000L) + 12L * 3_600_000L
        val twoDaysAgo = todayNoon - 2L * 24L * 3_600_000L

        val party = PartyEntity("p1", uid, bizId, "করিম স্টোর", phone = "01711223344", partyType = PartyType.CUSTOMER.name, createdAtMs = twoDaysAgo, updatedAtMs = todayNoon)
        val prod = ProductEntity("pr1", uid, bizId, "চিনি", unit = "কেজি", buyPricePaisa = 11000L, sellPricePaisa = 13000L, stockQty = 50L, createdAtMs = twoDaysAgo, updatedAtMs = todayNoon)

        val ledgerTxs = listOf(
            LedgerTransactionEntity("tx1", uid, bizId, "p1", LedgerTxType.CREDIT_SALE.name, 50000L, 10000L, 40000L, todayNoon, note = "২ বস্তা", createdAtMs = todayNoon, updatedAtMs = todayNoon),
            LedgerTransactionEntity("tx2", uid, bizId, null, LedgerTxType.OTHER_EXPENSE.name, 15000L, 15000L, 0L, twoDaysAgo, note = "বিদ্যুৎ বিল", createdAtMs = twoDaysAgo, updatedAtMs = twoDaysAgo)
        )
        val smsLogs = listOf(
            SmsLogEntity(
                id = "sms1",
                ownerUid = uid,
                businessId = bizId,
                partyId = "p1",
                partyName = "করিম স্টোর",
                phoneNumber = "01711223344",
                templateType = "DUE_REMINDER",
                messageBody = "হুবহু তাগাদা টেক্সট ৳ ৪০০",
                sentAtEpochMs = todayNoon + 60_000L,
                createdAtMs = todayNoon + 60_000L
            )
        )
        val stockMoves = listOf(
            StockMovementEntity("mv1", uid, bizId, "pr1", MovementType.IN.name, 20L, "ক্রয়", twoDaysAgo)
        )
        val audits = listOf(
            AuditLogEntity("aud1", uid, "tx1", "LEDGER_TX", "EDIT", "400", "500", uid, todayNoon - 60_000L)
        )

        val full = HistoryAggregator.buildTimeline(
            currentUserId = uid,
            activeBusinessId = bizId,
            parties = listOf(party),
            ledgerTransactions = ledgerTxs,
            sharedTransactions = emptyList(),
            smsLogs = smsLogs,
            stockMovements = stockMoves,
            products = listOf(prod),
            auditLogs = audits,
            category = HistoryCategory.ALL,
            dateRange = HistoryDateRange.ALL,
            nowMs = todayNoon
        )
        assertEquals(2, full.dayGroups.size)
        assertEquals(5, full.summary.totalEvents)
        assertEquals(2, full.summary.txCount)
        assertEquals(1, full.summary.smsCount)
        assertEquals(1, full.summary.stockCount)
        assertEquals(1, full.summary.auditCount)
        assertEquals(50000L, full.summary.totalInflowPaisa)
        assertEquals(15000L, full.summary.totalOutflowPaisa)

        val smsOnly = HistoryAggregator.buildTimeline(
            currentUserId = uid,
            activeBusinessId = bizId,
            parties = listOf(party),
            ledgerTransactions = ledgerTxs,
            sharedTransactions = emptyList(),
            smsLogs = smsLogs,
            stockMovements = stockMoves,
            products = listOf(prod),
            auditLogs = audits,
            category = HistoryCategory.SMS,
            dateRange = HistoryDateRange.TODAY,
            searchQuery = "হুবহু",
            nowMs = todayNoon
        )
        assertEquals(1, smsOnly.summary.totalEvents)
        assertEquals("sms_sms1", smsOnly.dayGroups.first().items.first().id)

        val specificDay = HistoryAggregator.buildTimeline(
            currentUserId = uid,
            activeBusinessId = bizId,
            parties = listOf(party),
            ledgerTransactions = ledgerTxs,
            sharedTransactions = emptyList(),
            smsLogs = smsLogs,
            stockMovements = stockMoves,
            products = listOf(prod),
            auditLogs = audits,
            category = HistoryCategory.ALL,
            dateRange = HistoryDateRange.SPECIFIC_DATE,
            specificDateMs = twoDaysAgo,
            nowMs = todayNoon
        )
        assertEquals(2, specificDay.summary.totalEvents)
    }

    @Test
    fun smsIntentHelper_buildsProfessionalBengaliAndEnglishTemplates() {
        val ts = 1_700_000_000_000L
        val bnMsg = SmsIntentHelper.buildMessage(
            templateType = SmsTemplateType.DUE_REMINDER,
            lang = AppLanguage.BN,
            businessName = "রহিম ট্রেডার্স",
            partyName = "সালমান",
            amountPaisa = 50000L,
            currentDuePaisa = 125000L,
            dateMs = ts
        )
        assertTrue(bnMsg.contains("[রহিম ট্রেডার্স]"))
        assertTrue(bnMsg.contains("সালমান"))
        assertTrue(bnMsg.contains("৳ ১,২৫০"))

        val enReceipt = SmsIntentHelper.buildMessage(
            templateType = SmsTemplateType.PAYMENT_RECEIPT,
            lang = AppLanguage.EN,
            businessName = "Rahim Traders",
            partyName = "Salman",
            amountPaisa = 50000L,
            currentDuePaisa = 75000L,
            dateMs = ts
        )
        assertTrue(enReceipt.contains("[Rahim Traders — Payment Receipt]"))
        assertTrue(enReceipt.contains("৳ 500"))
        assertTrue(enReceipt.contains("৳ 750"))
    }

    @Test
    fun backupBundle_preservesVerbatimSmsLogsAndLoadsV1WithoutSmsLogs() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val v1Json = """
            {"version":1,"exportedAtMs":1700000000000,"ownerUid":"u1","businesses":[],"parties":[],"transactions":[],"products":[]}
        """.trimIndent()
        val parsedV1 = json.decodeFromString<com.example.data.repository.HisabBackupBundle>(v1Json)
        assertTrue(parsedV1.smsLogs.isEmpty())

        val v2Bundle = com.example.data.repository.HisabBackupBundle(
            version = 2,
            exportedAtMs = 1700000000000L,
            ownerUid = "u1",
            smsLogs = listOf(
                com.example.data.repository.BackupSmsLog(
                    id = "sms_1",
                    businessId = "b1",
                    partyId = "p1",
                    partyName = "করিম",
                    phoneNumber = "01711223344",
                    templateType = "DUE_REMINDER",
                    messageBody = "লাইন ১\nলাইন ২ ৳ ৫০০",
                    deliveryChannel = "SMS_APP",
                    relatedAmountPaisa = 50000L,
                    balanceDuePaisa = 50000L,
                    sentAtEpochMs = 1700000000000L
                )
            )
        )
        val encoded = json.encodeToString(com.example.data.repository.HisabBackupBundle.serializer(), v2Bundle)
        val decoded = json.decodeFromString<com.example.data.repository.HisabBackupBundle>(encoded)
        assertEquals(1, decoded.smsLogs.size)
        assertEquals("লাইন ১\nলাইন ২ ৳ ৫০০", decoded.smsLogs.first().messageBody)
    }

    @Test
    fun smsTemplateWithShopPhone_andHistoryPlainTextReport_andMultiDeviceSmsScopeWork() {
        val ts = 1_700_050_000_000L
        val msgWithPhone = SmsIntentHelper.buildMessage(
            templateType = SmsTemplateType.DUE_REMINDER,
            lang = AppLanguage.BN,
            businessName = "রহিম ট্রেডার্স",
            partyName = "করিম",
            amountPaisa = 50000L,
            currentDuePaisa = 120000L,
            dateMs = ts,
            businessPhone = "01711000000"
        )
        assertTrue(msgWithPhone.contains("[রহিম ট্রেডার্স • 01711000000]"))

        val smsFromOldDevice = SmsLogEntity(
            id = "sms_old_phone",
            ownerUid = "u1",
            businessId = "old_device_biz_id",
            partyId = null,
            partyName = "সালমান",
            phoneNumber = "01811223344",
            templateType = "PAYMENT_RECEIPT",
            messageBody = msgWithPhone,
            deliveryChannel = "SMS_APP",
            relatedAmountPaisa = 50000L,
            balanceDuePaisa = 120000L,
            sentAtEpochMs = ts,
            createdAtMs = ts
        )

        val singleShopTimeline = HistoryAggregator.buildTimeline(
            currentUserId = "u1",
            activeBusinessId = "new_device_biz_id",
            parties = emptyList(),
            ledgerTransactions = emptyList(),
            sharedTransactions = emptyList(),
            smsLogs = listOf(smsFromOldDevice),
            stockMovements = emptyList(),
            products = emptyList(),
            auditLogs = emptyList(),
            knownBusinessIds = setOf("new_device_biz_id"),
            nowMs = ts
        )
        assertEquals(1, singleShopTimeline.summary.smsCount)

        val multiShopTimeline = HistoryAggregator.buildTimeline(
            currentUserId = "u1",
            activeBusinessId = "new_device_biz_id",
            parties = emptyList(),
            ledgerTransactions = emptyList(),
            sharedTransactions = emptyList(),
            smsLogs = listOf(smsFromOldDevice),
            stockMovements = emptyList(),
            products = emptyList(),
            auditLogs = emptyList(),
            knownBusinessIds = setOf("new_device_biz_id", "other_shop_id"),
            nowMs = ts
        )
        assertEquals(0, multiShopTimeline.summary.smsCount)

        val plainReport = HistoryAggregator.buildPlainTextReport(
            lang = AppLanguage.BN,
            businessName = "রহিম ট্রেডার্স",
            businessPhone = "01711000000",
            timeline = singleShopTimeline
        )
        assertTrue(plainReport.contains("রহিম ট্রেডার্স (01711000000)"))
        assertTrue(plainReport.contains("সালমান (01811223344)"))
        assertTrue(plainReport.contains("আপনার বর্তমান মোট বকেয়া"))
    }

    @Test
    fun smsRetentionHelper_computesIndependentThreeCalendarMonthsAndGuardsClockSkew() {
        // Jan 31 -> +3 months -> Apr 30 (exact calendar 3 months)
        val jan31 = Calendar.getInstance().apply {
            set(2026, Calendar.JANUARY, 31, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val expJan = SmsRetentionHelper.computeExpiryEpochMs(jan31)
        val expCal = Calendar.getInstance().apply { timeInMillis = expJan }
        assertEquals(Calendar.APRIL, expCal.get(Calendar.MONTH))
        assertEquals(30, expCal.get(Calendar.DAY_OF_MONTH))

        // Feb 15 -> May 15
        val feb15 = Calendar.getInstance().apply {
            set(2026, Calendar.FEBRUARY, 15, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val expFeb = SmsRetentionHelper.computeExpiryEpochMs(feb15)

        // Independent lifecycles: on May 1, Jan 31 record is expired, Feb 15 record still active
        val may1 = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 1, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertTrue(SmsRetentionHelper.isExpired(jan31, expJan, may1))
        assertTrue(!SmsRetentionHelper.isExpired(feb15, expFeb, may1))
        assertEquals(14, SmsRetentionHelper.daysRemaining(feb15, expFeb, may1))

        // Clock jump guard: > 7 days jump past last trusted timestamp flags suspicious
        assertTrue(SmsRetentionHelper.isClockForwardJumpSuspicious(jan31 + 10L * 86_400_000L, jan31))
        assertTrue(!SmsRetentionHelper.isClockForwardJumpSuspicious(jan31 + 2L * 86_400_000L, jan31))
    }

    @Test
    fun dualRoleSmsAndAdvanceZeroBalancesAndShopkeeperBalanceWork() {
        val ts = 1_700_050_000_000L

        // Auto-role detection
        assertEquals(SmsRole.MERCHANT_TO_CUSTOMER, SmsIntentHelper.detectDefaultRole(PartyType.CUSTOMER, 50000L))
        assertEquals(SmsRole.CUSTOMER_TO_MERCHANT, SmsIntentHelper.detectDefaultRole(PartyType.CUSTOMER, -20000L))
        assertEquals(SmsRole.CUSTOMER_TO_MERCHANT, SmsIntentHelper.detectDefaultRole(PartyType.SHOPKEEPER, 0L))
        assertEquals(SmsRole.CUSTOMER_TO_MERCHANT, SmsIntentHelper.detectDefaultRole(PartyType.LINKED_SHOP, 0L))

        // Merchant -> Customer: Advance deposit & Zero settled
        val merchantAdv = SmsIntentHelper.buildMessage(
            templateType = SmsTemplateType.PAYMENT_RECEIPT,
            lang = AppLanguage.BN,
            businessName = "বিসমিল্লাহ স্টোর",
            partyName = "সালমান",
            amountPaisa = 50000L,
            currentDuePaisa = 0L,
            dateMs = ts,
            role = SmsRole.MERCHANT_TO_CUSTOMER,
            netSignedBalancePaisa = -20000L
        )
        assertTrue(merchantAdv.contains("অগ্রিম জমা"))
        assertTrue(merchantAdv.contains("৳ ২০০"))

        val merchantSettled = SmsIntentHelper.buildMessage(
            templateType = SmsTemplateType.DUE_REMINDER,
            lang = AppLanguage.EN,
            businessName = "Bismillah Store",
            partyName = "Salman",
            amountPaisa = 0L,
            currentDuePaisa = 0L,
            dateMs = ts,
            role = SmsRole.MERCHANT_TO_CUSTOMER,
            netSignedBalancePaisa = 0L
        )
        assertTrue(merchantSettled.contains("All accounts settled"))

        // Customer -> Merchant: all 4 templates include customer sender identity & phone
        val custPayBn = SmsIntentHelper.buildMessage(
            templateType = SmsTemplateType.PAYMENT_RECEIPT,
            lang = AppLanguage.BN,
            businessName = "আমার দোকান",
            partyName = "করিম স্টোর",
            amountPaisa = 50000L,
            currentDuePaisa = 0L,
            dateMs = ts,
            role = SmsRole.CUSTOMER_TO_MERCHANT,
            customerSenderName = "মাহমুদ",
            customerSenderPhone = "01711000999",
            netSignedBalancePaisa = -30000L // customer owes shop 300
        )
        assertTrue(custPayBn.contains("মাহমুদ • 01711000999"))
        assertTrue(custPayBn.contains("পরিশোধ করেছি"))
        assertTrue(custPayBn.contains("৳ ৩০০"))

        val custNoticeEn = SmsIntentHelper.buildMessage(
            templateType = SmsTemplateType.CUSTOMER_NOTICE,
            lang = AppLanguage.EN,
            businessName = "Personal",
            partyName = "Karim Store",
            amountPaisa = 40000L,
            currentDuePaisa = 0L,
            dateMs = ts,
            role = SmsRole.CUSTOMER_TO_MERCHANT,
            customerSenderName = "Mahmud",
            customerSenderPhone = "01711000999",
            netSignedBalancePaisa = 10000L // shop holds customer's 100 advance
        )
        assertTrue(custNoticeEn.contains("Mahmud • 01711000999"))
        assertTrue(custNoticeEn.contains("advance balance of ৳ 100"))

        // Manual SHOPKEEPER balance calculation
        val shopkeeper = PartyEntity(
            id = "sk_1",
            ownerUid = "u_cust",
            businessId = "b_personal",
            name = "পাড়ার মুদি দোকান",
            partyType = PartyType.SHOPKEEPER.name,
            createdAtMs = ts,
            updatedAtMs = ts
        )
        val skTxs = listOf(
            LedgerTransactionEntity("t1", "u_cust", "b_personal", "sk_1", LedgerTxType.PURCHASE.name, 80000L, 20000L, 60000L, ts, createdAtMs = ts, updatedAtMs = ts),
            LedgerTransactionEntity("t2", "u_cust", "b_personal", "sk_1", LedgerTxType.SUPPLIER_PAYMENT.name, 25000L, 25000L, 0L, ts, createdAtMs = ts, updatedAtMs = ts)
        )
        val skSummary = BalanceCalculator.calculatePartyBalances("u_cust", "b_personal", listOf(shopkeeper), skTxs, emptyList())
        assertEquals(35000L, skSummary.first().payablePaisa)
        assertEquals(0L, skSummary.first().receivablePaisa)
    }
}
