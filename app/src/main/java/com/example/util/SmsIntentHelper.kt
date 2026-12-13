package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.MoneyFormatter

enum class SmsTemplateType {
    DUE_REMINDER,
    PAYMENT_RECEIPT,
    FULL_STATEMENT,
    CUSTOMER_NOTICE
}

object SmsIntentHelper {

    fun buildMessage(
        templateType: SmsTemplateType,
        lang: AppLanguage,
        businessName: String,
        partyName: String,
        amountPaisa: Long,
        currentDuePaisa: Long,
        dateMs: Long,
        businessPhone: String? = null
    ): String {
        val cleanShop = businessName.trim().ifEmpty {
            if (lang == AppLanguage.BN) "হিসাবসাথী দোকান" else "HisabSathi Shop"
        }
        val cleanShopPhone = businessPhone?.trim()?.takeIf { it.isNotBlank() }
        val shopHeaderSuffix = cleanShopPhone?.let { " • $it" } ?: ""
        val cleanParty = partyName.trim().ifEmpty {
            if (lang == AppLanguage.BN) "সম্মানিত গ্রাহক" else "Valued Customer"
        }
        val dateStr = MoneyFormatter.formatDate(dateMs, lang)
        val dateTimeStr = MoneyFormatter.formatDateTime(dateMs, lang)
        val amtStr = MoneyFormatter.formatPaisa(amountPaisa, lang)
        val dueStr = MoneyFormatter.formatPaisa(currentDuePaisa, lang)

        return if (lang == AppLanguage.BN) {
            when (templateType) {
                SmsTemplateType.DUE_REMINDER -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix]")
                    appendLine("আসসালামু আলাইকুম $cleanParty,")
                    appendLine("তারিখ: $dateStr")
                    appendLine("আপনার বর্তমান মোট বকেয়া: $dueStr।")
                    appendLine("সুবিধামতো পরিশোধ করার জন্য অনুরোধ রইল।")
                    append("ধন্যবাদ — $cleanShop")
                }
                SmsTemplateType.PAYMENT_RECEIPT -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix — জমা রসিদ]")
                    appendLine("প্রিয় $cleanParty,")
                    appendLine("সময়: $dateTimeStr")
                    appendLine("জমা প্রাপ্তি: $amtStr")
                    appendLine("বর্তমান নিট বকেয়া: $dueStr")
                    append("ধন্যবাদ — $cleanShop")
                }
                SmsTemplateType.FULL_STATEMENT -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix — হিসাব বিবরণী]")
                    appendLine("নাম: $cleanParty")
                    appendLine("তারিখ: $dateStr")
                    appendLine("সর্বশেষ লেনদেন: $amtStr")
                    appendLine("বর্তমান নিট বকেয়া: $dueStr")
                    append("সঠিক হিসাবের জন্য সংরক্ষণ করুন — $cleanShop")
                }
                SmsTemplateType.CUSTOMER_NOTICE -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix — হিসাব বার্তা]")
                    appendLine("আসসালামু আলাইকুম $cleanParty,")
                    appendLine("$dateStr তারিখের লেনদেন ($amtStr) হিসাবসাথীতে যুক্ত করা হয়েছে।")
                    appendLine("বর্তমান নিট ব্যালেন্স: $dueStr।")
                    append("অনুগ্রহ করে অ্যাপে যাচাই করুন — $cleanShop")
                }
            }
        } else {
            when (templateType) {
                SmsTemplateType.DUE_REMINDER -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix]")
                    appendLine("Dear $cleanParty,")
                    appendLine("Date: $dateStr")
                    appendLine("Your current total due is $dueStr.")
                    appendLine("Kindly arrange payment at your convenience.")
                    append("Thank you — $cleanShop")
                }
                SmsTemplateType.PAYMENT_RECEIPT -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix — Payment Receipt]")
                    appendLine("Dear $cleanParty,")
                    appendLine("Time: $dateTimeStr")
                    appendLine("Amount Received: $amtStr")
                    appendLine("Remaining Due: $dueStr")
                    append("Thank you — $cleanShop")
                }
                SmsTemplateType.FULL_STATEMENT -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix — Account Statement]")
                    appendLine("Name: $cleanParty")
                    appendLine("Date: $dateStr")
                    appendLine("Latest Entry: $amtStr")
                    appendLine("Net Balance Due: $dueStr")
                    append("Regards — $cleanShop")
                }
                SmsTemplateType.CUSTOMER_NOTICE -> buildString {
                    appendLine("[$cleanShop$shopHeaderSuffix — Ledger Notice]")
                    appendLine("Hello $cleanParty,")
                    appendLine("Your transaction ($amtStr) on $dateStr has been recorded in HisabSathi.")
                    appendLine("Current Net Balance: $dueStr")
                    append("Please review in the app — $cleanShop")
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
