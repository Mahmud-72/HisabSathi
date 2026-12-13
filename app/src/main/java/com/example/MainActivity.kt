package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.BengaliStrings
import com.example.core.i18n.EnglishStrings
import com.example.core.i18n.LocalStrings
import com.example.core.security.AppLockManager
import com.example.core.security.UserPreferences
import com.example.data.local.LedgerTxType
import com.example.data.local.PartyType
import com.example.data.repository.HisabRepository
import com.example.ui.auth.AppLockScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.performSignOut
import com.example.ui.navigation.HisabRoute
import com.example.ui.screens.ApprovalInboxScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DenaPaonaScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PartyFormScreen
import com.example.ui.screens.PartyLedgerScreen
import com.example.ui.screens.QrCodeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SmsPreviewScreen
import com.example.ui.screens.StockAndReportsScreen
import com.example.ui.screens.TransactionFormScreen
import com.example.ui.theme.HisabSathiTheme
import com.example.ui.viewmodel.HisabViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HisabSathiRootApp()
        }
    }
}

private fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val auth = Firebase.auth
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    auth.addAuthStateListener(listener)
    trySend(auth.currentUser)
    awaitClose { auth.removeAuthStateListener(listener) }
}

private data class TopNavItem(
    val route: HisabRoute,
    val label: String,
    val icon: ImageVector,
    val tag: String,
    val badgeCount: Int = 0
)

@Composable
fun HisabSathiRootApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appLockManager = remember(context) { AppLockManager(context.applicationContext) }
    val repository = remember(context) { HisabRepository(context.applicationContext) }
    val prefs by appLockManager.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
    val currentUser by remember { authStateFlow() }.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val strings = if (prefs.language == AppLanguage.EN) EnglishStrings else BengaliStrings

    HisabSathiTheme {
        CompositionLocalProvider(LocalStrings provides strings) {
            val user = currentUser
            if (user == null) {
                AuthScreen(
                    currentLanguage = prefs.language,
                    onLanguageChange = { lang -> scope.launch { appLockManager.setLanguage(lang) } },
                    onAuthSuccess = {}
                )
            } else {
                key(user.uid) {
                    var isUnlocked by rememberSaveable(user.uid) { mutableStateOf(!prefs.isPinLockEnabled) }
                    LaunchedEffect(prefs.isPinLockEnabled) {
                        if (!prefs.isPinLockEnabled) {
                            isUnlocked = true
                        }
                    }

                    if (prefs.isPinLockEnabled && !isUnlocked) {
                        AppLockScreen(
                            appLockManager = appLockManager,
                            storedPinHash = prefs.pinHash,
                            biometricEnabled = prefs.biometricEnabled,
                            onUnlocked = { isUnlocked = true }
                        )
                    } else {
                        AuthenticatedShell(
                            user = user,
                            repository = repository,
                            appLockManager = appLockManager
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedShell(
    user: FirebaseUser,
    repository: HisabRepository,
    appLockManager: AppLockManager
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: HisabViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                HisabViewModel(
                    repository = repository,
                    appLockManager = appLockManager,
                    currentUserId = user.uid,
                    userDisplayName = user.displayName ?: "",
                    userEmail = user.email
                )
            }
        }
    )

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    var denaPaonaTabEvent by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var denaPaonaRequestSeq by remember { mutableIntStateOf(0) }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        viewModel.onAppForegroundResume()
    }

    LaunchedEffect(state.errorMessage, state.statusMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    val isTopLevel = destination?.let { dest ->
        dest.hasRoute<HisabRoute.Dashboard>() ||
            dest.hasRoute<HisabRoute.DenaPaona>() ||
            dest.hasRoute<HisabRoute.ApprovalInbox>() ||
            dest.hasRoute<HisabRoute.History>() ||
            dest.hasRoute<HisabRoute.StockAndReports>()
    } ?: true

    val topNavItems = listOf(
        TopNavItem(HisabRoute.Dashboard, strings.navHome, Icons.Rounded.Home, "nav_home"),
        TopNavItem(HisabRoute.DenaPaona, strings.navDenaPaona, Icons.Rounded.Groups, "nav_dena_paona"),
        TopNavItem(
            HisabRoute.ApprovalInbox,
            strings.navInbox,
            Icons.Rounded.MarkEmailUnread,
            "nav_inbox",
            badgeCount = state.dashboardSummary.pendingIncomingCount
        ),
        TopNavItem(HisabRoute.History, strings.navHistory, Icons.Rounded.History, "nav_history"),
        TopNavItem(HisabRoute.StockAndReports, strings.navStockReport, Icons.Rounded.Inventory2, "nav_stock_reports")
    )

    fun navigateTopLevel(route: HisabRoute) {
        navController.navigate(route) {
            popUpTo(HisabRoute.Dashboard) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (isTopLevel && useRail) {
                NavigationRail {
                    topNavItems.forEach { item ->
                        val selected = when (item.route) {
                            HisabRoute.Dashboard -> destination?.hasRoute<HisabRoute.Dashboard>() == true
                            HisabRoute.DenaPaona -> destination?.hasRoute<HisabRoute.DenaPaona>() == true
                            HisabRoute.ApprovalInbox -> destination?.hasRoute<HisabRoute.ApprovalInbox>() == true
                            HisabRoute.History -> destination?.hasRoute<HisabRoute.History>() == true
                            HisabRoute.StockAndReports -> destination?.hasRoute<HisabRoute.StockAndReports>() == true
                            else -> false
                        }
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopLevel(item.route) },
                            icon = {
                                if (item.badgeCount > 0) {
                                    BadgedBox(badge = { Badge { Text("${item.badgeCount}") } }) {
                                        Icon(item.icon, contentDescription = item.label)
                                    }
                                } else {
                                    Icon(item.icon, contentDescription = item.label)
                                }
                            },
                            label = { Text(item.label) },
                            modifier = Modifier.testTag(item.tag)
                        )
                    }
                }
            }

            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (isTopLevel && !useRail) {
                        NavigationBar {
                            topNavItems.forEach { item ->
                                val selected = when (item.route) {
                                    HisabRoute.Dashboard -> destination?.hasRoute<HisabRoute.Dashboard>() == true
                                    HisabRoute.DenaPaona -> destination?.hasRoute<HisabRoute.DenaPaona>() == true
                                    HisabRoute.ApprovalInbox -> destination?.hasRoute<HisabRoute.ApprovalInbox>() == true
                                    HisabRoute.History -> destination?.hasRoute<HisabRoute.History>() == true
                                    HisabRoute.StockAndReports -> destination?.hasRoute<HisabRoute.StockAndReports>() == true
                                    else -> false
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        if (item.badgeCount > 0) {
                                            BadgedBox(badge = { Badge { Text("${item.badgeCount}") } }) {
                                                Icon(item.icon, contentDescription = item.label)
                                            }
                                        } else {
                                            Icon(item.icon, contentDescription = item.label)
                                        }
                                    },
                                    label = { Text(item.label, maxLines = 1) },
                                    modifier = Modifier.testTag(item.tag)
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    if (destination?.hasRoute<HisabRoute.Dashboard>() == true) {
                        FloatingActionButton(
                            onClick = {
                                navController.navigate(HisabRoute.TransactionForm())
                            },
                            modifier = Modifier.testTag("fab_dashboard_add_tx")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = strings.addEntry)
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HisabRoute.Dashboard
                    ) {
                        composable<HisabRoute.Dashboard> {
                            DashboardScreen(
                                state = state,
                                onSelectBusiness = viewModel::selectBusiness,
                                onCreateBusiness = { name, phone, address ->
                                    viewModel.saveBusiness(null, name, phone, address, discoverable = false)
                                },
                                onOpenNewSale = {
                                    navController.navigate(HisabRoute.TransactionForm(initialType = "CREDIT_SALE"))
                                },
                                onOpenReceiveCash = {
                                    navController.navigate(HisabRoute.TransactionForm(initialType = "CASH_RECEIVED"))
                                },
                                onOpenSupplierPay = {
                                    navController.navigate(HisabRoute.TransactionForm(initialType = "SUPPLIER_PAYMENT"))
                                },
                                onOpenShopRequest = {
                                    navController.navigate(HisabRoute.TransactionForm(sharedMode = true))
                                },
                                onOpenQrScan = {
                                    navController.navigate(HisabRoute.QrCode(initialTab = 1))
                                },
                                onOpenMyQr = {
                                    navController.navigate(HisabRoute.QrCode(initialTab = 0))
                                },
                                onOpenInbox = { navigateTopLevel(HisabRoute.ApprovalInbox) },
                                onOpenDenaPaona = { preferredTab ->
                                    if (preferredTab != null) {
                                        denaPaonaRequestSeq += 1
                                        denaPaonaTabEvent = preferredTab to denaPaonaRequestSeq
                                    }
                                    navigateTopLevel(HisabRoute.DenaPaona)
                                },
                                onOpenPartyLedger = { partyId ->
                                    navController.navigate(HisabRoute.PartyLedger(partyId))
                                },
                                onSyncNow = viewModel::syncNow,
                                onRetrySync = viewModel::retryFailedSyncs,
                                onResolveConflict = viewModel::resolveConflictAcceptRemote,
                                onOpenSettings = { navController.navigate(HisabRoute.Settings) },
                                onSelectRoleMode = viewModel::setPreferredRoleMode,
                                onOpenAddShopkeeper = {
                                    navController.navigate(HisabRoute.PartyForm(initialType = PartyType.SHOPKEEPER.name))
                                },
                                onOpenCustomerPurchase = {
                                    navController.navigate(HisabRoute.TransactionForm(initialType = LedgerTxType.PURCHASE.name))
                                },
                                onOpenCustomerPay = {
                                    navController.navigate(HisabRoute.TransactionForm(initialType = LedgerTxType.SUPPLIER_PAYMENT.name))
                                }
                            )
                        }

                        composable<HisabRoute.DenaPaona> {
                            DenaPaonaScreen(
                                state = state,
                                requestedTabEvent = denaPaonaTabEvent,
                                onOpenPartyLedger = { partyId ->
                                    navController.navigate(HisabRoute.PartyLedger(partyId))
                                },
                                onOpenAddParty = { type ->
                                    navController.navigate(HisabRoute.PartyForm(initialType = type.name))
                                }
                            )
                        }

                        composable<HisabRoute.ApprovalInbox> {
                            ApprovalInboxScreen(
                                state = state,
                                onDecideRequest = viewModel::decideSharedRequest,
                                onCancelRequest = viewModel::cancelSharedRequest,
                                onResolveEdit = viewModel::resolveSharedEdit,
                                onArchiveTx = viewModel::archiveSharedTx,
                                onUnarchiveTx = viewModel::unarchiveSharedTx,
                                onOpenSmsForPartyId = { partyId, lastAmt ->
                                    navController.navigate(
                                        HisabRoute.SmsPreview(
                                            partyId = partyId,
                                            defaultTemplate = "CUSTOMER_NOTICE",
                                            lastAmountPaisa = lastAmt
                                        )
                                    )
                                }
                            )
                        }

                        composable<HisabRoute.History> {
                            HistoryScreen(
                                state = state,
                                onOpenSettings = { navController.navigate(HisabRoute.Settings) },
                                onOpenPartyLedger = { partyId ->
                                    navController.navigate(HisabRoute.PartyLedger(partyId))
                                },
                                onOpenSmsPreview = { partyId, tplType, lastAmt ->
                                    navController.navigate(
                                        HisabRoute.SmsPreview(
                                            partyId = partyId,
                                            defaultTemplate = tplType,
                                            lastAmountPaisa = lastAmt
                                        )
                                    )
                                },
                                onDeleteLedgerTx = { txUuid ->
                                    viewModel.deleteLedgerTransaction(txUuid)
                                }
                            )
                        }

                        composable<HisabRoute.StockAndReports> {
                            StockAndReportsScreen(
                                state = state,
                                onSaveProduct = { uuid, name, sku, unit, buy, sell, qty, low ->
                                    viewModel.saveProduct(uuid, name, sku, unit, buy, sell, qty, low)
                                },
                                onAdjustStock = viewModel::adjustStock,
                                onDeleteProduct = { prodUuid ->
                                    viewModel.deleteProduct(prodUuid)
                                }
                            )
                        }

                        composable<HisabRoute.Settings> {
                            SettingsScreen(
                                state = state,
                                userDisplayName = user.displayName ?: "",
                                userEmail = user.email,
                                canUseBiometric = appLockManager.canUseBiometric(),
                                onSetLanguage = viewModel::setLanguage,
                                onSaveBusiness = { id, name, phone, address, discoverable ->
                                    viewModel.saveBusiness(id, name, phone, address, discoverable)
                                },
                                onSavePersonalPhone = { phone ->
                                    viewModel.savePersonalPhone(phone)
                                },
                                onDeleteBusiness = { bizId ->
                                    viewModel.deleteBusiness(bizId)
                                },
                                onSetPin = viewModel::setPin,
                                onClearPin = viewModel::clearPin,
                                onSetBiometric = viewModel::setBiometricEnabled,
                                onSyncNow = viewModel::syncNow,
                                onExportJson = viewModel::exportBackupJson,
                                onRestoreJson = { jsonStr ->
                                    viewModel.restoreFromBackupJson(jsonStr) {}
                                },
                                onSignOut = {
                                    performSignOut(credentialManager, scope)
                                },
                                onDeleteAccount = {
                                    viewModel.deleteAccountAndData {
                                        performSignOut(credentialManager, scope)
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<HisabRoute.PartyLedger> { entry ->
                            val args = entry.toRoute<HisabRoute.PartyLedger>()
                            val party = state.parties.firstOrNull { it.id == args.partyId }
                            if (party != null) {
                                val pt = PartyType.safeParse(party.partyType)
                                PartyLedgerScreen(
                                    state = state,
                                    party = party,
                                    onBack = { navController.popBackStack() },
                                    onAddTransaction = { sharedMode ->
                                        navController.navigate(
                                            HisabRoute.TransactionForm(
                                                partyId = party.id,
                                                initialType = if (pt == PartyType.SUPPLIER || pt == PartyType.SHOPKEEPER) {
                                                    "PURCHASE"
                                                } else {
                                                    "CREDIT_SALE"
                                                },
                                                sharedMode = sharedMode
                                            )
                                        )
                                    },
                                    onOpenSms = { lastAmt ->
                                        val tpl = if (pt == PartyType.LINKED_SHOP || pt == PartyType.SHOPKEEPER) {
                                            "CUSTOMER_NOTICE"
                                        } else {
                                            "DUE_REMINDER"
                                        }
                                        navController.navigate(
                                            HisabRoute.SmsPreview(
                                                partyId = party.id,
                                                defaultTemplate = tpl,
                                                lastAmountPaisa = lastAmt
                                            )
                                        )
                                    },
                                    onEditParty = {
                                        navController.navigate(
                                            HisabRoute.PartyForm(
                                                partyId = party.id,
                                                initialType = party.partyType
                                            )
                                        )
                                    },
                                    onEditLedgerTx = viewModel::editLedgerTransaction,
                                    onProposeSharedEdit = viewModel::proposeSharedEdit,
                                    onGetDeleteStats = viewModel::getPartyDeleteStats,
                                    onDeleteParty = { pid ->
                                        viewModel.deletePartyCascade(pid) {
                                            navController.popBackStack()
                                        }
                                    },
                                    onDeleteLedgerTx = { txUuid ->
                                        viewModel.deleteLedgerTransaction(txUuid)
                                    }
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        composable<HisabRoute.PartyForm> { entry ->
                            val args = entry.toRoute<HisabRoute.PartyForm>()
                            val existing = args.partyId?.let { pid -> state.parties.firstOrNull { it.id == pid } }
                            PartyFormScreen(
                                state = state,
                                existingParty = existing,
                                initialType = PartyType.safeParse(args.initialType),
                                onBack = { navController.popBackStack() },
                                onSaveParty = { id, name, phone, address, note, type ->
                                    viewModel.saveParty(id, name, phone, address, note, type) { savedParty ->
                                        navController.previousBackStackEntry
                                            ?.savedStateHandle
                                            ?.set("created_party_id", savedParty.id)
                                        navController.popBackStack()
                                    }
                                },
                                onSearchShop = viewModel::searchShops,
                                onLinkShop = { shop ->
                                    viewModel.linkShop(shop) { linkedParty ->
                                        viewModel.clearShopSearch()
                                        val cameFromTxForm = navController.previousBackStackEntry
                                            ?.destination
                                            ?.hasRoute<HisabRoute.TransactionForm>() == true
                                        if (cameFromTxForm) {
                                            navController.previousBackStackEntry
                                                ?.savedStateHandle
                                                ?.set("created_party_id", linkedParty.id)
                                            navController.popBackStack()
                                        } else {
                                            navController.navigate(HisabRoute.PartyLedger(linkedParty.id)) {
                                                popUpTo<HisabRoute.PartyForm> { inclusive = true }
                                            }
                                        }
                                    }
                                },
                                onOpenQrScanner = {
                                    navController.navigate(HisabRoute.QrCode(initialTab = 1))
                                },
                                onGetDeleteStats = viewModel::getPartyDeleteStats,
                                onDeleteParty = { pid ->
                                    viewModel.deletePartyCascade(pid) {
                                        navController.popBackStack()
                                    }
                                }
                            )
                        }

                        composable<HisabRoute.TransactionForm> { entry ->
                            val args = entry.toRoute<HisabRoute.TransactionForm>()
                            val createdPartyId by entry.savedStateHandle
                                .getStateFlow<String?>("created_party_id", null)
                                .collectAsStateWithLifecycle()
                            TransactionFormScreen(
                                state = state,
                                initialPartyId = args.partyId,
                                initialType = args.initialType,
                                initialSharedMode = args.sharedMode,
                                newlyCreatedPartyId = createdPartyId,
                                onConsumeCreatedPartyId = {
                                    entry.savedStateHandle["created_party_id"] = null
                                },
                                onBack = { navController.popBackStack() },
                                onOpenLinkShop = {
                                    navController.navigate(HisabRoute.PartyForm(initialType = PartyType.LINKED_SHOP.name))
                                },
                                onOpenAddParty = { type ->
                                    navController.navigate(HisabRoute.PartyForm(initialType = type.name))
                                },
                                onSaveLedgerTx = { partyId, txType, amt, paid, dateMs, note, prodSummary, prodId, qtyDelta, openSmsAfterSave ->
                                    viewModel.recordLedgerTransaction(
                                        partyId = partyId,
                                        txType = txType,
                                        amountPaisa = amt,
                                        paidPaisa = paid,
                                        txDateEpochMs = dateMs,
                                        note = note,
                                        productSummary = prodSummary,
                                        linkedProductId = prodId,
                                        stockQtyDelta = qtyDelta
                                    ) {
                                        if (openSmsAfterSave && !partyId.isNullOrBlank()) {
                                            val tpl = when (txType) {
                                                LedgerTxType.CASH_RECEIVED,
                                                LedgerTxType.SUPPLIER_PAYMENT -> "PAYMENT_RECEIPT"
                                                LedgerTxType.CREDIT_SALE,
                                                LedgerTxType.PURCHASE ->
                                                    if (paid > 0L) "FULL_STATEMENT" else "DUE_REMINDER"
                                                else -> "FULL_STATEMENT"
                                            }
                                            navController.navigate(
                                                HisabRoute.SmsPreview(
                                                    partyId = partyId,
                                                    defaultTemplate = tpl,
                                                    lastAmountPaisa = amt
                                                )
                                            ) {
                                                popUpTo<HisabRoute.TransactionForm> { inclusive = true }
                                            }
                                        } else {
                                            navController.popBackStack()
                                        }
                                    }
                                },
                                onSaveSharedRequest = { party, dir, amt, paid, itemDesc, note, dateMs, openSmsAfterSave ->
                                    viewModel.createSharedRequest(
                                        party = party,
                                        direction = dir,
                                        amountPaisa = amt,
                                        paidPaisa = paid,
                                        itemDescription = itemDesc,
                                        note = note,
                                        txDateEpochMs = dateMs
                                    ) {
                                        if (openSmsAfterSave) {
                                            navController.navigate(
                                                HisabRoute.SmsPreview(
                                                    partyId = party.id,
                                                    defaultTemplate = "CUSTOMER_NOTICE",
                                                    lastAmountPaisa = amt
                                                )
                                            ) {
                                                popUpTo<HisabRoute.TransactionForm> { inclusive = true }
                                            }
                                        } else {
                                            navController.popBackStack()
                                        }
                                    }
                                }
                            )
                        }

                        composable<HisabRoute.SmsPreview> { entry ->
                            val args = entry.toRoute<HisabRoute.SmsPreview>()
                            val party = state.parties.firstOrNull { it.id == args.partyId }
                            if (party != null) {
                                SmsPreviewScreen(
                                    state = state,
                                    party = party,
                                    defaultTemplateRaw = args.defaultTemplate,
                                    lastAmountPaisa = args.lastAmountPaisa,
                                    userDisplayName = user.displayName ?: "",
                                    onSavePersonalPhone = { phone ->
                                        viewModel.savePersonalPhone(phone)
                                    },
                                    onLogSmsSent = { partyId, partyName, phone, tplType, body, channel, amt, due, senderRole ->
                                        viewModel.recordSmsLog(
                                            partyId = partyId,
                                            partyName = partyName,
                                            phoneNumber = phone,
                                            templateType = tplType,
                                            messageBody = body,
                                            deliveryChannel = channel,
                                            relatedAmountPaisa = amt,
                                            balanceDuePaisa = due,
                                            senderRole = senderRole
                                        )
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        composable<HisabRoute.QrCode> { entry ->
                            val args = entry.toRoute<HisabRoute.QrCode>()
                            QrCodeScreen(
                                state = state,
                                initialTab = args.initialTab,
                                onBack = { navController.popBackStack() },
                                onLinkScannedShop = { shopEntry ->
                                    viewModel.linkShop(shopEntry) { linkedParty ->
                                        navController.navigate(HisabRoute.PartyLedger(linkedParty.id)) {
                                            popUpTo<HisabRoute.QrCode> { inclusive = true }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
