package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.remote.ShopDirectoryEntry
import com.example.data.repository.PartyDeleteStats
import com.example.ui.components.ContactPickerDialog
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PartyFormScreen(
    state: HisabUiState,
    existingParty: PartyEntity?,
    initialType: PartyType,
    onBack: () -> Unit,
    onSaveParty: (id: String?, name: String, phone: String?, address: String?, note: String?, type: PartyType) -> Unit,
    onSearchShop: (String) -> Unit,
    onLinkShop: (ShopDirectoryEntry) -> Unit,
    onOpenQrScanner: () -> Unit,
    onGetDeleteStats: (suspend (partyId: String) -> PartyDeleteStats)? = null,
    onDeleteParty: ((partyId: String) -> Unit)? = null
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onBack)

    var selectedType by remember(existingParty, initialType) {
        mutableStateOf(existingParty?.let { PartyType.safeParse(it.partyType) } ?: initialType)
    }
    var name by remember(existingParty) { mutableStateOf(existingParty?.name ?: "") }
    var phone by remember(existingParty) { mutableStateOf(existingParty?.phone ?: "") }
    var address by remember(existingParty) { mutableStateOf(existingParty?.address ?: "") }
    var note by remember(existingParty) { mutableStateOf(existingParty?.note ?: "") }
    var shopSearchQuery by remember { mutableStateOf("") }

    var showContactPicker by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteStats by remember { mutableStateOf<PartyDeleteStats?>(null) }

    LaunchedEffect(showDeleteDialog, existingParty?.id) {
        if (showDeleteDialog && existingParty != null && onGetDeleteStats != null) {
            deleteStats = onGetDeleteStats(existingParty.id)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Text(
                        when {
                            existingParty != null -> strings.edit
                            selectedType == PartyType.LINKED_SHOP -> strings.linkShopByPhoneOrQr
                            selectedType == PartyType.SHOPKEEPER ->
                                if (lang == AppLanguage.BN) "নতুন দোকানদার যোগ" else "Add Shopkeeper"
                            else -> strings.addCustomerSupplier
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
            if (existingParty == null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedType == PartyType.CUSTOMER,
                        onClick = { selectedType = PartyType.CUSTOMER },
                        label = { Text(strings.customers) },
                        modifier = Modifier.testTag("chip_party_customer")
                    )
                    FilterChip(
                        selected = selectedType == PartyType.SUPPLIER,
                        onClick = { selectedType = PartyType.SUPPLIER },
                        label = { Text(strings.suppliers) },
                        modifier = Modifier.testTag("chip_party_supplier")
                    )
                    FilterChip(
                        selected = selectedType == PartyType.SHOPKEEPER,
                        onClick = { selectedType = PartyType.SHOPKEEPER },
                        label = { Text(strings.shopkeepers) },
                        modifier = Modifier.testTag("chip_party_shopkeeper")
                    )
                    FilterChip(
                        selected = selectedType == PartyType.LINKED_SHOP,
                        onClick = { selectedType = PartyType.LINKED_SHOP },
                        label = { Text(strings.linkedShops) },
                        modifier = Modifier.testTag("chip_party_linked_shop")
                    )
                }
            }

            if (selectedType == PartyType.SHOPKEEPER) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (lang == AppLanguage.BN)
                            "দোকানদারের নিজের অ্যাপ না থাকলেও তাঁর নাম ও নম্বর সেভ করে নিজের খাতায় হিসাব রাখুন এবং সরাসরি SMS পাঠান।"
                        else
                            "Save any shopkeeper by name & phone to track your dues and send customer SMS even if they do not use the app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (selectedType == PartyType.LINKED_SHOP && existingParty == null) {
                OutlinedTextField(
                    value = shopSearchQuery,
                    onValueChange = { shopSearchQuery = it },
                    label = { Text(strings.shopSearchPlaceholder) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showContactPicker = true },
                            modifier = Modifier.testTag("btn_pick_contact_shop_search")
                        ) {
                            Icon(Icons.Rounded.Contacts, contentDescription = strings.pickFromContacts)
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (shopSearchQuery.isNotBlank() && !state.isSearchingShops) {
                                focusManager.clearFocus()
                                onSearchShop(shopSearchQuery)
                            }
                        }
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("shop_directory_search_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onSearchShop(shopSearchQuery) },
                        enabled = shopSearchQuery.isNotBlank() && !state.isSearchingShops,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("btn_search_shop")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.searchShopBtn)
                    }

                    OutlinedButton(
                        onClick = onOpenQrScanner,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("btn_scan_shop_qr")
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.scanQr)
                    }
                }

                if (state.isSearchingShops) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    state.shopSearchResults.forEach { shop ->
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(shop.shopName, style = MaterialTheme.typography.titleMedium)
                                    Text(shop.phoneNormalized, style = MaterialTheme.typography.bodyMedium)
                                    if (!shop.address.isNullOrBlank()) {
                                        Text(
                                            shop.address,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onLinkShop(shop) },
                                    modifier = Modifier.testTag("btn_link_result_${shop.businessId}")
                                ) {
                                    Text(if (lang == AppLanguage.BN) "যুক্ত করুন" else "Link")
                                }
                            }
                        }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { showContactPicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("btn_pick_contact_party")
                ) {
                    Icon(Icons.Rounded.Contacts, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.pickFromContacts)
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.nameLabel) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("party_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(strings.phoneLabel) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showContactPicker = true },
                            modifier = Modifier.testTag("btn_pick_contact_phone_icon")
                        ) {
                            Icon(Icons.Rounded.Contacts, contentDescription = strings.pickFromContacts)
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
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
                        .testTag("party_phone_input")
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(strings.addressLabel) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("party_address_input")
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(strings.noteLabel) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    minLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus(extraBottomDp = 96.dp)
                        .testTag("party_note_input")
                )

                Button(
                    onClick = {
                        onSaveParty(existingParty?.id, name, phone, address, note, selectedType)
                    },
                    enabled = name.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("btn_save_party")
                ) {
                    Text(strings.save)
                }

                if (existingParty != null && onDeleteParty != null) {
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = hisabColors.payable),
                        border = BorderStroke(1.dp, hisabColors.payable.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("btn_delete_party_form")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.delete)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showContactPicker) {
        ContactPickerDialog(
            onDismiss = { showContactPicker = false },
            onSelectContact = { pickedName, pickedPhone ->
                if (selectedType == PartyType.LINKED_SHOP && existingParty == null) {
                    shopSearchQuery = pickedPhone
                } else {
                    phone = pickedPhone
                    if (name.isBlank()) {
                        name = pickedName
                    }
                }
                showContactPicker = false
            }
        )
    }

    if (showDeleteDialog && existingParty != null && onDeleteParty != null) {
        val stats = deleteStats
        val warningText = if (lang == AppLanguage.BN) {
            buildString {
                append("\"${existingParty.name}\" মুছে ফেললে এই পার্টির")
                if (stats != null && stats.privateTxCount > 0) {
                    append(" ${stats.privateTxCount}টি ব্যক্তিগত হিসাব (নিট ব্যালেন্স ${MoneyFormatter.formatPaisa(abs(stats.netSignedPaisa), lang)}) স্থায়ীভাবে মুছে যাবে।")
                } else {
                    append(" ব্যক্তিগত হিসাবও মুছে যাবে।")
                }
                if (stats?.hasLinkedSharedTxs == true) {
                    append(" দুই পক্ষের অনুমোদিত শেয়ার্ড ইতিহাস নিরাপদ থাকবে।")
                }
                append(" পাঠানো SMS হিস্ট্রি মোছা হবে না এবং ৩ মাস পর্যন্ত সংরক্ষিত থাকবে।")
            }
        } else {
            buildString {
                append("Deleting \"${existingParty.name}\" will permanently remove")
                if (stats != null && stats.privateTxCount > 0) {
                    append(" ${stats.privateTxCount} private entries (net balance ${MoneyFormatter.formatPaisa(abs(stats.netSignedPaisa), lang)}).")
                } else {
                    append(" its private ledger entries.")
                }
                if (stats?.hasLinkedSharedTxs == true) {
                    append(" Verified two-party shared entries remain preserved.")
                }
                append(" Sent SMS history is never manually deleted and stays for 3 months.")
            }
        }
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("${strings.delete}: ${existingParty.name}") },
            text = { Text(warningText) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable),
                    onClick = {
                        showDeleteDialog = false
                        onDeleteParty(existingParty.id)
                    },
                    modifier = Modifier.testTag("btn_confirm_delete_party_form")
                ) { Text(strings.delete) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}
