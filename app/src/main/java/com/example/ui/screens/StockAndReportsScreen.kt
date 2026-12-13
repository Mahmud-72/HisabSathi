package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.LedgerTxType
import com.example.data.local.MovementType
import com.example.data.local.ProductEntity
import com.example.ui.components.ScrollableDialogColumn
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.util.PdfStatementGenerator
import com.example.util.StatementLine
import kotlin.math.max

@Composable
fun StockAndReportsScreen(
    state: HisabUiState,
    onSaveProduct: (
        uuid: String?,
        name: String,
        sku: String?,
        unit: String,
        buyPricePaisa: Long,
        sellPricePaisa: Long,
        stockQty: Long,
        lowStockThreshold: Long
    ) -> Unit,
    onAdjustStock: (productId: String, type: MovementType, qtyDelta: Long, note: String?) -> Unit,
    onDeleteProduct: ((productUuid: String) -> Unit)? = null
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val context = LocalContext.current

    val activeBizId = state.activeBusiness?.id ?: ""
    val products = remember(state.products, activeBizId) {
        state.products.filter { it.businessId == activeBizId }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showProductDialog by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var deletingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var stockAdjustTarget by remember { mutableStateOf<Pair<ProductEntity, MovementType>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text(strings.stockTab) },
                modifier = Modifier.testTag("tab_stock")
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text(strings.reportsTab) },
                modifier = Modifier.testTag("tab_reports")
            )
        }

        if (selectedTab == 0) {
            Button(
                onClick = {
                    editingProduct = null
                    showProductDialog = true
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("btn_add_product")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(strings.addProduct)
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (products.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, hisabColors.cardBorder),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (lang == AppLanguage.BN)
                                    "এখনো কোনো পণ্য যোগ করা হয়নি। উপরের বোতামে চাপ দিয়ে পণ্য যোগ করুন।"
                                else
                                    "No products added yet. Tap Add Product above.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(products, key = { it.uuid }) { product ->
                        val isLowStock = product.stockQty <= product.lowStockThreshold
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, hisabColors.cardBorder),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("product_card_${product.uuid}")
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(product.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${strings.buyPriceLabel}: ${MoneyFormatter.formatPaisa(product.buyPricePaisa, lang)} • ${strings.sellPriceLabel}: ${MoneyFormatter.formatPaisa(product.sellPricePaisa, lang)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingProduct = product
                                                showProductDialog = true
                                            },
                                            modifier = Modifier.testTag("btn_edit_product_${product.uuid}")
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = strings.edit)
                                        }
                                        if (onDeleteProduct != null) {
                                            IconButton(
                                                onClick = { deletingProduct = product },
                                                modifier = Modifier.testTag("btn_delete_product_${product.uuid}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = strings.delete,
                                                    tint = hisabColors.payable
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "${strings.stockQtyLabel}: ${product.stockQty} ${product.unit}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (isLowStock) hisabColors.payable else hisabColors.receivable
                                        )
                                        if (isLowStock) {
                                            Spacer(Modifier.width(8.dp))
                                            Surface(
                                                color = hisabColors.payableContainer,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.WarningAmber,
                                                        contentDescription = null,
                                                        tint = hisabColors.payable
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        strings.lowStockAlert,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = hisabColors.onPayableContainer
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { stockAdjustTarget = product to MovementType.OUT },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("btn_stock_out_${product.uuid}")
                                        ) {
                                            Icon(Icons.Rounded.Remove, contentDescription = strings.stockOut)
                                        }
                                        OutlinedButton(
                                            onClick = { stockAdjustTarget = product to MovementType.IN },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("btn_stock_in_${product.uuid}")
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = strings.stockIn)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Reports & Profit/Loss Tab
            val summary = state.dashboardSummary
            val recentBizTxs = remember(state.ledgerTransactions, activeBizId) {
                state.ledgerTransactions.filter { it.businessId == activeBizId }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(strings.dailyReport, style = MaterialTheme.typography.titleMedium)
                            ReportMetricRow(
                                label = strings.totalSalesLabel,
                                value = MoneyFormatter.formatPaisa(summary.todaySalesPaisa, lang),
                                valueColor = hisabColors.receivable
                            )
                            ReportMetricRow(
                                label = strings.stockValueLabel,
                                value = MoneyFormatter.formatPaisa(summary.stockInventoryValuePaisa, lang),
                                valueColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(strings.monthlyReport, style = MaterialTheme.typography.titleMedium)
                            ReportMetricRow(
                                label = strings.totalSalesLabel,
                                value = MoneyFormatter.formatPaisa(summary.monthSalesPaisa, lang),
                                valueColor = hisabColors.receivable
                            )
                            ReportMetricRow(
                                label = strings.totalExpenseLabel,
                                value = MoneyFormatter.formatPaisa(summary.monthExpensePaisa, lang),
                                valueColor = hisabColors.payable
                            )
                            ReportMetricRow(
                                label = strings.netProfitLabel,
                                value = MoneyFormatter.formatPaisa(summary.monthProfitPaisa, lang, includeSign = true),
                                valueColor = if (summary.monthProfitPaisa >= 0L) hisabColors.receivable else hisabColors.payable
                            )

                            Spacer(Modifier.height(6.dp))

                            val salesColor = hisabColors.receivable
                            val expenseColor = hisabColors.payable
                            val trackColor = MaterialTheme.colorScheme.surfaceVariant
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp)
                            ) {
                                val maxVal = max(1L, max(summary.monthSalesPaisa, summary.monthExpensePaisa)).toFloat()
                                val barH = 22.dp.toPx()
                                val salesW = (summary.monthSalesPaisa.toFloat() / maxVal) * size.width
                                val expW = (summary.monthExpensePaisa.toFloat() / maxVal) * size.width

                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset(0f, 4f),
                                    size = Size(size.width, barH),
                                    cornerRadius = CornerRadius(12f, 12f)
                                )
                                drawRoundRect(
                                    color = salesColor,
                                    topLeft = Offset(0f, 4f),
                                    size = Size(salesW.coerceAtLeast(if (summary.monthSalesPaisa > 0L) 16f else 0f), barH),
                                    cornerRadius = CornerRadius(12f, 12f)
                                )

                                val y2 = barH + 18.dp.toPx()
                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset(0f, y2),
                                    size = Size(size.width, barH),
                                    cornerRadius = CornerRadius(12f, 12f)
                                )
                                drawRoundRect(
                                    color = expenseColor,
                                    topLeft = Offset(0f, y2),
                                    size = Size(expW.coerceAtLeast(if (summary.monthExpensePaisa > 0L) 16f else 0f), barH),
                                    cornerRadius = CornerRadius(12f, 12f)
                                )
                            }
                        }
                    }
                }

                item {
                    Button(
                        onClick = {
                            val lines = recentBizTxs.take(80).map { tx ->
                                val lbl = when (LedgerTxType.safeParse(tx.txType)) {
                                    LedgerTxType.CREDIT_SALE -> strings.txCreditSale
                                    LedgerTxType.CASH_SALE -> strings.txCashSale
                                    LedgerTxType.CASH_RECEIVED -> strings.txCashReceived
                                    LedgerTxType.SUPPLIER_PAYMENT -> strings.txSupplierPayment
                                    LedgerTxType.PURCHASE -> strings.txPurchase
                                    LedgerTxType.OTHER_INCOME -> strings.txOtherIncome
                                    LedgerTxType.OTHER_EXPENSE -> strings.txOtherExpense
                                }
                                StatementLine(
                                    dateEpochMs = tx.txDateEpochMs,
                                    title = lbl,
                                    note = tx.note ?: tx.productSummary,
                                    amountText = MoneyFormatter.formatPaisa(tx.amountPaisa, lang)
                                )
                            }
                            PdfStatementGenerator.generateAndShareStatement(
                                context = context,
                                lang = lang,
                                title = "${strings.appName} — ${strings.reportsTab}",
                                subtitle = state.activeBusiness?.name ?: "",
                                summaryLines = listOf(
                                    strings.myReceivable to MoneyFormatter.formatPaisa(summary.totalReceivablePaisa, lang),
                                    strings.myPayable to MoneyFormatter.formatPaisa(summary.totalPayablePaisa, lang),
                                    strings.totalSalesLabel to MoneyFormatter.formatPaisa(summary.monthSalesPaisa, lang),
                                    strings.totalExpenseLabel to MoneyFormatter.formatPaisa(summary.monthExpensePaisa, lang),
                                    strings.netProfitLabel to MoneyFormatter.formatPaisa(summary.monthProfitPaisa, lang, includeSign = true)
                                ),
                                rows = lines
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("btn_export_business_pdf")
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.exportPdf)
                    }
                }
            }
        }
    }

    if (showProductDialog) {
        ProductFormDialog(
            existing = editingProduct,
            onDismiss = { showProductDialog = false },
            onSave = { name, sku, unit, buyPaisa, sellPaisa, qty, low ->
                showProductDialog = false
                onSaveProduct(editingProduct?.uuid, name, sku, unit, buyPaisa, sellPaisa, qty, low)
            },
            onDelete = if (editingProduct != null && onDeleteProduct != null) {
                {
                    val target = editingProduct
                    showProductDialog = false
                    deletingProduct = target
                }
            } else null
        )
    }

    deletingProduct?.let { prod ->
        AlertDialog(
            onDismissRequest = { deletingProduct = null },
            title = { Text("${strings.delete}: ${prod.name}") },
            text = {
                Text(
                    if (lang == AppLanguage.BN)
                        "\"${prod.name}\" এবং এর স্টক তালিকা মুছে যাবে। আগের লেনদেনের টেক্সট সারাংশ অপরিবর্তিত থাকবে।"
                    else
                        "Delete \"${prod.name}\" from inventory? Past transaction text summaries remain intact."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable),
                    onClick = {
                        val uuid = prod.uuid
                        deletingProduct = null
                        onDeleteProduct?.invoke(uuid)
                    },
                    modifier = Modifier.testTag("btn_confirm_delete_product")
                ) { Text(strings.delete) }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingProduct = null }) { Text(strings.cancel) }
            }
        )
    }

    stockAdjustTarget?.let { (prod, type) ->
        StockAdjustDialog(
            product = prod,
            type = type,
            onDismiss = { stockAdjustTarget = null },
            onConfirm = { qty, note ->
                stockAdjustTarget = null
                onAdjustStock(prod.uuid, type, qty, note)
            }
        )
    }
}

@Composable
private fun ReportMetricRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = valueColor)
    }
}

@Composable
private fun ProductFormDialog(
    existing: ProductEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, sku: String?, unit: String, buy: Long, sell: Long, qty: Long, low: Long) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val strings = LocalStrings.current
    val focusManager = LocalFocusManager.current
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var unit by remember(existing) { mutableStateOf(existing?.unit ?: "pcs") }
    var buyInput by remember(existing) {
        mutableStateOf(existing?.let { MoneyFormatter.formatPaisaEditable(it.buyPricePaisa) } ?: "")
    }
    var sellInput by remember(existing) {
        mutableStateOf(existing?.let { MoneyFormatter.formatPaisaEditable(it.sellPricePaisa) } ?: "")
    }
    var qtyInput by remember(existing) { mutableStateOf(existing?.stockQty?.toString() ?: "0") }
    var lowInput by remember(existing) { mutableStateOf(existing?.lowStockThreshold?.toString() ?: "5") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) strings.addProduct else strings.edit) },
        text = {
            ScrollableDialogColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.nameLabel) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("product_name_input")
                )
                OutlinedTextField(
                    value = buyInput,
                    onValueChange = { buyInput = it },
                    label = { Text(strings.buyPriceLabel) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("product_buy_input")
                )
                OutlinedTextField(
                    value = sellInput,
                    onValueChange = { sellInput = it },
                    label = { Text(strings.sellPriceLabel) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("product_sell_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyInput,
                        onValueChange = { qtyInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.stockQtyLabel) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Right) }),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .bringIntoViewOnFocus()
                            .testTag("product_qty_input")
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Unit") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.7f)
                            .bringIntoViewOnFocus()
                    )
                }
                OutlinedTextField(
                    value = lowInput,
                    onValueChange = { lowInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text(strings.lowStockAlert) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                )
                if (onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalHisabColors.current.payable),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("btn_delete_product_dialog")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.delete)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val buy = MoneyFormatter.parseTakaToPaisa(buyInput) ?: 0L
                    val sell = MoneyFormatter.parseTakaToPaisa(sellInput) ?: 0L
                    val qty = qtyInput.toLongOrNull() ?: 0L
                    val low = lowInput.toLongOrNull() ?: 5L
                    if (name.isNotBlank()) {
                        onSave(name, existing?.sku, unit, buy, sell, qty, low)
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("btn_save_product")
            ) { Text(strings.save) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
private fun StockAdjustDialog(
    product: ProductEntity,
    type: MovementType,
    onDismiss: () -> Unit,
    onConfirm: (qtyDelta: Long, note: String?) -> Unit
) {
    val strings = LocalStrings.current
    val focusManager = LocalFocusManager.current
    var qtyInput by remember { mutableStateOf("1") }
    var noteInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("${product.name} — ${if (type == MovementType.IN) strings.stockIn else strings.stockOut}")
        },
        text = {
            ScrollableDialogColumn {
                OutlinedTextField(
                    value = qtyInput,
                    onValueChange = { qtyInput = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text(strings.qtyLabel) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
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
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = qtyInput.toLongOrNull() ?: 0L
                    if (q > 0L) onConfirm(q, noteInput.ifBlank { null })
                }
            ) { Text(strings.confirm) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
