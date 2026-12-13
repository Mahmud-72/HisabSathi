package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.PartyType
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState

@Composable
fun DenaPaonaScreen(
    state: HisabUiState,
    requestedTabEvent: Pair<Int, Int>? = null,
    onOpenPartyLedger: (String) -> Unit,
    onOpenAddParty: (PartyType) -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val focusManager = LocalFocusManager.current

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(requestedTabEvent) {
        requestedTabEvent?.let { (tab, _) ->
            if (tab in 0..2) {
                selectedTab = tab
            }
        }
    }

    val customerCount = remember(state.partyBalances) {
        state.partyBalances.count { PartyType.safeParse(it.party.partyType) == PartyType.CUSTOMER }
    }
    val supplierCount = remember(state.partyBalances) {
        state.partyBalances.count { PartyType.safeParse(it.party.partyType) == PartyType.SUPPLIER }
    }
    val shopCount = remember(state.partyBalances) {
        state.partyBalances.count {
            val pt = PartyType.safeParse(it.party.partyType)
            pt == PartyType.LINKED_SHOP || pt == PartyType.SHOPKEEPER
        }
    }

    val filtered = remember(state.partyBalances, selectedTab, searchQuery) {
        state.partyBalances
            .filter {
                val pt = PartyType.safeParse(it.party.partyType)
                when (selectedTab) {
                    0 -> pt == PartyType.CUSTOMER
                    1 -> pt == PartyType.SUPPLIER
                    else -> pt == PartyType.LINKED_SHOP || pt == PartyType.SHOPKEEPER
                }
            }
            .filter {
                if (searchQuery.isBlank()) true
                else {
                    it.party.name.contains(searchQuery, ignoreCase = true) ||
                        (it.party.phone?.contains(searchQuery, ignoreCase = true) == true)
                }
            }
    }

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
            Surface(
                color = hisabColors.receivableContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = strings.myReceivable,
                        style = MaterialTheme.typography.labelMedium,
                        color = hisabColors.onReceivableContainer
                    )
                    Text(
                        text = MoneyFormatter.formatPaisa(state.dashboardSummary.totalReceivablePaisa, lang),
                        style = MaterialTheme.typography.titleMedium,
                        color = hisabColors.receivable,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = hisabColors.payableContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = strings.myPayable,
                        style = MaterialTheme.typography.labelMedium,
                        color = hisabColors.onPayableContainer
                    )
                    Text(
                        text = MoneyFormatter.formatPaisa(state.dashboardSummary.totalPayablePaisa, lang),
                        style = MaterialTheme.typography.titleMedium,
                        color = hisabColors.payable,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text(strings.searchHint) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("party_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text("${strings.customers} ($customerCount)", maxLines = 1) },
                modifier = Modifier.testTag("tab_customers")
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text("${strings.suppliers} ($supplierCount)", maxLines = 1) },
                modifier = Modifier.testTag("tab_suppliers")
            )
            FilterChip(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                label = { Text("${strings.shopsAndShopkeepersTab} ($shopCount)", maxLines = 1) },
                modifier = Modifier.testTag("tab_linked_shops")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    val addType = when (selectedTab) {
                        1 -> PartyType.SUPPLIER
                        2 -> PartyType.SHOPKEEPER
                        else -> PartyType.CUSTOMER
                    }
                    onOpenAddParty(addType)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_add_contact")
            ) {
                Icon(Icons.Rounded.PersonAdd, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (selectedTab == 2) {
                        if (lang == AppLanguage.BN) "নতুন দোকানদার" else "Add Shopkeeper"
                    } else strings.addCustomerSupplier,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = { onOpenAddParty(PartyType.LINKED_SHOP) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_link_shop")
            ) {
                Icon(Icons.Rounded.Storefront, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(strings.linkShopByPhoneOrQr, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (lang == AppLanguage.BN)
                                "এই তালিকায় এখনো কোনো নাম নেই। উপরের বোতামে চাপ দিয়ে যোগ করুন।"
                            else
                                "No contacts in this list yet. Tap above to add one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(filtered, key = { it.party.id }) { summary ->
                    val net = summary.receivablePaisa - summary.payablePaisa
                    val amountLabel = when {
                        net > 0L -> "${strings.myReceivable}: ${MoneyFormatter.formatPaisa(net, lang)}"
                        net < 0L -> "${strings.myPayable}: ${MoneyFormatter.formatPaisa(-net, lang)}"
                        else -> MoneyFormatter.formatPaisa(0L, lang)
                    }
                    val amountColor = when {
                        net > 0L -> hisabColors.receivable
                        net < 0L -> hisabColors.payable
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPartyLedger(summary.party.id) }
                            .testTag("party_card_${summary.party.id}")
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
                                    text = summary.party.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!summary.party.phone.isNullOrBlank()) {
                                    Text(
                                        text = summary.party.phone,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val pt = PartyType.safeParse(summary.party.partyType)
                                if (pt == PartyType.LINKED_SHOP || pt == PartyType.SHOPKEEPER) {
                                    Spacer(Modifier.height(4.dp))
                                    Surface(
                                        color = if (pt == PartyType.LINKED_SHOP) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = if (pt == PartyType.LINKED_SHOP) {
                                                if (lang == AppLanguage.BN) "যুক্ত দোকান (অ্যাপ)" else "Linked Shop"
                                            } else {
                                                if (lang == AppLanguage.BN) "ম্যানুয়াল দোকানদার (SMS)" else "Shopkeeper (SMS)"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                if (summary.pendingSharedCount > 0) {
                                    Spacer(Modifier.height(4.dp))
                                    Surface(
                                        color = hisabColors.pendingContainer,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "${strings.statusPending}: ${summary.pendingSharedCount}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = hisabColors.onPendingContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = amountLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = amountColor
                            )
                        }
                    }
                }
            }
        }
    }
}
