package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.MoneyFormatter
import com.example.data.local.PartyType

enum class SmsTemplateType {
    DUE_REMINDER,
    PAYMENT_RECEIPT,
    FULL_STATEMENT,
    CUSTOMER_NOTICE
}

enum class SmsRole {
    MERCHANT_TO_CUSTOMER,
    CUSTOMER_TO_MERCHANT;

    companion object {
        fun safeParse(raw: String?): SmsRole =
            entries.firstOrNull { it.name == raw } ?: MERCHANT_TO_CUSTOMER
    }
}

object SmsIntentHelper {

    fun detectDefaultRole(partyType: PartyType, netSignedBalancePaisa: Long): SmsRole {
        return when {
            partyType == PartyType.LINKED_SHOP ||
                partyType == PartyType.SHOPKEEPER ||
                partyType == PartyType.SUPPLIER ||
                netSignedBalancePaisa < 0L -> SmsRole.CUSTOMER_TO_MERCHANT
            else -> SmsRole.MERCHANT_TO_CUSTOMER
        }
    }

    fun buildMessage(
        templateType: SmsTemplateType,
        lang: AppLanguage,
        businessName: String,
        partyName: String,
        amountPaisa: Long,
        currentDuePaisa: Long,
        dateMs: Long,
        businessPhone: String? = null,
        role: SmsRole = SmsRole.MERCHANT_TO_CUSTOMER,
        customerSenderName: String? = null,
        customerSenderPhone: String? = null,
        netSignedBalancePaisa: Long? = null
    ): String {
        val dateStr = MoneyFormatter.formatDate(dateMs, lang)
        val dateTimeStr = MoneyFormatter.formatDateTime(dateMs, lang)
        val amtStr = MoneyFormatter.formatPaisa(amountPaisa, lang)

        return if (role == SmsRole.CUSTOMER_TO_MERCHANT) {
            val senderName = customerSenderName?.trim()?.takeIf { it.isNotBlank() }
                ?: if (lang == AppLanguage.BN) "আপনার একজন ক্রেতা" else "Your Customer"
            val senderPhone = customerSenderPhone?.trim()?.takeIf { it.isNotBlank() }
            val senderBadge = senderPhone?.let { "$senderName • $it" } ?: senderName
            val shopLabel = partyName.trim().ifEmpty {
                if (lang == AppLanguage.BN) "সম্মানিত দোকানদার ভাই" else "Respected Shopkeeper"
            }
            // Positive = customer owes shopkeeper; Negative = customer has advance at shop; Zero = settled
            val customerOwesPaisa = if (netSignedBalancePaisa != null) -netSignedBalancePaisa else currentDuePaisa

            val balanceLine = if (lang == AppLanguage.BN) {
                when {
                    customerOwesPaisa > 0L ->
                        "আপনার কাছে আমার বর্তমান মোট বাকি: ${MoneyFormatter.formatPaisa(customerOwesPaisa, lang)}।"
                    customerOwesPaisa < 0L ->
                        "আপনার কাছে আমার অগ্রিম জমা রয়েছে: ${MoneyFormatter.formatPaisa(-customerOwesPaisa, lang)}।"
                    else ->
                        "আমার সকল হিসাব পরিশোধিত (৳ ০)।"
                }
            } else {
                when {
                    customerOwesPaisa > 0L ->
                        "My current total due to your shop: ${MoneyFormatter.formatPaisa(customerOwesPaisa, lang)}."
                    customerOwesPaisa < 0L ->
                        "I currently have an advance balance of ${MoneyFormatter.formatPaisa(-customerOwesPaisa, lang)}."
                    else ->
                        "All my dues are settled (৳ 0)."
                }
            }

            if (lang == AppLanguage.BN) {
                when (templateType) {
                    SmsTemplateType.DUE_REMINDER -> buildString {
                        appendLine("[ক্রেতা বার্তা • $senderBadge]")
                        appendLine("আসসালামু আলাইকুম $shopLabel,")
                        appendLine("তারিখ: $dateStr")
                        appendLine(balanceLine)
                        appendLine("অনুগ্রহ করে খাতায় হিসাবটি মিলিয়ে নেবেন।")
                        append("ধন্যবাদ — $senderBadge")
                    }
                    SmsTemplateType.PAYMENT_RECEIPT -> buildString {
                        val remLine = when {
                            customerOwesPaisa > 0L ->
                                "পরিশোধের পর বাকি রইল: ${MoneyFormatter.formatPaisa(customerOwesPaisa, lang)}"
                            customerOwesPaisa < 0L ->
                                "অতিরিক্ত অগ্রিম জমা: ${MoneyFormatter.formatPaisa(-customerOwesPaisa, lang)}"
                            else ->
                                "সকল বাকি সম্পূর্ণ পরিশোধিত (৳ ০)"
                        }
                        appendLine("[পরিশোধ বার্তা • $senderBadge]")
                        appendLine("আসসালামু আলাইকুম $shopLabel,")
                        appendLine("সময়: $dateTimeStr")
                        appendLine("পরিশোধ করেছি: $amtStr")
                        appendLine(remLine)
                        appendLine("অনুগ্রহ করে আপনার খাতায়/অ্যাপে আপডেট করে নেবেন।")
                        append("ধন্যবাদ — $senderBadge")
                    }
                    SmsTemplateType.FULL_STATEMENT -> buildString {
                        val netLine = when {
                            customerOwesPaisa > 0L ->
                                "আমার বর্তমান নিট বাকি: ${MoneyFormatter.formatPaisa(customerOwesPaisa, lang)}"
                            customerOwesPaisa < 0L ->
                                "আমার অগ্রিম জমা: ${MoneyFormatter.formatPaisa(-customerOwesPaisa, lang)}"
                            else ->
                                "নিট ব্যালেন্স: ৳ ০ (পরিশোধিত)"
                        }
                        appendLine("[ক্রেতা হিসাব বিবরণী • $senderBadge]")
                        appendLine("দোকান: $shopLabel")
                        appendLine("তারিখ: $dateStr")
                        appendLine("সর্বশেষ লেনদেন: $amtStr")
                        appendLine(netLine)
                        append("অনুগ্রহ করে আপনার খাতার সাথে মিলিয়ে দেখুন — $senderBadge")
                    }
                    SmsTemplateType.CUSTOMER_NOTICE -> buildString {
                        appendLine("[লেনদেন যাচাই অনুরোধ • $senderBadge]")
                        appendLine("আসসালামু আলাইকুম $shopLabel,")
                        appendLine("$dateStr তারিখের লেনদেন ($amtStr) হিসাবসাথীতে যুক্ত করেছি।")
                        appendLine(balanceLine)
                        append("অনুগ্রহ করে অ্যাপে যাচাই ও অনুমোদন করবেন — $senderBadge")
                    }
                }
            } else {
                when (templateType) {
                    SmsTemplateType.DUE_REMINDER -> buildString {
                        appendLine("[Customer Notice • $senderBadge]")
                        appendLine("Dear $shopLabel,")
                        appendLine("Date: $dateStr")
                        appendLine(balanceLine)
                        appendLine("Kindly tally this with your ledger.")
                        append("Thank you — $senderBadge")
                    }
                    SmsTemplateType.PAYMENT_RECEIPT -> buildString {
                        val remLine = when {
                            customerOwesPaisa > 0L ->
                                "Remaining Due: ${MoneyFormatter.formatPaisa(customerOwesPaisa, lang)}"
                            customerOwesPaisa < 0L ->
                                "Advance Balance: ${MoneyFormatter.formatPaisa(-customerOwesPaisa, lang)}"
                            else ->
                                "All dues settled (৳ 0)"
                        }
                        appendLine("[Payment Sent • $senderBadge]")
                        appendLine("Dear $shopLabel,")
                        appendLine("Time: $dateTimeStr")
                        appendLine("Amount Paid: $amtStr")
                        appendLine(remLine)
                        appendLine("Please update your records accordingly.")
                        append("Thank you — $senderBadge")
                    }
                    SmsTemplateType.FULL_STATEMENT -> buildString {
                        val netLine = when {
                            customerOwesPaisa > 0L ->
                                "My Net Due: ${MoneyFormatter.formatPaisa(customerOwesPaisa, lang)}"
                            customerOwesPaisa < 0L ->
                                "Advance Balance: ${MoneyFormatter.formatPaisa(-customerOwesPaisa, lang)}"
                            else ->
                                "Net Balance: ৳ 0 (Settled)"
                        }
                        appendLine("[Customer Statement • $senderBadge]")
                        appendLine("Shop: $shopLabel")
                        appendLine("Date: $dateStr")
                        appendLine("Latest Entry: $amtStr")
                        appendLine(netLine)
                        append("Kindly verify with your ledger — $senderBadge")
                    }
                    SmsTemplateType.CUSTOMER_NOTICE -> buildString {
                        appendLine("[Verification Request • $senderBadge]")
                        appendLine("Hello $shopLabel,")
                        appendLine("I recorded a transaction ($amtStr) on $dateStr in HisabSathi.")
                        appendLine(balanceLine)
                        append("Please review and approve in the app — $senderBadge")
                    }
                }
            }
        } else {
            val cleanShop = businessName.trim().ifEmpty {
                if (lang == AppLanguage.BN) "হিসাবসাথী দোকান" else "HisabSathi Shop"
            }
            val cleanShopPhone = businessPhone?.trim()?.takeIf { it.isNotBlank() }
            val shopHeaderSuffix = cleanShopPhone?.let { " • $it" } ?: ""
            val cleanParty = partyName.trim().ifEmpty {
                if (lang == AppLanguage.BN) "সম্মানিত গ্রাহক" else "Valued Customer"
            }
            // Positive = customer owes merchant; Negative = customer has advance deposit; Zero = settled
            val signedBalance = netSignedBalancePaisa ?: currentDuePaisa

            val bnDueLine = when {
                signedBalance > 0L -> "আপনার বর্তমান মোট বকেয়া: ${MoneyFormatter.formatPaisa(signedBalance, lang)}।"
                signedBalance < 0L -> "আপনার অগ্রিম জমা রয়েছে: ${MoneyFormatter.formatPaisa(-signedBalance, lang)}।"
                else -> "বর্তমান নিট বকেয়া: ৳ ০ (সকল হিসাব পরিশোধিত)।"
            }
            val bnNetLine = when {
                signedBalance > 0L -> "বর্তমান নিট বকেয়া: ${MoneyFormatter.formatPaisa(signedBalance, lang)}"
                signedBalance < 0L -> "বর্তমান অগ্রিম জমা: ${MoneyFormatter.formatPaisa(-signedBalance, lang)}"
                else -> "বর্তমান নিট ব্যালেন্স: ৳ ০ (পরিশোধিত)"
            }
            val enDueLine = when {
                signedBalance > 0L -> "Your current total due is ${MoneyFormatter.formatPaisa(signedBalance, lang)}."
                signedBalance < 0L -> "You have an advance deposit of ${MoneyFormatter.formatPaisa(-signedBalance, lang)}."
                else -> "Current Balance: ৳ 0 (All accounts settled)."
            }
            val enRemainingLine = when {
                signedBalance > 0L -> "Remaining Due: ${MoneyFormatter.formatPaisa(signedBalance, lang)}"
                signedBalance < 0L -> "Advance Deposit: ${MoneyFormatter.formatPaisa(-signedBalance, lang)}"
                else -> "Remaining Balance: ৳ 0 (Settled)"
            }

            if (lang == AppLanguage.BN) {
                when (templateType) {
                    SmsTemplateType.DUE_REMINDER -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix]")
                        appendLine("আসসালামু আলাইকুম $cleanParty,")
                        appendLine("তারিখ: $dateStr")
                        appendLine(bnDueLine)
                        if (signedBalance > 0L) {
                            appendLine("সুবিধামতো পরিশোধ করার জন্য অনুরোধ রইল।")
                        }
                        append("ধন্যবাদ — $cleanShop")
                    }
                    SmsTemplateType.PAYMENT_RECEIPT -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix — জমা রসিদ]")
                        appendLine("প্রিয় $cleanParty,")
                        appendLine("সময়: $dateTimeStr")
                        appendLine("জমা প্রাপ্তি: $amtStr")
                        appendLine(bnNetLine)
                        append("ধন্যবাদ — $cleanShop")
                    }
                    SmsTemplateType.FULL_STATEMENT -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix — হিসাব বিবরণী]")
                        appendLine("নাম: $cleanParty")
                        appendLine("তারিখ: $dateStr")
                        appendLine("সর্বশেষ লেনদেন: $amtStr")
                        appendLine(bnNetLine)
                        append("সঠিক হিসাবের জন্য সংরক্ষণ করুন — $cleanShop")
                    }
                    SmsTemplateType.CUSTOMER_NOTICE -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix — হিসাব বার্তা]")
                        appendLine("আসসালামু আলাইকুম $cleanParty,")
                        appendLine("$dateStr তারিখের লেনদেন ($amtStr) হিসাবসাথীতে যুক্ত করা হয়েছে।")
                        appendLine("$bnNetLine।")
                        append("অনুগ্রহ করে অ্যাপে যাচাই করুন — $cleanShop")
                    }
                }
            } else {
                when (templateType) {
                    SmsTemplateType.DUE_REMINDER -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix]")
                        appendLine("Dear $cleanParty,")
                        appendLine("Date: $dateStr")
                        appendLine(enDueLine)
                        if (signedBalance > 0L) {
                            appendLine("Kindly arrange payment at your convenience.")
                        }
                        append("Thank you — $cleanShop")
                    }
                    SmsTemplateType.PAYMENT_RECEIPT -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix — Payment Receipt]")
                        appendLine("Dear $cleanParty,")
                        appendLine("Time: $dateTimeStr")
                        appendLine("Amount Received: $amtStr")
                        appendLine(enRemainingLine)
                        append("Thank you — $cleanShop")
                    }
                    SmsTemplateType.FULL_STATEMENT -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix — Account Statement]")
                        appendLine("Name: $cleanParty")
                        appendLine("Date: $dateStr")
                        appendLine("Latest Entry: $amtStr")
                        appendLine(enRemainingLine.replace("Remaining Due", "Net Balance Due"))
                        append("Regards — $cleanShop")
                    }
                    SmsTemplateType.CUSTOMER_NOTICE -> buildString {
                        appendLine("[$cleanShop$shopHeaderSuffix — Ledger Notice]")
                        appendLine("Hello $cleanParty,")
                        appendLine("Your transaction ($amtStr) on $dateStr has been recorded in HisabSathi.")
                        appendLine("Current Net Balance: ${MoneyFormatter.formatPaisa(signedBalance, lang)}")
                        append("Please review in the app — $cleanShop")
                    }
                }
            }
        }
    }

    fun createSmsSendToIntent(phoneNumber: String, messageBody: String): Intent {
        val cleanPhone = MoneyFormatter.normalizeBdPhone(phoneNumber)
        val uri = Uri.parse("smsto:${Uri.encode(cleanPhone)}")
        return Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", messageBody)
        }
    }

    fun openSmsComposer(context: Context, phoneNumber: String, messageBody: String): Boolean {
        val intent = createSmsSendToIntent(phoneNumber, messageBody)
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun shareSmsText(context: Context, title: String, messageBody: String): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, messageBody)
        }
        val chooser = Intent.createChooser(sendIntent, title)
        if (context !is android.app.Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun copyToClipboard(context: Context, label: String, text: String): Boolean {
        return runCatching {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            manager.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        }.getOrDefault(false)
    }
}
