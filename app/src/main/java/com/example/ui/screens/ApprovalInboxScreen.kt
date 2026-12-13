package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.SharedTxDirection
import com.example.data.local.SharedTxStatus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import kotlin.math.max

@Composable
fun ApprovalInboxScreen(
    state: HisabUiState,
    onDecideRequest: (txUuid: String, accept: Boolean) -> Unit,
    onCancelRequest: (txUuid: String) -> Unit,
    onResolveEdit: (txUuid: String, accept: Boolean) -> Unit,
    onOpenSmsForPartyId: (partyId: String, lastAmountPaisa: Long) -> Unit,
    onArchiveTx: ((txUuid: String) -> Unit)? = null,
    onUnarchiveTx: ((txUuid: String) -> Unit)? = null
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val uid = state.currentUserId
    val archivedIds = state.preferences.archivedSharedTxIds

    var selectedTab by remember { mutableIntStateOf(0) }

    val incomingList = remember(state.sharedTransactions, uid, archivedIds) {
        state.sharedTransactions.filter {
            it.txUuid !in archivedIds &&
                SharedTxStatus.safeParse(it.status) == SharedTxStatus.PENDING_APPROVAL &&
                it.createdByUid != uid
        }
    }

    val outgoingList = remember(state.sharedTransactions, uid, archivedIds) {
        state.sharedTransactions.filter {
            it.txUuid !in archivedIds &&
                it.createdByUid == uid &&
                SharedTxStatus.safeParse(it.status) != SharedTxStatus.EDIT_PENDING
        }
    }

    val editList = remember(state.sharedTransactions, archivedIds) {
        state.sharedTransactions.filter {
            it.txUuid !in archivedIds &&
                SharedTxStatus.safeParse(it.status) == SharedTxStatus.EDIT_PENDING
        }
    }

    val archivedList = remember(state.sharedTransactions, archivedIds) {
        state.sharedTransactions.filter { it.txUuid in archivedIds }
    }

    val currentList = when (selectedTab) {
        0 -> incomingList
        1 -> outgoingList
        2 -> editList
        else -> archivedList
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text("${strings.inboxIncoming} (${incomingList.size})") },
                modifier = Modifier.testTag("inbox_tab_incoming")
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text("${strings.inboxOutgoing} (${outgoingList.size})") },
                modifier = Modifier.testTag("inbox_tab_outgoing")
            )
            FilterChip(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                label = { Text("${strings.inboxEdits} (${editList.size})") },
                modifier = Modifier.testTag("inbox_tab_edits")
            )
            FilterChip(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                label = { Text("${strings.inboxArchivedTab} (${archivedList.size})") },
                modifier = Modifier.testTag("inbox_tab_archived")
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (currentList.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (lang == AppLanguage.BN)
                                "এই মুহূর্তে কোনো অনুরোধ নেই।"
                            else
                                "No requests in this tab right now.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(currentList, key = { it.txUuid }) { stx ->
                    val linkedParty = remember(state.parties, stx, uid) {
                        state.parties.firstOrNull { p ->
                            if (stx.customerUid == uid) {
                                p.linkedShopId == stx.merchantBusinessId || p.counterpartyUid == stx.merchantUid
                            } else {
                                p.counterpartyUid == stx.customerUid
                            }
                        }
                    }

                    SharedTxInboxCard(
                        stx = stx,
                        currentUid = uid,
                        lang = lang,
                        isArchived = stx.txUuid in archivedIds,
                        onDecide = { accept -> onDecideRequest(stx.txUuid, accept) },
                        onCancel = { onCancelRequest(stx.txUuid) },
                        onResolveEdit = { accept -> onResolveEdit(stx.txUuid, accept) },
                        onArchive = onArchiveTx?.let { { it(stx.txUuid) } },
                        onUnarchive = onUnarchiveTx?.let { { it(stx.txUuid) } },
                        onSendSms = linkedParty?.let { party ->
                            { onOpenSmsForPartyId(party.id, stx.amountPaisa) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedTxInboxCard(
    stx: SharedTransactionEntity,
    currentUid: String,
    lang: AppLanguage,
    isArchived: Boolean,
    onDecide: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onResolveEdit: (Boolean) -> Unit,
    onArchive: (() -> Unit)?,
    onUnarchive: (() -> Unit)?,
    onSendSms: (() -> Unit)?
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val status = SharedTxStatus.safeParse(stx.status)
    val direction = SharedTxDirection.safeParse(stx.entryDirection)
    val isMerchant = stx.merchantUid == currentUid

    val counterpartyLabel = if (isMerchant) {
        "${stx.customerName}${stx.customerPhone?.let { " ($it)" } ?: ""}"
    } else {
        stx.merchantName
    }

    val roleBadgeLabel = if (isMerchant) {
        if (lang == AppLanguage.BN) "আপনার দোকান ⇄ ক্রেতা" else "Your Shop ⇄ Customer"
    } else {
        if (lang == AppLanguage.BN) "আপনি ক্রেতা ⇄ দোকান" else "You as Customer ⇄ Shop"
    }

    val directionLabel = when (direction) {
        SharedTxDirection.CREDIT_PURCHASE -> strings.customerCreditReq
        SharedTxDirection.PAYMENT_MADE -> strings.customerPayReq
    }

    val (statusLabel, statusBg, statusFg) = when (status) {
        SharedTxStatus.PENDING_APPROVAL -> Triple(strings.statusPending, hisabColors.pendingContainer, hisabColors.onPendingContainer)
        SharedTxStatus.APPROVED -> Triple(strings.statusApproved, hisabColors.receivableContainer, hisabColors.onReceivableContainer)
        SharedTxStatus.REJECTED -> Triple(strings.statusRejected, hisabColors.payableContainer, hisabColors.onPayableContainer)
        SharedTxStatus.EDIT_PENDING -> Triple(strings.statusEditPending, hisabColors.pendingContainer, hisabColors.onPendingContainer)
        SharedTxStatus.CANCELLED -> Triple(strings.statusCancelled, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, hisabColors.cardBorder),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shared_card_${stx.txUuid}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(color = statusBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = roleBadgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    text = MoneyFormatter.formatDateTime(stx.createdAtMs, lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(text = counterpartyLabel, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "$directionLabel • ${MoneyFormatter.formatDate(stx.txDateEpochMs, lang)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!stx.itemDescription.isNullOrBlank()) {
                Text(text = stx.itemDescription, style = MaterialTheme.typography.bodyMedium)
            }
            if (!stx.note.isNullOrBlank()) {
                Text(
                    text = stx.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${strings.totalAmountLabel}: ${MoneyFormatter.formatPaisa(stx.amountPaisa, lang)}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${strings.paidAmountLabel}: ${MoneyFormatter.formatPaisa(stx.paidPaisa, lang)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = hisabColors.receivable
                )
            }
            val duePaisa = max(0L, stx.amountPaisa - stx.paidPaisa)
            if (duePaisa > 0L) {
                Text(
                    text = "${strings.dueAmountLabel}: ${MoneyFormatter.formatPaisa(duePaisa, lang)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = hisabColors.payable
                )
            }

            if (status == SharedTxStatus.EDIT_PENDING) {
                Surface(
                    color = hisabColors.pendingContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (lang == AppLanguage.BN) "প্রস্তাবিত নতুন হিসাব:" else "Proposed Updated Values:",
                            style = MaterialTheme.typography.labelLarge,
                            color = hisabColors.onPendingContainer
                        )
                        stx.proposedAmountPaisa?.let {
                            Text(
                                text = "${strings.totalAmountLabel}: ${MoneyFormatter.formatPaisa(it, lang)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        stx.proposedPaidPaisa?.let {
                            Text(
                                text = "${strings.paidAmountLabel}: ${MoneyFormatter.formatPaisa(it, lang)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (!stx.proposedNote.isNullOrBlank()) {
                            Text(
                                text = "${strings.noteLabel}: ${stx.proposedNote}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // Action Buttons (No hard delete on shared_transactions; cancel pending or archive settled/cancelled)
            if (isArchived && onUnarchive != null) {
                OutlinedButton(
                    onClick = onUnarchive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("btn_unarchive_${stx.txUuid}")
                ) {
                    Icon(Icons.Rounded.Unarchive, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.unarchiveLabel)
                }
            } else if (status == SharedTxStatus.PENDING_APPROVAL && stx.createdByUid != currentUid) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onDecide(false) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_reject_${stx.txUuid}")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(strings.reject)
                    }
                    Button(
                        onClick = { onDecide(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = hisabColors.receivable),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_accept_${stx.txUuid}")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(strings.accept)
                    }
                }
            } else if (status == SharedTxStatus.PENDING_APPROVAL && stx.createdByUid == currentUid) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onSendSms != null) {
                        TextButton(onClick = onSendSms) {
                            Icon(Icons.Rounded.Sms, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.sendSms)
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("btn_cancel_${stx.txUuid}")
                    ) {
                        Text(strings.cancel)
                    }
                }
            } else if (status == SharedTxStatus.EDIT_PENDING && stx.editProposedByUid != currentUid) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onResolveEdit(false) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_reject_edit_${stx.txUuid}")
                    ) {
                        Text(strings.reject)
                    }
                    Button(
                        onClick = { onResolveEdit(true) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_accept_edit_${stx.txUuid}")
                    ) {
                        Text(strings.accept)
                    }
                }
            } else if ((status == SharedTxStatus.CANCELLED || status == SharedTxStatus.REJECTED) && onArchive != null) {
                OutlinedButton(
                    onClick = onArchive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("btn_archive_${stx.txUuid}")
                ) {
                    Icon(Icons.Rounded.Archive, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.archiveLabel)
                }
            }
        }
    }
}
