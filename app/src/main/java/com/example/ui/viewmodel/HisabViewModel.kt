package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.i18n.AppLanguage
import com.example.core.security.AppLockManager
import com.example.core.security.AppRoleMode
import com.example.core.security.UserPreferences
import com.example.data.local.AuditLogEntity
import com.example.data.local.BusinessEntity
import com.example.data.local.LedgerTransactionEntity
import com.example.data.local.LedgerTxType
import com.example.data.local.MovementType
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.ProductEntity
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.SharedTxDirection
import com.example.data.local.SmsLogEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SyncQueueEntity
import com.example.data.local.SyncQueueStatus
import com.example.data.remote.ShopDirectoryEntry
import com.example.data.repository.HisabRepository
import com.example.data.repository.PartyDeleteStats
import com.example.domain.BalanceCalculator
import com.example.domain.DashboardSummary
import com.example.domain.PartyBalanceSummary
import com.example.util.SmsRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar

data class SyncBannerState(
    val queuedCount: Int = 0,
    val failedCount: Int = 0,
    val conflictCount: Int = 0,
    val isSyncing: Boolean = false,
    val lastError: String? = null
)

data class HisabUiState(
    val isLoading: Boolean = true,
    val currentUserId: String = "",
    val preferences: UserPreferences = UserPreferences(),
    val businesses: List<BusinessEntity> = emptyList(),
    val activeBusiness: BusinessEntity? = null,
    val parties: List<PartyEntity> = emptyList(),
    val partyBalances: List<PartyBalanceSummary> = emptyList(),
    val ledgerTransactions: List<LedgerTransactionEntity> = emptyList(),
    val sharedTransactions: List<SharedTransactionEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val smsLogs: List<SmsLogEntity> = emptyList(),
    val syncQueue: List<SyncQueueEntity> = emptyList(),
    val syncBanner: SyncBannerState = SyncBannerState(),
    val dashboardSummary: DashboardSummary = DashboardSummary(0L, 0L, 0L, 0, 0, 0L, 0L, 0L, 0L, 0L),
    val shopSearchResults: List<ShopDirectoryEntry> = emptyList(),
    val isSearchingShops: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

private data class LocalDataSlice(
    val businesses: List<BusinessEntity>,
    val parties: List<PartyEntity>,
    val ledgerTxs: List<LedgerTransactionEntity>,
    val sharedTxs: List<SharedTransactionEntity>,
    val products: List<ProductEntity>,
    val movements: List<StockMovementEntity>,
    val auditLogs: List<AuditLogEntity>,
    val smsLogs: List<SmsLogEntity>,
    val syncQueue: List<SyncQueueEntity>
)

private data class TransientState(
    val isSyncing: Boolean = false,
    val isSearchingShops: Boolean = false,
    val shopSearchResults: List<ShopDirectoryEntry> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class HisabViewModel(
    private val repository: HisabRepository,
    private val appLockManager: AppLockManager,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String?
) : ViewModel() {

    private val transientState = MutableStateFlow(TransientState())
    private var cloudListenerJob: Job? = null

    init {
        viewModelScope.launch {
            val lang = "bn"
            repository.ensureUserAndDefaultBusiness(
                uid = currentUserId,
                displayName = userDisplayName,
                email = userEmail,
                preferredLang = lang
            )
            runAutoSmsPurge()
            cloudListenerJob = repository.startCloudSyncListeners(viewModelScope, currentUserId)
        }
    }

    fun onAppForegroundResume() {
        viewModelScope.launch {
            runAutoSmsPurge()
        }
    }

    private suspend fun runAutoSmsPurge() {
        val lastTrusted = uiState.value.preferences.lastTrustedEpochMs
        repository.purgeExpiredSmsLogs(
            uid = currentUserId,
            nowMs = System.currentTimeMillis(),
            lastTrustedEpochMs = lastTrusted,
            onTrustedTimeObserved = { appLockManager.updateLastTrustedEpochMs(it) }
        )
    }

    private val coreSliceFlow = combine(
        repository.observeBusinesses(currentUserId),
        repository.observeParties(currentUserId),
        repository.observeLedgerTransactions(currentUserId),
        repository.observeSharedTransactions(currentUserId),
        repository.observeProducts(currentUserId)
    ) { businesses, parties, ledgerTxs, sharedTxs, products ->
        LocalDataSlice(
            businesses = businesses,
            parties = parties,
            ledgerTxs = ledgerTxs,
            sharedTxs = sharedTxs,
            products = products,
            movements = emptyList(),
            auditLogs = emptyList(),
            smsLogs = emptyList(),
            syncQueue = emptyList()
        )
    }

    private val fullSliceFlow = combine(
        coreSliceFlow,
        repository.observeStockMovements(currentUserId),
        repository.observeAuditLogs(currentUserId),
        repository.observeSmsLogs(currentUserId),
        repository.observeSyncQueue(currentUserId)
    ) { core, movements, auditLogs, smsLogs, syncQueue ->
        core.copy(
            movements = movements,
            auditLogs = auditLogs,
            smsLogs = smsLogs,
            syncQueue = syncQueue
        )
    }

    val uiState: StateFlow<HisabUiState> = combine(
        fullSliceFlow,
        appLockManager.preferencesFlow,
        transientState
    ) { slice, prefs, transient ->
        val activeBiz = slice.businesses.firstOrNull { it.id == prefs.activeBusinessId }
            ?: slice.businesses.firstOrNull { it.defaultBusiness }
            ?: slice.businesses.firstOrNull()
        val activeBizId = activeBiz?.id ?: ""

        val (startOfTodayMs, startOfMonthMs) = computeDateBoundaries()
        val partyBalances = BalanceCalculator.calculatePartyBalances(
            currentUid = currentUserId,
            activeBusinessId = activeBizId,
            parties = slice.parties,
            ledgerTxs = slice.ledgerTxs,
            sharedTxs = slice.sharedTxs
        )
        val summary = BalanceCalculator.calculateDashboardSummary(
            currentUid = currentUserId,
            activeBusinessId = activeBizId,
            parties = slice.parties,
            ledgerTxs = slice.ledgerTxs,
            sharedTxs = slice.sharedTxs,
            products = slice.products,
            startOfTodayMs = startOfTodayMs,
            startOfMonthMs = startOfMonthMs
        )

        val queuedCount = slice.syncQueue.count {
            it.status == SyncQueueStatus.QUEUED.name || it.status == SyncQueueStatus.SYNCING.name
        }
        val failedItems = slice.syncQueue.filter { it.status == SyncQueueStatus.FAILED.name }
        val conflictItems = slice.syncQueue.filter { it.status == SyncQueueStatus.CONFLICT.name }

        HisabUiState(
            isLoading = false,
            currentUserId = currentUserId,
            preferences = prefs,
            businesses = slice.businesses,
            activeBusiness = activeBiz,
            parties = slice.parties,
            partyBalances = partyBalances,
            ledgerTransactions = slice.ledgerTxs,
            sharedTransactions = slice.sharedTxs,
            products = slice.products,
            stockMovements = slice.movements,
            auditLogs = slice.auditLogs,
            smsLogs = slice.smsLogs,
            syncQueue = slice.syncQueue,
            syncBanner = SyncBannerState(
                queuedCount = queuedCount,
                failedCount = failedItems.size,
                conflictCount = conflictItems.size,
                isSyncing = transient.isSyncing,
                lastError = failedItems.firstOrNull()?.lastError ?: conflictItems.firstOrNull()?.lastError
            ),
            dashboardSummary = summary,
            shopSearchResults = transient.shopSearchResults,
            isSearchingShops = transient.isSearchingShops,
            statusMessage = transient.statusMessage,
            errorMessage = transient.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = HisabUiState(currentUserId = currentUserId)
    )

    private fun computeDateBoundaries(): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val todayStart = cal.timeInMillis
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val monthStart = cal.timeInMillis
        return todayStart to monthStart
    }

    fun clearMessages() {
        transientState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { appLockManager.setLanguage(language) }
    }

    fun selectBusiness(businessId: String) {
        viewModelScope.launch { appLockManager.setActiveBusinessId(businessId) }
    }

    fun setPreferredRoleMode(mode: AppRoleMode) {
        viewModelScope.launch { appLockManager.setPreferredRoleMode(mode) }
    }

    fun savePersonalPhone(phone: String?, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            appLockManager.setPersonalPhone(phone)
            repository.updateUserPersonalProfile(currentUserId, phone)
            onDone()
        }
    }

    fun archiveSharedTx(txUuid: String) {
        viewModelScope.launch { appLockManager.archiveSharedTx(txUuid) }
    }

    fun unarchiveSharedTx(txUuid: String) {
        viewModelScope.launch { appLockManager.unarchiveSharedTx(txUuid) }
    }

    fun saveBusiness(id: String?, name: String, phone: String?, address: String?, discoverable: Boolean, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveBusiness(id, name, phone, address, discoverable)
                .onSuccess {
                    appLockManager.setActiveBusinessId(it.id)
                    onDone()
                }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun deleteBusiness(businessId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteBusinessCascade(businessId)
                .onSuccess { fallbackId ->
                    appLockManager.setActiveBusinessId(fallbackId)
                    onDone()
                }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun saveParty(
        id: String?,
        name: String,
        phone: String?,
        address: String?,
        note: String?,
        partyType: PartyType,
        onSaved: (PartyEntity) -> Unit = {}
    ) {
        val bizId = uiState.value.activeBusiness?.id ?: uiState.value.businesses.firstOrNull()?.id
        if (bizId.isNullOrBlank()) {
            transientState.update { it.copy(errorMessage = "কোনো সক্রিয় ব্যবসা পাওয়া যায়নি।") }
            return
        }
        viewModelScope.launch {
            repository.saveParty(id, bizId, name, phone, address, note, partyType)
                .onSuccess { onSaved(it) }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    suspend fun getPartyDeleteStats(partyId: String): PartyDeleteStats {
        val bizId = uiState.value.activeBusiness?.id ?: uiState.value.businesses.firstOrNull()?.id ?: ""
        return repository.getPartyDeleteStats(currentUserId, partyId, bizId)
    }

    fun deletePartyCascade(partyId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deletePartyCascade(partyId)
                .onSuccess { onDone() }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun searchShops(query: String) {
        viewModelScope.launch {
            transientState.update { it.copy(isSearchingShops = true, errorMessage = null) }
            repository.searchDiscoverableShops(query)
                .onSuccess { results ->
                    transientState.update { it.copy(isSearchingShops = false, shopSearchResults = results) }
                }
                .onFailure { e ->
                    transientState.update { it.copy(isSearchingShops = false, errorMessage = e.localizedMessage) }
                }
        }
    }

    fun clearShopSearch() {
        transientState.update { it.copy(shopSearchResults = emptyList(), isSearchingShops = false) }
    }

    fun linkShop(shop: ShopDirectoryEntry, onLinked: (PartyEntity) -> Unit = {}) {
        val bizId = uiState.value.activeBusiness?.id ?: ""
        viewModelScope.launch {
            repository.linkShopAsCustomer(bizId, shop)
                .onSuccess { onLinked(it) }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun recordLedgerTransaction(
        partyId: String?,
        txType: LedgerTxType,
        amountPaisa: Long,
        paidPaisa: Long,
        txDateEpochMs: Long,
        note: String?,
        productSummary: String?,
        linkedProductId: String? = null,
        stockQtyDelta: Long = 0L,
        onSaved: () -> Unit = {}
    ) {
        val bizId = uiState.value.activeBusiness?.id ?: uiState.value.businesses.firstOrNull()?.id
        if (bizId.isNullOrBlank()) {
            transientState.update { it.copy(errorMessage = "কোনো সক্রিয় ব্যবসা পাওয়া যায়নি।") }
            return
        }
        viewModelScope.launch {
            repository.recordLedgerTransaction(
                businessId = bizId,
                partyId = partyId,
                txType = txType,
                amountPaisa = amountPaisa,
                paidPaisa = paidPaisa,
                txDateEpochMs = txDateEpochMs,
                note = note,
                productSummary = productSummary,
                linkedProductId = linkedProductId,
                stockQtyDelta = stockQtyDelta
            ).onSuccess { onSaved() }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun editLedgerTransaction(txUuid: String, newAmountPaisa: Long, newPaidPaisa: Long, newNote: String?) {
        viewModelScope.launch {
            repository.editLedgerTransaction(txUuid, newAmountPaisa, newPaidPaisa, newNote)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun deleteLedgerTransaction(txUuid: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteLedgerTransaction(txUuid)
                .onSuccess { onDone() }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun createSharedRequest(
        party: PartyEntity,
        direction: SharedTxDirection,
        amountPaisa: Long,
        paidPaisa: Long,
        itemDescription: String?,
        note: String?,
        txDateEpochMs: Long,
        onSaved: () -> Unit = {}
    ) {
        val myBiz = uiState.value.activeBusiness
        val myName = userDisplayName.ifBlank { myBiz?.name ?: "User" }
        val myCustomerPhone = uiState.value.preferences.personalPhone ?: myBiz?.phone
        val isLinkedShop = PartyType.safeParse(party.partyType) == PartyType.LINKED_SHOP
        val merchantUid = if (isLinkedShop) (party.counterpartyUid ?: "") else currentUserId
        val merchantBizId = if (isLinkedShop) (party.linkedShopId ?: "") else (myBiz?.id ?: "")
        val merchantName = if (isLinkedShop) party.name else (myBiz?.name ?: myName)
        val customerUid = if (isLinkedShop) currentUserId else (party.counterpartyUid ?: "")
        val customerName = if (isLinkedShop) myName else party.name
        val customerPhone = if (isLinkedShop) myCustomerPhone else party.phone

        if (merchantUid.isBlank() || customerUid.isBlank() || merchantBizId.isBlank()) {
            transientState.update {
                it.copy(errorMessage = "দুই পক্ষের হিসাবের জন্য উভয় ব্যবহারকারীর UID যুক্ত থাকতে হবে।")
            }
            return
        }

        viewModelScope.launch {
            repository.createSharedTransactionRequest(
                merchantUid = merchantUid,
                merchantBusinessId = merchantBizId,
                merchantName = merchantName,
                customerUid = customerUid,
                customerName = customerName,
                customerPhone = customerPhone,
                direction = direction,
                amountPaisa = amountPaisa,
                paidPaisa = paidPaisa,
                itemDescription = itemDescription,
                note = note,
                txDateEpochMs = txDateEpochMs
            ).onSuccess { onSaved() }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun decideSharedRequest(txUuid: String, accept: Boolean) {
        viewModelScope.launch {
            repository.decideSharedRequest(txUuid, accept)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun cancelSharedRequest(txUuid: String) {
        viewModelScope.launch {
            repository.cancelSharedRequest(txUuid)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun proposeSharedEdit(txUuid: String, amountPaisa: Long, paidPaisa: Long, note: String?) {
        viewModelScope.launch {
            repository.proposeSharedEdit(txUuid, amountPaisa, paidPaisa, note)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun resolveSharedEdit(txUuid: String, accept: Boolean) {
        viewModelScope.launch {
            repository.resolveSharedEdit(txUuid, accept)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun saveProduct(
        uuid: String?,
        name: String,
        sku: String?,
        unit: String,
        buyPricePaisa: Long,
        sellPricePaisa: Long,
        stockQty: Long,
        lowStockThreshold: Long,
        onSaved: () -> Unit = {}
    ) {
        val bizId = uiState.value.activeBusiness?.id ?: uiState.value.businesses.firstOrNull()?.id
        if (bizId.isNullOrBlank()) {
            transientState.update { it.copy(errorMessage = "কোনো সক্রিয় ব্যবসা পাওয়া যায়নি।") }
            return
        }
        viewModelScope.launch {
            repository.saveProduct(uuid, bizId, name, sku, unit, buyPricePaisa, sellPricePaisa, stockQty, lowStockThreshold)
                .onSuccess { onSaved() }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun adjustStock(productId: String, type: MovementType, qtyDelta: Long, note: String?) {
        val bizId = uiState.value.activeBusiness?.id ?: uiState.value.businesses.firstOrNull()?.id
        if (bizId.isNullOrBlank()) {
            transientState.update { it.copy(errorMessage = "কোনো সক্রিয় ব্যবসা পাওয়া যায়নি।") }
            return
        }
        viewModelScope.launch {
            repository.adjustStock(bizId, productId, type, qtyDelta, note)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun deleteProduct(productUuid: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteProduct(productUuid)
                .onSuccess { onDone() }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun recordSmsLog(
        partyId: String?,
        partyName: String,
        phoneNumber: String,
        templateType: String,
        messageBody: String,
        deliveryChannel: String = "SMS_APP",
        relatedAmountPaisa: Long = 0L,
        balanceDuePaisa: Long = 0L,
        senderRole: SmsRole = SmsRole.MERCHANT_TO_CUSTOMER,
        onSaved: () -> Unit = {}
    ) {
        val bizId = uiState.value.activeBusiness?.id ?: uiState.value.businesses.firstOrNull()?.id ?: ""
        viewModelScope.launch {
            repository.recordSmsLog(
                businessId = bizId,
                partyId = partyId,
                partyName = partyName,
                phoneNumber = phoneNumber,
                templateType = templateType,
                messageBody = messageBody,
                deliveryChannel = deliveryChannel,
                relatedAmountPaisa = relatedAmountPaisa,
                balanceDuePaisa = balanceDuePaisa,
                senderRole = senderRole
            ).onSuccess { onSaved() }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            transientState.update { it.copy(isSyncing = true) }
            runAutoSmsPurge()
            repository.syncNow()
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
            transientState.update { it.copy(isSyncing = false) }
        }
    }

    fun retryFailedSyncs() {
        viewModelScope.launch {
            transientState.update { it.copy(isSyncing = true) }
            repository.retryFailedSyncs()
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
            transientState.update { it.copy(isSyncing = false) }
        }
    }

    fun resolveConflictAcceptRemote(queueItem: SyncQueueEntity) {
        viewModelScope.launch {
            repository.resolveConflictAcceptRemote(queueItem)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun setPin(pin: String) {
        viewModelScope.launch { appLockManager.setPin(pin) }
    }

    fun clearPin() {
        viewModelScope.launch { appLockManager.clearPin() }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch { appLockManager.setBiometricEnabled(enabled) }
    }

    fun exportBackupJson(onResult: (String) -> Unit) {
        viewModelScope.launch {
            repository.exportBackupJson(currentUserId)
                .onSuccess(onResult)
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun restoreFromBackupJson(rawJson: String, onSuccess: (Int) -> Unit) {
        viewModelScope.launch {
            repository.restoreFromBackupJson(currentUserId, rawJson)
                .onSuccess { count ->
                    transientState.update { it.copy(statusMessage = "Restored $count records") }
                    onSuccess(count)
                }
                .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
        }
    }

    fun deleteAccountAndData(onDeleted: () -> Unit) {
        viewModelScope.launch {
            try {
                cloudListenerJob?.cancel()
                repository.deleteAccountAndCloudData(currentUserId)
                    .onSuccess { onDeleted() }
                    .onFailure { e -> transientState.update { it.copy(errorMessage = e.localizedMessage) } }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cloudListenerJob?.cancel()
    }
}
