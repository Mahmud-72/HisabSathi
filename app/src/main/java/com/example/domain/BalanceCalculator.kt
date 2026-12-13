package com.example.domain

import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.LedgerTxType
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.ProductEntity
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.SharedTxDirection
import com.example.data.local.SharedTxStatus
import kotlin.math.max

data class DashboardSummary(
    val totalReceivablePaisa: Long,
    val totalPayablePaisa: Long,
    val netBalancePaisa: Long,
    val pendingIncomingCount: Int,
    val pendingOutgoingCount: Int,
    val todaySalesPaisa: Long,
    val monthSalesPaisa: Long,
    val monthExpensePaisa: Long,
    val monthProfitPaisa: Long,
    val stockInventoryValuePaisa: Long
)

data class PartyBalanceSummary(
    val party: PartyEntity,
    /** Positive means they owe me (পাওনা) for CUSTOMER, or I owe them (দেনা) for SUPPLIER/LINKED_SHOP, normalized below. */
    val receivablePaisa: Long,
    val payablePaisa: Long,
    val pendingSharedCount: Int
)

object BalanceCalculator {

    /**
     * Only APPROVED and EDIT_PENDING shared transactions represent confirmed balances.
     * PENDING_APPROVAL, REJECTED, and CANCELLED NEVER affect confirmed পাওনা/দেনা.
     */
    fun isConfirmedShared(status: String): Boolean {
        val parsed = SharedTxStatus.safeParse(status)
        return parsed == SharedTxStatus.APPROVED || parsed == SharedTxStatus.EDIT_PENDING
    }

    /**
     * Net signed contribution of a single confirmed shared transaction from [currentUid]'s perspective:
     * Positive => currentUid is owed money (পাওনা)
     * Negative => currentUid owes money (দেনা)
     */
    fun signedSharedImpactForUser(tx: SharedTransactionEntity, currentUid: String): Long {
        if (!isConfirmedShared(tx.status)) return 0L
        val direction = SharedTxDirection.safeParse(tx.entryDirection)
        val dueDelta = when (direction) {
            SharedTxDirection.CREDIT_PURCHASE -> tx.amountPaisa - tx.paidPaisa
            SharedTxDirection.PAYMENT_MADE -> -tx.paidPaisa
        }
        return when (currentUid) {
            tx.merchantUid -> dueDelta
            tx.customerUid -> -dueDelta
            else -> 0L
        }
    }

    fun calculatePartyBalances(
        currentUid: String,
        activeBusinessId: String,
        parties: List<PartyEntity>,
        ledgerTxs: List<LedgerTransactionEntity>,
        sharedTxs: List<SharedTransactionEntity>
    ): List<PartyBalanceSummary> {
        val businessParties = parties.filter {
            it.businessId == activeBusinessId || PartyType.safeParse(it.partyType) == PartyType.LINKED_SHOP
        }

        return businessParties.map { party ->
            val type = PartyType.safeParse(party.partyType)
            val partyLedgerTxs = ledgerTxs.filter { it.partyId == party.id && it.businessId == activeBusinessId }
            var netSigned = 0L // + = receivable (they owe me), - = payable (I owe them)

            for (tx in partyLedgerTxs) {
                when (LedgerTxType.safeParse(tx.txType)) {
                    LedgerTxType.CREDIT_SALE -> netSigned += (tx.amountPaisa - tx.paidPaisa)
                    LedgerTxType.CASH_RECEIVED -> netSigned -= tx.paidPaisa
                    LedgerTxType.PURCHASE -> netSigned -= (tx.amountPaisa - tx.paidPaisa)
                    LedgerTxType.SUPPLIER_PAYMENT -> netSigned += tx.paidPaisa
                    LedgerTxType.CASH_SALE,
                    LedgerTxType.OTHER_INCOME,
                    LedgerTxType.OTHER_EXPENSE -> Unit
                }
            }

            // Include confirmed canonical shared transactions matched to this party
            val matchedShared = sharedTxs.filter { stx ->
                when (type) {
                    PartyType.LINKED_SHOP -> {
                        stx.customerUid == currentUid &&
                            (stx.merchantBusinessId == party.linkedShopId || stx.merchantUid == party.counterpartyUid)
                    }
                    PartyType.CUSTOMER -> {
                        stx.merchantUid == currentUid &&
                            stx.merchantBusinessId == activeBusinessId &&
                            party.counterpartyUid != null &&
                            stx.customerUid == party.counterpartyUid
                    }
                    PartyType.SUPPLIER,
                    PartyType.SHOPKEEPER -> false
                }
            }

            for (stx in matchedShared) {
                netSigned += signedSharedImpactForUser(stx, currentUid)
            }

            val pendingCount = matchedShared.count {
                val s = SharedTxStatus.safeParse(it.status)
                s == SharedTxStatus.PENDING_APPROVAL || s == SharedTxStatus.EDIT_PENDING
            }

            PartyBalanceSummary(
                party = party,
                receivablePaisa = max(0L, netSigned),
                payablePaisa = max(0L, -netSigned),
                pendingSharedCount = pendingCount
            )
        }
    }

    fun calculateDashboardSummary(
        currentUid: String,
        activeBusinessId: String,
        parties: List<PartyEntity>,
        ledgerTxs: List<LedgerTransactionEntity>,
        sharedTxs: List<SharedTransactionEntity>,
        products: List<ProductEntity>,
        startOfTodayMs: Long,
        startOfMonthMs: Long
    ): DashboardSummary {
        val partySummaries = calculatePartyBalances(
            currentUid = currentUid,
            activeBusinessId = activeBusinessId,
            parties = parties,
            ledgerTxs = ledgerTxs,
            sharedTxs = sharedTxs
        )

        var totalReceivable = partySummaries.sumOf { it.receivablePaisa }
        var totalPayable = partySummaries.sumOf { it.payablePaisa }

        // Also include confirmed shared transactions for unlinked counterparties (so no approved money is ever invisible)
        val linkedCounterpartyUids = parties
            .filter { it.businessId == activeBusinessId && it.counterpartyUid != null }
            .mapNotNull { it.counterpartyUid }
            .toSet()
        val linkedShopIds = parties
            .filter { it.linkedShopId != null }
            .mapNotNull { it.linkedShopId }
            .toSet()

        val unlinkedSharedByPartner = sharedTxs.filter { stx ->
            val isMerchantSide = stx.merchantUid == currentUid &&
                stx.merchantBusinessId == activeBusinessId &&
                stx.customerUid !in linkedCounterpartyUids
            val isCustomerSide = stx.customerUid == currentUid &&
                stx.merchantBusinessId !in linkedShopIds
            isMerchantSide || isCustomerSide
        }.groupBy { stx ->
            if (stx.merchantUid == currentUid) "C:${stx.customerUid}" else "M:${stx.merchantBusinessId}"
        }

        for ((_, txs) in unlinkedSharedByPartner) {
            val signed = txs.sumOf { signedSharedImpactForUser(it, currentUid) }
            if (signed > 0L) totalReceivable += signed else if (signed < 0L) totalPayable += -signed
        }

        val pendingIncoming = sharedTxs.count { stx ->
            val status = SharedTxStatus.safeParse(stx.status)
            (status == SharedTxStatus.PENDING_APPROVAL && stx.createdByUid != currentUid) ||
                (status == SharedTxStatus.EDIT_PENDING && stx.editProposedByUid != null && stx.editProposedByUid != currentUid)
        }
        val pendingOutgoing = sharedTxs.count { stx ->
            val status = SharedTxStatus.safeParse(stx.status)
            (status == SharedTxStatus.PENDING_APPROVAL && stx.createdByUid == currentUid) ||
                (status == SharedTxStatus.EDIT_PENDING && stx.editProposedByUid == currentUid)
        }

        val bizTxs = ledgerTxs.filter { it.businessId == activeBusinessId }
        val todayLedgerSales = bizTxs.filter {
            it.txDateEpochMs >= startOfTodayMs &&
                (LedgerTxType.safeParse(it.txType) == LedgerTxType.CASH_SALE ||
                    LedgerTxType.safeParse(it.txType) == LedgerTxType.CREDIT_SALE)
        }.sumOf { it.amountPaisa }

        val todayApprovedSharedSales = sharedTxs.filter {
            it.merchantUid == currentUid &&
                it.merchantBusinessId == activeBusinessId &&
                it.txDateEpochMs >= startOfTodayMs &&
                isConfirmedShared(it.status) &&
                SharedTxDirection.safeParse(it.entryDirection) == SharedTxDirection.CREDIT_PURCHASE
        }.sumOf { it.amountPaisa }

        val monthApprovedSharedSales = sharedTxs.filter {
            it.merchantUid == currentUid &&
                it.merchantBusinessId == activeBusinessId &&
                it.txDateEpochMs >= startOfMonthMs &&
                isConfirmedShared(it.status) &&
                SharedTxDirection.safeParse(it.entryDirection) == SharedTxDirection.CREDIT_PURCHASE
        }.sumOf { it.amountPaisa }

        val monthLedgerSales = bizTxs.filter {
            it.txDateEpochMs >= startOfMonthMs &&
                (LedgerTxType.safeParse(it.txType) == LedgerTxType.CASH_SALE ||
                    LedgerTxType.safeParse(it.txType) == LedgerTxType.CREDIT_SALE ||
                    LedgerTxType.safeParse(it.txType) == LedgerTxType.OTHER_INCOME)
        }.sumOf { it.amountPaisa }

        val monthExpenses = bizTxs.filter {
            it.txDateEpochMs >= startOfMonthMs &&
                (LedgerTxType.safeParse(it.txType) == LedgerTxType.PURCHASE ||
                    LedgerTxType.safeParse(it.txType) == LedgerTxType.OTHER_EXPENSE)
        }.sumOf { it.amountPaisa }

        val todayTotalSales = todayLedgerSales + todayApprovedSharedSales
        val monthTotalSales = monthLedgerSales + monthApprovedSharedSales
        val stockValue = products.filter { it.businessId == activeBusinessId }
            .sumOf { it.buyPricePaisa * it.stockQty }

        return DashboardSummary(
            totalReceivablePaisa = totalReceivable,
            totalPayablePaisa = totalPayable,
            netBalancePaisa = totalReceivable - totalPayable,
            pendingIncomingCount = pendingIncoming,
            pendingOutgoingCount = pendingOutgoing,
            todaySalesPaisa = todayTotalSales,
            monthSalesPaisa = monthTotalSales,
            monthExpensePaisa = monthExpenses,
            monthProfitPaisa = monthTotalSales - monthExpenses,
            stockInventoryValuePaisa = stockValue
        )
    }
}
