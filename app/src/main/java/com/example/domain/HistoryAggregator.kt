package com.example.domain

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
import java.util.Calendar

enum class HistoryCategory {
    ALL,
    TRANSACTIONS,
    SMS,
    STOCK,
    AUDIT
}

enum class HistoryDateRange {
    ALL,
    TODAY,
    LAST_7_DAYS,
    SPECIFIC_DATE
}

sealed interface HistoryTimelineItem {
    val id: String
    val category: HistoryCategory
    val timestampMs: Long
    val dayStartMs: Long
    val title: String
    val subtitle: String
    val syncStatus: String
    val partyId: String?
    val searchBlob: String

    data class LedgerTxItem(
        override val id: String,
        override val timestampMs: Long,
        override val dayStartMs: Long,
        override val title: String,
        override val subtitle: String,
        override val syncStatus: String,
        override val partyId: String?,
        override val searchBlob: String,
        val entity: LedgerTransactionEntity,
        val partyName: String?,
        val txType: LedgerTxType,
        val isInflow: Boolean,
        val isOutflow: Boolean
    ) : HistoryTimelineItem {
        override val category: HistoryCategory = HistoryCategory.TRANSACTIONS
    }

    data class SharedTxItem(
        override val id: String,
        override val timestampMs: Long,
        override val dayStartMs: Long,
        override val title: String,
        override val subtitle: String,
        override val syncStatus: String,
        override val partyId: String?,
        override val searchBlob: String,
        val entity: SharedTransactionEntity,
        val counterpartyName: String,
        val isInflow: Boolean,
        val isOutflow: Boolean
    ) : HistoryTimelineItem {
        override val category: HistoryCategory = HistoryCategory.TRANSACTIONS
    }

    data class SmsLogItem(
        override val id: String,
        override val timestampMs: Long,
        override val dayStartMs: Long,
        override val title: String,
        override val subtitle: String,
        override val syncStatus: String,
        override val partyId: String?,
        override val searchBlob: String,
        val entity: SmsLogEntity
    ) : HistoryTimelineItem {
        override val category: HistoryCategory = HistoryCategory.SMS
    }

    data class StockMovementItem(
        override val id: String,
        override val timestampMs: Long,
        override val dayStartMs: Long,
        override val title: String,
        override val subtitle: String,
        override val syncStatus: String,
        override val partyId: String?,
        override val searchBlob: String,
        val entity: StockMovementEntity,
        val productName: String,
        val unit: String,
        val isStockIn: Boolean
    ) : HistoryTimelineItem {
        override val category: HistoryCategory = HistoryCategory.STOCK
    }

    data class AuditLogItem(
        override val id: String,
        override val timestampMs: Long,
        override val dayStartMs: Long,
        override val title: String,
        override val subtitle: String,
        override val syncStatus: String,
        override val partyId: String?,
        override val searchBlob: String,
        val entity: AuditLogEntity
    ) : HistoryTimelineItem {
        override val category: HistoryCategory = HistoryCategory.AUDIT
    }
}

data class HistoryDayGroup(
    val dayStartMs: Long,
    val items: List<HistoryTimelineItem>
)

data class HistorySummaryStats(
    val totalEvents: Int,
    val txCount: Int,
    val smsCount: Int,
    val stockCount: Int,
    val auditCount: Int,
    val totalInflowPaisa: Long,
    val totalOutflowPaisa: Long
)

data class HistoryTimelineResult(
    val dayGroups: List<HistoryDayGroup>,
    val summary: HistorySummaryStats
)

object HistoryAggregator {

    fun dayStartEpochMs(epochMs: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = epochMs
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun buildTimeline(
        currentUserId: String,
        activeBusinessId: String,
        parties: List<PartyEntity>,
        ledgerTransactions: List<LedgerTransactionEntity>,
        sharedTransactions: List<SharedTransactionEntity>,
        smsLogs: List<SmsLogEntity>,
        stockMovements: List<StockMovementEntity>,
        products: List<ProductEntity>,
        auditLogs: List<AuditLogEntity>,
        category: HistoryCategory = HistoryCategory.ALL,
        dateRange: HistoryDateRange = HistoryDateRange.ALL,
        specificDateMs: Long? = null,
        searchQuery: String = "",
        lang: AppLanguage = AppLanguage.BN,
        nowMs: Long = System.currentTimeMillis(),
        knownBusinessIds: Set<String> = emptySet()
    ): HistoryTimelineResult {
        val partyById = parties.associateBy { it.id }
        val productById = products.associateBy { it.uuid }
        val allItems = mutableListOf<HistoryTimelineItem>()

        // 1. Private Ledger Transactions
        ledgerTransactions
            .filter { activeBusinessId.isBlank() || it.businessId == activeBusinessId }
            .forEach { tx ->
                val parsedType = LedgerTxType.safeParse(tx.txType)
                val party = tx.partyId?.let { partyById[it] }
                val partyName = party?.name
                val partyType = party?.let { PartyType.safeParse(it.partyType) }
                val typeLabel = ledgerTypeLabel(parsedType, lang, partyType)
                val title = if (!partyName.isNullOrBlank()) "$typeLabel • $partyName" else typeLabel
                val subParts = buildList {
                    if (!tx.productSummary.isNullOrBlank()) add(tx.productSummary)
                    if (!tx.note.isNullOrBlank()) add(tx.note)
                    if (tx.duePaisa > 0L) {
                        val duePrefix = if (lang == AppLanguage.BN) "বাকি" else "Due"
                        add("$duePrefix: ${MoneyFormatter.formatPaisa(tx.duePaisa, lang)}")
                    }
                }
                val isInflow = parsedType == LedgerTxType.CASH_SALE ||
                    parsedType == LedgerTxType.CASH_RECEIVED ||
                    parsedType == LedgerTxType.OTHER_INCOME ||
                    parsedType == LedgerTxType.CREDIT_SALE
                val isOutflow = parsedType == LedgerTxType.PURCHASE ||
                    parsedType == LedgerTxType.SUPPLIER_PAYMENT ||
                    parsedType == LedgerTxType.OTHER_EXPENSE

                allItems += HistoryTimelineItem.LedgerTxItem(
                    id = "tx_${tx.uuid}",
                    timestampMs = tx.txDateEpochMs,
                    dayStartMs = dayStartEpochMs(tx.txDateEpochMs),
                    title = title,
                    subtitle = subParts.joinToString(" • "),
                    syncStatus = tx.syncStatus,
                    partyId = tx.partyId,
                    searchBlob = listOfNotNull(
                        title,
                        partyName,
                        party?.phone,
                        tx.productSummary,
                        tx.note,
                        tx.txType,
                        MoneyFormatter.formatPaisa(tx.amountPaisa, lang)
                    ).joinToString(" ").lowercase(),
                    entity = tx,
                    partyName = partyName,
                    txType = parsedType,
                    isInflow = isInflow,
                    isOutflow = isOutflow
                )
            }

        // 2. Two-party Shared Transactions
        sharedTransactions
            .filter {
                activeBusinessId.isBlank() ||
                    (it.merchantUid == currentUserId && it.merchantBusinessId == activeBusinessId) ||
                    it.customerUid == currentUserId
            }
            .forEach { stx ->
                val isMerchant = stx.merchantUid == currentUserId
                val counterpartyName = if (isMerchant) stx.customerName else stx.merchantName
                val matchedParty = parties.firstOrNull {
                    if (isMerchant) it.counterpartyUid == stx.customerUid
                    else it.linkedShopId == stx.merchantBusinessId || it.counterpartyUid == stx.merchantUid
                }
                val direction = SharedTxDirection.safeParse(stx.entryDirection)
                val statusLabel = sharedStatusLabel(SharedTxStatus.safeParse(stx.status), lang)
                val dirLabel = when (direction) {
                    SharedTxDirection.CREDIT_PURCHASE ->
                        if (isMerchant) (if (lang == AppLanguage.BN) "শেয়ার্ড বাকি বিক্রি" else "Shared Credit Sale")
                        else (if (lang == AppLanguage.BN) "দোকান থেকে বাকি" else "Shop Credit Entry")
                    SharedTxDirection.PAYMENT_MADE ->
                        if (isMerchant) (if (lang == AppLanguage.BN) "শেয়ার্ড জমা" else "Shared Payment")
                        else (if (lang == AppLanguage.BN) "দোকানে পরিশোধ" else "Shop Payment")
                }
                val subParts = buildList {
                    add(statusLabel)
                    if (!stx.itemDescription.isNullOrBlank()) add(stx.itemDescription)
                    if (!stx.note.isNullOrBlank()) add(stx.note)
                }
                val isConfirmed = BalanceCalculator.isConfirmedShared(stx.status)
                val isInflow = isConfirmed && isMerchant
                val isOutflow = isConfirmed && !isMerchant

                allItems += HistoryTimelineItem.SharedTxItem(
                    id = "stx_${stx.txUuid}",
                    timestampMs = stx.txDateEpochMs,
                    dayStartMs = dayStartEpochMs(stx.txDateEpochMs),
                    title = "$dirLabel • $counterpartyName",
                    subtitle = subParts.joinToString(" • "),
                    syncStatus = stx.syncStatus,
                    partyId = matchedParty?.id,
                    searchBlob = listOfNotNull(
                        dirLabel,
                        counterpartyName,
                        stx.customerPhone,
                        stx.itemDescription,
                        stx.note,
                        statusLabel
                    ).joinToString(" ").lowercase(),
                    entity = stx,
                    counterpartyName = counterpartyName,
                    isInflow = isInflow,
                    isOutflow = isOutflow
                )
            }

        // 3. Sent SMS Logs (Verbatim text) — preserve single-shop / cross-device continuity
        smsLogs
            .filter {
                activeBusinessId.isBlank() ||
                    it.businessId.isBlank() ||
                    it.businessId == activeBusinessId ||
                    knownBusinessIds.size <= 1
            }
            .forEach { sms ->
                val resolvedPartyId = sms.partyId ?: parties.firstOrNull {
                    !it.phone.isNullOrBlank() &&
                        MoneyFormatter.normalizeBdPhone(it.phone) == MoneyFormatter.normalizeBdPhone(sms.phoneNumber)
                }?.id
                allItems += HistoryTimelineItem.SmsLogItem(
                    id = "sms_${sms.id}",
                    timestampMs = sms.sentAtEpochMs,
                    dayStartMs = dayStartEpochMs(sms.sentAtEpochMs),
                    title = sms.partyName.ifBlank { sms.phoneNumber },
                    subtitle = sms.phoneNumber,
                    syncStatus = sms.syncStatus,
                    partyId = resolvedPartyId,
                    searchBlob = listOf(
                        sms.partyName,
                        sms.phoneNumber,
                        sms.templateType,
                        sms.deliveryChannel,
                        sms.senderRole,
                        sms.messageBody
                    ).joinToString(" ").lowercase(),
                    entity = sms
                )
            }

        // 4. Stock Movements
        stockMovements
            .filter { activeBusinessId.isBlank() || it.businessId == activeBusinessId }
            .forEach { mv ->
                val product = productById[mv.productId]
                val productName = product?.name ?: (if (lang == AppLanguage.BN) "পণ্য" else "Product")
                val unit = product?.unit ?: "pcs"
                val isStockIn = MovementType.safeParse(mv.movementType) == MovementType.IN
                val prefix = if (isStockIn) {
                    if (lang == AppLanguage.BN) "স্টক ইন" else "Stock In"
                } else {
                    if (lang == AppLanguage.BN) "স্টক আউট" else "Stock Out"
                }
                allItems += HistoryTimelineItem.StockMovementItem(
                    id = "stk_${mv.id}",
                    timestampMs = mv.occurredAtEpochMs,
                    dayStartMs = dayStartEpochMs(mv.occurredAtEpochMs),
                    title = "$prefix • $productName",
                    subtitle = mv.note?.takeIf { it.isNotBlank() } ?: "",
                    syncStatus = mv.syncStatus,
                    partyId = null,
                    searchBlob = listOfNotNull(
                        prefix,
                        productName,
                        mv.note,
                        mv.qtyDelta.toString()
                    ).joinToString(" ").lowercase(),
                    entity = mv,
                    productName = productName,
                    unit = unit,
                    isStockIn = isStockIn
                )
            }

        // 5. Audit Logs
        auditLogs
            .filter { currentUserId.isBlank() || it.ownerUid == currentUserId }
            .forEach { aud ->
                val title = "${aud.entityType} • ${aud.action}"
                val sub = "${aud.previousSummary} -> ${aud.newSummary}"
                allItems += HistoryTimelineItem.AuditLogItem(
                    id = "aud_${aud.id}",
                    timestampMs = aud.occurredAtEpochMs,
                    dayStartMs = dayStartEpochMs(aud.occurredAtEpochMs),
                    title = title,
                    subtitle = sub,
                    syncStatus = aud.syncStatus,
                    partyId = null,
                    searchBlob = listOf(
                        title,
                        aud.previousSummary,
                        aud.newSummary,
                        aud.targetUuid
                    ).joinToString(" ").lowercase(),
                    entity = aud
                )
            }

        val todayStart = dayStartEpochMs(nowMs)
        val sevenDaysStart = todayStart - 6L * 24L * 60L * 60L * 1000L
        val targetSpecificDay = specificDateMs?.let { dayStartEpochMs(it) }
        val normalizedQuery = searchQuery.trim().lowercase()

        // Apply date + search filters first so summary strip reflects active date/search context cleanly
        val dateAndSearchFiltered = allItems.filter { item ->
            val dateMatches = when (dateRange) {
                HistoryDateRange.ALL -> true
                HistoryDateRange.TODAY -> item.dayStartMs == todayStart
                HistoryDateRange.LAST_7_DAYS -> item.dayStartMs in sevenDaysStart..todayStart
                HistoryDateRange.SPECIFIC_DATE -> targetSpecificDay == null || item.dayStartMs == targetSpecificDay
            }
            val queryMatches = normalizedQuery.isEmpty() || item.searchBlob.contains(normalizedQuery)
            dateMatches && queryMatches
        }

        val categoryFiltered = if (category == HistoryCategory.ALL) {
            dateAndSearchFiltered
        } else {
            dateAndSearchFiltered.filter { it.category == category }
        }

        val sorted = categoryFiltered.sortedByDescending { it.timestampMs }
        val grouped = sorted
            .groupBy { it.dayStartMs }
            .entries
            .sortedByDescending { it.key }
            .map { (dayStart, items) ->
                HistoryDayGroup(
                    dayStartMs = dayStart,
                    items = items.sortedByDescending { it.timestampMs }
                )
            }

        var inflow = 0L
        var outflow = 0L
        var txCount = 0
        var smsCount = 0
        var stockCount = 0
        var auditCount = 0

        for (item in categoryFiltered) {
            when (item) {
                is HistoryTimelineItem.LedgerTxItem -> {
                    txCount++
                    if (item.isInflow) inflow += item.entity.amountPaisa
                    if (item.isOutflow) outflow += item.entity.amountPaisa
                }
                is HistoryTimelineItem.SharedTxItem -> {
                    txCount++
                    if (item.isInflow) inflow += item.entity.amountPaisa
                    if (item.isOutflow) outflow += item.entity.amountPaisa
                }
                is HistoryTimelineItem.SmsLogItem -> smsCount++
                is HistoryTimelineItem.StockMovementItem -> stockCount++
                is HistoryTimelineItem.AuditLogItem -> auditCount++
            }
        }

        return HistoryTimelineResult(
            dayGroups = grouped,
            summary = HistorySummaryStats(
                totalEvents = categoryFiltered.size,
                txCount = txCount,
                smsCount = smsCount,
                stockCount = stockCount,
                auditCount = auditCount,
                totalInflowPaisa = inflow,
                totalOutflowPaisa = outflow
            )
        )
    }

    private fun ledgerTypeLabel(
        type: LedgerTxType,
        lang: AppLanguage,
        partyType: PartyType? = null
    ): String {
        val isShop = partyType == PartyType.SHOPKEEPER || partyType == PartyType.LINKED_SHOP
        return when (type) {
            LedgerTxType.CREDIT_SALE -> if (lang == AppLanguage.BN) "বাকিতে বিক্রি" else "Credit Sale"
            LedgerTxType.CASH_SALE -> if (lang == AppLanguage.BN) "নগদ বিক্রি" else "Cash Sale"
            LedgerTxType.CASH_RECEIVED -> if (lang == AppLanguage.BN) "টাকা গ্রহণ" else "Cash Received"
            LedgerTxType.SUPPLIER_PAYMENT ->
                if (isShop) {
                    if (lang == AppLanguage.BN) "দোকানদারকে পরিশোধ" else "Paid to Shop"
                } else {
                    if (lang == AppLanguage.BN) "সাপ্লায়ারকে দেওয়া" else "Supplier Payment"
                }
            LedgerTxType.PURCHASE ->
                if (isShop) {
                    if (lang == AppLanguage.BN) "দোকান থেকে বাকি" else "Shop Credit Purchase"
                } else {
                    if (lang == AppLanguage.BN) "পণ্য কেনা" else "Purchase"
                }
            LedgerTxType.OTHER_INCOME -> if (lang == AppLanguage.BN) "অন্যান্য আয়" else "Other Income"
            LedgerTxType.OTHER_EXPENSE -> if (lang == AppLanguage.BN) "অন্যান্য ব্যয়" else "Other Expense"
        }
    }

    private fun sharedStatusLabel(status: SharedTxStatus, lang: AppLanguage): String = when (status) {
        SharedTxStatus.PENDING_APPROVAL -> if (lang == AppLanguage.BN) "অপেক্ষমান" else "Pending"
        SharedTxStatus.APPROVED -> if (lang == AppLanguage.BN) "অনুমোদিত" else "Approved"
        SharedTxStatus.REJECTED -> if (lang == AppLanguage.BN) "প্রত্যাখ্যাত" else "Rejected"
        SharedTxStatus.EDIT_PENDING -> if (lang == AppLanguage.BN) "সংশোধন বাকি" else "Edit Pending"
        SharedTxStatus.CANCELLED -> if (lang == AppLanguage.BN) "বাতিল" else "Cancelled"
    }

    fun buildPlainTextReport(
        lang: AppLanguage,
        businessName: String,
        businessPhone: String?,
        timeline: HistoryTimelineResult
    ): String {
        val headerPhone = businessPhone?.trim()?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
        val sb = StringBuilder()
        if (lang == AppLanguage.BN) {
            sb.appendLine("[$businessName$headerPhone — দৈনিক হিস্ট্রি ও SMS রিপোর্ট]")
            sb.appendLine("মোট এন্ট্রি: ${MoneyFormatter.toBanglaDigits(timeline.summary.totalEvents.toString())} | পাঠানো SMS: ${MoneyFormatter.toBanglaDigits(timeline.summary.smsCount.toString())}")
            sb.appendLine("আয় / বিক্রি: ${MoneyFormatter.formatPaisa(timeline.summary.totalInflowPaisa, lang)} | ক্রয় / খরচ: ${MoneyFormatter.formatPaisa(timeline.summary.totalOutflowPaisa, lang)}")
        } else {
            sb.appendLine("[$businessName$headerPhone — Daily History & SMS Report]")
            sb.appendLine("Total Entries: ${timeline.summary.totalEvents} | Sent SMS: ${timeline.summary.smsCount}")
            sb.appendLine("Inflow / Sales: ${MoneyFormatter.formatPaisa(timeline.summary.totalInflowPaisa, lang)} | Outflow: ${MoneyFormatter.formatPaisa(timeline.summary.totalOutflowPaisa, lang)}")
        }
        sb.appendLine("----------------------------------------")

        for (day in timeline.dayGroups) {
            sb.appendLine()
            sb.appendLine("=== ${MoneyFormatter.formatDate(day.dayStartMs, lang)} (${day.items.size}) ===")
            for (item in day.items) {
                val timeStr = MoneyFormatter.formatDateTime(item.timestampMs, lang)
                when (item) {
                    is HistoryTimelineItem.SmsLogItem -> {
                        val s = item.entity
                        sb.appendLine("• [SMS] ${s.partyName} (${s.phoneNumber}) • $timeStr [${s.deliveryChannel}]")
                        s.messageBody.lines().forEach { line ->
                            sb.appendLine("   $line")
                        }
                    }
                    is HistoryTimelineItem.LedgerTxItem -> {
                        val amt = MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang)
                        val meta = item.subtitle.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                        sb.appendLine("• ${item.title}: $amt ($timeStr)$meta")
                    }
                    is HistoryTimelineItem.SharedTxItem -> {
                        val amt = MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang)
                        val meta = item.subtitle.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                        sb.appendLine("• ${item.title}: $amt ($timeStr)$meta")
                    }
                    is HistoryTimelineItem.StockMovementItem -> {
                        val sign = if (item.isStockIn) "+" else "-"
                        val meta = item.subtitle.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                        sb.appendLine("• ${item.title}: $sign${item.entity.qtyDelta} ${item.unit} ($timeStr)$meta")
                    }
                    is HistoryTimelineItem.AuditLogItem -> {
                        sb.appendLine("• [Audit] ${item.title} ($timeStr): ${item.subtitle}")
                    }
                }
            }
        }
        return sb.toString().trimEnd()
    }
}
