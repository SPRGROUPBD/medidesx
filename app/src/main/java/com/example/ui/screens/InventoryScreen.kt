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
import com.example.data.local.effectiveFixedUnitRate
import com.example.data.local.effectiveUnitsPerBox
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
    onSaveMedicineWithRate: (
        medicine: Medicine,
        purchasePrice: Double?,
        sellingPrice: Double?,
        wholesalePrice: Double?,
        openingQty: Int,
        batchNo: String,
        expiryDate: String,
        applyToAllBatches: Boolean,
        onDone: () -> Unit
    ) -> Unit,
    onAddBatch: (MedicineBatch, String, () -> Unit) -> Unit,
    onUpdateBatchPrices: (MedicineBatch, String, Double, Double, Double, String, () -> Unit) -> Unit,
    onAdjustStock: (Long, String, Int, String, Boolean, () -> Unit) -> Unit
) {
    val s = LocalAppStrings.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Medicines, 1 = Ledger
    var filter by remember { mutableIntStateOf(0) } // 0 All, 1 Low, 2 Near, 3 Expired
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<Long?>(null) }

    var editingMedicine by remember { mutableStateOf<MedicineWithStock?>(null) }
    var showAddMedicine by remember { mutableStateOf(false) }
    var batchTarget by remember { mutableStateOf<Medicine?>(null) }
    var editBatchTarget by remember { mutableStateOf<Pair<Medicine, MedicineBatch>?>(null) }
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
                                            val ppp = med.effectiveUnitsPerBox()
                                            val rateBatch = mws.batches.firstOrNull { it.expiryDate >= todayIso && it.availableQty > 0 }
                                                ?: mws.batches.firstOrNull()
                                            val boxSell = rateBatch?.sellingPrice ?: 0.0
                                            val fixedUnit = med.effectiveFixedUnitRate(boxSell)
                                            val isInactive = med.status.equals("INACTIVE", ignoreCase = true)
                                            Text("${med.brandName} ${med.strength}".trim(), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                            Text("${med.genericName} • ${med.dosageForm} • ${med.unitLabel}${if (med.boxPacking.isNotBlank()) " • ${med.boxPacking}" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                StatusPill(
                                                    "${s.qty}: ${mws.sellableQty}",
                                                    if (mws.isLowStock) StatusWarning else StatusSuccess,
                                                    if (mws.isLowStock) StatusWarningBg else StatusSuccessBg
                                                )
                                                if (fixedUnit > 0.0) {
                                                    StatusPill(
                                                        "Fixed ${formatTaka(fixedUnit)}/u",
                                                        EmeraldPrimary,
                                                        MintContainer
                                                    )
                                                }
                                                if (med.rackNo.isNotBlank()) {
                                                    StatusPill(
                                                        "${s.rackNo}: ${med.rackNo}",
                                                        StatusInfo,
                                                        StatusInfoBg
                                                    )
                                                }
                                                if (isInactive) StatusPill("INACTIVE", StatusDanger, StatusDangerBg)
                                                if (mws.isNearExpiry) StatusPill(s.nearExpiry, StatusWarning, StatusWarningBg)
                                                if (mws.hasExpiredBatch) StatusPill(s.expired, StatusDanger, StatusDangerBg)
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (role.canManageMedicines) {
                                                IconButton(
                                                    onClick = { editingMedicine = mws; showAddMedicine = true },
                                                    modifier = Modifier.testTag("edit_med_btn_${med.id}")
                                                ) {
                                                    Icon(Icons.Filled.Edit, contentDescription = "Edit medicine", modifier = Modifier.size(20.dp))
                                                }
                                            }
                                            Icon(
                                                if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                contentDescription = "Expand"
                                            )
                                        }
                                    }

                                    AnimatedVisibility(visible = isExpanded) {
                                        val ppp = com.example.data.local.parsePcsPerPack(med.unitLabel)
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
                                                val buyUnit = if (ppp > 1) b.purchasePrice / ppp else b.purchasePrice
                                                val sellUnit = if (ppp > 1) b.sellingPrice / ppp else b.sellingPrice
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
                                                            Text(
                                                                if (ppp > 1) "Exp: ${b.expiryDate} • Buy: ${formatTaka(b.purchasePrice)} (${formatTaka(buyUnit)}/u)"
                                                                else "Exp: ${b.expiryDate} • Buy: ${formatTaka(b.purchasePrice)}",
                                                                style = MaterialTheme.typography.labelSmall
                                                            )
                                                            Text(
                                                                if (ppp > 1) "Sell: ${formatTaka(b.sellingPrice)} (${formatTaka(sellUnit)}/u)"
                                                                else "Sell: ${formatTaka(b.sellingPrice)}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = EmeraldPrimary
                                                            )
                                                        }
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Text(
                                                                com.example.data.local.formatStockSummary(
                                                                    b.availableQty,
                                                                    b.loosePieces,
                                                                    ppp
                                                                ),
                                                                fontFamily = MonoFontFamily,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                            if (role.canManageMedicines) {
                                                                IconButton(onClick = { editBatchTarget = med to b }) {
                                                                    Icon(Icons.Filled.Edit, contentDescription = "Edit batch rate", modifier = Modifier.size(18.dp))
                                                                }
                                                            }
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
                                                        onClick = { editingMedicine = mws; showAddMedicine = true },
                                                        modifier = Modifier.weight(1f)
                                                    ) { Text("Edit & Rate") }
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
        val knownManufacturers = remember(medicines) {
            (listOf(
                "Square Pharmaceuticals", "Incepta Pharmaceuticals", "Beximco Pharma",
                "Renata Limited", "ACI Limited", "Opsonin Pharma", "Aristopharma",
                "Eskayef (SK+F)", "Popular Pharma", "Radiant Pharma", "Healthcare Pharma"
            ) + medicines.map { it.medicine.manufacturer.trim() }.filter { it.isNotBlank() })
                .distinctBy { it.lowercase() }
                .sorted()
        }
        val knownCategories = remember(medicines) {
            (listOf(
                "General", "Antibiotic", "Analgesic", "Gastro", "Cardiac",
                "Diabetic", "Vitamin", "Pediatric", "Dermatology", "Respiratory", "OTC"
            ) + medicines.map { it.medicine.category.trim() }.filter { it.isNotBlank() })
                .distinctBy { it.lowercase() }
                .sorted()
        }
        AddEditMedicineDialog(
            initial = editingMedicine,
            manufacturerOptions = knownManufacturers,
            categoryOptions = knownCategories,
            onDismiss = { showAddMedicine = false },
            onSave = { med, buy, sell, whole, qty, batchNo, exp, applyAll ->
                onSaveMedicineWithRate(med, buy, sell, whole, qty, batchNo, exp, applyAll) {
                    showAddMedicine = false
                }
            }
        )
    }

    batchTarget?.let { med ->
        AddBatchDialog(
            medicine = med,
            onDismiss = { batchTarget = null },
            onSave = { b -> onAddBatch(b, med.brandName) { batchTarget = null } }
        )
    }

    editBatchTarget?.let { (med, batch) ->
        EditBatchRateDialog(
            medicine = med,
            batch = batch,
            onDismiss = { editBatchTarget = null },
            onSave = { buy, sell, whole, exp ->
                onUpdateBatchPrices(batch, med.brandName, buy, sell, whole, exp) {
                    editBatchTarget = null
                }
            }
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

private fun formatNumTrim(v: Double): String {
    if (v <= 0.0) return ""
    val s = "%.2f".format(v)
    return s.trimEnd('0').trimEnd('.')
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownWithAddNewField(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    var expanded by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var customText by remember { mutableStateOf("") }
    var localAdded by remember { mutableStateOf<List<String>>(emptyList()) }
    val allOptions = remember(options, localAdded, value) {
        (options + localAdded + listOfNotNull(value.takeIf { it.isNotBlank() }))
            .distinctBy { it.lowercase() }
            .sorted()
    }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { },
            readOnly = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .let { if (testTag.isNotBlank()) it.testTag(testTag) else it }
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            allOptions.forEach { opt ->
                DropdownMenuItem(
                    text = { Text(opt) },
                    onClick = {
                        onSelect(opt)
                        expanded = false
                    }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, tint = EmeraldPrimary) },
                text = { Text("+ Add New $label", color = EmeraldPrimary, fontWeight = FontWeight.Bold) },
                onClick = {
                    expanded = false
                    customText = ""
                    showAddDialog = true
                }
            )
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add New $label") },
            text = {
                OutlinedTextField(
                    value = customText,
                    onValueChange = { customText = it },
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = customText.isNotBlank(),
                    onClick = {
                        val trimmed = customText.trim()
                        localAdded = localAdded + trimmed
                        onSelect(trimmed)
                        showAddDialog = false
                    }
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEditMedicineDialog(
    initial: MedicineWithStock?,
    manufacturerOptions: List<String>,
    categoryOptions: List<String>,
    onDismiss: () -> Unit,
    onSave: (
        medicine: Medicine,
        purchasePrice: Double?,
        sellingPrice: Double?,
        wholesalePrice: Double?,
        openingQty: Int,
        batchNo: String,
        expiryDate: String,
        applyAllBatches: Boolean
    ) -> Unit
) {
    val s = LocalAppStrings.current
    val initMed = initial?.medicine
    val primaryBatch = initial?.batches?.firstOrNull()
    val initPcs = initMed?.effectiveUnitsPerBox() ?: 10

    var brand by remember { mutableStateOf(initMed?.brandName ?: "") }
    var generic by remember { mutableStateOf(initMed?.genericName ?: "") }
    var manufacturer by remember { mutableStateOf(initMed?.manufacturer ?: "") }
    var category by remember { mutableStateOf(initMed?.category?.ifBlank { "General" } ?: "General") }
    var dosageForm by remember { mutableStateOf(initMed?.dosageForm?.takeIf { it.isNotBlank() } ?: "Tablet") }
    var dosageExpanded by remember { mutableStateOf(false) }
    var strength by remember { mutableStateOf(initMed?.strength ?: "") }
    var barcode by remember { mutableStateOf(initMed?.barcode ?: "") }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var boxPacking by remember { mutableStateOf(initMed?.boxPacking ?: "") }
    var pcsPerBoxStr by remember { mutableStateOf(initPcs.toString()) }
    var stripPacking by remember { mutableStateOf(initMed?.stripPacking ?: "") }
    var unit by remember { mutableStateOf(initMed?.unitLabel ?: defaultUnitForDosageForm(dosageForm)) }
    var rackNo by remember { mutableStateOf(initMed?.rackNo ?: "") }
    var minStock by remember { mutableStateOf((initMed?.minStockAlert ?: 15).toString()) }
    var status by remember { mutableStateOf(initMed?.status?.ifBlank { "ACTIVE" } ?: "ACTIVE") }

    val initBuy = primaryBatch?.purchasePrice ?: 0.0
    val initSell = primaryBatch?.sellingPrice ?: 0.0
    val initFixed = if ((initMed?.fixedSaleRate ?: 0.0) > 0.0) initMed!!.fixedSaleRate else if (initSell > 0.0 && initPcs > 0) initSell / initPcs else 0.0
    var buyBoxStr by remember { mutableStateOf(formatNumTrim(initBuy)) }
    var sellBoxStr by remember { mutableStateOf(formatNumTrim(initSell)) }
    var sellUnitStr by remember { mutableStateOf(formatNumTrim(initFixed)) }
    var openingQtyStr by remember { mutableStateOf("") }
    var batchNoStr by remember { mutableStateOf("B-001") }
    var expDateStr by remember { mutableStateOf("2028-12-31") }
    var applyAllBatches by remember { mutableStateOf(true) }

    val dosageOptions = remember {
        (DOSAGE_FORMS + listOf("Injection", "Cream", "Drops", "Sachet", "Powder", "Ointment", "Inhaler"))
            .distinctBy { it.lowercase() }
    }

    val pcsPerBox = pcsPerBoxStr.toIntOrNull()?.coerceAtLeast(1) ?: 1
    val boxBuy = buyBoxStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val boxSell = sellBoxStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val unitBuy = boxBuy / pcsPerBox
    val unitSell = boxSell / pcsPerBox
    val unitProfit = unitSell - unitBuy

    fun syncUnitLabelFromPcs(newPcs: Int, form: String) {
        val fLower = form.lowercase()
        unit = when {
            newPcs <= 1 -> defaultUnitForDosageForm(form)
            fLower == "tablet" || fLower == "capsule" -> if (newPcs >= 20) "Box ($newPcs)" else "Strip ($newPcs)"
            else -> "Box ($newPcs)"
        }
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            onBarcodeDetected = { code ->
                barcode = code.trim()
                showBarcodeScanner = false
            },
            onDismiss = { showBarcodeScanner = false }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(
                modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(if (initMed == null) s.addMedicine else "Edit Medicine & Rate", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(brand, { brand = it }, label = { Text(s.brandName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(generic, { generic = it }, label = { Text(s.genericName) }, singleLine = true, modifier = Modifier.fillMaxWidth())

                // 3. Manufacturer / Company Dropdown + Add New
                DropdownWithAddNewField(
                    label = s.manufacturer,
                    value = manufacturer,
                    options = manufacturerOptions,
                    onSelect = { manufacturer = it },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "med_manufacturer_dropdown"
                )

                // 4. Category Dropdown + Add New & 5. Strength
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownWithAddNewField(
                        label = s.category,
                        value = category,
                        options = categoryOptions,
                        onSelect = { category = it },
                        modifier = Modifier.weight(1f),
                        testTag = "med_category_dropdown"
                    )
                    OutlinedTextField(
                        value = strength,
                        onValueChange = { strength = it },
                        label = { Text("Strength") },
                        placeholder = { Text("500mg") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }

                // 6. Dosage Form Dropdown
                ExposedDropdownMenuBox(
                    expanded = dosageExpanded,
                    onExpandedChange = { dosageExpanded = !dosageExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = dosageForm,
                        onValueChange = { },
                        readOnly = true,
                        label = { Text(s.dosageForm) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dosageExpanded) },
                        singleLine = true,
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("med_dosage_dropdown")
                    )
                    ExposedDropdownMenu(expanded = dosageExpanded, onDismissRequest = { dosageExpanded = false }) {
                        dosageOptions.forEach { form ->
                            DropdownMenuItem(
                                text = { Text(form) },
                                onClick = {
                                    dosageForm = form
                                    dosageExpanded = false
                                    if (initMed == null) {
                                        val defUnit = defaultUnitForDosageForm(form)
                                        val defPcs = com.example.data.local.parsePcsPerPack(defUnit)
                                        pcsPerBoxStr = defPcs.toString()
                                        unit = defUnit
                                        if (boxSell > 0.0) sellUnitStr = formatNumTrim(boxSell / defPcs.coerceAtLeast(1))
                                    }
                                }
                            )
                        }
                    }
                }

                // 7. Barcode Scan + Manual & Rack No
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it },
                        label = { Text(s.barcode) },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = { showBarcodeScanner = true },
                                modifier = Modifier.testTag("med_barcode_scan_btn")
                            ) {
                                Icon(Icons.Filled.QrCodeScanner, contentDescription = s.scanBarcode, tint = EmeraldPrimary)
                            }
                        },
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        rackNo,
                        { rackNo = it },
                        label = { Text(s.rackNo) },
                        placeholder = { Text("R-01") },
                        singleLine = true,
                        modifier = Modifier.weight(0.75f).testTag("medicine_rack_input")
                    )
                }

                // Box / Per-Unit Pricing Card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Box / Per-Unit Rate", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = pcsPerBoxStr,
                                onValueChange = { raw ->
                                    if (raw.all { it.isDigit() }) {
                                        pcsPerBoxStr = raw
                                        val p = raw.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                        syncUnitLabelFromPcs(p, dosageForm)
                                        val curBoxSell = sellBoxStr.toDoubleOrNull()
                                        if (curBoxSell != null && curBoxSell > 0.0) {
                                            sellUnitStr = formatNumTrim(curBoxSell / p)
                                        }
                                    }
                                },
                                label = { Text("Units / Box") },
                                placeholder = { Text("100") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("med_pcs_per_box_input")
                            )
                            OutlinedTextField(boxPacking, { boxPacking = it }, label = { Text("Box Packing") }, placeholder = { Text("10x10") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(stripPacking, { stripPacking = it }, label = { Text("Strip Packing (Opt)") }, placeholder = { Text("10") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(unit, { unit = it }, label = { Text("Unit Label") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = sellBoxStr,
                                onValueChange = { raw ->
                                    sellBoxStr = raw
                                    val bs = raw.toDoubleOrNull()
                                    sellUnitStr = if (bs != null && bs > 0.0) formatNumTrim(bs / pcsPerBox) else ""
                                },
                                label = { Text("Box MRP (৳)") },
                                placeholder = { Text("500") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f).testTag("med_box_mrp_input")
                            )
                            OutlinedTextField(
                                value = sellUnitStr,
                                onValueChange = { raw ->
                                    sellUnitStr = raw
                                    val us = raw.toDoubleOrNull()
                                    sellBoxStr = if (us != null && us > 0.0) formatNumTrim(us * pcsPerBox) else ""
                                },
                                label = { Text("Fixed Sale Rate/u (৳)") },
                                placeholder = { Text("5") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f).testTag("med_unit_sell_input")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = buyBoxStr,
                                onValueChange = { buyBoxStr = it },
                                label = { Text("Box Buy (৳)") },
                                placeholder = { Text("440") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f).testTag("med_box_buy_input")
                            )
                            OutlinedTextField(minStock, { minStock = it }, label = { Text(s.minStock) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Status:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            FilterChip(
                                selected = status.equals("ACTIVE", ignoreCase = true),
                                onClick = { status = "ACTIVE" },
                                label = { Text("ACTIVE") }
                            )
                            FilterChip(
                                selected = status.equals("INACTIVE", ignoreCase = true),
                                onClick = { status = "INACTIVE" },
                                label = { Text("INACTIVE") }
                            )
                        }
                        if (boxSell > 0.0 || boxBuy > 0.0) {
                            Text(
                                "Per Unit: Sell ${formatTaka(unitSell)} • Buy ${formatTaka(unitBuy)} • Profit ${formatTaka(unitProfit)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = if (unitProfit >= 0) StatusSuccess else StatusDanger
                            )
                        }
                        if (initMed == null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(openingQtyStr, { if (it.all { ch -> ch.isDigit() }) openingQtyStr = it }, label = { Text("Open Boxes") }, placeholder = { Text("0") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                OutlinedTextField(batchNoStr, { batchNoStr = it }, label = { Text("Batch") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            OutlinedTextField(expDateStr, { expDateStr = it }, label = { Text("Expiry (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        } else if ((initial.batches.size) > 1) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = applyAllBatches, onCheckedChange = { applyAllBatches = it })
                                Text("Update rate for all batches", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        enabled = brand.isNotBlank() && generic.isNotBlank(),
                        onClick = {
                            val buyVal = buyBoxStr.toDoubleOrNull()
                            val sellVal = sellBoxStr.toDoubleOrNull()
                                ?: sellUnitStr.toDoubleOrNull()?.let { it * pcsPerBox }
                            val fixedRateVal = sellUnitStr.toDoubleOrNull()
                                ?: (sellVal?.let { if (pcsPerBox > 0) it / pcsPerBox else 0.0 } ?: 0.0)
                            onSave(
                                (initMed ?: Medicine(brandName = "", genericName = "", manufacturer = "", category = "")).copy(
                                    brandName = brand,
                                    genericName = generic,
                                    manufacturer = manufacturer,
                                    category = category,
                                    dosageForm = dosageForm,
                                    strength = strength,
                                    barcode = barcode,
                                    unitLabel = unit.trim().ifBlank { defaultUnitForDosageForm(dosageForm) },
                                    rackNo = rackNo.trim(),
                                    boxPacking = boxPacking.trim(),
                                    unitsPerBox = pcsPerBox,
                                    stripPacking = stripPacking.trim(),
                                    fixedSaleRate = fixedRateVal.coerceAtLeast(0.0),
                                    status = status,
                                    minStockAlert = minStock.toIntOrNull() ?: 15
                                ),
                                buyVal,
                                sellVal,
                                sellVal,
                                openingQtyStr.toIntOrNull() ?: 0,
                                batchNoStr,
                                expDateStr,
                                applyAllBatches
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("save_medicine_btn")
                    ) { Text(s.save) }
                }
            }
        }
    }
}

@Composable
private fun EditBatchRateDialog(
    medicine: Medicine,
    batch: MedicineBatch,
    onDismiss: () -> Unit,
    onSave: (buy: Double, sell: Double, wholesale: Double, expiryDate: String) -> Unit
) {
    val s = LocalAppStrings.current
    val ppp = com.example.data.local.parsePcsPerPack(medicine.unitLabel).coerceAtLeast(1)
    var buyStr by remember { mutableStateOf(formatNumTrim(batch.purchasePrice)) }
    var sellStr by remember { mutableStateOf(formatNumTrim(batch.sellingPrice)) }
    var sellUnitStr by remember { mutableStateOf(formatNumTrim(batch.sellingPrice / ppp)) }
    var wholeStr by remember { mutableStateOf(formatNumTrim(batch.wholesalePrice)) }
    var expStr by remember { mutableStateOf(batch.expiryDate) }

    val buyBox = buyStr.toDoubleOrNull() ?: 0.0
    val sellBox = sellStr.toDoubleOrNull() ?: 0.0

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Edit Rate • ${medicine.brandName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Batch: ${batch.batchNo} • ${medicine.unitLabel} ($ppp pcs)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sellStr,
                        onValueChange = {
                            sellStr = it
                            val v = it.toDoubleOrNull()
                            sellUnitStr = if (v != null && v > 0.0) formatNumTrim(v / ppp) else ""
                        },
                        label = { Text("Box MRP (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellUnitStr,
                        onValueChange = {
                            sellUnitStr = it
                            val v = it.toDoubleOrNull()
                            sellStr = if (v != null && v > 0.0) formatNumTrim(v * ppp) else ""
                        },
                        label = { Text("Per Unit (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(buyStr, { buyStr = it }, label = { Text("Box Buy (৳)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(wholeStr, { wholeStr = it }, label = { Text("Wholesale (৳)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(expStr, { expStr = it }, label = { Text("Expiry (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (ppp > 1) {
                    Text(
                        "Per Unit: Sell ${formatTaka(sellBox / ppp)} • Buy ${formatTaka(buyBox / ppp)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = EmeraldPrimary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        onClick = {
                            val finalSell = sellStr.toDoubleOrNull() ?: (sellUnitStr.toDoubleOrNull()?.times(ppp) ?: batch.sellingPrice)
                            val finalBuy = buyStr.toDoubleOrNull() ?: batch.purchasePrice
                            val finalWhole = wholeStr.toDoubleOrNull() ?: finalSell
                            onSave(finalBuy, finalSell, finalWhole, expStr)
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
    val ppp = com.example.data.local.parsePcsPerPack(medicine.unitLabel).coerceAtLeast(1)
    var batchNo by remember { mutableStateOf("") }
    var mfgDate by remember { mutableStateOf("2026-01-15") }
    var expDate by remember { mutableStateOf("2028-01-15") }
    var buyStr by remember { mutableStateOf("") }
    var sellStr by remember { mutableStateOf("") }
    var sellUnitStr by remember { mutableStateOf("") }
    var wholeStr by remember { mutableStateOf("") }
    var qtyStr by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(
                modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${s.addBatch}: ${medicine.brandName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${medicine.unitLabel} ($ppp pcs/pack)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(batchNo, { batchNo = it }, label = { Text(s.batch) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(mfgDate, { mfgDate = it }, label = { Text(s.mfgDate) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(expDate, { expDate = it }, label = { Text("Expiry (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sellStr,
                        onValueChange = {
                            sellStr = it
                            val v = it.toDoubleOrNull()
                            sellUnitStr = if (v != null && v > 0.0) formatNumTrim(v / ppp) else ""
                        },
                        label = { Text("Box MRP (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellUnitStr,
                        onValueChange = {
                            sellUnitStr = it
                            val v = it.toDoubleOrNull()
                            sellStr = if (v != null && v > 0.0) formatNumTrim(v * ppp) else ""
                        },
                        label = { Text("Per Unit (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(buyStr, { buyStr = it }, label = { Text("Box Buy (৳)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(qtyStr, { qtyStr = it }, label = { Text("Boxes / Packs") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(wholeStr, { wholeStr = it }, label = { Text(s.wholesalePrice) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                if (ppp > 1 && ((buyStr.toDoubleOrNull() ?: 0.0) > 0.0 || (sellStr.toDoubleOrNull() ?: 0.0) > 0.0)) {
                    Text(
                        "Per Unit: Sell ${formatTaka((sellStr.toDoubleOrNull() ?: 0.0) / ppp)} • Buy ${formatTaka((buyStr.toDoubleOrNull() ?: 0.0) / ppp)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = EmeraldPrimary
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        onClick = {
                            val sellFinal = sellStr.toDoubleOrNull() ?: (sellUnitStr.toDoubleOrNull()?.times(ppp) ?: 0.0)
                            onSave(
                                MedicineBatch(
                                    medicineId = medicine.id,
                                    batchNo = batchNo,
                                    mfgDate = mfgDate,
                                    expiryDate = expDate,
                                    purchasePrice = buyStr.toDoubleOrNull() ?: 0.0,
                                    sellingPrice = sellFinal,
                                    wholesalePrice = wholeStr.toDoubleOrNull() ?: sellFinal,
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
