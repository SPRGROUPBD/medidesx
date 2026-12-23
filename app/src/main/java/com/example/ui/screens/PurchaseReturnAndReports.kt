package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.data.repository.PurchaseReturnLineRequest
import com.example.ui.components.EmptyStateView
import com.example.ui.i18n.formatDateTime
import com.example.ui.i18n.formatIsoDate
import com.example.ui.i18n.formatTaka
import com.example.ui.theme.*
import java.util.Calendar
import java.util.Locale

private fun fmtNum(v: Double): String = if (v <= 0.0) "" else "%.2f".format(Locale.US, v).trimEnd('0').trimEnd('.')

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseReturnSection(
    isBn: Boolean,
    purchases: List<Purchase>,
    purchaseItems: List<PurchaseItem>,
    purchaseReturns: List<PurchaseReturn>,
    preselectedPurchaseId: Long?,
    onClearPreselect: () -> Unit,
    onProcessReturn: (
        originalPurchaseId: Long,
        returnInvoiceNo: String,
        returnDate: Long,
        reason: String,
        lines: List<PurchaseReturnLineRequest>,
        onDone: () -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val eligiblePurchases = remember(purchases) {
        purchases.filter { it.status != "CANCELLED" && it.status != "RETURNED" }
    }
    var selectedPurchaseId by remember(preselectedPurchaseId, eligiblePurchases) {
        mutableStateOf(
            preselectedPurchaseId?.takeIf { id -> eligiblePurchases.any { it.id == id } }
                ?: eligiblePurchases.firstOrNull()?.id
        )
    }
    LaunchedEffect(preselectedPurchaseId) {
        if (preselectedPurchaseId != null) onClearPreselect()
    }

    var invExpanded by remember { mutableStateOf(false) }
    var returnDate by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var returnInvNo by remember(purchaseReturns.size) { mutableStateOf("PR-${1001 + purchaseReturns.size}") }
    var reason by remember { mutableStateOf("") }
    var isFullReturn by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }

    val selectedPurchase = eligiblePurchases.firstOrNull { it.id == selectedPurchaseId }
    val originalItems = remember(selectedPurchaseId, purchaseItems) {
        purchaseItems.filter { it.purchaseId == selectedPurchaseId }
    }

    // Map of purchaseItemId -> (qtyStr, rateStr)
    val returnQtyMap = remember(selectedPurchaseId) { mutableStateMapOf<Long, String>() }
    val returnRateMap = remember(selectedPurchaseId) { mutableStateMapOf<Long, String>() }

    LaunchedEffect(selectedPurchaseId, originalItems) {
        originalItems.forEach { item ->
            if (!returnRateMap.containsKey(item.id)) {
                val unitRate = if (item.purchaseRatePerUnit > 0.0) item.purchaseRatePerUnit else item.purchasePrice
                returnRateMap[item.id] = fmtNum(unitRate)
            }
            if (!returnQtyMap.containsKey(item.id)) {
                returnQtyMap[item.id] = "0"
            }
        }
        isFullReturn = false
    }

    fun availableFor(item: PurchaseItem): Int {
        val totalUnits = if (item.purchaseRatePerUnit > 0.0) item.qty else item.qty * item.unitsPerBox.coerceAtLeast(1)
        return (totalUnits - item.returnedQty).coerceAtLeast(0)
    }

    val totalReturnAmount = originalItems.sumOf { item ->
        val q = (returnQtyMap[item.id]?.toIntOrNull() ?: 0).coerceIn(0, availableFor(item))
        val r = (returnRateMap[item.id]?.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        q * r
    }
    val totalReturnUnits = originalItems.sumOf { item ->
        (returnQtyMap[item.id]?.toIntOrNull() ?: 0).coerceIn(0, availableFor(item))
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (isBn) "ক্রয় রিটার্ন (পূর্ণ / আংশিক)" else "Purchase Return (Full / Partial)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (eligiblePurchases.isEmpty()) {
                        Text(
                            if (isBn) "রিটার্নের জন্য কোনো সক্রিয় ক্রয় ইনভয়েস নেই।"
                            else "No eligible purchase invoices available for return.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        ExposedDropdownMenuBox(expanded = invExpanded, onExpandedChange = { invExpanded = !invExpanded }) {
                            val label = selectedPurchase?.let { "${it.invoiceNo} • ${it.supplierName} (${formatTaka(it.totalAmount)})" } ?: "Select Invoice"
                            OutlinedTextField(
                                value = label,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(if (isBn) "মূল ক্রয় ইনভয়েস" else "Original Invoice") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = invExpanded) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            )
                            ExposedDropdownMenu(expanded = invExpanded, onDismissRequest = { invExpanded = false }) {
                                eligiblePurchases.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text("${p.invoiceNo} • ${p.supplierName} • ${formatIsoDate(p.purchaseDate)}") },
                                        onClick = { selectedPurchaseId = p.id; invExpanded = false }
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val c = Calendar.getInstance().apply { timeInMillis = returnDate }
                                    DatePickerDialog(context, { _, y, m, d ->
                                        returnDate = Calendar.getInstance().apply { set(y, m, d, 12, 0, 0) }.timeInMillis
                                    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                            ) {
                                Text(formatIsoDate(returnDate))
                            }
                            OutlinedTextField(
                                value = returnInvNo,
                                onValueChange = { returnInvNo = it },
                                label = { Text(if (isBn) "রিটার্ন ইনভয়েস নং" else "Return Inv No") },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                        }

                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text(if (isBn) "রিটার্নের কারণ" else "Reason (Expired / Damaged / Excess)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = isFullReturn,
                                onClick = {
                                    isFullReturn = !isFullReturn
                                    originalItems.forEach { item ->
                                        returnQtyMap[item.id] = if (isFullReturn) availableFor(item).toString() else "0"
                                    }
                                },
                                label = { Text(if (isBn) "সম্পূর্ণ রিটার্ন" else "Full Return") }
                            )
                            Text("Available units auto-filled", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        items(originalItems, key = { it.id }) { item ->
            val avail = availableFor(item)
            val qtyStr = returnQtyMap[item.id] ?: "0"
            val rateStr = returnRateMap[item.id] ?: "0"
            val qVal = (qtyStr.toIntOrNull() ?: 0).coerceAtLeast(0)
            val rVal = (rateStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
            val overLimit = qVal > avail

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (overLimit) StatusDanger else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.medicineName, fontWeight = FontWeight.Bold)
                            Text("Batch: ${item.batchNo} • Exp: ${item.expiryDate}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                        }
                        Text("Avail: $avail u", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = qtyStr,
                            onValueChange = { v -> if (v.all { it.isDigit() }) returnQtyMap[item.id] = v },
                            label = { Text("Return Qty") },
                            isError = overLimit,
                            supportingText = if (overLimit) { { Text("Max $avail", color = StatusDanger) } } else null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = rateStr,
                            onValueChange = { returnRateMap[item.id] = it },
                            label = { Text("Rate/Unit (৳)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        "Return Line: ${formatTaka(qVal * rVal)}",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = StatusWarning
                    )
                }
            }
        }

        if (selectedPurchase != null && originalItems.isNotEmpty()) {
            item {
                Surface(
                    color = StatusWarningBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Return Units: $totalReturnUnits", fontWeight = FontWeight.Bold)
                            Text(formatTaka(totalReturnAmount), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = StatusDanger)
                        }
                        Button(
                            enabled = totalReturnUnits > 0 && returnInvNo.isNotBlank() && originalItems.none {
                                (returnQtyMap[it.id]?.toIntOrNull() ?: 0) > availableFor(it)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusWarning),
                            onClick = { showConfirm = true },
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("purchase_return_submit_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBn) "রিটার্ন নিশ্চিত করুন" else "Confirm Purchase Return")
                        }
                    }
                }
            }
        }

        item {
            Text(if (isBn) "সাম্প্রতিক রিটার্ন সমূহ" else "Recent Purchase Returns", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        if (purchaseReturns.isEmpty()) {
            item {
                Text("No purchase returns recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(purchaseReturns.take(20), key = { it.id }) { ret ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ret.returnInvoiceNo} (Ref: ${ret.originalInvoiceNo})", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                            Text("${formatDateTime(ret.returnDate)} • ${ret.totalQty} units", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (ret.reason.isNotBlank()) Text(ret.reason, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatTaka(ret.returnAmount), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = StatusDanger)
                    }
                }
            }
        }
    }

    if (showConfirm && selectedPurchase != null) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Confirm Return ${returnInvNo.trim()}?") },
            text = { Text("Original: ${selectedPurchase.invoiceNo}\nUnits: $totalReturnUnits\nReturn Amount: ${formatTaka(totalReturnAmount)}\n\nBatch stock will decrease and ledger entry will be created.") },
            confirmButton = {
                Button(onClick = {
                    showConfirm = false
                    val req = originalItems.mapNotNull { item ->
                        val q = returnQtyMap[item.id]?.toIntOrNull() ?: 0
                        if (q <= 0) null
                        else PurchaseReturnLineRequest(
                            purchaseItemId = item.id,
                            returnQty = q,
                            returnRatePerUnit = returnRateMap[item.id]?.toDoubleOrNull() ?: 0.0
                        )
                    }
                    onProcessReturn(selectedPurchase.id, returnInvNo.trim(), returnDate, reason.trim(), req) {
                        returnQtyMap.clear()
                        reason = ""
                        isFullReturn = false
                    }
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("Cancel") } }
        )
    }
}

private enum class PurchaseReportType(val en: String, val bn: String) {
    DAILY("Daily", "দৈনিক"),
    WEEKLY("Weekly", "সাপ্তাহিক"),
    MONTHLY("Monthly", "মাসিক"),
    DATE_RANGE("Date Range", "তারিখ সীমা"),
    MEDICINE("Medicine-wise", "ওষুধ ভিত্তিক"),
    BATCH("Batch-wise", "ব্যাচ ভিত্তিক"),
    RETURNS("Returns", "রিটার্ন"),
    SUPPLIER("Supplier-wise", "সাপ্লায়ার ভিত্তিক")
}

@Composable
fun PurchaseReportsSection(
    isBn: Boolean,
    purchases: List<Purchase>,
    purchaseItems: List<PurchaseItem>,
    purchaseReturns: List<PurchaseReturn>,
    purchaseReturnItems: List<PurchaseReturnItem>,
    suppliers: List<Supplier>,
    medicines: List<Medicine>,
    onExportPdf: (title: String, periodLabel: String, summary: List<Pair<String, String>>, rows: List<List<String>>) -> Unit,
    onExportCsv: (title: String, periodLabel: String, headers: List<String>, rows: List<List<String>>) -> Unit
) {
    val context = LocalContext.current
    var reportType by remember { mutableStateOf(PurchaseReportType.MONTHLY) }
    var startMs by remember {
        mutableLongStateOf(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis)
    }
    var endMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val rangeFiltered = remember(purchases, reportType, startMs, endMs) {
        val active = purchases.filter { it.status != "CANCELLED" }
        val todayMs = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val weekMs = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -6); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        val monthMs = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        when (reportType) {
            PurchaseReportType.DAILY -> active.filter { it.purchaseDate >= todayMs }
            PurchaseReportType.WEEKLY -> active.filter { it.purchaseDate >= weekMs }
            PurchaseReportType.MONTHLY -> active.filter { it.purchaseDate >= monthMs }
            PurchaseReportType.DATE_RANGE -> active.filter { it.purchaseDate in startMs..(endMs + 86_399_999L) }
            else -> active
        }
    }

    val purchaseIdSet = remember(rangeFiltered) { rangeFiltered.map { it.id }.toSet() }
    val filteredItems = remember(purchaseItems, purchaseIdSet) { purchaseItems.filter { it.purchaseId in purchaseIdSet } }
    val periodLabel = remember(reportType, startMs, endMs) {
        when (reportType) {
            PurchaseReportType.DATE_RANGE -> "${formatIsoDate(startMs)}_to_${formatIsoDate(endMs)}"
            else -> reportType.en.replace(" ", "_")
        }
    }

    // Build headers & rows for both UI and PDF/CSV export
    val (headers, rows) = remember(reportType, rangeFiltered, filteredItems, purchaseReturns) {
        when (reportType) {
            PurchaseReportType.MEDICINE -> {
                val grouped = filteredItems.groupBy { it.medicineName }.entries.sortedByDescending { it.value.sumOf { i -> i.lineTotal } }
                listOf("Medicine", "Batches", "Units", "Total (BDT)") to grouped.map { (name, items) ->
                    listOf(name, items.map { it.batchNo }.distinct().size.toString(), items.sumOf { it.qty }.toString(), "%.2f".format(Locale.US, items.sumOf { it.lineTotal }))
                }
            }
            PurchaseReportType.BATCH -> {
                val grouped = filteredItems.groupBy { "${it.medicineName} [${it.batchNo}] • ${it.expiryDate}" }
                listOf("Medicine / Batch / Exp", "Units", "Avg Rate", "Total (BDT)") to grouped.map { (k, items) ->
                    val u = items.sumOf { it.qty }
                    val t = items.sumOf { it.lineTotal }
                    val avg = if (u > 0) t / u else 0.0
                    listOf(k, u.toString(), "%.2f".format(Locale.US, avg), "%.2f".format(Locale.US, t))
                }
            }
            PurchaseReportType.RETURNS -> {
                listOf("Return No", "Orig Inv", "Date", "Units", "Amount (BDT)") to purchaseReturns.map { r ->
                    listOf(r.returnInvoiceNo, r.originalInvoiceNo, formatIsoDate(r.returnDate), r.totalQty.toString(), "%.2f".format(Locale.US, r.returnAmount))
                }
            }
            PurchaseReportType.SUPPLIER -> {
                val grouped = rangeFiltered.groupBy { it.supplierName }.entries.sortedByDescending { it.value.sumOf { p -> p.totalAmount } }
                listOf("Supplier", "Invoices", "Total (BDT)", "Due (BDT)") to grouped.map { (sup, list) ->
                    listOf(sup, list.size.toString(), "%.2f".format(Locale.US, list.sumOf { it.totalAmount }), "%.2f".format(Locale.US, list.sumOf { it.dueAmount }))
                }
            }
            else -> {
                listOf("Invoice No", "Date", "Supplier", "Units", "Amount (BDT)") to rangeFiltered.map { p ->
                    listOf(p.invoiceNo, formatIsoDate(p.purchaseDate), p.supplierName, p.totalQuantity.toString(), "%.2f".format(Locale.US, p.totalAmount))
                }
            }
        }
    }

    val totalAmt = if (reportType == PurchaseReportType.RETURNS) purchaseReturns.sumOf { it.returnAmount } else rangeFiltered.sumOf { it.totalAmount }
    val totalUnits = if (reportType == PurchaseReportType.RETURNS) purchaseReturns.sumOf { it.totalQty } else rangeFiltered.sumOf { it.totalQuantity }

    val summaryLines = listOf(
        "Report Type" to reportType.en,
        "Records" to rows.size.toString(),
        "Total Units" to "$totalUnits units",
        "Total Amount" to "Tk ${"%.2f".format(Locale.US, totalAmt)}"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PurchaseReportType.entries) { rt ->
                        FilterChip(
                            selected = reportType == rt,
                            onClick = { reportType = rt },
                            label = { Text(if (isBn) rt.bn else rt.en) }
                        )
                    }
                }
                if (reportType == PurchaseReportType.DATE_RANGE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val c = Calendar.getInstance().apply { timeInMillis = startMs }
                                DatePickerDialog(context, { _, y, m, d ->
                                    startMs = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0) }.timeInMillis
                                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("From: ${formatIsoDate(startMs)}") }
                        OutlinedButton(
                            onClick = {
                                val c = Calendar.getInstance().apply { timeInMillis = endMs }
                                DatePickerDialog(context, { _, y, m, d ->
                                    endMs = Calendar.getInstance().apply { set(y, m, d, 23, 59, 59) }.timeInMillis
                                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("To: ${formatIsoDate(endMs)}") }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("${rows.size} entries • $totalUnits units", style = MaterialTheme.typography.labelMedium)
                        Text(formatTaka(totalAmt), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, color = EmeraldPrimary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onExportCsv("Purchase_${reportType.en}", periodLabel, headers, rows) },
                            modifier = Modifier.testTag("purchase_export_csv_btn")
                        ) { Text("CSV/Excel") }
                        Button(
                            onClick = { onExportPdf("Purchase Report - ${reportType.en}", periodLabel, summaryLines, rows) },
                            modifier = Modifier.testTag("purchase_export_pdf_btn")
                        ) { Text("PDF") }
                    }
                }
            }
        }

        if (rows.isEmpty()) {
            EmptyStateView(
                if (isBn) "কোনো রিপোর্ট ডেটা নেই" else "No Report Data",
                if (isBn) "অন্য সময়সীমা বা রিপোর্ট টাইপ নির্বাচন করুন।" else "Try another period or report type."
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rows) { r ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.firstOrNull().orEmpty(), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                val meta = r.drop(1).dropLast(1).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(
                                "৳${r.lastOrNull().orEmpty()}",
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}
