package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface HisabRoute {
    @Serializable
    data object Dashboard : HisabRoute

    @Serializable
    data object DenaPaona : HisabRoute

    @Serializable
    data object ApprovalInbox : HisabRoute

    @Serializable
    data object History : HisabRoute

    @Serializable
    data object StockAndReports : HisabRoute

    @Serializable
    data object Settings : HisabRoute

    @Serializable
    data class PartyLedger(val partyId: String) : HisabRoute

    @Serializable
    data class TransactionForm(
        val partyId: String? = null,
        val initialType: String = "CREDIT_SALE",
        val sharedMode: Boolean = false
    ) : HisabRoute

    @Serializable
    data class PartyForm(
        val partyId: String? = null,
        val initialType: String = "CUSTOMER"
    ) : HisabRoute

    @Serializable
    data class SmsPreview(
        val partyId: String,
        val defaultTemplate: String = "DUE_REMINDER",
        val lastAmountPaisa: Long = 0L
    ) : HisabRoute

    @Serializable
    data class QrCode(val initialTab: Int = 0) : HisabRoute

    @Serializable
    data class ProductForm(val productId: String? = null) : HisabRoute
}
