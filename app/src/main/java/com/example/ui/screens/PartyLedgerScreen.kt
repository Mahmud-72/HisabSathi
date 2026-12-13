package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.LedgerTxType
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.SharedTxStatus
import com.example.ui.components.ScrollableDialogColumn
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.util.PdfStatementGenerator
import com.example.util.StatementLine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartyLedgerScreen(
    state: HisabUiState,
    party: PartyEntity,
    onBack: () -> Unit,
    onAddTransaction: (sharedMode: Boolean) -> Unit,
    onOpenSms: (lastAmountPaisa: Long) -> Unit,
    onEditParty: () -> Unit,
    onEditLedgerTx: (txUuid: String, newAmountPaisa: Long, newPaidPaisa: Long, newNote: String?) -> Unit,
    onProposeSharedEdit: (txUuid: String, newAmountPaisa: Long, newPaidPaisa: Long, newNote: String?) -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val context = LocalContext.current

    BackHandler(onBack = onBack)

    val activeBizId = state.activeBusiness?.id ?: ""
    val partyType = PartyType.safeParse(party.partyType)
    val isLinkedShop = partyType == PartyType.LINKED_SHOP

    val balanceSummary = state.partyBalances.firstOrNull { it.party.id == party.id }
    val netSigned = (balanceSummary?.receivablePaisa ?: 0L) - (balanceSummary?.payablePaisa ?: 0L)

    val ledgerTxs = remember(state.ledgerTransactions, party.id, activeBizId) {
        state.ledgerTransactions.filter { it.partyId == party.id && it.businessId == activeBizId }
    }
    val sharedTxs = remember(state.sharedTransactions, party, state.currentUserId, activeBizId) {
        state.sharedTransactions.filter { stx ->
            when (partyType) {
                PartyType.LINKED_SHOP -> {
                    stx.customerUid == state.currentUserId &&
                        (stx.merchantBusinessId == party.linkedShopId || stx.merchantUid == party.counterpartyUid)
                }
                PartyType.CUSTOMER -> {
                    stx.merchantUid == state.currentUserId &&
                        stx.merchantBusinessId == activeBizId &&
                        party.counterpartyUid != null &&
                        stx.customerUid == party.counterpartyUid
                }
                PartyType.SUPPLIER -> false
            }
        }
    }

    var showAuditDialog by remember { mutableStateOf(false) }
    var editingLedgerTx by remember { mutableStateOf<LedgerTransactionEntity?>(null) }
    var editingSharedTx by remember { mutableStateOf<SharedTransactionEntity?>(null) }

    val relatedIds = remember(ledgerTxs, sharedTxs, party.id) {
        (ledgerTxs.map { it.uuid } + sharedTxs.map { it.txUuid } + party.id).toSet()
    }
    val partyAudits = remember(state.auditLogs, relatedIds) {
        state.auditLogs.filter { it.targetUuid in relatedIds }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Text(party.name, maxLines = 1)
                        if (!party.phone.isNullOrBlank()) {
                            Text(
                                party.phone,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                    }
                },
                actions = {
                    IconButton(onClick = { showAuditDialog = true }, modifier = Modifier.testTag("btn_audit_trail")) {
                        Icon(Icons.Rounded.History, contentDescription = strings.auditTrail)
                    }
                    if (!isLinkedShop) {
                        IconButton(onClick = onEditParty, modifier = Modifier.testTag("btn_edit_party")) {
                            Icon(Icons.Rounded.Edit, contentDescription = strings.edit)
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onAddTransaction(isLinkedShop) },
                modifier = Modifier.testTag("fab_add_party_tx")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = strings.addEntry)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                val netLabel = when {
                    netSigned > 0L -> strings.myReceivable
                    netSigned < 0L -> strings.myPayable
                    else -> strings.netBalance
                }
                val netColor = when {
                    netSigned > 0L -> hisabColors.receivable
                    netSigned < 0L -> hisabColors.payable
                    else -> MaterialTheme.colorScheme.onSurface
                }
                val netContainer = when {
                    netSigned > 0L -> hisabColors.receivableContainer
                    netSigned < 0L -> hisabColors.payableContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = netContainer),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(netLabel, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = MoneyFormatter.formatPaisa(kotlin.math.abs(netSigned), lang),
                            style = MaterialTheme.typography.displaySmall,
                            color = netColor
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val lastAmt = ledgerTxs.firstOrNull()?.amountPaisa
                                        ?: sharedTxs.firstOrNull()?.amountPaisa ?: 0L
                                    onOpenSms(lastAmt)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("btn_ledger_sms")
                            ) {
                                Icon(Icons.Rounded.Sms, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.sendSms)
                            }
                            OutlinedButton(
                                onClick = {
                                    val lines = ledgerTxs.map {
                                        StatementLine(
                                            it.txDateEpochMs,
                                            it.txType,
                                            it.note,
                                            MoneyFormatter.formatPaisa(it.amountPaisa, lang)
                                        )
                                    } + sharedTxs.map {
                                        StatementLine(
                                            it.txDateEpochMs,
                                            "${it.entryDirection} (${it.status})",
                                            it.note,
                                            MoneyFormatter.formatPaisa(it.amountPaisa, lang)
                                        )
                                    }
                                    PdfStatementGenerator.generateAndShareStatement(
                                        context = context,
                                        lang = lang,
                                        title = "${strings.appName} — ${party.name}",
                                        subtitle = state.activeBusiness?.name ?: "",
                                        summaryLines = listOf(
                                            netLabel to MoneyFormatter.formatPaisa(kotlin.math.abs(netSigned), lang)
                                        ),
                                        rows = lines.sortedByDescending { it.dateEpochMs }
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("btn_ledger_pdf")
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.exportPdf)
                            }
                        }
                    }
                }
            }

            if (sharedTxs.isNotEmpty()) {
                item {
                    Text(
                        text = if (lang == AppLanguage.BN) "দুই পক্ষের অনুমোদনভিত্তিক লেনদেন" else "Two-Party Shared Entries",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(sharedTxs, key = { it.txUuid }) { stx ->
                    val status = SharedTxStatus.safeParse(stx.status)
                    val (statusText, statusBg, statusFg) = when (status) {
                        SharedTxStatus.PENDING_APPROVAL -> Triple(strings.statusPending, hisabColors.pendingContainer, hisabColors.onPendingContainer)
                        SharedTxStatus.APPROVED -> Triple(strings.statusApproved, hisabColors.receivableContainer, hisabColors.onReceivableContainer)
                        SharedTxStatus.REJECTED -> Triple(strings.statusRejected, hisabColors.payableContainer, hisabColors.onPayableContainer)
                        SharedTxStatus.EDIT_PENDING -> Triple(strings.statusEditPending, hisabColors.pendingContainer, hisabColors.onPendingContainer)
                        SharedTxStatus.CANCELLED -> Triple(strings.statusCancelled, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(color = statusBg, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = MoneyFormatter.formatDateTime(stx.txDateEpochMs, lang),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stx.itemDescription ?: stx.entryDirection,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (!stx.note.isNullOrBlank()) {
                                        Text(stx.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = MoneyFormatter.formatPaisa(stx.amountPaisa, lang),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (stx.paidPaisa > 0L) {
                                        Text(
                                            text = "${strings.paidAmountLabel}: ${MoneyFormatter.formatPaisa(stx.paidPaisa, lang)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = hisabColors.receivable
                                        )
                                    }
                                }
                            }
                            if (status == SharedTxStatus.APPROVED) {
                                OutlinedButton(
                                    onClick = { editingSharedTx = stx },
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text(strings.proposeEdit)
                                }
                            }
                        }
                    }
                }
            }

            if (ledgerTxs.isNotEmpty()) {
                item {
                    Text(
                        text = strings.ledgerTitle,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(ledgerTxs, key = { it.uuid }) { tx ->
                    val typeLabel = when (LedgerTxType.safeParse(tx.txType)) {
                        LedgerTxType.CREDIT_SALE -> strings.txCreditSale
                        LedgerTxType.CASH_SALE -> strings.txCashSale
                        LedgerTxType.CASH_RECEIVED -> strings.txCashReceived
                        LedgerTxType.SUPPLIER_PAYMENT -> strings.txSupplierPayment
                        LedgerTxType.PURCHASE -> strings.txPurchase
                        LedgerTxType.OTHER_INCOME -> strings.txOtherIncome
                        LedgerTxType.OTHER_EXPENSE -> strings.txOtherExpense
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(typeLabel, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    MoneyFormatter.formatDate(tx.txDateEpochMs, lang),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!tx.note.isNullOrBlank()) {
                                    Text(tx.note, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = MoneyFormatter.formatPaisa(tx.amountPaisa, lang),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                IconButton(onClick = { editingLedgerTx = tx }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = strings.edit)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAuditDialog) {
        AlertDialog(
            onDismissRequest = { showAuditDialog = false },
            title = { Text(strings.auditTrail) },
            text = {
                if (partyAudits.isEmpty()) {
                    Text(if (lang == AppLanguage.BN) "এখনো কোনো পরিবর্তনের ইতিহাস নেই।" else "No audit history yet.")
                } else {
                    ScrollableDialogColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        partyAudits.take(15).forEach { log ->
                            Column {
                                Text(
                                    text = "${log.action} • ${MoneyFormatter.formatDateTime(log.occurredAtEpochMs, lang)}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "${log.previousSummary} → ${log.newSummary}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showAuditDialog = false }) { Text(strings.confirm) }
            }
        )
    }

    editingLedgerTx?.let { tx ->
        EditAmountDialog(
            title = strings.edit,
            initialAmountPaisa = tx.amountPaisa,
            initialPaidPaisa = tx.paidPaisa,
            initialNote = tx.note ?: "",
            onDismiss = { editingLedgerTx = null },
            onSave = { amt, paid, n ->
                editingLedgerTx = null
                onEditLedgerTx(tx.uuid, amt, paid, n)
            }
        )
    }

    editingSharedTx?.let { stx ->
        EditAmountDialog(
            title = strings.proposeEdit,
            initialAmountPaisa = stx.amountPaisa,
            initialPaidPaisa = stx.paidPaisa,
            initialNote = stx.note ?: "",
            onDismiss = { editingSharedTx = null },
            onSave = { amt, paid, n ->
                editingSharedTx = null
                onProposeSharedEdit(stx.txUuid, amt, paid, n)
            }
        )
    }
}

@Composable
private fun EditAmountDialog(
    title: String,
    initialAmountPaisa: Long,
    initialPaidPaisa: Long,
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (Long, Long, String?) -> Unit
) {
    val strings = LocalStrings.current
    val focusManager = LocalFocusManager.current
    var amtInput by remember { mutableStateOf(MoneyFormatter.formatPaisaEditable(initialAmountPaisa)) }
    var paidInput by remember { mutableStateOf(MoneyFormatter.formatPaisaEditable(initialPaidPaisa)) }
    var noteInput by remember { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            ScrollableDialogColumn {
                OutlinedTextField(
                    value = amtInput,
                    onValueChange = { amtInput = it },
                    label = { Text(strings.totalAmountLabel) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                )
                OutlinedTextField(
                    value = paidInput,
                    onValueChange = { paidInput = it },
                    label = { Text(strings.paidAmountLabel) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                )
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text(strings.noteLabel) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = MoneyFormatter.parseTakaToPaisa(amtInput) ?: return@Button
                val paid = MoneyFormatter.parseTakaToPaisa(paidInput) ?: 0L
                onSave(amt, paid, noteInput.ifBlank { null })
            }) { Text(strings.save) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
