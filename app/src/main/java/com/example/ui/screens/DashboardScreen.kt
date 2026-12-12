package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddBusiness
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.LedgerTxType
import com.example.data.local.SyncQueueStatus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.ui.viewmodel.SyncBannerState

@Composable
fun DashboardScreen(
    state: HisabUiState,
    onSelectBusiness: (String) -> Unit,
    onCreateBusiness: (name: String, phone: String?, address: String?) -> Unit,
    onOpenNewSale: () -> Unit,
    onOpenReceiveCash: () -> Unit,
    onOpenSupplierPay: () -> Unit,
    onOpenShopRequest: () -> Unit,
    onOpenQrScan: () -> Unit,
    onOpenMyQr: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenDenaPaona: () -> Unit,
    onOpenPartyLedger: (String) -> Unit,
    onSyncNow: () -> Unit,
    onRetrySync: () -> Unit,
    onResolveConflict: (com.example.data.local.SyncQueueEntity) -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language

    var showBizMenu by remember { mutableStateOf(false) }
    var showAddBizDialog by remember { mutableStateOf(false) }

    val activeBiz = state.activeBusiness
    val summary = state.dashboardSummary
    val recentLedger = remember(state.ledgerTransactions, activeBiz?.id) {
        state.ledgerTransactions
            .filter { it.businessId == (activeBiz?.id ?: "") }
            .take(6)
    }
    val partyMap = remember(state.parties) { state.parties.associateBy { it.id } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Surface(
                        onClick = { showBizMenu = true },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        modifier = Modifier.testTag("business_switcher")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storefront,
                                contentDescription = strings.switchBusiness,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = activeBiz?.name ?: strings.appName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.ExpandMore, contentDescription = null)
                        }
                    }

                    DropdownMenu(
                        expanded = showBizMenu,
                        onDismissRequest = { showBizMenu = false }
                    ) {
                        state.businesses.forEach { biz ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = biz.name,
                                        fontWeight = if (biz.id == activeBiz?.id) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    showBizMenu = false
                                    onSelectBusiness(biz.id)
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.AddBusiness, contentDescription = null) },
                            text = { Text(strings.addBusiness) },
                            onClick = {
                                showBizMenu = false
                                showAddBizDialog = true
                            }
                        )
                    }
                }

                IconButton(
                    onClick = onOpenMyQr,
                    modifier = Modifier.testTag("dashboard_my_qr_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = strings.myShopQr,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Sync Status Banner
        item {
            SyncStatusCard(
                syncBanner = state.syncBanner,
                conflictItem = state.syncQueue.firstOrNull { it.status == SyncQueueStatus.CONFLICT.name },
                onSyncNow = onSyncNow,
                onRetry = onRetrySync,
                onResolveConflict = onResolveConflict
            )
        }

        // Side-by-side Hero Balance Cards ("আমার পাওনা" & "আমার দেনা")
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BalanceHeroCard(
                    title = strings.myReceivable,
                    subtitle = strings.myReceivableSub,
                    amountText = MoneyFormatter.formatPaisa(summary.totalReceivablePaisa, lang),
                    containerColor = hisabColors.receivableContainer,
                    accentColor = hisabColors.receivable,
                    onContainerColor = hisabColors.onReceivableContainer,
                    icon = Icons.Rounded.ArrowDownward,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("card_my_receivable"),
                    onClick = onOpenDenaPaona
                )

                BalanceHeroCard(
                    title = strings.myPayable,
                    subtitle = strings.myPayableSub,
                    amountText = MoneyFormatter.formatPaisa(summary.totalPayablePaisa, lang),
                    containerColor = hisabColors.payableContainer,
                    accentColor = hisabColors.payable,
                    onContainerColor = hisabColors.onPayableContainer,
                    icon = Icons.Rounded.ArrowUpward,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("card_my_payable"),
                    onClick = onOpenDenaPaona
                )
            }
        }

        // Pending Approvals Banner
        if (summary.pendingIncomingCount > 0 || summary.pendingOutgoingCount > 0) {
            item {
                Card(
                    onClick = onOpenInbox,
                    colors = CardDefaults.cardColors(containerColor = hisabColors.pendingContainer),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pending_approvals_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MarkEmailUnread,
                                contentDescription = null,
                                tint = hisabColors.pending
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "${strings.pendingApprovalsBanner}: ${summary.pendingIncomingCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = hisabColors.onPendingContainer
                                )
                                if (summary.pendingOutgoingCount > 0) {
                                    Text(
                                        text = "${strings.inboxOutgoing}: ${summary.pendingOutgoingCount}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = hisabColors.onPendingContainer
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (lang == AppLanguage.BN) "দেখুন" else "View",
                            style = MaterialTheme.typography.labelLarge,
                            color = hisabColors.pending
                        )
                    }
                }
            }
        }

        // Quick Actions (Merchant + Customer)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.quickActions,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        label = strings.newSaleDue,
                        icon = Icons.Rounded.ReceiptLong,
                        accent = hisabColors.receivable,
                        modifier = Modifier.weight(1f).testTag("qa_new_sale"),
                        onClick = onOpenNewSale
                    )
                    QuickActionTile(
                        label = strings.receiveCash,
                        icon = Icons.Rounded.Payments,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).testTag("qa_receive_cash"),
                        onClick = onOpenReceiveCash
                    )
                    QuickActionTile(
                        label = strings.supplierPay,
                        icon = Icons.Rounded.ArrowUpward,
                        accent = hisabColors.payable,
                        modifier = Modifier.weight(1f).testTag("qa_supplier_pay"),
                        onClick = onOpenSupplierPay
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        label = strings.shopRequest,
                        icon = Icons.Rounded.Storefront,
                        accent = hisabColors.pending,
                        modifier = Modifier.weight(1f).testTag("qa_shop_request"),
                        onClick = onOpenShopRequest
                    )
                    QuickActionTile(
                        label = strings.scanQr,
                        icon = Icons.Rounded.QrCodeScanner,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).testTag("qa_scan_qr"),
                        onClick = onOpenQrScan
                    )
                    QuickActionTile(
                        label = strings.myShopQr,
                        icon = Icons.Rounded.QrCode2,
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f).testTag("qa_my_qr"),
                        onClick = onOpenMyQr
                    )
                }
            }
        }

        // Recent Transactions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.recentTransactions,
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(onClick = onOpenDenaPaona) {
                    Text(strings.navDenaPaona)
                }
            }
        }

        if (recentLedger.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, hisabColors.cardBorder),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = strings.noTransactionsYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            items(recentLedger, key = { it.uuid }) { tx ->
                val partyName = tx.partyId?.let { partyMap[it]?.name }
                val typeEnum = LedgerTxType.safeParse(tx.txType)
                val typeLabel = when (typeEnum) {
                    LedgerTxType.CREDIT_SALE -> strings.txCreditSale
                    LedgerTxType.CASH_SALE -> strings.txCashSale
                    LedgerTxType.CASH_RECEIVED -> strings.txCashReceived
                    LedgerTxType.SUPPLIER_PAYMENT -> strings.txSupplierPayment
                    LedgerTxType.PURCHASE -> strings.txPurchase
                    LedgerTxType.OTHER_INCOME -> strings.txOtherIncome
                    LedgerTxType.OTHER_EXPENSE -> strings.txOtherExpense
                }
                val isPositive = typeEnum == LedgerTxType.CREDIT_SALE ||
                    typeEnum == LedgerTxType.CASH_SALE ||
                    typeEnum == LedgerTxType.CASH_RECEIVED ||
                    typeEnum == LedgerTxType.OTHER_INCOME

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, hisabColors.cardBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = tx.partyId != null) {
                            tx.partyId?.let(onOpenPartyLedger)
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = partyName ?: typeLabel,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$typeLabel • ${MoneyFormatter.formatDate(tx.txDateEpochMs, lang)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = MoneyFormatter.formatPaisa(tx.amountPaisa, lang),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isPositive) hisabColors.receivable else hisabColors.payable
                        )
                    }
                }
            }
        }
    }

    if (showAddBizDialog) {
        AddBusinessDialog(
            onDismiss = { showAddBizDialog = false },
            onConfirm = { name, phone, address ->
                showAddBizDialog = false
                onCreateBusiness(name, phone, address)
            }
        )
    }
}

@Composable
private fun BalanceHeroCard(
    title: String,
    subtitle: String,
    amountText: String,
    containerColor: Color,
    accentColor: Color,
    onContainerColor: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = onContainerColor
                )
            }
            Text(
                text = amountText,
                style = MaterialTheme.typography.headlineMedium,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = onContainerColor.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val hisabColors = LocalHisabColors.current
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, hisabColors.cardBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.height(92.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SyncStatusCard(
    syncBanner: SyncBannerState,
    conflictItem: com.example.data.local.SyncQueueEntity?,
    onSyncNow: () -> Unit,
    onRetry: () -> Unit,
    onResolveConflict: (com.example.data.local.SyncQueueEntity) -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current

    when {
        syncBanner.conflictCount > 0 && conflictItem != null -> {
            Surface(
                color = hisabColors.payableContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("sync_conflict_banner")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = hisabColors.payable)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(strings.syncConflict, style = MaterialTheme.typography.labelLarge, color = hisabColors.onPayableContainer)
                            syncBanner.lastError?.let {
                                Text(it, style = MaterialTheme.typography.labelMedium, color = hisabColors.onPayableContainer)
                            }
                        }
                    }
                    TextButton(onClick = { onResolveConflict(conflictItem) }) {
                        Text(strings.resolveConflict)
                    }
                }
            }
        }
        syncBanner.failedCount > 0 -> {
            Surface(
                color = hisabColors.payableContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("sync_failed_banner")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.SyncProblem, contentDescription = null, tint = hisabColors.payable)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${strings.syncFailed} (${syncBanner.failedCount})",
                            style = MaterialTheme.typography.labelLarge,
                            color = hisabColors.onPayableContainer
                        )
                    }
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable)
                    ) {
                        Text(strings.retrySync)
                    }
                }
            }
        }
        syncBanner.queuedCount > 0 || syncBanner.isSyncing -> {
            Surface(
                color = hisabColors.pendingContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("sync_pending_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = hisabColors.pending)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${strings.syncPending} (${syncBanner.queuedCount})",
                            style = MaterialTheme.typography.labelLarge,
                            color = hisabColors.onPendingContainer
                        )
                    }
                    TextButton(onClick = onSyncNow) {
                        Text(strings.syncNow)
                    }
                }
            }
        }
        else -> {
            Surface(
                color = hisabColors.receivableContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("sync_ok_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = hisabColors.receivable,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.syncSynced,
                            style = MaterialTheme.typography.labelMedium,
                            color = hisabColors.onReceivableContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddBusinessDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, phone: String?, address: String?) -> Unit
) {
    val strings = LocalStrings.current
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.addBusiness) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.nameLabel) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(strings.phoneLabel) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(strings.addressLabel) },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name, phone.ifBlank { null }, address.ifBlank { null }) },
                enabled = name.isNotBlank()
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
