package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.data.local.PartyEntity
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.util.SmsIntentHelper
import com.example.util.SmsTemplateType
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmsPreviewScreen(
    state: HisabUiState,
    party: PartyEntity,
    defaultTemplateRaw: String,
    lastAmountPaisa: Long,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val context = LocalContext.current

    BackHandler(onBack = onBack)

    val partyBalance = state.partyBalances.firstOrNull { it.party.id == party.id }
    val currentDueAbs = abs((partyBalance?.receivablePaisa ?: 0L) - (partyBalance?.payablePaisa ?: 0L))
    val businessName = state.activeBusiness?.name ?: strings.appName

    val initialTemplate = remember(defaultTemplateRaw) {
        SmsTemplateType.entries.firstOrNull { it.name == defaultTemplateRaw } ?: SmsTemplateType.DUE_REMINDER
    }

    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    var phoneInput by remember(party.phone) { mutableStateOf(party.phone ?: "") }
    var messageBody by remember(selectedTemplate, businessName, party.name, lastAmountPaisa, currentDueAbs, lang) {
        mutableStateOf(
            SmsIntentHelper.buildMessage(
                templateType = selectedTemplate,
                lang = lang,
                businessName = businessName,
                partyName = party.name,
                amountPaisa = lastAmountPaisa,
                currentDuePaisa = currentDueAbs,
                dateMs = System.currentTimeMillis()
            )
        )
    }
    var launchError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val templates = listOf(
                    SmsTemplateType.DUE_REMINDER to strings.smsReminderBtn,
                    SmsTemplateType.PAYMENT_RECEIPT to strings.smsReceiptBtn,
                    SmsTemplateType.FULL_STATEMENT to strings.smsStatementBtn,
                    SmsTemplateType.CUSTOMER_NOTICE to strings.smsCustomerNoticeBtn
                )
                templates.forEach { (type, label) ->
                    FilterChip(
                        selected = selectedTemplate == type,
                        onClick = {
                            selectedTemplate = type
                            messageBody = SmsIntentHelper.buildMessage(
                                templateType = type,
                                lang = lang,
                                businessName = businessName,
                                partyName = party.name,
                                amountPaisa = lastAmountPaisa,
                                currentDuePaisa = currentDueAbs,
                                dateMs = System.currentTimeMillis()
                            )
                        },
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
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sms_phone_input")
            )

            OutlinedTextField(
                value = messageBody,
                onValueChange = {
                    messageBody = it
                    launchError = null
                },
                label = { Text(strings.smsPreviewTitle) },
                minLines = 5,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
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
                        text = strings.smsCarrierNotice,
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

            Button(
                onClick = {
                    val opened = SmsIntentHelper.openSmsComposer(context, phoneInput, messageBody)
                    if (!opened) {
                        launchError = if (lang == AppLanguage.BN)
                            "এই ডিভাইসে কোনো SMS অ্যাপ পাওয়া যায়নি।"
                        else
                            "No SMS app available on this device."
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
        }
    }
}
