package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.MoneyFormatter
import com.example.ui.components.ContactPickerDialog
import com.example.ui.components.ScrollableDialogColumn
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.util.PdfStatementGenerator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: HisabUiState,
    userDisplayName: String,
    userEmail: String?,
    canUseBiometric: Boolean,
    onSetLanguage: (AppLanguage) -> Unit,
    onSaveBusiness: (id: String?, name: String, phone: String?, address: String?, discoverable: Boolean) -> Unit,
    onSetPin: (String) -> Unit,
    onClearPin: () -> Unit,
    onSetBiometric: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onExportJson: (onResult: (String) -> Unit) -> Unit,
    onRestoreJson: (String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onBack: () -> Unit = {},
    onSavePersonalPhone: (String?) -> Unit = {},
    onDeleteBusiness: ((businessId: String) -> Unit)? = null
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onBack)

    val biz = state.activeBusiness
    var bizName by remember(biz?.id, biz?.name) { mutableStateOf(biz?.name ?: "") }
    var bizPhone by remember(biz?.id, biz?.phone) { mutableStateOf(biz?.phone ?: "") }
    var bizAddress by remember(biz?.id, biz?.address) { mutableStateOf(biz?.address ?: "") }
    var discoverable by remember(biz?.id, biz?.discoverable) { mutableStateOf(biz?.discoverable ?: false) }
    var personalPhoneInput by remember(state.preferences.personalPhone) {
        mutableStateOf(state.preferences.personalPhone ?: "")
    }

    var showPinDialog by remember { mutableStateOf(false) }
    var showContactPickerForPersonal by remember { mutableStateOf(false) }
    var showDeleteBusinessDialog by remember { mutableStateOf(false) }
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var showDeleteStep1 by remember { mutableStateOf(false) }
    var showDeleteStep2 by remember { mutableStateOf(false) }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { text ->
                pendingRestoreJson = text
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text(strings.settingsTitle) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        // Account Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, hisabColors.cardBorder),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(userDisplayName.ifBlank { strings.appName }, style = MaterialTheme.typography.titleLarge)
                    if (!userEmail.isNullOrBlank()) {
                        Text(userEmail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("btn_sign_out")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.signOut)
                    }
                }
            }
        }

        // Personal Profile Card (Customer Phone Identity)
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.personalProfileTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = strings.personalPhoneHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = personalPhoneInput,
                        onValueChange = { personalPhoneInput = it },
                        label = { Text(strings.phoneLabel) },
                        trailingIcon = {
                            IconButton(
                                onClick = { showContactPickerForPersonal = true },
                                modifier = Modifier.testTag("btn_pick_contact_personal_phone")
                            ) {
                                Icon(Icons.Rounded.Contacts, contentDescription = strings.pickFromContacts)
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus()
                            .testTag("settings_personal_phone_input")
                    )
                    Button(
                        onClick = { onSavePersonalPhone(personalPhoneInput.ifBlank { null }) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("btn_save_personal_phone")
                    ) {
                        Text(strings.save)
                    }
                }
            }
        }

        // Language Toggle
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
                    Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = lang == AppLanguage.BN,
                            onClick = { onSetLanguage(AppLanguage.BN) },
                            label = { Text("বাংলা") },
                            modifier = Modifier.testTag("settings_lang_bn")
                        )
                        FilterChip(
                            selected = lang == AppLanguage.EN,
                            onClick = { onSetLanguage(AppLanguage.EN) },
                            label = { Text("English") },
                            modifier = Modifier.testTag("settings_lang_en")
                        )
                    }
                }
            }
        }

        // Active Business & Opt-in Directory Card
        if (biz != null) {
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(biz.name, style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedTextField(
                            value = bizName,
                            onValueChange = { bizName = it },
                            label = { Text(strings.nameLabel) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus()
                                .testTag("settings_biz_name_input")
                        )
                        OutlinedTextField(
                            value = bizPhone,
                            onValueChange = { bizPhone = it },
                            label = { Text(strings.phoneLabel) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus()
                                .testTag("settings_biz_phone_input")
                        )
                        OutlinedTextField(
                            value = bizAddress,
                            onValueChange = { bizAddress = it },
                            label = { Text(strings.addressLabel) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus(extraBottomDp = 96.dp)
                                .testTag("settings_biz_address_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.discoverableTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    strings.discoverableSub,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = discoverable,
                                onCheckedChange = { discoverable = it },
                                modifier = Modifier.testTag("switch_discoverable")
                            )
                        }
                        val cleanPhoneLen = MoneyFormatter.normalizeBdPhone(bizPhone).length
                        if (discoverable && cleanPhoneLen < 6) {
                            Surface(
                                color = hisabColors.pendingContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (lang == AppLanguage.BN)
                                        "ডিরেক্টরিতে যুক্ত হতে কমপক্ষে ৬ সংখ্যার বৈধ মোবাইল নম্বর দিন।"
                                    else
                                        "Enter a valid phone number (6+ digits) to publish in the shop directory.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = hisabColors.onPendingContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (bizName.isNotBlank()) {
                                    onSaveBusiness(biz.id, bizName, bizPhone.ifBlank { null }, bizAddress.ifBlank { null }, discoverable)
                                }
                            },
                            enabled = bizName.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("btn_save_business_settings")
                        ) {
                            Text(strings.save)
                        }
                        if (onDeleteBusiness != null) {
                            val canDeleteBiz = state.businesses.size > 1
                            OutlinedButton(
                                onClick = { showDeleteBusinessDialog = true },
                                enabled = canDeleteBiz,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = hisabColors.payable),
                                border = BorderStroke(
                                    1.dp,
                                    if (canDeleteBiz) hisabColors.payable.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("btn_delete_business")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(strings.deleteBusinessBtn)
                            }
                            if (!canDeleteBiz) {
                                Text(
                                    text = strings.deleteLastBusinessGuard,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // App Lock Card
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.appLockTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { showPinDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_set_pin")
                        ) {
                            Text(strings.setPinLabel)
                        }
                        if (state.preferences.isPinLockEnabled) {
                            OutlinedButton(
                                onClick = onClearPin,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp).testTag("btn_clear_pin")
                            ) {
                                Text(strings.delete)
                            }
                        }
                    }
                    if (state.preferences.isPinLockEnabled && canUseBiometric) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.biometricLockLabel, style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = state.preferences.biometricEnabled,
                                onCheckedChange = onSetBiometric,
                                modifier = Modifier.testTag("switch_biometric")
                            )
                        }
                    }
                }
            }
        }

        // Sync, Export & Restore Card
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
                    OutlinedButton(
                        onClick = onSyncNow,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_settings_sync")
                    ) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.syncNow)
                    }
                    OutlinedButton(
                        onClick = {
                            onExportJson { rawJson ->
                                PdfStatementGenerator.shareJsonBackup(context, rawJson, strings.backupExportJson)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_export_json")
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.backupExportJson)
                    }
                    OutlinedButton(
                        onClick = {
                            openBackupLauncher.launch(arrayOf("application/json", "text/*"))
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_restore_json")
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.restoreFromJson)
                    }
                }
            }
        }

        // Danger Zone: Account Deletion
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = hisabColors.payableContainer.copy(alpha = 0.45f)),
                border = BorderStroke(1.dp, hisabColors.payable.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.deleteAccountTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = hisabColors.payable
                    )
                    Text(
                        text = strings.deleteAccountWarning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = hisabColors.onPayableContainer
                    )
                    Button(
                        onClick = { showDeleteStep1 = true },
                        colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("btn_delete_account")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.deleteAccountTitle)
                    }
                }
            }
        }
        }
    }

    if (showPinDialog) {
        SetPinDialog(
            onDismiss = { showPinDialog = false },
            onSavePin = { pin ->
                showPinDialog = false
                onSetPin(pin)
            }
        )
    }

    if (showContactPickerForPersonal) {
        ContactPickerDialog(
            onDismiss = { showContactPickerForPersonal = false },
            onSelectContact = { _, pickedPhone ->
                personalPhoneInput = pickedPhone
                showContactPickerForPersonal = false
            }
        )
    }

    if (showDeleteBusinessDialog && biz != null && onDeleteBusiness != null) {
        AlertDialog(
            onDismissRequest = { showDeleteBusinessDialog = false },
            title = { Text("${strings.delete}: ${biz.name}") },
            text = {
                Text(
                    if (lang == AppLanguage.BN)
                        "\"${biz.name}\" ব্যবসাটি মুছে ফেললে এর সব কাস্টমার, সাপ্লায়ার, ব্যক্তিগত লেনদেন, পণ্য ও দোকান ডিরেক্টরি মুছে যাবে। পাঠানো SMS হিস্ট্রি মোছা হবে না এবং আপনার অন্য ব্যবসায় সংরক্ষিত থাকবে।"
                    else
                        "Deleting \"${biz.name}\" removes its contacts, private ledger transactions, products, and shop directory entry. Sent SMS history is preserved and moved to your remaining business."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable),
                    onClick = {
                        showDeleteBusinessDialog = false
                        onDeleteBusiness(biz.id)
                    },
                    modifier = Modifier.testTag("btn_confirm_delete_business")
                ) { Text(strings.delete) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteBusinessDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    pendingRestoreJson?.let { raw ->
        AlertDialog(
            onDismissRequest = { pendingRestoreJson = null },
            title = { Text(strings.restoreFromJson) },
            text = {
                Text(
                    if (lang == AppLanguage.BN)
                        "ব্যাকআপ ফাইল থেকে ব্যবসা, কন্টাক্ট, লেনদেন এবং পণ্য রিস্টোর করা হবে। নিশ্চিত?"
                    else
                        "Restore businesses, contacts, transactions, and products from this backup file?"
                )
            },
            confirmButton = {
                Button(onClick = {
                    val jsonStr = raw
                    pendingRestoreJson = null
                    onRestoreJson(jsonStr)
                }) { Text(strings.confirm) }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingRestoreJson = null }) { Text(strings.cancel) }
            }
        )
    }

    if (showDeleteStep1) {
        AlertDialog(
            onDismissRequest = { showDeleteStep1 = false },
            title = { Text(strings.deleteAccountTitle) },
            text = { Text(strings.deleteAccountWarning) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable),
                    onClick = {
                        showDeleteStep1 = false
                        showDeleteStep2 = true
                    }
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteStep1 = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showDeleteStep2) {
        AlertDialog(
            onDismissRequest = { showDeleteStep2 = false },
            title = { Text(if (lang == AppLanguage.BN) "চূড়ান্ত নিশ্চিতকরণ" else "Final Confirmation") },
            text = {
                Text(
                    if (lang == AppLanguage.BN)
                        "আপনি কি নিশ্চিতভাবে আপনার অ্যাকাউন্ট ও সমস্ত ব্যক্তিগত ডেটা স্থায়ীভাবে মুছে ফেলতে চান?"
                    else
                        "Are you sure you want to permanently delete your account and private cloud/local records?"
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = hisabColors.payable),
                    onClick = {
                        showDeleteStep2 = false
                        onDeleteAccount()
                    },
                    modifier = Modifier.testTag("btn_confirm_delete_account_final")
                ) { Text(strings.delete) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteStep2 = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun SetPinDialog(
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit
) {
    val strings = LocalStrings.current
    val focusManager = LocalFocusManager.current
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.setPinLabel) },
        text = {
            ScrollableDialogColumn {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text(strings.enterPinHint) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (pin.length >= 4) onSavePin(pin) else focusManager.clearFocus()
                        }
                    ),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("dialog_pin_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (pin.length >= 4) onSavePin(pin) },
                enabled = pin.length >= 4,
                modifier = Modifier.testTag("dialog_save_pin_button")
            ) { Text(strings.save) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
