package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.SmsLogEntity
import com.example.data.local.SyncStatus
import com.example.domain.HistoryAggregator
import com.example.domain.HistoryCategory
import com.example.domain.HistoryDateRange
import com.example.domain.HistorySummaryStats
import com.example.domain.HistoryTimelineItem
import com.example.ui.components.ScrollableDialogColumn
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.util.PdfStatementGenerator
import com.example.util.SmsIntentHelper
import com.example.util.SmsRetentionHelper
import com.example.util.SmsRole
import com.example.util.SmsTemplateType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HisabUiState,
    onOpenSettings: () -> Unit,
    onOpenPartyLedger: (String) -> Unit,
    onOpenSmsPreview: (partyId: String, templateType: String, amountPaisa: Long) -> Unit,
    onDeleteLedgerTx: ((txUuid: String) -> Unit)? = null
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var selectedCategory by rememberSaveable { mutableStateOf(HistoryCategory.ALL) }
    var selectedDateRange by rememberSaveable { mutableStateOf(HistoryDateRange.ALL) }
    var specificDateMs by rememberSaveable { mutableStateOf<Long?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var selectedSmsItem by remember { mutableStateOf<HistoryTimelineItem.SmsLogItem?>(null) }
    var deletingLedgerItem by remember { mutableStateOf<HistoryTimelineItem.LedgerTxItem?>(null) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }

    val activeBizId = state.activeBusiness?.id ?: ""
    val knownBusinessIds = remember(state.businesses) { state.businesses.map { it.id }.toSet() }
    val timelineResult = remember(
        state.currentUserId,
        activeBizId,
        knownBusinessIds,
        state.parties,
        state.ledgerTransactions,
        state.sharedTransactions,
        state.smsLogs,
        state.stockMovements,
        state.products,
        state.auditLogs,
        selectedCategory,
        selectedDateRange,
        specificDateMs,
        searchQuery,
        lang
    ) {
        HistoryAggregator.buildTimeline(
            currentUserId = state.currentUserId,
            activeBusinessId = activeBizId,
            parties = state.parties,
            ledgerTransactions = state.ledgerTransactions,
            sharedTransactions = state.sharedTransactions,
            smsLogs = state.smsLogs,
            stockMovements = state.stockMovements,
            products = state.products,
            auditLogs = state.auditLogs,
            category = selectedCategory,
            dateRange = selectedDateRange,
            specificDateMs = specificDateMs,
            searchQuery = searchQuery,
            lang = lang,
            knownBusinessIds = knownBusinessIds
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Header Row with Export & Settings Buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.historyTitle,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = state.activeBusiness?.name ?: strings.appName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(
                        onClick = { showExportMenu = true },
                        enabled = timelineResult.dayGroups.isNotEmpty(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("history_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = strings.exportHistoryTitle,
                            tint = if (timelineResult.dayGroups.isNotEmpty()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = showExportMenu,
                        onDismissRequest = { showExportMenu = false }
                    ) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                            text = { Text(strings.exportHistoryPdf) },
                            onClick = {
                                showExportMenu = false
                                PdfStatementGenerator.generateAndShareHistoryPdf(
                                    context = context,
                                    lang = lang,
                                    businessName = state.activeBusiness?.name ?: strings.appName,
                                    businessPhone = state.activeBusiness?.phone,
                                    timeline = timelineResult
                                )
                            },
                            modifier = Modifier.testTag("menu_export_history_pdf")
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            text = { Text(strings.exportHistoryText) },
                            onClick = {
                                showExportMenu = false
                                val reportText = HistoryAggregator.buildPlainTextReport(
                                    lang = lang,
                                    businessName = state.activeBusiness?.name ?: strings.appName,
                                    businessPhone = state.activeBusiness?.phone,
                                    timeline = timelineResult
                                )
                                SmsIntentHelper.shareSmsText(context, strings.exportHistoryTitle, reportText)
                            },
                            modifier = Modifier.testTag("menu_export_history_text")
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("history_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = strings.navSettings,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("history_timeline_list"),
            contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Daily Summary Strip
            item {
                HistorySummaryCard(
                    summary = timelineResult.summary,
                    lang = lang
                )
            }

            // Search Input
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.historySearchHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = strings.cancel)
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("history_search_input")
                )
            }

            // Date Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedDateRange == HistoryDateRange.ALL,
                        onClick = { selectedDateRange = HistoryDateRange.ALL },
                        label = { Text(strings.historyAllDates) },
                        modifier = Modifier.testTag("chip_date_all")
                    )
                    FilterChip(
                        selected = selectedDateRange == HistoryDateRange.TODAY,
                        onClick = { selectedDateRange = HistoryDateRange.TODAY },
                        label = { Text(strings.historyToday) },
                        modifier = Modifier.testTag("chip_date_today")
                    )
                    FilterChip(
                        selected = selectedDateRange == HistoryDateRange.LAST_7_DAYS,
                        onClick = { selectedDateRange = HistoryDateRange.LAST_7_DAYS },
                        label = { Text(strings.historyLast7Days) },
                        modifier = Modifier.testTag("chip_date_7d")
                    )
                    val pickLabel = if (selectedDateRange == HistoryDateRange.SPECIFIC_DATE && specificDateMs != null) {
                        MoneyFormatter.formatDate(specificDateMs!!, lang)
                    } else {
                        strings.historyPickDate
                    }
                    FilterChip(
                        selected = selectedDateRange == HistoryDateRange.SPECIFIC_DATE,
                        onClick = { showDatePicker = true },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(pickLabel) },
                        modifier = Modifier.testTag("chip_date_pick")
                    )
                }
            }

            // Category Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val cats = listOf(
                        HistoryCategory.ALL to strings.historyAll,
                        HistoryCategory.TRANSACTIONS to strings.historyTransactions,
                        HistoryCategory.SMS to strings.historySms,
                        HistoryCategory.STOCK to strings.historyStock,
                        HistoryCategory.AUDIT to strings.historyAudit
                    )
                    cats.forEach { (cat, label) ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(label) },
                            modifier = Modifier.testTag("chip_cat_${cat.name.lowercase()}")
                        )
                    }
                }
            }

            if (selectedCategory == HistoryCategory.SMS || selectedCategory == HistoryCategory.ALL) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = strings.smsRetentionAutoNote,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (actionFeedback != null) {
                item {
                    Surface(
                        color = hisabColors.receivableContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = actionFeedback!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = hisabColors.onReceivableContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { actionFeedback = null }) {
                                Text(strings.confirm)
                            }
                        }
                    }
                }
            }

            if (timelineResult.dayGroups.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("history_empty_state")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = strings.historyEmpty,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                timelineResult.dayGroups.forEach { dayGroup ->
                    item(key = "day_header_${dayGroup.dayStartMs}") {
                        DayGroupHeader(
                            dayStartMs = dayGroup.dayStartMs,
                            itemCount = dayGroup.items.size,
                            lang = lang
                        )
                    }
                    items(
                        items = dayGroup.items,
                        key = { it.id }
                    ) { item ->
                        when (item) {
                            is HistoryTimelineItem.SmsLogItem -> {
                                VerbatimSmsCard(
                                    item = item,
                                    lang = lang,
                                    onClick = { selectedSmsItem = item }
                                )
                            }
                            is HistoryTimelineItem.LedgerTxItem -> {
                                TimelineTransactionCard(
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    amountText = MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang),
                                    isPositive = item.isInflow,
                                    timeText = formatTimeOnly(item.timestampMs, lang),
                                    syncStatus = item.syncStatus,
                                    enabled = item.partyId != null,
                                    onClick = { item.partyId?.let(onOpenPartyLedger) },
                                    onDelete = onDeleteLedgerTx?.let { { deletingLedgerItem = item } }
                                )
                            }
                            is HistoryTimelineItem.SharedTxItem -> {
                                TimelineTransactionCard(
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    amountText = MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang),
                                    isPositive = item.isInflow,
                                    timeText = formatTimeOnly(item.timestampMs, lang),
                                    syncStatus = item.syncStatus,
                                    enabled = item.partyId != null,
                                    onClick = { item.partyId?.let(onOpenPartyLedger) },
                                    onDelete = null
                                )
                            }
                            is HistoryTimelineItem.StockMovementItem -> {
                                TimelineStockCard(item = item, lang = lang)
                            }
                            is HistoryTimelineItem.AuditLogItem -> {
                                TimelineAuditCard(item = item, lang = lang)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = specificDateMs ?: System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                Button(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { chosen ->
                            specificDateMs = chosen
                            selectedDateRange = HistoryDateRange.SPECIFIC_DATE
                        }
                        showDatePicker = false
                    }
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDatePicker = false }) { Text(strings.cancel) }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    selectedSmsItem?.let { smsItem ->
        SmsDetailDialog(
            sms = smsItem.entity,
            partyId = smsItem.partyId,
            lang = lang,
            onDismiss = { selectedSmsItem = null },
            onCopyExact = {
                if (SmsIntentHelper.copyToClipboard(context, smsItem.entity.partyName, smsItem.entity.messageBody)) {
                    actionFeedback = strings.smsCopiedNotice
                }
                selectedSmsItem = null
            },
            onShareText = {
                SmsIntentHelper.shareSmsText(context, smsItem.entity.partyName, smsItem.entity.messageBody)
                selectedSmsItem = null
            },
            onResendSms = {
                val targetPartyId = smsItem.partyId
                selectedSmsItem = null
                if (!targetPartyId.isNullOrBlank()) {
                    onOpenSmsPreview(
                        targetPartyId,
                        smsItem.entity.templateType,
                        smsItem.entity.relatedAmountPaisa
                    )
                } else {
                    SmsIntentHelper.openSmsComposer(context, smsItem.entity.phoneNumber, smsItem.entity.messageBody)
                }
            }
        )
    }

    deletingLedgerItem?.let { item ->
        AlertDialog(
            onDismissRequest = { deletingLedgerItem = null },
            title = { Text(strings.delete) },
            text = {
                Text(
                    if (lang == AppLanguage.BN)
                        "\"${item.title}\" লেনদেনটি (${MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang)}) স্থায়ীভাবে মুছে ফেলতে চান?"
                    else
                        "Delete \"${item.title}\" (${MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang)})?"
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable),
                    onClick = {
                        val uuid = item.entity.uuid
                        deletingLedgerItem = null
                        onDeleteLedgerTx?.invoke(uuid)
                    },
                    modifier = Modifier.testTag("btn_confirm_delete_history_tx")
                ) { Text(strings.delete) }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingLedgerItem = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun HistorySummaryCard(
    summary: HistorySummaryStats,
    lang: AppLanguage
) {
    val hisabColors = LocalHisabColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, hisabColors.cardBorder),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SummaryStatColumn(
                    label = if (lang == AppLanguage.BN) "মোট এন্ট্রি" else "Total Entries",
                    value = formatCount(summary.totalEvents, lang),
                    color = MaterialTheme.colorScheme.primary
                )
                SummaryStatColumn(
                    label = if (lang == AppLanguage.BN) "পাঠানো SMS" else "SMS Logs",
                    value = formatCount(summary.smsCount, lang),
                    color = MaterialTheme.colorScheme.tertiary
                )
                SummaryStatColumn(
                    label = if (lang == AppLanguage.BN) "আয় / বিক্রি" else "Inflow / Sales",
                    value = MoneyFormatter.formatPaisa(summary.totalInflowPaisa, lang),
                    color = hisabColors.receivable
                )
                SummaryStatColumn(
                    label = if (lang == AppLanguage.BN) "ক্রয় / খরচ" else "Outflow",
                    value = MoneyFormatter.formatPaisa(summary.totalOutflowPaisa, lang),
                    color = hisabColors.payable
                )
            }
        }
    }
}

@Composable
private fun SummaryStatColumn(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color
        )
    }
}

@Composable
private fun DayGroupHeader(
    dayStartMs: Long,
    itemCount: Int,
    lang: AppLanguage
) {
    val hisabColors = LocalHisabColors.current
    val todayStart = remember { HistoryAggregator.dayStartEpochMs(System.currentTimeMillis()) }
    val yesterdayStart = todayStart - 24L * 60L * 60L * 1000L
    val dateLabel = MoneyFormatter.formatDate(dayStartMs, lang)
    val prefix = when (dayStartMs) {
        todayStart -> if (lang == AppLanguage.BN) "আজ • " else "Today • "
        yesterdayStart -> if (lang == AppLanguage.BN) "গতকাল • " else "Yesterday • "
        else -> ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$prefix$dateLabel",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Surface(
            color = hisabColors.receivableContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                text = formatCount(itemCount, lang),
                style = MaterialTheme.typography.labelMedium,
                color = hisabColors.onReceivableContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun VerbatimSmsCard(
    item: HistoryTimelineItem.SmsLogItem,
    lang: AppLanguage,
    onClick: () -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val sms = item.entity
    val isSynced = SyncStatus.safeParse(sms.syncStatus) == SyncStatus.SYNCED
    val senderRole = SmsRole.safeParse(sms.senderRole)
    val nowMs = remember { System.currentTimeMillis() }
    val expiryMs = remember(sms.sentAtEpochMs, sms.expiresAtEpochMs) {
        SmsRetentionHelper.resolveExpiryEpochMs(sms.sentAtEpochMs, sms.expiresAtEpochMs)
    }
    val daysLeft = remember(sms.sentAtEpochMs, sms.expiresAtEpochMs, nowMs) {
        SmsRetentionHelper.daysRemaining(sms.sentAtEpochMs, sms.expiresAtEpochMs, nowMs)
    }
    val isExpiringSoon = daysLeft <= SmsRetentionHelper.WARNING_DAYS_THRESHOLD

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("history_sms_card_${sms.id}")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sms,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = sms.partyName.ifBlank { sms.phoneNumber },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${sms.phoneNumber} • ${formatTimeOnly(sms.sentAtEpochMs, lang)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = templateLabel(sms.templateType, lang),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Icon(
                        imageVector = if (isSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                        contentDescription = null,
                        tint = if (isSynced) hisabColors.receivable else hisabColors.pending,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Role + Per-record 3-month retention countdown pill
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = if (senderRole == SmsRole.CUSTOMER_TO_MERCHANT) {
                        hisabColors.pendingContainer
                    } else {
                        hisabColors.receivableContainer
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (senderRole == SmsRole.CUSTOMER_TO_MERCHANT) strings.roleCustomer else strings.roleMerchant,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (senderRole == SmsRole.CUSTOMER_TO_MERCHANT) {
                            hisabColors.onPendingContainer
                        } else {
                            hisabColors.onReceivableContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Surface(
                    color = if (isExpiringSoon) hisabColors.pendingContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("sms_retention_badge_${sms.id}")
                ) {
                    Text(
                        text = if (lang == AppLanguage.BN) {
                            "বাকি ${formatCount(daysLeft, lang)} দিন • ${MoneyFormatter.formatDate(expiryMs, lang)}"
                        } else {
                            "$daysLeft days left • ${MoneyFormatter.formatDate(expiryMs, lang)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isExpiringSoon) hisabColors.onPendingContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Verbatim message box showing exact sent text
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = sms.messageBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun TimelineTransactionCard(
    title: String,
    subtitle: String,
    amountText: String,
    isPositive: Boolean,
    timeText: String,
    syncStatus: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val isSynced = SyncStatus.safeParse(syncStatus) == SyncStatus.SYNCED
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, hisabColors.cardBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ReceiptLong,
                    contentDescription = null,
                    tint = if (isPositive) hisabColors.receivable else hisabColors.payable,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(timeText, subtitle.takeIf { it.isNotBlank() }).joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = amountText,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isPositive) hisabColors.receivable else hisabColors.payable
                    )
                    Icon(
                        imageVector = if (isSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                        contentDescription = null,
                        tint = if (isSynced) hisabColors.receivable else hisabColors.pending,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = strings.delete,
                            tint = hisabColors.payable
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineStockCard(
    item: HistoryTimelineItem.StockMovementItem,
    lang: AppLanguage
) {
    val hisabColors = LocalHisabColors.current
    val qtyLabel = "${if (item.isStockIn) "+" else "-"}${formatCount(item.entity.qtyDelta.toInt(), lang)} ${item.unit}"
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, hisabColors.cardBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        formatTimeOnly(item.timestampMs, lang),
                        item.subtitle.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = qtyLabel,
                style = MaterialTheme.typography.titleMedium,
                color = if (item.isStockIn) hisabColors.receivable else hisabColors.payable
            )
        }
    }
}

@Composable
private fun TimelineAuditCard(
    item: HistoryTimelineItem.AuditLogItem,
    lang: AppLanguage
) {
    val hisabColors = LocalHisabColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = hisabColors.pendingContainer.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, hisabColors.cardBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = null,
                tint = hisabColors.pending,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${item.title} • ${formatTimeOnly(item.timestampMs, lang)}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SmsDetailDialog(
    sms: SmsLogEntity,
    partyId: String?,
    lang: AppLanguage,
    onDismiss: () -> Unit,
    onCopyExact: () -> Unit,
    onShareText: () -> Unit,
    onResendSms: () -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val isSynced = SyncStatus.safeParse(sms.syncStatus) == SyncStatus.SYNCED
    val expiryMs = remember(sms.sentAtEpochMs, sms.expiresAtEpochMs) {
        SmsRetentionHelper.resolveExpiryEpochMs(sms.sentAtEpochMs, sms.expiresAtEpochMs)
    }
    val daysLeft = remember(sms.sentAtEpochMs, sms.expiresAtEpochMs) {
        SmsRetentionHelper.daysRemaining(sms.sentAtEpochMs, sms.expiresAtEpochMs, System.currentTimeMillis())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(sms.partyName.ifBlank { sms.phoneNumber }) },
        text = {
            ScrollableDialogColumn {
                Text(
                    text = "${strings.phoneLabel}: ${sms.phoneNumber}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "${MoneyFormatter.formatDateTime(sms.sentAtEpochMs, lang)} • ${templateLabel(sms.templateType, lang)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (lang == AppLanguage.BN) {
                        "স্বয়ংক্রিয়ভাবে মুছে যাবে: ${MoneyFormatter.formatDate(expiryMs, lang)} (বাকি ${formatCount(daysLeft, lang)} দিন)"
                    } else {
                        "Auto-deletes on: ${MoneyFormatter.formatDate(expiryMs, lang)} ($daysLeft days left)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = strings.smsRetentionAutoNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isSynced) strings.syncSynced else strings.syncPending,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSynced) hisabColors.receivable else hisabColors.pending,
                    fontWeight = FontWeight.Medium
                )
                HorizontalDivider()
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = sms.messageBody,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCopyExact,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dialog_sms_copy_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.copyExactText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onShareText,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dialog_sms_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.shareTextBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!partyId.isNullOrBlank() || sms.phoneNumber.isNotBlank()) {
                    Button(
                        onClick = onResendSms,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dialog_sms_resend_button")
                    ) {
                        Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.resendSmsBtn)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

private fun templateLabel(raw: String, lang: AppLanguage): String = when (raw) {
    SmsTemplateType.DUE_REMINDER.name -> if (lang == AppLanguage.BN) "বকেয়া তাগাদা" else "Due Reminder"
    SmsTemplateType.PAYMENT_RECEIPT.name -> if (lang == AppLanguage.BN) "জমা রসিদ" else "Receipt"
    SmsTemplateType.FULL_STATEMENT.name -> if (lang == AppLanguage.BN) "সম্পূর্ণ হিসাব" else "Statement"
    SmsTemplateType.CUSTOMER_NOTICE.name -> if (lang == AppLanguage.BN) "দোকানদারকে বার্তা" else "Notice"
    else -> raw
}

private fun formatTimeOnly(epochMs: Long, lang: AppLanguage): String {
    val locale = if (lang == AppLanguage.BN) Locale("bn", "BD") else Locale.ENGLISH
    val raw = SimpleDateFormat("hh:mm a", locale).format(Date(epochMs))
    return if (lang == AppLanguage.BN) MoneyFormatter.toBanglaDigits(raw) else raw
}

private fun formatCount(count: Int, lang: AppLanguage): String {
    val str = count.toString()
    return if (lang == AppLanguage.BN) MoneyFormatter.toBanglaDigits(str) else str
}
