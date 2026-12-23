package com.example.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.local.PharmacySettings
import com.example.data.local.Sale
import com.example.data.repository.PurchaseDetailsData
import com.example.data.repository.SaleReceiptData
import com.example.ui.i18n.formatDateTime
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class ExportManager(private val context: Context) {

    private fun exportsDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    private fun shareFile(file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun generateThermalReceiptPdf(receipt: SaleReceiptData, settings: PharmacySettings): File {
        val widthPt = if (settings.thermalWidthMm == 58) 164 else 226
        val lineHeight = 14
        val estimatedHeight = 280 + (receipt.items.size * 28)
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(widthPt, estimatedHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val centerPaint = Paint().apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = if (settings.thermalWidthMm == 58) 9.5f else 11.5f
        }
        val bodyPaint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = true
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textSize = if (settings.thermalWidthMm == 58) 7.5f else 8.5f
        }
        val boldPaint = Paint(bodyPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val rightPaint = Paint(bodyPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val rightBold = Paint(boldPaint).apply {
            textAlign = Paint.Align.RIGHT
        }

        val cx = widthPt / 2f
        val pad = 8f
        var y = 20f
        canvas.drawText(settings.pharmacyName, cx, y, centerPaint); y += 12f
        val subCenter = Paint(bodyPaint).apply { textAlign = Paint.Align.CENTER; textSize = 7f }
        canvas.drawText(settings.pharmacyAddress.take(36), cx, y, subCenter); y += 10f
        canvas.drawText("Tel: ${settings.pharmacyPhone}", cx, y, subCenter); y += 10f
        canvas.drawText("Lic: ${settings.licenseNo}", cx, y, subCenter); y += 10f
        drawDivider(canvas, pad, widthPt - pad, y); y += 12f

        val s = receipt.sale
        canvas.drawText("INV: ${s.invoiceNo}", pad, y, boldPaint)
        canvas.drawText(formatDateTime(s.saleDate), widthPt - pad, y, rightPaint); y += lineHeight
        canvas.drawText("Customer: ${s.customerName.take(24)}", pad, y, bodyPaint); y += lineHeight
        canvas.drawText("Staff: ${s.createdBy.take(22)}", pad, y, bodyPaint); y += 10f
        drawDivider(canvas, pad, widthPt - pad, y); y += 12f

        canvas.drawText("Item / Batch", pad, y, boldPaint)
        canvas.drawText("Total", widthPt - pad, y, rightBold); y += 11f
        drawDivider(canvas, pad, widthPt - pad, y); y += 12f

        receipt.items.forEach { item ->
            val uTag = if (item.isPieceMode) "pc" else "pack"
            val dTag = if (item.doseNote.isNotBlank()) " (${item.doseNote})" else ""
            canvas.drawText(item.medicineName.take(26), pad, y, boldPaint)
            canvas.drawText("Tk ${"%.2f".format(item.lineTotal)}", widthPt - pad, y, rightBold)
            y += 11f
            canvas.drawText("B:${item.batchNo}  ${item.qty}$uTag x ${"%.2f".format(item.unitPrice)}$dTag", pad, y, bodyPaint)
            y += 13f
        }

        drawDivider(canvas, pad, widthPt - pad, y); y += 12f
        row(canvas, pad, widthPt - pad, y, "Subtotal", "Tk ${"%.2f".format(s.subtotal)}", bodyPaint, rightPaint); y += 12f
        if (s.discountAmount > 0) {
            row(canvas, pad, widthPt - pad, y, "Discount", "-Tk ${"%.2f".format(s.discountAmount)}", bodyPaint, rightPaint); y += 12f
        }
        if (s.vatAmount > 0) {
            row(canvas, pad, widthPt - pad, y, "VAT", "Tk ${"%.2f".format(s.vatAmount)}", bodyPaint, rightPaint); y += 12f
        }
        row(canvas, pad, widthPt - pad, y, "NET TOTAL", "Tk ${"%.2f".format(s.netTotal)}", boldPaint, rightBold); y += 14f

        if (s.cashPaid > 0) { row(canvas, pad, widthPt - pad, y, "Cash", "Tk ${"%.2f".format(s.cashPaid)}", bodyPaint, rightPaint); y += 11f }
        if (s.bkashPaid > 0) { row(canvas, pad, widthPt - pad, y, "bKash", "Tk ${"%.2f".format(s.bkashPaid)}", bodyPaint, rightPaint); y += 11f }
        if (s.nagadPaid > 0) { row(canvas, pad, widthPt - pad, y, "Nagad", "Tk ${"%.2f".format(s.nagadPaid)}", bodyPaint, rightPaint); y += 11f }
        if (s.dueAmount > 0) { row(canvas, pad, widthPt - pad, y, "DUE", "Tk ${"%.2f".format(s.dueAmount)}", boldPaint, rightBold); y += 12f }
        if (s.changeAmount > 0) { row(canvas, pad, widthPt - pad, y, "Change", "Tk ${"%.2f".format(s.changeAmount)}", bodyPaint, rightPaint); y += 12f }

        drawDivider(canvas, pad, widthPt - pad, y); y += 14f
        canvas.drawText(settings.receiptFooter.take(40), cx, y, subCenter); y += 11f
        canvas.drawText("Powered by MediDesk", cx, y, subCenter)

        doc.finishPage(page)
        val outFile = File(exportsDir(), "${s.invoiceNo}_${settings.thermalWidthMm}mm.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    private fun drawDivider(c: Canvas, x1: Float, x2: Float, y: Float) {
        val p = Paint().apply { color = Color.DKGRAY; strokeWidth = 0.7f }
        c.drawLine(x1, y, x2, y, p)
    }

    private fun row(c: Canvas, x1: Float, x2: Float, y: Float, label: String, value: String, lp: Paint, rp: Paint) {
        c.drawText(label, x1, y, lp)
        c.drawText(value, x2, y, rp)
    }

    fun shareReceiptPdf(receipt: SaleReceiptData, settings: PharmacySettings) {
        val file = generateThermalReceiptPdf(receipt, settings)
        shareFile(file, "application/pdf", "Share Receipt ${receipt.sale.invoiceNo}")
    }

    fun printReceiptPdf(activity: Activity, receipt: SaleReceiptData, settings: PharmacySettings) {
        if (activity.isFinishing || activity.isDestroyed) return
        val file = generateThermalReceiptPdf(receipt, settings)
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled(); return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                val pfd = destination ?: run {
                    callback?.onWriteFailed("Print destination unavailable")
                    return
                }
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(pfd.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        printManager.print("MediDesk_${receipt.sale.invoiceNo}", adapter, PrintAttributes.Builder().build())
    }

    fun shareReportPdf(
        title: String,
        periodLabel: String,
        settings: PharmacySettings,
        summaryLines: List<Pair<String, String>>,
        sales: List<Sale>
    ) {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val hPaint = Paint().apply { color = Color.rgb(11, 110, 79); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val subPaint = Paint().apply { color = Color.DKGRAY; textSize = 11f; isAntiAlias = true }
        val bodyPaint = Paint().apply { color = Color.BLACK; textSize = 10.5f; isAntiAlias = true }
        val boldPaint = Paint(bodyPaint).apply { typeface = Typeface.DEFAULT_BOLD }
        val rightPaint = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }

        var y = 48f
        c.drawText("${settings.pharmacyName} — $title", 36f, y, hPaint); y += 20f
        c.drawText("${settings.pharmacyAddress} • Lic: ${settings.licenseNo}", 36f, y, subPaint); y += 15f
        c.drawText("Period: $periodLabel  |  Generated: ${formatDateTime(System.currentTimeMillis())}", 36f, y, subPaint); y += 20f
        drawDivider(c, 36f, 559f, y); y += 22f

        summaryLines.forEach { (k, v) ->
            c.drawText(k, 42f, y, boldPaint)
            c.drawText(v, 550f, y, rightPaint)
            y += 18f
        }
        y += 12f
        drawDivider(c, 36f, 559f, y); y += 20f
        c.drawText("Recent Invoices", 36f, y, boldPaint); y += 16f

        sales.take(28).forEach { s ->
            if (y > 800f) return@forEach
            c.drawText("${s.invoiceNo}  ${formatDateTime(s.saleDate)}  ${s.customerName.take(18)}", 36f, y, bodyPaint)
            c.drawText("Net: Tk ${"%.0f".format(s.netTotal)} | Due: Tk ${"%.0f".format(s.dueAmount)} | Profit: Tk ${"%.0f".format(s.grossProfit)}", 555f, y, rightPaint)
            y += 15f
        }

        doc.finishPage(page)
        val out = File(exportsDir(), "MediDesk_Report_${periodLabel.replace(" ", "_")}.pdf")
        FileOutputStream(out).use { doc.writeTo(it) }
        doc.close()
        shareFile(out, "application/pdf", "Share PDF Report")
    }

    fun shareSalesCsv(periodLabel: String, sales: List<Sale>) {
        val sb = StringBuilder()
        sb.appendLine("InvoiceNo,Date,Customer,Subtotal,Discount,VAT,NetTotal,CashPaid,bKashPaid,NagadPaid,DueAmount,Cost,GrossProfit,Status,Staff")
        sales.forEach { s ->
            val cust = s.customerName.replace(",", " ")
            sb.appendLine("${s.invoiceNo},${formatDateTime(s.saleDate).replace(",", " ")},$cust,${s.subtotal},${s.discountAmount},${s.vatAmount},${s.netTotal},${s.cashPaid},${s.bkashPaid},${s.nagadPaid},${s.dueAmount},${s.totalCost},${s.grossProfit},${s.status},${s.createdBy}")
        }
        val out = File(exportsDir(), "MediDesk_Sales_${periodLabel.replace(" ", "_")}.csv")
        out.writeText(sb.toString())
        shareFile(out, "text/csv", "Export CSV / Excel")
    }

    fun generatePurchaseInvoiceA4Pdf(details: PurchaseDetailsData, settings: PharmacySettings): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val rightX = pageWidth - margin
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val hPaint = Paint().apply { color = Color.rgb(11, 110, 79); textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val subPaint = Paint().apply { color = Color.DKGRAY; textSize = 10f; isAntiAlias = true }
        val boldPaint = Paint().apply { color = Color.BLACK; textSize = 10.5f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val bodyPaint = Paint().apply { color = Color.BLACK; textSize = 9.5f; isAntiAlias = true }
        val rightBold = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightBody = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }

        var y = 48f
        c.drawText(settings.pharmacyName, margin, y, hPaint)
        c.drawText("PURCHASE INVOICE", rightX, y, rightBold); y += 16f
        c.drawText("${settings.pharmacyAddress} • Tel: ${settings.pharmacyPhone} • Lic: ${settings.licenseNo}", margin, y, subPaint); y += 14f
        drawDivider(c, margin, rightX, y); y += 18f

        val p = details.purchase
        c.drawText("Invoice No: ${p.invoiceNo}", margin, y, boldPaint)
        c.drawText("Date: ${formatDateTime(p.purchaseDate)}", rightX, y, rightBody); y += 15f
        c.drawText("Supplier: ${p.supplierName}", margin, y, bodyPaint)
        c.drawText("Status: ${p.status}", rightX, y, rightBold); y += 14f
        c.drawText("Payment: ${p.paymentMethod} • Prepared By: ${p.createdBy}", margin, y, bodyPaint); y += 18f

        drawDivider(c, margin, rightX, y); y += 15f
        c.drawText("Medicine / Batch / Expiry", margin, y, boldPaint)
        c.drawText("Qty (u)", 340f, y, rightBold)
        c.drawText("Rate/u", 425f, y, rightBold)
        c.drawText("Line Total", rightX, y, rightBold); y += 10f
        drawDivider(c, margin, rightX, y); y += 16f

        details.items.forEach { item ->
            if (y > 750f) return@forEach
            val unitRate = if (item.purchaseRatePerUnit > 0.0) item.purchaseRatePerUnit else item.purchasePrice
            c.drawText(item.medicineName.take(34), margin, y, boldPaint)
            c.drawText(item.qty.toString(), 340f, y, rightBody)
            c.drawText("Tk ${"%.2f".format(unitRate)}", 425f, y, rightBody)
            c.drawText("Tk ${"%.2f".format(item.lineTotal)}", rightX, y, rightBold)
            y += 12f
            c.drawText("Batch: ${item.batchNo}   Exp: ${item.expiryDate}${if (item.returnedQty > 0) "   Returned: ${item.returnedQty}" else ""}", margin + 6f, y, subPaint)
            y += 16f
        }

        drawDivider(c, margin, rightX, y); y += 18f
        val gross = details.items.sumOf { it.lineTotal }
        row(c, 340f, rightX, y, "Subtotal", "Tk ${"%.2f".format(gross)}", bodyPaint, rightBody); y += 15f
        if (p.discountAmount > 0.0) {
            row(c, 340f, rightX, y, "Discount", "-Tk ${"%.2f".format(p.discountAmount)}", bodyPaint, rightBody); y += 15f
        }
        row(c, 340f, rightX, y, "NET INVOICE AMOUNT", "Tk ${"%.2f".format(p.totalAmount)}", boldPaint, rightBold); y += 16f
        row(c, 340f, rightX, y, "Paid (${p.paymentMethod})", "Tk ${"%.2f".format(p.paidAmount)}", bodyPaint, rightBody); y += 14f
        row(c, 340f, rightX, y, "Due Balance", "Tk ${"%.2f".format(p.dueAmount)}", boldPaint, rightBold); y += 22f
        if (p.note.isNotBlank()) {
            c.drawText("Note: ${p.note.take(80)}", margin, y, subPaint); y += 18f
        }
        c.drawText("Generated by MediDesk • ${formatDateTime(System.currentTimeMillis())}", margin, 810f, subPaint)

        doc.finishPage(page)
        val out = File(exportsDir(), "Purchase_${p.invoiceNo.replace(Regex("[^a-zA-Z0-9_-]"), "_")}_A4.pdf")
        FileOutputStream(out).use { doc.writeTo(it) }
        doc.close()
        return out
    }

    fun sharePurchaseInvoicePdf(details: PurchaseDetailsData, settings: PharmacySettings) {
        val file = generatePurchaseInvoiceA4Pdf(details, settings)
        shareFile(file, "application/pdf", "Share Purchase Invoice ${details.purchase.invoiceNo}")
    }

    fun printPurchaseInvoiceA4(activity: Activity, details: PurchaseDetailsData, settings: PharmacySettings) {
        if (activity.isFinishing || activity.isDestroyed) return
        val file = generatePurchaseInvoiceA4Pdf(details, settings)
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled(); return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                val pfd = destination ?: run {
                    callback?.onWriteFailed("Print destination unavailable")
                    return
                }
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(pfd.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        val attrs = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
        printManager.print("MediDesk_Purchase_${details.purchase.invoiceNo}", adapter, attrs)
    }

    fun sharePurchaseReportPdf(
        title: String,
        periodLabel: String,
        settings: PharmacySettings,
        summaryLines: List<Pair<String, String>>,
        rows: List<List<String>>
    ) {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val hPaint = Paint().apply { color = Color.rgb(11, 110, 79); textSize = 17f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val subPaint = Paint().apply { color = Color.DKGRAY; textSize = 10f; isAntiAlias = true }
        val bodyPaint = Paint().apply { color = Color.BLACK; textSize = 9.5f; isAntiAlias = true }
        val boldPaint = Paint(bodyPaint).apply { typeface = Typeface.DEFAULT_BOLD }
        val rightPaint = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }

        var y = 46f
        c.drawText("${settings.pharmacyName} — $title", 36f, y, hPaint); y += 18f
        c.drawText("Period: $periodLabel  |  Generated: ${formatDateTime(System.currentTimeMillis())}", 36f, y, subPaint); y += 16f
        drawDivider(c, 36f, 559f, y); y += 20f

        summaryLines.forEach { (k, v) ->
            c.drawText(k, 40f, y, boldPaint)
            c.drawText(v, 555f, y, rightPaint)
            y += 16f
        }
        y += 10f
        drawDivider(c, 36f, 559f, y); y += 18f
        rows.take(36).forEach { cols ->
            if (y > 805f) return@forEach
            val left = cols.dropLast(1).joinToString("  |  ").take(68)
            val right = "Tk ${cols.lastOrNull().orEmpty()}"
            c.drawText(left, 36f, y, bodyPaint)
            c.drawText(right, 555f, y, rightPaint)
            y += 15f
        }

        doc.finishPage(page)
        val safeName = periodLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val out = File(exportsDir(), "MediDesk_PurchaseReport_$safeName.pdf")
        FileOutputStream(out).use { doc.writeTo(it) }
        doc.close()
        shareFile(out, "application/pdf", "Share Purchase Report PDF")
    }

    fun sharePurchaseReportCsv(title: String, periodLabel: String, headers: List<String>, rows: List<List<String>>) {
        val sb = StringBuilder()
        sb.appendLine(headers.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
        rows.forEach { r ->
            sb.appendLine(r.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
        }
        val safeName = "${title}_$periodLabel".replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val out = File(exportsDir(), "MediDesk_$safeName.csv")
        out.writeText(sb.toString())
        shareFile(out, "text/csv", "Export Purchase CSV / Excel")
    }

    fun shareJsonBackup(jsonContent: String) {
        val out = File(exportsDir(), "MediDesk_Backup_${System.currentTimeMillis() / 1000}.json")
        out.writeText(jsonContent)
        shareFile(out, "application/json", "Share JSON Backup")
    }
}
