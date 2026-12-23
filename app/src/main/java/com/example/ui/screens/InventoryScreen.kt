package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.local.DOSAGE_FORMS
import com.example.data.local.Medicine
import com.example.data.local.MedicineBatch
import com.example.data.local.StockLedgerEntry
import com.example.data.local.defaultUnitForDosageForm
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusPill
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.formatDateTime
import com.example.ui.i18n.formatIsoDate
import com.example.ui.i18n.formatTaka
import com.example.ui.state.MedicineWithStock
import com.example.ui.theme.*
import com.example.util.UserRole

@Composable
fun InventoryScreen(
    role: UserRole,
    medicines: List<MedicineWithStock>,
    ledger: List<StockLedgerEntry>,
    onSaveMedicine: (Medicine, () -> Unit) -> Unit,
    onAddBatch: (MedicineBatch, String, () -> Unit) -> Unit,
    onAdjustStock: (Long, String, Int, String, Boolean, () -> Unit) -> Unit
) {
    val s = LocalAppStrings.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Medicines, 1 = Ledger
    var filter by remember { mutableIntStateOf(0) } // 0 All, 1 Low, 2 Near, 3 Expired
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<Long?>(null) }

    var editingMedicine by remember { mutableStateOf<Medicine?>(null) }
    var showAddMedicine by remember { mutableStateOf(false) }
    var batchTarget by remember { mutableStateOf<Medicine?>(null) }
    var adjustTarget by remember { mutableStateOf<Pair<Medicine, MedicineBatch>?>(null) }
    val todayIso = remember { formatIsoDate(System.currentTimeMillis()) }

    val filtered = remember(medicines, filter, query) {
        val q = query.trim().lowercase()
        medicines.filter { m ->
            val matchFilter = when (filter) {
                1 -> m.isLowStock
                2 -> m.isNearExpiry
                3 -> m.hasExpiredBatch
                else -> true
            }
            val matchQ = q.isEmpty() ||
                m.medicine.brandName.lowercase().contains(q) ||
                m.medicine.genericName.lowercase().contains(q) ||
                m.medicine.barcode.lowercase().contains(q) ||
                m.medicine.rackNo.lowercase().contains(q)
            matchFilter && matchQ
        }
    }

    Scaffold(
        floatingActionButton = {
            if (selectedTab == 0 && role.canManageMedicines) {
                ExtendedFloatingActionButton(
                    onClick = { editingMedicine = null; showAddMedicine = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(s.addMedicine) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("inventory_add_med_fab")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.navInventory, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(s.batches) })
                        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(s.stockLedger) })
                    }
                    if (selectedTab == 0) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text(s.searchMedicineHint) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val chips = listOf(s.all, s.lowStock, s.nearExpiry, s.expired)
                            items(chips.size) { idx ->
                                FilterChip(
                                    selected = filter == idx,
                                    onClick = { filter = idx },
                                    label = { Text(chips[idx]) }
                                )
                            }
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                if (filtered.isEmpty()) {
                    EmptyStateView(s.navInventory, s.searchMedicineHint)
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.medicine.id }) { mws ->
                            val med = mws.medicine
                            val isExpanded = expandedId == med.id
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { expandedId = if (isExpanded) null else med.id }
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text("${med.brandName} ${med.strength}".trim(), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                            Text("${med.genericName} • ${med.dosageForm} • ${med.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                StatusPill(
                                                    "${s.qty}: ${mws.sellableQty}",
                                                    if (mws.isLowStock) StatusWarning else StatusSuccess,
                                                    if (mws.isLowStock) StatusWarningBg else StatusSuccessBg
                                                )
                                                if (med.rackNo.isNotBlank()) {
                                                    StatusPill(
                                                        "${s.rackNo}: ${med.rackNo}",
                                                        StatusInfo,
                                                        StatusInfoBg
                                                    )
                                                }
                                                if (mws.isNearExpiry) StatusPill(s.nearExpiry, StatusWarning, StatusWarningBg)
                                                if (mws.hasExpiredBatch) StatusPill(s.expired, StatusDanger, StatusDangerBg)
                                            }
                                        }
                                        Icon(
                                            if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                            contentDescription = "Expand"
                                        )
                                    }

                                    AnimatedVisibility(visible = isExpanded) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            HorizontalDivider()
                                            Text(
                                                "Barcode: ${med.barcode} • ${med.manufacturer}${if (med.rackNo.isNotBlank()) " • ${s.rackNo}: ${med.rackNo}" else ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = MonoFontFamily
                                            )
                                            mws.batches.forEach { b ->
                                                val expired = b.expiryDate < todayIso
                                                Surface(
                                                    color = if (expired) StatusDangerBg else MaterialTheme.colorScheme.surfaceContainerLow,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(10.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text("${s.batch}: ${b.batchNo} ${if (expired) "(EXPIRED)" else ""}", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = if (expired) StatusDanger else MaterialTheme.colorScheme.onSurface)
                                                            Text("Exp: ${b.expiryDate} • Buy: ${formatTaka(b.purchasePrice)} • Sell: ${formatTaka(b.sellingPrice)}", style = MaterialTheme.typography.labelSmall)
                                                        }
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Text(
                                                                com.example.data.local.formatStockSummary(
                                                                    b.availableQty,
                                                                    b.loosePieces,
                                                                    com.example.data.local.parsePcsPerPack(med.unitLabel)
                                                                ),
                                                                fontFamily = MonoFontFamily,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                            if (role.canAdjustStock) {
                                                                IconButton(onClick = { adjustTarget = med to b }) {
                                                                    Icon(Icons.Filled.Tune, contentDescription = s.adjustStock, modifier = Modifier.size(18.dp))
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (role.canManageMedicines) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    OutlinedButton(
                                                        onClick = { editingMedicine = med; showAddMedicine = true },
                                                        modifier = Modifier.weight(1f)
                                                    ) { Text("Edit") }
                                                    Button(
                                                        onClick = { batchTarget = med },
                                                        modifier = Modifier.weight(1f)
                                                    ) { Text(s.addBatch) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Stock Ledger Tab
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ledger, key = { it.id }) { entry ->
                        val isPlus = entry.qtyChange >= 0
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${entry.medicineName} [${entry.batchNo}]", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    Text("${entry.changeType} • ${entry.refNo} • ${entry.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${entry.createdBy} • ${formatDateTime(entry.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "${if (isPlus) "+" else ""}${entry.qtyChange}",
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPlus) StatusSuccess else StatusDanger
                                    )
                                    Text("Bal: ${entry.balanceAfter}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddMedicine) {
        AddEditMedicineDialog(
            initial = editingMedicine,
            onDismiss = { showAddMedicine = false },
            onSave = { med -> onSaveMedicine(med) { showAddMedicine = false } }
        )
    }

    batchTarget?.let { med ->
        AddBatchDialog(
            medicine = med,
            onDismiss = { batchTarget = null },
            onSave = { b -> onAddBatch(b, med.brandName) { batchTarget = null } }
        )
    }

    adjustTarget?.let { (med, batch) ->
        AdjustStockDialog(
            role = role,
            medicine = med,
            batch = batch,
            onDismiss = { adjustTarget = null },
            onSave = { delta, reason, overrideNeg ->
                onAdjustStock(batch.id, med.brandName, delta, reason, overrideNeg) { adjustTarget = null }
            }
        )
    }
}

@Composable
private fun AddEditMedicineDialog(
    initial: Medicine?,
    onDismiss: () -> Unit,
    onSave: (Medicine) -> Unit
) {
    val s = LocalAppStrings.current
    var brand by remember { mutableStateOf(initial?.brandName ?: "") }
    var generic by remember { mutableStateOf(initial?.genericName ?: "") }
    var manufacturer by remember { mutableStateOf(initial?.manufacturer ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "General") }
    var dosageForm by remember { mutableStateOf(initial?.dosageForm?.takeIf { it.isNotBlank() } ?: "Tablet") }
    var strength by remember { mutableStateOf(initial?.strength ?: "") }
    var barcode by remember { mutableStateOf(initial?.barcode ?: "") }
    var unit by remember { mutableStateOf(initial?.unitLabel ?: defaultUnitForDosageForm(dosageForm)) }
    var rackNo by remember { mutableStateOf(initial?.rackNo ?: "") }
    var minStock by remember { mutableStateOf((initial?.minStockAlert ?: 15).toString()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(
                modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(if (initial == null) s.addMedicine else "Edit Medicine", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(brand, { brand = it }, label = { Text(s.brandName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(generic, { generic = it }, label = { Text(s.genericName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(manufacturer, { manufacturer = it }, label = { Text(s.manufacturer) }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Text(s.dosageForm, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(DOSAGE_FORMS) { form ->
                        FilterChip(
                            selected = dosageForm.equals(form, ignoreCase = true),
                            onClick = {
                                dosageForm = form
                                if (initial == null) {
                                    unit = defaultUnitForDosageForm(form)
                                }
                            },
                            label = { Text(form, maxLines = 1) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(category, { category = it }, label = { Text(s.category) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(strength, { strength = it }, label = { Text("Strength") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(barcode, { barcode = it }, label = { Text(s.barcode) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        rackNo,
                        { rackNo = it },
                        label = { Text(s.rackNo) },
                        placeholder = { Text("R-01") },
                        singleLine = true,
                        modifier = Modifier.weight(0.75f).testTag("medicine_rack_input")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(unit, { unit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(minStock, { minStock = it }, label = { Text(s.minStock) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        enabled = brand.isNotBlank(),
                        onClick = {
                            onSave(
                                (initial ?: Medicine(brandName = "", genericName = "", manufacturer = "", category = "")).copy(
                                    brandName = brand,
                                    genericName = generic,
                                    manufacturer = manufacturer,
                                    category = category,
                                    dosageForm = dosageForm,
                                    strength = strength,
                                    barcode = barcode,
                                    unitLabel = unit,
                                    rackNo = rackNo.trim(),
                                    minStockAlert = minStock.toIntOrNull() ?: 15
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(s.save) }
                }
            }
        }
    }
}

@Composable
private fun AddBatchDialog(
    medicine: Medicine,
    onDismiss: () -> Unit,
    onSave: (MedicineBatch) -> Unit
) {
    val s = LocalAppStrings.current
    var batchNo by remember { mutableStateOf("") }
    var mfgDate by remember { mutableStateOf("2026-01-15") }
    var expDate by remember { mutableStateOf("2028-01-15") }
    var buyStr by remember { mutableStateOf("") }
    var sellStr by remember { mutableStateOf("") }
    var wholeStr by remember { mutableStateOf("") }
    var qtyStr by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(
                modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${s.addBatch}: ${medicine.brandName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(batchNo, { batchNo = it }, label = { Text(s.batch) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(mfgDate, { mfgDate = it }, label = { Text(s.mfgDate) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(expDate, { expDate = it }, label = { Text("Expiry (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(buyStr, { buyStr = it }, label = { Text(s.purchasePrice) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(sellStr, { sellStr = it }, label = { Text(s.sellingPrice) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(wholeStr, { wholeStr = it }, label = { Text(s.wholesalePrice) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(qtyStr, { qtyStr = it }, label = { Text(s.qty) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        onClick = {
                            onSave(
                                MedicineBatch(
                                    medicineId = medicine.id,
                                    batchNo = batchNo,
                                    mfgDate = mfgDate,
                                    expiryDate = expDate,
                                    purchasePrice = buyStr.toDoubleOrNull() ?: 0.0,
                                    sellingPrice = sellStr.toDoubleOrNull() ?: 0.0,
                                    wholesalePrice = wholeStr.toDoubleOrNull() ?: (sellStr.toDoubleOrNull() ?: 0.0),
                                    availableQty = qtyStr.toIntOrNull() ?: 0,
                                    initialQty = qtyStr.toIntOrNull() ?: 0
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(s.save) }
                }
            }
        }
    }
}

@Composable
private fun AdjustStockDialog(
    role: UserRole,
    medicine: Medicine,
    batch: MedicineBatch,
    onDismiss: () -> Unit,
    onSave: (delta: Int, reason: String, overrideNegative: Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    var deltaStr by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var overrideNeg by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${s.adjustStock}: ${medicine.brandName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${s.batch}: ${batch.batchNo} • Current: ${batch.availableQty}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = deltaStr,
                    onValueChange = { deltaStr = it },
                    label = { Text("Change Qty (+10 or -5)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(s.reason) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (role.canAllowNegativeStock) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = overrideNeg, onCheckedChange = { overrideNeg = it })
                        Text(s.allowNegativeOverride, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        onClick = { onSave(deltaStr.toIntOrNull() ?: 0, reason, overrideNeg) },
                        modifier = Modifier.weight(1f)
                    ) { Text(s.save) }
                }
            }
        }
    }
}
