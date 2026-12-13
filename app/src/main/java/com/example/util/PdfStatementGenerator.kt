package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.MoneyFormatter
import com.example.domain.HistoryTimelineItem
import com.example.domain.HistoryTimelineResult
import java.io.File
import java.io.FileOutputStream

data class StatementLine(
    val dateEpochMs: Long,
    val title: String,
    val note: String?,
    val amountText: String
)

object PdfStatementGenerator {

    fun generateAndShareStatement(
        context: Context,
        lang: AppLanguage,
        title: String,
        subtitle: String,
        summaryLines: List<Pair<String, String>>,
        rows: List<StatementLine>
    ): Result<Unit> {
        return runCatching {
            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas

            val titlePaint = Paint().apply {
                color = Color.parseColor("#0E7C5B")
                textSize = 20f
                isFakeBoldText = true
            }
            val subPaint = Paint().apply {
                color = Color.parseColor("#122019")
                textSize = 13f
            }
            val labelPaint = Paint().apply {
                color = Color.parseColor("#4D5E55")
                textSize = 11f
            }
            val boldPaint = Paint().apply {
                color = Color.parseColor("#122019")
                textSize = 12f
                isFakeBoldText = true
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#E0DDD2")
                strokeWidth = 1f
            }

            var y = 48f
            canvas.drawText(title, 40f, y, titlePaint)
            y += 22f
            canvas.drawText(subtitle, 40f, y, subPaint)
            y += 18f
            canvas.drawText(
                (if (lang == AppLanguage.BN) "তৈরির তারিখ: " else "Generated: ") +
                    MoneyFormatter.formatDateTime(System.currentTimeMillis(), lang),
                40f,
                y,
                labelPaint
            )
            y += 18f
            canvas.drawLine(40f, y, pageWidth - 40f, y, linePaint)
            y += 20f

            for ((k, v) in summaryLines) {
                canvas.drawText(k, 40f, y, labelPaint)
                canvas.drawText(v, 300f, y, boldPaint)
                y += 18f
            }
            y += 8f
            canvas.drawLine(40f, y, pageWidth - 40f, y, linePaint)
            y += 22f

            for (row in rows) {
                if (y > pageHeight - 60) {
                    pdf.finishPage(page)
                    pageNum++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = 48f
                }
                val dateText = MoneyFormatter.formatDate(row.dateEpochMs, lang)
                canvas.drawText(dateText, 40f, y, labelPaint)
                canvas.drawText(row.title.take(36), 135f, y, boldPaint)
                canvas.drawText(row.amountText, 430f, y, boldPaint)
                y += 16f
                if (!row.note.isNullOrBlank()) {
                    canvas.drawText(row.note.take(65), 135f, y, labelPaint)
                    y += 14f
                }
                canvas.drawLine(40f, y, pageWidth - 40f, y, linePaint)
                y += 16f
            }

            pdf.finishPage(page)

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "hisabsathi_statement_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { out -> pdf.writeTo(out) }
            pdf.close()

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, title)
            if (context !is android.app.Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun shareJsonBackup(context: Context, jsonText: String, title: String): Result<Unit> {
        return runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "hisabsathi_backup_${System.currentTimeMillis()}.json")
            file.writeText(jsonText, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, title)
            if (context !is android.app.Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun generateAndShareHistoryPdf(
        context: Context,
        lang: AppLanguage,
        businessName: String,
        businessPhone: String?,
        timeline: HistoryTimelineResult
    ): Result<Unit> {
        return runCatching {
            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas

            val titlePaint = Paint().apply {
                color = Color.parseColor("#0E7C5B")
                textSize = 18f
                isFakeBoldText = true
            }
            val subPaint = Paint().apply {
                color = Color.parseColor("#122019")
                textSize = 12f
            }
            val labelPaint = Paint().apply {
                color = Color.parseColor("#4D5E55")
                textSize = 10.5f
            }
            val boldPaint = Paint().apply {
                color = Color.parseColor("#122019")
                textSize = 11.5f
                isFakeBoldText = true
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#E0DDD2")
                strokeWidth = 1f
            }

            var y = 46f
            fun ensureSpace(needed: Float) {
                if (y + needed > pageHeight - 44f) {
                    pdf.finishPage(page)
                    pageNum++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = 46f
                }
            }

            val reportTitle = if (lang == AppLanguage.BN) {
                "$businessName — দৈনিক হিস্ট্রি ও SMS রিপোর্ট"
            } else {
                "$businessName — Daily History & SMS Report"
            }
            val phoneLine = businessPhone?.trim()?.takeIf { it.isNotBlank() }?.let { " | $it" } ?: ""
            canvas.drawText(reportTitle.take(60), 40f, y, titlePaint)
            y += 20f
            canvas.drawText(
                (if (lang == AppLanguage.BN) "তৈরি: " else "Generated: ") +
                    MoneyFormatter.formatDateTime(System.currentTimeMillis(), lang) + phoneLine,
                40f,
                y,
                labelPaint
            )
            y += 16f
            canvas.drawText(
                if (lang == AppLanguage.BN) {
                    "মোট এন্ট্রি: ${timeline.summary.totalEvents} | SMS: ${timeline.summary.smsCount} | আয়: ${MoneyFormatter.formatPaisa(timeline.summary.totalInflowPaisa, lang)} | ব্যয়: ${MoneyFormatter.formatPaisa(timeline.summary.totalOutflowPaisa, lang)}"
                } else {
                    "Entries: ${timeline.summary.totalEvents} | SMS: ${timeline.summary.smsCount} | Inflow: ${MoneyFormatter.formatPaisa(timeline.summary.totalInflowPaisa, lang)} | Outflow: ${MoneyFormatter.formatPaisa(timeline.summary.totalOutflowPaisa, lang)}"
                },
                40f,
                y,
                boldPaint
            )
            y += 14f
            canvas.drawLine(40f, y, pageWidth - 40f, y, linePaint)
            y += 18f

            for (day in timeline.dayGroups) {
                ensureSpace(34f)
                canvas.drawText(
                    "${MoneyFormatter.formatDate(day.dayStartMs, lang)} (${day.items.size})",
                    40f,
                    y,
                    titlePaint.apply { textSize = 13.5f }
                )
                y += 18f

                for (item in day.items) {
                    val timeStr = MoneyFormatter.formatDateTime(item.timestampMs, lang)
                    when (item) {
                        is HistoryTimelineItem.SmsLogItem -> {
                            val sms = item.entity
                            ensureSpace(36f)
                            canvas.drawText(
                                "[SMS] ${sms.partyName} (${sms.phoneNumber}) • $timeStr".take(76),
                                44f,
                                y,
                                boldPaint
                            )
                            y += 14f
                            val wrappedLines = sms.messageBody.lines().flatMap { rawLine ->
                                if (rawLine.isEmpty()) listOf("") else rawLine.chunked(74)
                            }
                            for (line in wrappedLines) {
                                ensureSpace(14f)
                                canvas.drawText(line, 54f, y, subPaint)
                                y += 13f
                            }
                        }
                        is HistoryTimelineItem.LedgerTxItem -> {
                            ensureSpace(26f)
                            val amt = MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang)
                            canvas.drawText("${item.title} ($timeStr)".take(56), 44f, y, boldPaint)
                            canvas.drawText(amt, 445f, y, boldPaint)
                            y += 14f
                            if (item.subtitle.isNotBlank()) {
                                ensureSpace(14f)
                                canvas.drawText(item.subtitle.take(76), 54f, y, labelPaint)
                                y += 13f
                            }
                        }
                        is HistoryTimelineItem.SharedTxItem -> {
                            ensureSpace(26f)
                            val amt = MoneyFormatter.formatPaisa(item.entity.amountPaisa, lang)
                            canvas.drawText("${item.title} ($timeStr)".take(56), 44f, y, boldPaint)
                            canvas.drawText(amt, 445f, y, boldPaint)
                            y += 14f
                            if (item.subtitle.isNotBlank()) {
                                ensureSpace(14f)
                                canvas.drawText(item.subtitle.take(76), 54f, y, labelPaint)
                                y += 13f
                            }
                        }
                        is HistoryTimelineItem.StockMovementItem -> {
                            ensureSpace(20f)
                            val sign = if (item.isStockIn) "+" else "-"
                            canvas.drawText("${item.title}: $sign${item.entity.qtyDelta} ${item.unit} • $timeStr".take(76), 44f, y, subPaint)
                            y += 14f
                        }
                        is HistoryTimelineItem.AuditLogItem -> {
                            ensureSpace(20f)
                            canvas.drawText("[Audit] ${item.title}: ${item.subtitle}".take(76), 44f, y, labelPaint)
                            y += 14f
                        }
                    }
                    ensureSpace(10f)
                    canvas.drawLine(44f, y, pageWidth - 44f, y, linePaint)
                    y += 12f
                }
                y += 6f
            }

            pdf.finishPage(page)

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "hisabsathi_history_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { out -> pdf.writeTo(out) }
            pdf.close()

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, reportTitle)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, reportTitle)
            if (context !is android.app.Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }
}
