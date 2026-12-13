package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.core.security.AppRoleMode
import com.example.data.local.LedgerTxType
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.ProductEntity
import com.example.data.local.SharedTxDirection
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionFormScreen(
    state: HisabUiState,
    initialPartyId: String?,
    initialType: String,
    initialSharedMode: Boolean,
    newlyCreatedPartyId: String? = null,
    onConsumeCreatedPartyId: () -> Unit = {},
    onBack: () -> Unit,
    onOpenLinkShop: () -> Unit,
    onOpenAddParty: (PartyType) -> Unit,
    onSaveLedgerTx: (
        partyId: String?,
        txType: LedgerTxType,
        amountPaisa: Long,
        paidPaisa: Long,
        txDateEpochMs: Long,
        note: String?,
        productSummary: String?,
        linkedProductId: String?,
        stockQtyDelta: Long,
        openSmsAfterSave: Boolean
    ) -> Unit,
    onSaveSharedRequest: (
        party: PartyEntity,
        direction: SharedTxDirection,
        amountPaisa: Long,
        paidPaisa: Long,
        itemDescription: String?,
        note: String?,
        txDateEpochMs: Long,
        openSmsAfterSave: Boolean
    ) -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onBack)

    val activeBizId = state.activeBusiness?.id ?: ""
    val initialParty = remember(initialPartyId, state.parties) {
        state.parties.firstOrNull { it.id == initialPartyId }
    }

    var isSharedMode by remember(initialSharedMode, initialParty) {
        mutableStateOf(
            initialSharedMode ||
                (initialParty != null && PartyType.safeParse(initialParty.partyType) == PartyType.LINKED_SHOP)
        )
    }

    var selectedLedgerType by remember(initialType) {
        mutableStateOf(LedgerTxType.safeParse(initialType))
    }
    var selectedSharedDirection by remember {
        mutableStateOf(SharedTxDirection.CREDIT_PURCHASE)
    }
    var selectedParty by remember(initialPartyId, state.parties) {
        mutableStateOf(initialParty)
    }
    var selectedProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var stockQtyInput by remember { mutableStateOf("1") }

    var amountInput by remember { mutableStateOf("") }
    var paidInput by remember { mutableStateOf("") }
    var itemDescInput by remember { mutableStateOf("") }
    var noteInput by remember { mutableStateOf("") }
    var txDateMs by remember { mutableStateOf(System.currentTimeMillis()) }

    var showPartyDropdown by remember { mutableStateOf(false) }
    var showProductDropdown by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(newlyCreatedPartyId, state.parties) {
        if (!newlyCreatedPartyId.isNullOrBlank()) {
            val match = state.parties.firstOrNull { it.id == newlyCreatedPartyId }
            if (match != null) {
                selectedParty = match
                val pType = PartyType.safeParse(match.partyType)
                if (pType == PartyType.LINKED_SHOP) {
                    isSharedMode = true
                } else {
                    isSharedMode = false
                    if ((pType == PartyType.SUPPLIER || pType == PartyType.SHOPKEEPER) &&
                        selectedLedgerType != LedgerTxType.PURCHASE &&
                        selectedLedgerType != LedgerTxType.SUPPLIER_PAYMENT
                    ) {
                        selectedLedgerType = LedgerTxType.PURCHASE
                    } else if (pType == PartyType.CUSTOMER &&
                        (selectedLedgerType == LedgerTxType.PURCHASE || selectedLedgerType == LedgerTxType.SUPPLIER_PAYMENT)
                    ) {
                        selectedLedgerType = LedgerTxType.CREDIT_SALE
                    }
                }
                validationError = null
                onConsumeCreatedPartyId()
            }
        }
    }

    val isSupplierPreferredType = !isSharedMode &&
        (selectedLedgerType == LedgerTxType.PURCHASE || selectedLedgerType == LedgerTxType.SUPPLIER_PAYMENT)
    val isCustomerRoleContext = state.preferences.preferredRoleMode == AppRoleMode.CUSTOMER ||
        selectedParty?.let { PartyType.safeParse(it.partyType) == PartyType.SHOPKEEPER } == true

    val availableParties = remember(state.parties, activeBizId, isSharedMode, isSupplierPreferredType, isCustomerRoleContext) {
        if (isSharedMode) {
            state.parties.filter {
                PartyType.safeParse(it.partyType) == PartyType.LINKED_SHOP ||
                    (it.businessId == activeBizId && !it.counterpartyUid.isNullOrBlank())
            }
        } else {
            val preferredType = when {
                isSupplierPreferredType && isCustomerRoleContext -> PartyType.SHOPKEEPER
                isSupplierPreferredType -> PartyType.SUPPLIER
                else -> PartyType.CUSTOMER
            }
            state.parties
                .filter {
                    it.businessId == activeBizId && PartyType.safeParse(it.partyType) != PartyType.LINKED_SHOP
                }
                .sortedWith(
                    compareBy<PartyEntity> { PartyType.safeParse(it.partyType) != preferredType }
                        .thenByDescending { it.updatedAtMs }
                )
        }
    }

    val businessProducts = remember(state.products, activeBizId) {
        state.products.filter { it.businessId == activeBizId }
    }

    val parsedAmountPaisa = MoneyFormatter.parseTakaToPaisa(amountInput) ?: 0L
    val parsedPaidPaisa = if (
        !isSharedMode && (
            selectedLedgerType == LedgerTxType.CASH_SALE ||
                selectedLedgerType == LedgerTxType.CASH_RECEIVED ||
                selectedLedgerType == LedgerTxType.SUPPLIER_PAYMENT ||
                selectedLedgerType == LedgerTxType.OTHER_INCOME ||
                selectedLedgerType == LedgerTxType.OTHER_EXPENSE
            )
    ) {
        parsedAmountPaisa
    } else if (isSharedMode && selectedSharedDirection == SharedTxDirection.PAYMENT_MADE) {
        parsedAmountPaisa
    } else {
        MoneyFormatter.parseTakaToPaisa(paidInput) ?: 0L
    }
    val duePaisa = max(0L, parsedAmountPaisa - parsedPaidPaisa)

    val supportsPartialPayment = if (isSharedMode) {
        selectedSharedDirection == SharedTxDirection.CREDIT_PURCHASE
    } else {
        selectedLedgerType == LedgerTxType.CREDIT_SALE || selectedLedgerType == LedgerTxType.PURCHASE
    }

    val supportsStockSelection = !isSharedMode && (
        selectedLedgerType == LedgerTxType.CREDIT_SALE ||
            selectedLedgerType == LedgerTxType.CASH_SALE ||
            selectedLedgerType == LedgerTxType.PURCHASE
        )

    val canToggleSharedForParty = selectedParty?.counterpartyUid?.isNotBlank() == true

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Text(
                        if (isSharedMode) strings.shopRequest else strings.transactionFormTitle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tx_form_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Mode Switch: Merchant Ledger vs Customer/Two-Party Shared Request
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, hisabColors.cardBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (lang == AppLanguage.BN) "দুই পক্ষের অনুমোদনভিত্তিক এন্ট্রি" else "Two-Party Verified Entry",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (lang == AppLanguage.BN)
                                "যুক্ত দোকান বা ক্রেতার অনুমোদনের পর উভয় দিকেই যুক্ত হবে"
                            else
                                "Sent for counterparty approval before updating confirmed balance",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isSharedMode,
                        onCheckedChange = { next ->
                            isSharedMode = next
                            if (!canToggleSharedForParty) {
                                selectedParty = null
                            }
                            validationError = null
                        },
                        modifier = Modifier.testTag("switch_shared_mode")
                    )
                }
            }

            // Transaction Type Chips
            if (isSharedMode) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedSharedDirection == SharedTxDirection.CREDIT_PURCHASE,
                        onClick = { selectedSharedDirection = SharedTxDirection.CREDIT_PURCHASE },
                        label = { Text(strings.customerCreditReq) },
                        modifier = Modifier.testTag("chip_shared_credit")
                    )
                    FilterChip(
                        selected = selectedSharedDirection == SharedTxDirection.PAYMENT_MADE,
                        onClick = { selectedSharedDirection = SharedTxDirection.PAYMENT_MADE },
                        label = { Text(strings.customerPayReq) },
                        modifier = Modifier.testTag("chip_shared_payment")
                    )
                }
            } else {
                val purchaseLabel = if (isCustomerRoleContext) {
                    if (lang == AppLanguage.BN) "দোকান থেকে বাকি" else "Credit from Shop"
                } else strings.txPurchase
                val payLabel = if (isCustomerRoleContext) {
                    if (lang == AppLanguage.BN) "দোকানদারকে পরিশোধ" else "Pay Shopkeeper"
                } else strings.txSupplierPayment

                val txTypes = listOf(
                    LedgerTxType.CREDIT_SALE to strings.txCreditSale,
                    LedgerTxType.CASH_SALE to strings.txCashSale,
                    LedgerTxType.CASH_RECEIVED to strings.txCashReceived,
                    LedgerTxType.SUPPLIER_PAYMENT to payLabel,
                    LedgerTxType.PURCHASE to purchaseLabel,
                    LedgerTxType.OTHER_INCOME to strings.txOtherIncome,
                    LedgerTxType.OTHER_EXPENSE to strings.txOtherExpense
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    txTypes.forEach { (type, label) ->
                        FilterChip(
                            selected = selectedLedgerType == type,
                            onClick = { selectedLedgerType = type },
                            label = { Text(label) },
                            modifier = Modifier.testTag("chip_tx_${type.name.lowercase()}")
                        )
                    }
                }

                val isCashOnlyReportType = selectedLedgerType == LedgerTxType.CASH_SALE ||
                    selectedLedgerType == LedgerTxType.OTHER_INCOME ||
                    selectedLedgerType == LedgerTxType.OTHER_EXPENSE
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isCashOnlyReportType) {
                            if (lang == AppLanguage.BN)
                                "নগদ বিক্রি ও অন্যান্য আয়-ব্যয় হোম ও রিপোর্টে যুক্ত হয়। দেনা-পাওনায় নিতে চাইলে 'বাকিতে বিক্রি', 'টাকা গ্রহণ', 'পণ্য কেনা' বা 'সাপ্লায়ারকে দেওয়া' বেছে নিন।"
                            else
                                "Cash sales & general income/expenses update Home & Reports. Choose Credit Sale, Cash Received, Purchase, or Supplier Payment to update Dena-Paona."
                        } else {
                            if (lang == AppLanguage.BN)
                                "এই এন্ট্রিটি সরাসরি দেনা-পাওনা, পার্টির খাতা এবং হোম-রিপোর্টে যুক্ত হবে।"
                            else
                                "This entry updates Dena-Paona, the party ledger, and Home & Reports."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Party Selector
            val targetNewPartyType = when {
                isSupplierPreferredType && isCustomerRoleContext -> PartyType.SHOPKEEPER
                isSupplierPreferredType -> PartyType.SUPPLIER
                else -> PartyType.CUSTOMER
            }
            val partyRoleLabel: (PartyEntity) -> String = { p ->
                when (PartyType.safeParse(p.partyType)) {
                    PartyType.CUSTOMER -> if (lang == AppLanguage.BN) "কাস্টমার" else "Customer"
                    PartyType.SUPPLIER -> if (lang == AppLanguage.BN) "সাপ্লায়ার" else "Supplier"
                    PartyType.LINKED_SHOP -> if (lang == AppLanguage.BN) "যুক্ত দোকান" else "Linked Shop"
                    PartyType.SHOPKEEPER -> if (lang == AppLanguage.BN) "দোকানদার" else "Shopkeeper"
                }
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { showPartyDropdown = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("btn_select_party")
                ) {
                    Icon(
                        imageVector = if (isSharedMode) Icons.Rounded.Storefront else Icons.Rounded.Person,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = selectedParty?.let {
                            val phoneSuffix = if (!it.phone.isNullOrBlank()) " (${it.phone})" else ""
                            "${it.name}$phoneSuffix • [${partyRoleLabel(it)}]"
                        } ?: if (isSharedMode) {
                            if (lang == AppLanguage.BN) "যুক্ত দোকান বা ক্রেতা বাছুন" else "Select Linked Shop / Partner"
                        } else if (isSupplierPreferredType && isCustomerRoleContext) {
                            if (lang == AppLanguage.BN) "দোকানদার / সাপ্লায়ার বাছুন" else "Select Shopkeeper / Supplier"
                        } else if (isSupplierPreferredType) {
                            if (lang == AppLanguage.BN) "সাপ্লায়ার বাছুন" else "Select Supplier"
                        } else {
                            if (lang == AppLanguage.BN) "কাস্টমার / সাপ্লায়ার বাছুন" else "Select Customer / Supplier"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.ExpandMore, contentDescription = null)
                }

                DropdownMenu(
                    expanded = showPartyDropdown,
                    onDismissRequest = { showPartyDropdown = false }
                ) {
                    if (!isSharedMode) {
                        DropdownMenuItem(
                            text = { Text(if (lang == AppLanguage.BN) "পার্টি ছাড়া (নগদ/অন্যান্য)" else "No Party (Cash/General)") },
                            onClick = {
                                selectedParty = null
                                showPartyDropdown = false
                            }
                        )
                    }
                    availableParties.forEach { p ->
                        DropdownMenuItem(
                            text = {
                                Text("${p.name}${p.phone?.let { " • $it" } ?: ""} [${partyRoleLabel(p)}]")
                            },
                            onClick = {
                                selectedParty = p
                                showPartyDropdown = false
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.PersonAdd, contentDescription = null) },
                        text = {
                            Text(if (isSharedMode) strings.linkShopByPhoneOrQr else strings.addCustomerSupplier)
                        },
                        onClick = {
                            showPartyDropdown = false
                            if (isSharedMode) onOpenLinkShop() else onOpenAddParty(targetNewPartyType)
                        }
                    )
                }
            }

            Surface(
                color = if (availableParties.isEmpty()) hisabColors.pendingContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (availableParties.isEmpty()) {
                            if (isSharedMode) {
                                if (lang == AppLanguage.BN) "এখনো কোনো দোকান যুক্ত করা হয়নি।" else "No linked shops yet."
                            } else {
                                if (lang == AppLanguage.BN) "দ্রুত কাস্টমার বা সাপ্লায়ার যোগ করুন।" else "Add a customer or supplier first."
                            }
                        } else {
                            if (isSharedMode) {
                                if (lang == AppLanguage.BN) "নতুন দোকান যুক্ত করতে চান?" else "Need to link another shop?"
                            } else {
                                if (lang == AppLanguage.BN) "তালিকায় না থাকলে নতুন নাম যোগ করুন:" else "Not listed? Add a new contact:"
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (availableParties.isEmpty()) hisabColors.onPendingContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (isSharedMode) onOpenLinkShop()
                            else onOpenAddParty(targetNewPartyType)
                        },
                        modifier = Modifier.testTag("btn_quick_add_party_from_tx")
                    ) {
                        Text(if (isSharedMode) strings.linkShopByPhoneOrQr else strings.addCustomerSupplier)
                    }
                }
            }

            // Optional Product Picker for Stock Link
            if (supportsStockSelection && businessProducts.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1.7f)) {
                        OutlinedButton(
                            onClick = { showProductDropdown = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("btn_pick_product")
                        ) {
                            Icon(Icons.Rounded.Inventory2, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = selectedProduct?.name ?: strings.selectProductOptional,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        DropdownMenu(
                            expanded = showProductDropdown,
                            onDismissRequest = { showProductDropdown = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (lang == AppLanguage.BN) "কোনো পণ্য নয়" else "None") },
                                onClick = {
                                    selectedProduct = null
                                    showProductDropdown = false
                                }
                            )
                            businessProducts.forEach { prod ->
                                val unitPrice = if (selectedLedgerType == LedgerTxType.PURCHASE) prod.buyPricePaisa else prod.sellPricePaisa
                                DropdownMenuItem(
                                    text = {
                                        Text("${prod.name} (${prod.stockQty} ${prod.unit}) • ${MoneyFormatter.formatPaisa(unitPrice, lang)}")
                                    },
                                    onClick = {
                                        selectedProduct = prod
                                        showProductDropdown = false
                                        val qty = stockQtyInput.toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                                        val suggested = unitPrice * qty
                                        amountInput = MoneyFormatter.formatPaisaEditable(suggested)
                                        if (itemDescInput.isBlank()) {
                                            itemDescInput = "${prod.name} x$qty"
                                        }
                                    }
                                )
                            }
                        }
                    }

                    if (selectedProduct != null) {
                        OutlinedTextField(
                            value = stockQtyInput,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(6)
                                stockQtyInput = digits
                                val qty = digits.toLongOrNull() ?: 0L
                                val prod = selectedProduct
                                if (prod != null && qty > 0L) {
                                    val unitPrice = if (selectedLedgerType == LedgerTxType.PURCHASE) prod.buyPricePaisa else prod.sellPricePaisa
                                    amountInput = MoneyFormatter.formatPaisaEditable(unitPrice * qty)
                                    itemDescInput = "${prod.name} x$qty"
                                }
                            },
                            label = { Text(strings.qtyLabel) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(0.9f)
                                .bringIntoViewOnFocus()
                                .testTag("tx_stock_qty_input")
                        )
                    }
                }
            }

            // Amount Fields
            OutlinedTextField(
                value = amountInput,
                onValueChange = {
                    amountInput = it
                    validationError = null
                },
                label = {
                    Text(
                        if (!supportsPartialPayment && (
                                (!isSharedMode && (selectedLedgerType == LedgerTxType.CASH_RECEIVED || selectedLedgerType == LedgerTxType.SUPPLIER_PAYMENT)) ||
                                    (isSharedMode && selectedSharedDirection == SharedTxDirection.PAYMENT_MADE)
                                )
                        ) strings.paidAmountLabel else strings.totalAmountLabel
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                ),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus()
                    .testTag("tx_amount_input")
            )

            if (supportsPartialPayment) {
                OutlinedTextField(
                    value = paidInput,
                    onValueChange = {
                        paidInput = it
                        validationError = null
                    },
                    label = { Text(strings.paidAmountLabel) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("tx_paid_input")
                )

                Surface(
                    color = hisabColors.payableContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.dueAmountLabel, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = MoneyFormatter.formatPaisa(duePaisa, lang),
                            style = MaterialTheme.typography.titleLarge,
                            color = hisabColors.payable
                        )
                    }
                }
            }

            // Date Picker Button
            OutlinedButton(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("btn_pick_tx_date")
            ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(MoneyFormatter.formatDate(txDateMs, lang))
            }

            OutlinedTextField(
                value = itemDescInput,
                onValueChange = { itemDescInput = it },
                label = { Text(strings.itemDescLabel) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                ),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus()
                    .testTag("tx_item_desc_input")
            )

            OutlinedTextField(
                value = noteInput,
                onValueChange = { noteInput = it },
                label = { Text(strings.noteLabel) },
                minLines = 2,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() }
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus(extraBottomDp = 96.dp)
                    .testTag("tx_note_input")
            )

            if (validationError != null) {
                Text(
                    text = validationError!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            fun submitForm(openSmsAfterSave: Boolean) {
                val totalPaisa = MoneyFormatter.parseTakaToPaisa(amountInput)
                if (totalPaisa == null || totalPaisa <= 0L) {
                    validationError = if (lang == AppLanguage.BN) "সঠিক টাকার পরিমাণ লিখুন" else "Enter a valid positive amount"
                    return
                }
                if (isSharedMode) {
                    val party = selectedParty
                    if (party == null || party.counterpartyUid.isNullOrBlank()) {
                        validationError = if (lang == AppLanguage.BN)
                            "অনুগ্রহ করে একটি যুক্ত দোকান বা দুই পক্ষের কন্টাক্ট বাছুন"
                        else
                            "Please select a linked shop or counterparty contact"
                        return
                    }
                    val paidPaisa = if (selectedSharedDirection == SharedTxDirection.PAYMENT_MADE) totalPaisa else parsedPaidPaisa
                    if (paidPaisa > totalPaisa) {
                        validationError = if (lang == AppLanguage.BN) "জমা টাকা মোট টাকার চেয়ে বেশি হতে পারবে না" else "Paid amount cannot exceed total"
                        return
                    }
                    onSaveSharedRequest(
                        party,
                        selectedSharedDirection,
                        totalPaisa,
                        paidPaisa,
                        itemDescInput.ifBlank { null },
                        noteInput.ifBlank { null },
                        txDateMs,
                        openSmsAfterSave
                    )
                } else {
                    val needsParty = selectedLedgerType == LedgerTxType.CREDIT_SALE ||
                        selectedLedgerType == LedgerTxType.CASH_RECEIVED ||
                        selectedLedgerType == LedgerTxType.SUPPLIER_PAYMENT ||
                        selectedLedgerType == LedgerTxType.PURCHASE
                    if (needsParty && selectedParty == null) {
                        validationError = if (lang == AppLanguage.BN)
                            "বাকি বা পাওনা-দেনা হিসাবের জন্য কাস্টমার/সাপ্লায়ার বাছুন"
                        else
                            "Please select a customer or supplier for credit/payment entries"
                        return
                    }
                    val paidPaisa = if (supportsPartialPayment) parsedPaidPaisa else totalPaisa
                    if (paidPaisa > totalPaisa) {
                        validationError = if (lang == AppLanguage.BN) "জমা টাকা মোট টাকার চেয়ে বেশি হতে পারবে না" else "Paid amount cannot exceed total"
                        return
                    }
                    val stockDelta = if (supportsStockSelection && selectedProduct != null) {
                        stockQtyInput.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    } else 0L

                    onSaveLedgerTx(
                        selectedParty?.id,
                        selectedLedgerType,
                        totalPaisa,
                        paidPaisa,
                        txDateMs,
                        noteInput.ifBlank { null },
                        itemDescInput.ifBlank { null },
                        selectedProduct?.uuid,
                        stockDelta,
                        openSmsAfterSave
                    )
                }
            }

            Button(
                onClick = { submitForm(openSmsAfterSave = false) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("btn_save_transaction")
            ) {
                Text(strings.save)
            }

            if (selectedParty != null) {
                OutlinedButton(
                    onClick = { submitForm(openSmsAfterSave = true) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("btn_save_and_send_sms")
                ) {
                    Icon(Icons.Rounded.Sms, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.saveAndSendSms)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = txDateMs)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { txDateMs = it }
                    showDatePicker = false
                }) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(strings.cancel)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
