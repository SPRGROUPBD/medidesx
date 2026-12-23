package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.Medicine
import com.example.data.local.PharmacySettings
import com.example.data.local.Purchase
import com.example.data.local.Supplier
import com.example.data.local.effectiveFixedUnitRate
import com.example.data.repository.PurchaseDetailsData
import com.example.data.repository.PurchaseLineRequest
import com.example.ui.i18n.formatDateTime
import com.example.ui.i18n.formatIsoDate
import com.example.ui.i18n.formatTaka
import com.example.ui.theme.*
import java.util.Calendar
import java.util.Locale

private data class DraftPurchaseLine(
    val uid: Long,
    val medicine: Medicine,
    val batchNo: String,
    val expiryDate: String,
    val qtyUnits: String,
    val ratePerUnit: String,
    val salePricePerUnit: String
) {
    val qtyVal: Int get() = qtyUnits.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val rateVal: Double get() = ratePerUnit.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val saleRateVal: Double get() = salePricePerUnit.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val lineTotal: Double get() = qtyVal * rateVal
}

private fun trimDec(v: Double): String {
    if (v <= 0.0) return ""
    return "%.2f".format(Locale.US, v).trimEnd('0').trimEnd('.')
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseInvoiceFormSection(
    isBn: Boolean,
    editing: PurchaseDetailsData?,
    existingPurchases: List<Purchase>,
    suppliers: List<Supplier>,
    medicines: List<Medicine>,
    onCancelEdit: () -> Unit,
    onSubmitNew: (
        purchaseDate: Long,
        supplierId: Long,
        invoiceNo: String,
        paidAmount: Double,
        method: String,
        lines: List<PurchaseLineRequest>,
        note: String,
        discountAmount: Double,
        onDone: () -> Unit
    ) -> Unit,
    onSubmitEdit: (
        purchaseId: Long,
        newDate: Long,
        newInvoiceNo: String,
        newSupplierId: Long,
        newPaidAmount: Double,
        method: String,
        newLines: List<PurchaseLineRequest>,
        newNote: String,
        newDiscountAmount: Double,
        onDone: () -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val medsById = remember(medicines) { medicines.associateBy { it.id } }

    fun nextAutoInvoice(): String {
        val base = 1001 + existingPurchases.size
        var candidate = "PO-$base"
        var bump = 1
        val used = existingPurchases.map { it.invoiceNo.lowercase(Locale.US) }.toSet()
        while (candidate.lowercase(Locale.US) in used) {
            candidate = "PO-${base + bump}"
            bump++
        }
        return candidate
    }

    var purchaseDate by remember(editing?.purchase?.id) {
        mutableLongStateOf(editing?.purchase?.purchaseDate ?: System.currentTimeMillis())
    }
    var invoiceNo by remember(editing?.purchase?.id) {
        mutableStateOf(editing?.purchase?.invoiceNo ?: nextAutoInvoice())
    }
    var selectedSupplierId by remember(editing?.purchase?.id) {
        mutableLongStateOf(editing?.purchase?.supplierId ?: 0L)
    }
    var supExpanded by remember { mutableStateOf(false) }
    var discountStr by remember(editing?.purchase?.id) {
        mutableStateOf(trimDec(editing?.purchase?.discountAmount ?: 0.0))
    }
    var paidStr by remember(editing?.purchase?.id) {
        mutableStateOf(trimDec(editing?.purchase?.paidAmount ?: 0.0))
    }
    var method by remember(editing?.purchase?.id) {
        mutableStateOf(editing?.purchase?.paymentMethod?.ifBlank { "CASH" } ?: "CASH")
    }
    var note by remember(editing?.purchase?.id) {
        mutableStateOf(editing?.purchase?.note ?: "")
    }

    var nextUid by remember { mutableLongStateOf(1L) }
    var lines by remember(editing?.purchase?.id) {
        mutableStateOf(
            editing?.items?.mapNotNull { item ->
                val med = medsById[item.medicineId] ?: return@mapNotNull null
                val unitRate = if (item.purchaseRatePerUnit > 0.0) item.purchaseRatePerUnit else item.purchasePrice
                val unitSale = if (item.salePricePerUnit > 0.0) item.salePricePerUnit else item.sellingPrice
                DraftPurchaseLine(
                    uid = nextUid++,
                    medicine = med,
                    batchNo = item.batchNo,
                    expiryDate = item.expiryDate,
                    qtyUnits = item.qty.toString(),
                    ratePerUnit = trimDec(unitRate),
                    salePricePerUnit = trimDec(unitSale)
                )
            } ?: emptyList()
        )
    }

    // Current product-picker draft
    var showProductPicker by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var pickerMessage by remember { mutableStateOf<String?>(null) }
    var showConfirmDialog by remember { mutableStateOf(false) }

    val duplicateInvoice = remember(invoiceNo, existingPurchases, editing?.purchase?.id) {
        val clean = invoiceNo.trim().lowercase(Locale.US)
        clean.isNotBlank() && existingPurchases.any {
            it.invoiceNo.trim().lowercase(Locale.US) == clean && it.id != editing?.purchase?.id
        }
    }

    val grossAmount = lines.sumOf { it.lineTotal }
    val discountVal = (discountStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, grossAmount)
    val netInvoiceAmount = (grossAmount - discountVal).coerceAtLeast(0.0)
    val paidVal = (paidStr.toDoubleOrNull() ?: 0.0).coerceIn(0.0, netInvoiceAmount)
    val dueVal = (netInvoiceAmount - paidVal).coerceAtLeast(0.0)
    val totalUnits = lines.sumOf { it.qtyVal }

    val linesValid = lines.isNotEmpty() && lines.all {
        it.qtyVal > 0 &&
            it.rateVal >= 0.0 &&
            it.batchNo.isNotBlank() &&
            it.expiryDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))
    }
    val canConfirm = !duplicateInvoice && invoiceNo.isNotBlank() && linesValid

    fun pickDate(currentMs: Long, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = currentMs }
        DatePickerDialog(context, { _, y, m, d ->
            val p = Calendar.getInstance().apply { set(y, m, d, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
            onPicked(p)
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    fun pickExpiry(currentIso: String, onPicked: (String) -> Unit) {
        val cal = Calendar.getInstance().apply {
            val parts = currentIso.split("-")
            if (parts.size == 3) {
                set(parts[0].toIntOrNull() ?: get(Calendar.YEAR), ((parts[1].toIntOrNull() ?: 1) - 1).coerceIn(0, 11), parts[2].toIntOrNull() ?: 1)
            } else {
                add(Calendar.YEAR, 2)
            }
        }
        DatePickerDialog(context, { _, y, m, d ->
            onPicked("%04d-%02d-%02d".format(Locale.US, y, m + 1, d))
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    fun addMedicineRow(med: Medicine) {
        val defSale = med.effectiveFixedUnitRate()
        lines = lines + DraftPurchaseLine(
            uid = nextUid++,
            medicine = med,
            batchNo = "",
            expiryDate = formatIsoDate(Calendar.getInstance().apply { add(Calendar.YEAR, 2) }.timeInMillis),
            qtyUnits = "100",
            ratePerUnit = "",
            salePricePerUnit = trimDec(defSale)
        )
    }

    if (showScanner) {
        BarcodeScannerDialog(
            onBarcodeDetected = { code ->
                showScanner = false
                val match = medicines.firstOrNull { it.barcode.equals(code.trim(), ignoreCase = true) }
                if (match != null) {
                    addMedicineRow(match)
                    pickerMessage = null
                } else {
                    pickerMessage = "No medicine found for barcode: $code"
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    if (showProductPicker) {
        SearchableMedicinePickerDialog(
            medicines = medicines,
            onSelect = { med ->
                showProductPicker = false
                addMedicineRow(med)
            },
            onDismiss = { showProductPicker = false }
        )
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (editing != null) "Edit Purchase Invoice"
                            else if (isBn) "ইনভয়েস তথ্য" else "Invoice Information",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (editing != null) {
                            TextButton(onClick = onCancelEdit) { Text("Cancel Edit") }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { pickDate(purchaseDate) { purchaseDate = it } },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("purchase_date_btn")
                        ) {
                            Icon(Icons.Filled.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(formatIsoDate(purchaseDate))
                        }
                        OutlinedTextField(
                            value = invoiceNo,
                            onValueChange = { invoiceNo = it },
                            label = { Text(if (isBn) "ইনভয়েস নং" else "Invoice No") },
                            isError = duplicateInvoice,
                            supportingText = if (duplicateInvoice) {
                                { Text("Already exists — must be unique", color = StatusDanger) }
                            } else null,
                            trailingIcon = {
                                IconButton(onClick = { invoiceNo = nextAutoInvoice() }) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Auto generate invoice number")
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1.2f).testTag("purchase_invoice_no_input")
                        )
                    }

                    ExposedDropdownMenuBox(
                        expanded = supExpanded,
                        onExpandedChange = { supExpanded = !supExpanded }
                    ) {
                        val selectedLabel = suppliers.firstOrNull { it.id == selectedSupplierId }?.name ?: "Direct Purchase (Optional)"
                        OutlinedTextField(
                            value = selectedLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(if (isBn) "সাপ্লায়ার" else "Supplier") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = supExpanded) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(expanded = supExpanded, onDismissRequest = { supExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Direct Purchase (No Supplier)") },
                                onClick = { selectedSupplierId = 0L; supExpanded = false }
                            )
                            suppliers.forEach { sup ->
                                DropdownMenuItem(
                                    text = { Text("${sup.name}${if (sup.company.isNotBlank()) " • ${sup.company}" else ""}") },
                                    onClick = { selectedSupplierId = sup.id; supExpanded = false }
                                )
                            }
                        }
                    }

                    Text(
                        if (isBn) "সতর্কতা: ক্রয় পরিমাণ সবসময় সর্বনিম্ন বিক্রয় এককে (Unit) লিখুন।"
                        else "Note: Enter quantity & rate per smallest selling unit (e.g. tablet/bottle/vial).",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldPrimary
                    )
                }
            }
        }

        // Add product buttons
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { showProductPicker = true },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("purchase_add_product_btn")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBn) "ওষুধ যোগ করুন" else "Add Product")
                }
                OutlinedButton(
                    onClick = { showScanner = true },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("purchase_scan_barcode_btn")
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan barcode")
                }
            }
            pickerMessage?.let { msg ->
                Text(msg, color = StatusDanger, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
        }

        // Line items
        items(lines, key = { it.uid }) { line ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${line.medicine.brandName} ${line.medicine.strength}".trim(), fontWeight = FontWeight.Bold)
                            Text(
                                "${line.medicine.genericName} • ${line.medicine.dosageForm}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { lines = lines.filterNot { it.uid == line.uid } }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove item", tint = StatusDanger)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = line.batchNo,
                            onValueChange = { v -> lines = lines.map { if (it.uid == line.uid) it.copy(batchNo = v) else it } },
                            label = { Text(if (isBn) "ব্যাচ নং *" else "Batch No *") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = line.expiryDate,
                            onValueChange = { v -> lines = lines.map { if (it.uid == line.uid) it.copy(expiryDate = v) else it } },
                            label = { Text(if (isBn) "মেয়াদ *" else "Expiry *") },
                            placeholder = { Text("YYYY-MM-DD") },
                            trailingIcon = {
                                IconButton(onClick = {
                                    pickExpiry(line.expiryDate) { picked ->
                                        lines = lines.map { if (it.uid == line.uid) it.copy(expiryDate = picked) else it }
                                    }
                                }) {
                                    Icon(Icons.Filled.DateRange, contentDescription = "Pick expiry date")
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1.25f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = line.qtyUnits,
                            onValueChange = { v ->
                                if (v.all { it.isDigit() }) {
                                    lines = lines.map { if (it.uid == line.uid) it.copy(qtyUnits = v) else it }
                                }
                            },
                            label = { Text(if (isBn) "পরিমাণ (ইউনিট)" else "Qty (Units)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = line.ratePerUnit,
                            onValueChange = { v -> lines = lines.map { if (it.uid == line.uid) it.copy(ratePerUnit = v) else it } },
                            label = { Text(if (isBn) "ক্রয় দর/ইউনিট (৳)" else "Buy Rate/u (৳)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = line.salePricePerUnit,
                            onValueChange = { v -> lines = lines.map { if (it.uid == line.uid) it.copy(salePricePerUnit = v) else it } },
                            label = { Text(if (isBn) "বিক্রয় দর/u" else "Sale/u (Opt)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${line.qtyVal} × ${formatTaka(line.rateVal)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = MonoFontFamily
                        )
                        Text(
                            "Line Total: ${formatTaka(line.lineTotal)}",
                            fontWeight = FontWeight.Bold,
                            fontFamily = MonoFontFamily,
                            color = EmeraldPrimary
                        )
                    }
                }
            }
        }

        // Totals & Payment Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Products: ${lines.size} • Total Units: $totalUnits", style = MaterialTheme.typography.labelMedium)
                        Text(formatTaka(grossAmount), fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = discountStr,
                            onValueChange = { discountStr = it },
                            label = { Text(if (isBn) "ডিসকাউন্ট (৳)" else "Discount (৳)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = paidStr,
                            onValueChange = { paidStr = it },
                            label = { Text(if (isBn) "পরিশোধ (৳)" else "Paid (৳)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("CASH", "BKASH", "NAGAD", "BANK")) { m ->
                            FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                        }
                        item {
                            AssistChip(
                                onClick = { paidStr = trimDec(netInvoiceAmount) },
                                label = { Text("Full Paid") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(if (isBn) "নোট" else "Note (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isBn) "মোট ইনভয়েস মূল্য" else "Invoice Amount", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text(formatTaka(netInvoiceAmount), fontWeight = FontWeight.Bold, fontFamily = MonoFontFamily, style = MaterialTheme.typography.titleMedium, color = EmeraldPrimary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (isBn) "বাকি (Due)" else "Supplier Due", style = MaterialTheme.typography.bodySmall)
                        Text(formatTaka(dueVal), fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold, color = if (dueVal > 0.0) StatusDanger else StatusSuccess)
                    }

                    Button(
                        enabled = canConfirm,
                        onClick = { showConfirmDialog = true },
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("purchase_confirm_btn")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (editing != null) "Update Purchase Invoice"
                            else if (isBn) "ইনভয়েস নিশ্চিত ও স্টক আপডেট" else "Confirm Purchase & Update Stock",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text(if (editing != null) "Confirm Update?" else "Confirm Purchase Invoice?") },
            text = {
                Text("Invoice: ${invoiceNo.trim()}\nProducts: ${lines.size} • Units: $totalUnits\nTotal: ${formatTaka(netInvoiceAmount)}\nPaid: ${formatTaka(paidVal)} • Due: ${formatTaka(dueVal)}\n\nStock batches & ledger will update immediately.")
            },
            confirmButton = {
                Button(onClick = {
                    showConfirmDialog = false
                    val reqLines = lines.map { l ->
                        val upb = l.medicine.unitsPerBox.coerceAtLeast(1)
                        PurchaseLineRequest(
                            medicineId = l.medicine.id,
                            medicineName = l.medicine.brandName,
                            batchNo = l.batchNo.trim(),
                            mfgDate = formatIsoDate(purchaseDate),
                            expiryDate = l.expiryDate.trim(),
                            qty = l.qtyVal,
                            purchasePrice = l.rateVal * upb,
                            sellingPrice = l.saleRateVal * upb,
                            wholesalePrice = l.saleRateVal * upb,
                            unitsPerBox = 1,
                            mrp = l.saleRateVal * upb,
                            purchaseRatePerUnit = l.rateVal,
                            salePricePerUnit = l.saleRateVal
                        )
                    }
                    if (editing != null) {
                        onSubmitEdit(
                            editing.purchase.id, purchaseDate, invoiceNo.trim(), selectedSupplierId,
                            paidVal, method, reqLines, note.trim(), discountVal
                        ) {}
                    } else {
                        onSubmitNew(
                            purchaseDate, selectedSupplierId, invoiceNo.trim(),
                            paidVal, method, reqLines, note.trim(), discountVal
                        ) {
                            invoiceNo = nextAutoInvoice()
                            lines = emptyList()
                            discountStr = ""
                            paidStr = ""
                            note = ""
                        }
                    }
                }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SearchableMedicinePickerDialog(
    medicines: List<Medicine>,
    onSelect: (Medicine) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(medicines, search) {
        val q = search.trim().lowercase(Locale.US)
        medicines.filter { m ->
            q.isEmpty() ||
                m.brandName.lowercase(Locale.US).contains(q) ||
                m.genericName.lowercase(Locale.US).contains(q) ||
                m.barcode.lowercase(Locale.US).contains(q) ||
                m.manufacturer.lowercase(Locale.US).contains(q)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.82f)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Select Medicine", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search name, brand, generic, or barcode") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("purchase_med_search_input")
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    items(filtered, key = { it.id }) { med ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().clickable { onSelect(med) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${med.brandName} ${med.strength}".trim(), fontWeight = FontWeight.Bold)
                                    Text(med.dosageForm, style = MaterialTheme.typography.labelSmall, color = EmeraldPrimary)
                                }
                                Text("${med.genericName} • ${med.manufacturer}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (med.barcode.isNotBlank()) {
                                    Text("Barcode: ${med.barcode}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PurchaseDetailsDialog(
    details: PurchaseDetailsData,
    settings: PharmacySettings,
    medicinesById: Map<Long, Medicine>,
    canEdit: Boolean,
    canReturn: Boolean,
    onPrintA4: () -> Unit,
    onSharePdf: () -> Unit,
    onEdit: () -> Unit,
    onReturn: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = details.purchase
    val gross = details.items.sumOf { it.lineTotal }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.88f)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(settings.pharmacyName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Purchase Invoice • ${p.invoiceNo}", style = MaterialTheme.typography.labelMedium, fontFamily = MonoFontFamily, color = EmeraldPrimary)
                    }
                    PurchaseStatusBadge(p.status)
                }

                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Supplier: ${p.supplierName}", fontWeight = FontWeight.SemiBold)
                            Text("Date: ${formatDateTime(p.purchaseDate)}", style = MaterialTheme.typography.bodySmall)
                            Text("Payment: ${p.paymentMethod} • By: ${p.createdBy}", style = MaterialTheme.typography.bodySmall)
                            if (p.note.isNotBlank()) Text("Note: ${p.note}", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Text("Purchased Items (${details.items.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    details.items.forEach { item ->
                        val generic = medicinesById[item.medicineId]?.genericName.orEmpty()
                        val unitRate = if (item.purchaseRatePerUnit > 0.0) item.purchaseRatePerUnit else item.purchasePrice
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.medicineName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    if (generic.isNotBlank()) Text(generic, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Batch: ${item.batchNo} • Exp: ${item.expiryDate}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                                    if (item.returnedQty > 0) {
                                        Text("Returned: ${item.returnedQty} units", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${item.qty} × ${formatTaka(unitRate)}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                                    Text(formatTaka(item.lineTotal), fontWeight = FontWeight.Bold, fontFamily = MonoFontFamily, color = EmeraldPrimary)
                                }
                            }
                        }
                    }

                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Gross Total"); Text(formatTaka(gross), fontFamily = MonoFontFamily)
                    }
                    if (p.discountAmount > 0.0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Discount"); Text("-${formatTaka(p.discountAmount)}", fontFamily = MonoFontFamily)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Net Invoice Amount", fontWeight = FontWeight.Bold)
                        Text(formatTaka(p.totalAmount), fontWeight = FontWeight.Bold, fontFamily = MonoFontFamily, color = EmeraldPrimary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Paid: ${formatTaka(p.paidAmount)}", style = MaterialTheme.typography.bodySmall)
                        Text("Due: ${formatTaka(p.dueAmount)}", style = MaterialTheme.typography.bodySmall, color = if (p.dueAmount > 0) StatusDanger else StatusSuccess)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onPrintA4, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp)); Text("A4 Print")
                    }
                    Button(onClick = onSharePdf, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp)); Text("PDF")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (canEdit) {
                        OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Edit") }
                    }
                    if (canReturn) {
                        OutlinedButton(onClick = onReturn, modifier = Modifier.weight(1f)) { Text("Return") }
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}
