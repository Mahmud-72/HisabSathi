package com.example.util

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
        dateMs: Long
    ): String {
        val dateStr = MoneyFormatter.formatDate(dateMs, lang)
        val amtStr = MoneyFormatter.formatPaisa(amountPaisa, lang)
        val dueStr = MoneyFormatter.formatPaisa(currentDuePaisa, lang)

        return if (lang == AppLanguage.BN) {
            when (templateType) {
                SmsTemplateType.DUE_REMINDER ->
                    "প্রিয় $partyName,\n$businessName-এ $dateStr তারিখ পর্যন্ত আপনার মোট বকেয়া $dueStr। সুবিধামতো পরিশোধ করার অনুরোধ রইল। ধন্যবাদ।"
                SmsTemplateType.PAYMENT_RECEIPT ->
                    "প্রিয় $partyName,\n$dateStr তারিখে $businessName-এ আপনার জমা $amtStr গ্রহণ করা হয়েছে। বর্তমান বকেয়া: $dueStr। ধন্যবাদ।"
                SmsTemplateType.FULL_STATEMENT ->
                    "হিসাব বিবরণী ($businessName)\nনাম: $partyName\nতারিখ: $dateStr\nশেষ লেনদেন: $amtStr\nবর্তমান নিট বকেয়া: $dueStr।"
                SmsTemplateType.CUSTOMER_NOTICE ->
                    "আসসালামু আলাইকুম $partyName,\nআমি $businessName থেকে বলছি। $dateStr তারিখের লেনদেন ($amtStr) হিসাবসাথী অ্যাপে পাঠানো হয়েছে; বর্তমান ব্যালেন্স $dueStr। অনুগ্রহ করে অ্যাপে যাচাই করুন।"
            }
        } else {
            when (templateType) {
                SmsTemplateType.DUE_REMINDER ->
                    "Dear $partyName, your current due at $businessName as of $dateStr is $dueStr. Please pay at your convenience. Thank you."
                SmsTemplateType.PAYMENT_RECEIPT ->
                    "Dear $partyName, received $amtStr at $businessName on $dateStr. Remaining balance: $dueStr. Thank you."
                SmsTemplateType.FULL_STATEMENT ->
                    "Statement ($businessName)\nName: $partyName\nDate: $dateStr\nLast Entry: $amtStr\nCurrent Balance: $dueStr."
                SmsTemplateType.CUSTOMER_NOTICE ->
                    "Hello $partyName, I have sent a ledger entry ($amtStr) on $dateStr in HisabSathi (Balance: $dueStr). Please review and approve in the app."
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
}
