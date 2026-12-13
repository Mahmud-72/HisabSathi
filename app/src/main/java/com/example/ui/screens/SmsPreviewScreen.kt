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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.TextButton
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
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.ui.components.ContactPickerDialog
import com.example.ui.components.ScrollableDialogColumn
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.util.SmsIntentHelper
import com.example.util.SmsRole
import com.example.util.SmsTemplateType
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmsPreviewScreen(
    state: HisabUiState,
    party: PartyEntity,
    defaultTemplateRaw: String,
    lastAmountPaisa: Long,
    userDisplayName: String = "",
    onSavePersonalPhone: (String?) -> Unit = {},
    onLogSmsSent: (
        partyId: String?,
        partyName: String,
        phoneNumber: String,
        templateType: String,
        messageBody: String,
        deliveryChannel: String,
        relatedAmountPaisa: Long,
        balanceDuePaisa: Long,
        senderRole: SmsRole
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onBack)

    val partyBalance = state.partyBalances.firstOrNull { it.party.id == party.id }
    val netSigned = (partyBalance?.receivablePaisa ?: 0L) - (partyBalance?.payablePaisa ?: 0L)
    val currentDueAbs = abs(netSigned)
    val businessName = state.activeBusiness?.name ?: strings.appName
    val businessPhone = state.activeBusiness?.phone
    val partyType = PartyType.safeParse(party.partyType)

    val initialRole = remember(party.id, partyType, netSigned) {
        SmsIntentHelper.detectDefaultRole(partyType, netSigned)
    }
    val initialTemplate = remember(defaultTemplateRaw) {
        SmsTemplateType.entries.firstOrNull { it.name == defaultTemplateRaw } ?: SmsTemplateType.DUE_REMINDER
    }

    var selectedRole by remember(initialRole) { mutableStateOf(initialRole) }
    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    var phoneInput by remember(party.phone) { mutableStateOf(party.phone ?: "") }

    val customerSenderName = userDisplayName.trim().ifBlank { businessName }
    val customerSenderPhone = state.preferences.personalPhone?.takeIf { it.isNotBlank() } ?: businessPhone

    var messageBody by remember(
        selectedTemplate,
        selectedRole,
        businessName,
        businessPhone,
        customerSenderName,
        customerSenderPhone,
        party.name,
        lastAmountPaisa,
        currentDueAbs,
        netSigned,
        lang
    ) {
        mutableStateOf(
            SmsIntentHelper.buildMessage(
                templateType = selectedTemplate,
                lang = lang,
                businessName = businessName,
                partyName = party.name,
                amountPaisa = lastAmountPaisa,
                currentDuePaisa = currentDueAbs,
                dateMs = System.currentTimeMillis(),
                businessPhone = businessPhone,
                role = selectedRole,
                customerSenderName = customerSenderName,
                customerSenderPhone = customerSenderPhone,
                netSignedBalancePaisa = netSigned
            )
        )
    }

    var launchError by remember { mutableStateOf<String?>(null) }
    var loggedNotice by remember { mutableStateOf<String?>(null) }
    var showContactPicker by remember { mutableStateOf(false) }
    var showPersonalPhoneDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text(strings.smsPreviewTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("sms_back_button")) {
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
            // Role Selector (Merchant <-> Customer)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedRole == SmsRole.MERCHANT_TO_CUSTOMER,
                    onClick = { selectedRole = SmsRole.MERCHANT_TO_CUSTOMER },
                    leadingIcon = { Icon(Icons.Rounded.Storefront, contentDescription = null) },
                    label = { Text(strings.smsRoleMerchant) },
                    modifier = Modifier.testTag("chip_sms_role_merchant")
                )
                FilterChip(
                    selected = selectedRole == SmsRole.CUSTOMER_TO_MERCHANT,
                    onClick = { selectedRole = SmsRole.CUSTOMER_TO_MERCHANT },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    label = { Text(strings.smsRoleCustomer) },
                    modifier = Modifier.testTag("chip_sms_role_customer")
                )
            }

            if (selectedRole == SmsRole.CUSTOMER_TO_MERCHANT && state.preferences.personalPhone.isNullOrBlank()) {
                Surface(
                    color = hisabColors.pendingContainer,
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
                            text = strings.personalPhoneHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = hisabColors.onPendingContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showPersonalPhoneDialog = true },
                            modifier = Modifier.testTag("btn_add_personal_phone_sms")
                        ) {
                            Text(if (lang == AppLanguage.BN) "নম্বর দিন" else "Add Phone")
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val templates = if (selectedRole == SmsRole.CUSTOMER_TO_MERCHANT) {
                    listOf(
                        SmsTemplateType.DUE_REMINDER to (if (lang == AppLanguage.BN) "হিসাব মিলানো" else "Balance Tally"),
                        SmsTemplateType.PAYMENT_RECEIPT to (if (lang == AppLanguage.BN) "পরিশোধ বার্তা" else "Payment Sent"),
                        SmsTemplateType.FULL_STATEMENT to (if (lang == AppLanguage.BN) "পূর্ণ বিবরণী" else "Statement"),
                        SmsTemplateType.CUSTOMER_NOTICE to (if (lang == AppLanguage.BN) "যাচাই অনুরোধ" else "Verify Request")
                    )
                } else {
                    listOf(
                        SmsTemplateType.DUE_REMINDER to strings.smsReminderBtn,
                        SmsTemplateType.PAYMENT_RECEIPT to strings.smsReceiptBtn,
                        SmsTemplateType.FULL_STATEMENT to strings.smsStatementBtn,
                        SmsTemplateType.CUSTOMER_NOTICE to strings.smsCustomerNoticeBtn
                    )
                }
                templates.forEach { (type, label) ->
                    FilterChip(
                        selected = selectedTemplate == type,
                        onClick = { selectedTemplate = type },
                        label = { Text(label) },
                        modifier = Modifier.testTag("chip_sms_${type.name.lowercase()}")
                    )
                }
            }

            OutlinedTextField(
                value = phoneInput,
                onValueChange = {
                    phoneInput = it
                    launchError = null
                },
                label = { Text(strings.phoneLabel) },
                trailingIcon = {
                    IconButton(
                        onClick = { showContactPicker = true },
                        modifier = Modifier.testTag("btn_pick_contact_sms")
                    ) {
                        Icon(Icons.Rounded.Contacts, contentDescription = strings.pickFromContacts)
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus()
                    .testTag("sms_phone_input")
            )

            OutlinedTextField(
                value = messageBody,
                onValueChange = {
                    messageBody = it
                    launchError = null
                },
                label = { Text(strings.smsPreviewTitle) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                minLines = 5,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus(extraBottomDp = 96.dp)
                    .testTag("sms_body_input")
            )

            Surface(
                color = hisabColors.pendingContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = hisabColors.pending)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${strings.smsCarrierNotice}\n${strings.smsRetentionAutoNote}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = hisabColors.onPendingContainer
                    )
                }
            }

            if (launchError != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = launchError!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (loggedNotice != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = hisabColors.receivableContainer),
                    border = BorderStroke(1.dp, hisabColors.receivable),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = loggedNotice!!,
                        color = hisabColors.onReceivableContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = {
                    val opened = SmsIntentHelper.openSmsComposer(context, phoneInput, messageBody)
                    if (opened) {
                        onLogSmsSent(
                            party.id,
                            party.name,
                            phoneInput,
                            selectedTemplate.name,
                            messageBody,
                            "SMS_APP",
                            lastAmountPaisa,
                            currentDueAbs,
                            selectedRole
                        )
                        loggedNotice = strings.smsLoggedNotice
                    } else {
                        launchError = if (lang == AppLanguage.BN)
                            "এই ডিভাইসে কোনো SMS অ্যাপ পাওয়া যায়নি। নিচে থেকে কপি বা শেয়ার ব্যবহার করতে পারেন।"
                        else
                            "No SMS app available on this device. You can copy or share below."
                    }
                },
                enabled = phoneInput.isNotBlank() && messageBody.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("btn_open_sms_app")
            ) {
                Icon(Icons.Rounded.Sms, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(strings.openSmsApp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (SmsIntentHelper.copyToClipboard(context, party.name, messageBody)) {
                            onLogSmsSent(
                                party.id,
                                party.name,
                                phoneInput,
                                selectedTemplate.name,
                                messageBody,
                                "CLIPBOARD",
                                lastAmountPaisa,
                                currentDueAbs,
                                selectedRole
                            )
                            loggedNotice = strings.smsCopiedNotice
                        }
                    },
                    enabled = messageBody.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("btn_copy_sms_text")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.copyExactText)
                }
                OutlinedButton(
                    onClick = {
                        if (SmsIntentHelper.shareSmsText(context, party.name, messageBody)) {
                            onLogSmsSent(
                                party.id,
                                party.name,
                                phoneInput,
                                selectedTemplate.name,
                                messageBody,
                                "SHARE_SHEET",
                                lastAmountPaisa,
                                currentDueAbs,
                                selectedRole
                            )
                            loggedNotice = strings.smsLoggedNotice
                        }
                    },
                    enabled = messageBody.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("btn_share_sms_text")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.shareTextBtn)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showContactPicker) {
        ContactPickerDialog(
            onDismiss = { showContactPicker = false },
            onSelectContact = { _, pickedPhone ->
                phoneInput = pickedPhone
                launchError = null
                showContactPicker = false
            }
        )
    }

    if (showPersonalPhoneDialog) {
        var myPhoneInput by remember { mutableStateOf(state.preferences.personalPhone ?: "") }
        AlertDialog(
            onDismissRequest = { showPersonalPhoneDialog = false },
            title = { Text(strings.personalProfileTitle) },
            text = {
                ScrollableDialogColumn {
                    OutlinedTextField(
                        value = myPhoneInput,
                        onValueChange = { myPhoneInput = it },
                        label = { Text(strings.phoneLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus()
                            .testTag("dialog_personal_phone_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSavePersonalPhone(myPhoneInput.ifBlank { null })
                        showPersonalPhoneDialog = false
                    },
                    modifier = Modifier.testTag("btn_save_personal_phone_dialog")
                ) { Text(strings.save) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showPersonalPhoneDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}
