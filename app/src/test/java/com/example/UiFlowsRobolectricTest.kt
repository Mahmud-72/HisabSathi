package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.BengaliStrings
import com.example.core.i18n.LocalStrings
import com.example.core.security.UserPreferences
import com.example.data.local.BusinessEntity
import com.example.data.local.PartyEntity
import com.example.data.local.PartyType
import com.example.data.local.SharedTransactionEntity
import com.example.data.local.SharedTxDirection
import com.example.data.local.SharedTxStatus
import com.example.data.local.SmsLogEntity
import com.example.domain.PartyBalanceSummary
import com.example.ui.screens.ApprovalInboxScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SmsPreviewScreen
import com.example.ui.theme.HisabSathiTheme
import com.example.ui.viewmodel.HisabUiState
import com.example.util.SmsRetentionHelper
import com.example.util.SmsRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiFlowsRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun historyScreenShowsRetentionBadgeAndHasNoDeleteButtonOnSmsCards() {
        val now = System.currentTimeMillis()
        val biz = BusinessEntity(
            id = "biz_1",
            ownerUid = "u1",
            name = "মদিনা স্টোর",
            phone = "01711000000",
            defaultBusiness = true,
            qrToken = "Q1",
            createdAtMs = now,
            updatedAtMs = now
        )
        val sms = SmsLogEntity(
            id = "sms_ui_1",
            ownerUid = "u1",
            businessId = "biz_1",
            partyId = "p1",
            partyName = "রহিম স্টোর",
            phoneNumber = "01711223344",
            templateType = "DUE_REMINDER",
            messageBody = "হিসাব মিলানোর বার্তা",
            sentAtEpochMs = now,
            expiresAtEpochMs = SmsRetentionHelper.computeExpiryEpochMs(now),
            senderRole = SmsRole.CUSTOMER_TO_MERCHANT.name,
            createdAtMs = now
        )
        val uiState = HisabUiState(
            isLoading = false,
            currentUserId = "u1",
            preferences = UserPreferences(language = AppLanguage.BN, activeBusinessId = "biz_1"),
            businesses = listOf(biz),
            activeBusiness = biz,
            smsLogs = listOf(sms)
        )

        composeRule.setContent {
            HisabSathiTheme {
                CompositionLocalProvider(LocalStrings provides BengaliStrings) {
                    HistoryScreen(
                        state = uiState,
                        onOpenSettings = {},
                        onOpenPartyLedger = {},
                        onOpenSmsPreview = { _, _, _ -> },
                        onDeleteLedgerTx = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("history_timeline_list")
            .performScrollToNode(hasTestTag("history_sms_card_sms_ui_1"))
        composeRule.onNodeWithTag("history_sms_card_sms_ui_1").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_retention_badge_sms_ui_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("ক্রেতা", useUnmergedTree = true).assertIsDisplayed()

        // Ensure zero Delete buttons exist on SMS history cards
        val deleteNodes = composeRule.onAllNodesWithContentDescription(BengaliStrings.delete)
            .fetchSemanticsNodes()
        assertEquals(0, deleteNodes.size)

        // Open detail dialog and confirm still no Delete button exists
        composeRule.onNodeWithTag("history_sms_card_sms_ui_1").performClick()
        composeRule.onNodeWithTag("dialog_sms_copy_button").assertIsDisplayed()
        val dialogDeleteNodes = composeRule.onAllNodesWithContentDescription(BengaliStrings.delete)
            .fetchSemanticsNodes()
        assertEquals(0, dialogDeleteNodes.size)
    }

    @Test
    fun smsPreviewAutoDetectsCustomerRoleForShopkeeperAndAllowsManualSwitch() {
        val now = System.currentTimeMillis()
        val biz = BusinessEntity("biz_1", "u1", "My Ledger", phone = "01700000001", defaultBusiness = true, qrToken = "Q1", createdAtMs = now, updatedAtMs = now)
        val shopkeeper = PartyEntity(
            id = "p_shop_1",
            ownerUid = "u1",
            businessId = "biz_1",
            name = "করিম স্টোর",
            phone = "01811223344",
            partyType = PartyType.SHOPKEEPER.name,
            createdAtMs = now,
            updatedAtMs = now
        )
        val uiState = HisabUiState(
            isLoading = false,
            currentUserId = "u1",
            preferences = UserPreferences(language = AppLanguage.BN, personalPhone = "01799887766"),
            businesses = listOf(biz),
            activeBusiness = biz,
            parties = listOf(shopkeeper),
            partyBalances = listOf(
                PartyBalanceSummary(
                    party = shopkeeper,
                    receivablePaisa = 0L,
                    payablePaisa = 50000L,
                    pendingSharedCount = 0
                )
            )
        )

        composeRule.setContent {
            HisabSathiTheme {
                CompositionLocalProvider(LocalStrings provides BengaliStrings) {
                    SmsPreviewScreen(
                        state = uiState,
                        party = shopkeeper,
                        defaultTemplateRaw = "DUE_REMINDER",
                        lastAmountPaisa = 50000L,
                        userDisplayName = "মাহমুদ",
                        onBack = {}
                    )
                }
            }
        }

        // Default role auto-detected as Customer -> Shopkeeper notice template
        composeRule.onNodeWithText("হিসাব মিলানো").assertIsDisplayed()

        // Switch manually to Merchant role
        composeRule.onNodeWithTag("chip_sms_role_merchant").performClick()
        composeRule.onNodeWithText(BengaliStrings.smsReminderBtn).assertIsDisplayed()
    }

    @Test
    fun approvalInboxArchiveTabSeparatesArchivedCancelledRequests() {
        val now = System.currentTimeMillis()
        val stxCancelled = SharedTransactionEntity(
            txUuid = "stx_cancelled_1",
            merchantUid = "u_other",
            merchantBusinessId = "b_other",
            merchantName = "রহিম ট্রেডার্স",
            customerUid = "u1",
            customerName = "মাহমুদ",
            createdByUid = "u1",
            entryDirection = SharedTxDirection.CREDIT_PURCHASE.name,
            amountPaisa = 25000L,
            paidPaisa = 0L,
            txDateEpochMs = now,
            status = SharedTxStatus.CANCELLED.name,
            createdAtMs = now,
            updatedAtMs = now
        )

        var archivedCalledWith: String? = null
        val uiState = HisabUiState(
            isLoading = false,
            currentUserId = "u1",
            preferences = UserPreferences(language = AppLanguage.BN, archivedSharedTxIds = emptySet()),
            sharedTransactions = listOf(stxCancelled)
        )

        composeRule.setContent {
            HisabSathiTheme {
                CompositionLocalProvider(LocalStrings provides BengaliStrings) {
                    ApprovalInboxScreen(
                        state = uiState,
                        onDecideRequest = { _, _ -> },
                        onCancelRequest = {},
                        onResolveEdit = { _, _ -> },
                        onOpenSmsForPartyId = { _, _ -> },
                        onArchiveTx = { archivedCalledWith = it },
                        onUnarchiveTx = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("inbox_tab_outgoing").performClick()
        composeRule.onNodeWithTag("btn_archive_stx_cancelled_1").assertIsDisplayed().performClick()
        assertTrue(archivedCalledWith == "stx_cancelled_1")
    }
}
