package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.local.*
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.formatIsoDate
import com.example.ui.i18n.formatTaka
import com.example.ui.state.CartItem
import com.example.ui.state.MedicineWithStock
import com.example.ui.theme.*
import com.example.util.UserRole

@Composable
fun PosScreen(
    role: UserRole,
    settings: PharmacySettings,
    medicines: List<MedicineWithStock>,
    customers: List<Customer>,
    cart: List<CartItem>,
    posRateMode: String,
    onPosRateModeChange: (String) -> Unit,
    openScannerInitially: Boolean,
    onScannerHandled: () -> Unit,
    onBarcodeScanned: (String) -> Boolean,
    onAddBatch: (Medicine, MedicineBatch, qty: Int, saleUnit: String, rateMode: String, doseNote: String) -> Unit,
    onUpdateQty: (cartKey: String, delta: Int) -> Unit,
    onSetQty: (cartKey: String, exactQty: Int) -> Unit,
    onClearCart: () -> Unit,
    onCheckout: (
        customer: Customer?,
        customerName: String,
        customerPhone: String,
        totalDiscount: Double,
        vatPercent: Double,
        cash: Double,
        bkash: Double,
        nagad: Double,
        allowNegativeOverride: Boolean,
        note: String
    ) -> Unit
) {
    val s = LocalAppStrings.current
    var query by remember { mutableStateOf("") }
    var selectedForm by remember { mutableStateOf("All") }
    var showScanner by remember { mutableStateOf(false) }
    var selectedMedForQty by remember { mutableStateOf<MedicineWithStock?>(null) }
    var showCheckout by remember { mutableStateOf(false) }
    var showCartSheet by remember { mutableStateOf(false) }

    LaunchedEffect(openScannerInitially) {
        if (openScannerInitially) {
            showScanner = true
            onScannerHandled()
        }
    }

    val filtered = remember(query, selectedForm, medicines) {
        val q = query.trim().lowercase()
        medicines.filter {
            val matchForm = selectedForm == "All" || it.medicine.dosageForm.equals(selectedForm, ignoreCase = true)
            val matchQ = q.isEmpty() ||
                it.medicine.brandName.lowercase().contains(q) ||
                it.medicine.genericName.lowercase().contains(q) ||
                it.medicine.barcode.lowercase().contains(q) ||
                it.medicine.manufacturer.lowercase().contains(q) ||
                it.medicine.dosageForm.lowercase().contains(q) ||
                it.medicine.rackNo.lowercase().contains(q)
            matchForm && matchQ
        }
    }

    val subtotal = cart.sumOf { it.lineTotal }
    val cartLineCount = cart.size
    val todayIso = remember { formatIsoDate(System.currentTimeMillis()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            s.navPos,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (cart.isNotEmpty()) {
                            TextButton(onClick = onClearCart) {
                                Text(s.delete, color = StatusDanger)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text(s.searchMedicineHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Filled.Clear, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (query.isNotBlank() && onBarcodeScanned(query)) {
                                    query = ""
                                }
                            }),
                            modifier = Modifier
                                .weight(1f)
                                .onKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyUp && event.key == Key.Enter && query.isNotBlank()) {
                                        if (onBarcodeScanned(query)) query = ""
                                        true
                                    } else false
                                }
                                .testTag("pos_search_input")
                        )
                        FilledTonalIconButton(
                            onClick = { showScanner = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("pos_scan_button")
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = s.scanBarcode)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val forms = listOf("All") + DOSAGE_FORMS
                        items(forms) { form ->
                            FilterChip(
                                selected = selectedForm == form,
                                onClick = { selectedForm = form },
                                label = { Text(if (form == "All") s.all else form, maxLines = 1) }
                            )
                        }
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = posRateMode == "FIXED",
                            onClick = { onPosRateModeChange("FIXED") },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("pos_mode_fixed_btn")
                        ) {
                            Text("Fixed Rate", maxLines = 1)
                        }
                        SegmentedButton(
                            selected = posRateMode == "BATCH",
                            onClick = { onPosRateModeChange("BATCH") },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("pos_mode_batch_btn")
                        ) {
                            Text("Batch Wise", maxLines = 1)
                        }
                    }
                    Text(
                        if (posRateMode == "FIXED") "Fixed Sale Rate • uses medicine's fixed per-unit price"
                        else "Batch Wise Rate • uses selected batch's sale price",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyStateView(
                    title = s.outOfStock,
                    subtitle = s.searchMedicineHint,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.medicine.id }) { mws ->
                        val med = mws.medicine
                        val ppp = med.effectiveUnitsPerBox()
                        val isInactive = med.status.equals("INACTIVE", ignoreCase = true)
                        val primaryBatch = mws.batches.firstOrNull { it.expiryDate >= todayIso && it.totalPieces(ppp) > 0 }
                        val sellPrice = primaryBatch?.sellingPrice ?: mws.batches.firstOrNull()?.sellingPrice ?: 0.0
                        val perPcPrice = if (posRateMode == "FIXED") {
                            med.effectiveFixedUnitRate(sellPrice)
                        } else {
                            if (ppp > 1) sellPrice / ppp else sellPrice
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isInactive) { selectedMedForQty = mws }
                                .testTag("pos_med_${med.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            when {
                                                mws.sellableQty <= 0 && primaryBatch == null -> StatusDangerBg
                                                mws.isLowStock -> StatusWarningBg
                                                else -> MintContainer
                                            }
                                        )
                                ) {
                                    Icon(
                                        Icons.Filled.Medication,
                                        contentDescription = null,
                                        tint = when {
                                            mws.sellableQty <= 0 && primaryBatch == null -> StatusDanger
                                            mws.isLowStock -> StatusWarning
                                            else -> EmeraldPrimary
                                        }
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        "${med.brandName} ${med.strength}".trim(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${med.genericName} • ${med.dosageForm} • ${med.manufacturer}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        val loose = primaryBatch?.loosePieces ?: 0
                                        StatusPill(
                                            text = "${s.qty}: ${formatStockSummary(mws.sellableQty, loose, ppp)}",
                                            fgColor = when {
                                                mws.sellableQty <= 0 && loose <= 0 -> StatusDanger
                                                mws.isLowStock -> StatusWarning
                                                else -> StatusSuccess
                                            },
                                            bgColor = when {
                                                mws.sellableQty <= 0 && loose <= 0 -> StatusDangerBg
                                                mws.isLowStock -> StatusWarningBg
                                                else -> StatusSuccessBg
                                            }
                                        )
                                        if (med.rackNo.isNotBlank()) {
                                            StatusPill("${s.rackNo}: ${med.rackNo}", StatusInfo, StatusInfoBg)
                                        }
                                        if (ppp > 1) {
                                            StatusPill("${formatTaka(perPcPrice)}/${s.pcsShort}", StatusInfo, StatusInfoBg)
                                        }
                                        if (isInactive) {
                                            StatusPill("INACTIVE", StatusDanger, StatusDangerBg)
                                        }
                                        if (mws.hasExpiredBatch) {
                                            StatusPill(s.expired, StatusDanger, StatusDangerBg)
                                        }
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        formatTaka(perPcPrice),
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isInactive) StatusDanger else MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "${if (posRateMode == "FIXED") "Fixed" else "Batch"}/u",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Cart Summary Bar
        if (cart.isNotEmpty()) {
            Surface(
                color = EmeraldPrimary,
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clickable { showCartSheet = true }
                    .testTag("pos_cart_bar")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f))
                        ) {
                            Text(cartLineCount.toString(), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Column {
                            Text(s.cart, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                            Text(
                                formatTaka(subtotal),
                                color = Color.White,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                    Button(
                        onClick = { showCheckout = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = EmeraldDark),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("pos_checkout_button")
                    ) {
                        Text(s.checkout, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            onBarcodeDetected = { code ->
                showScanner = false
                onBarcodeScanned(code)
            },
            onDismiss = { showScanner = false }
        )
    }

    selectedMedForQty?.let { mws ->
        QuantityAndCourseDialog(
            role = role,
            mws = mws,
            initialRateMode = posRateMode,
            todayIso = todayIso,
            onDismiss = { selectedMedForQty = null },
            onAdd = { batch, qty, saleUnit, rateMode, doseNote ->
                onAddBatch(mws.medicine, batch, qty, saleUnit, rateMode, doseNote)
                selectedMedForQty = null
            }
        )
    }

    if (showCartSheet) {
        Dialog(onDismissRequest = { showCartSheet = false }) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("${s.cart} ($cartLineCount)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    cart.forEach { item ->
                        var editingLineQty by remember(item.cartKey) { mutableStateOf(false) }
                        val unitText = when (item.saleUnit.uppercase()) {
                            "UNIT" -> "unit"
                            "STRIP" -> "strip"
                            "BOX" -> "box"
                            else -> if (item.isPieceMode) s.pcsShort else s.stripShort
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(item.medicineName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${item.batchNo} • ${formatTaka(item.unitPrice)}/$unitText • ${item.rateMode}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (item.doseNote.isNotBlank()) {
                                        StatusPill(item.doseNote, StatusInfo, StatusInfoBg)
                                    }
                                    Text(
                                        formatTaka(item.lineTotal),
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldPrimary,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onUpdateQty(item.cartKey, -1) }) {
                                        Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Decrease")
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .clickable { editingLineQty = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            "${item.qty}",
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    IconButton(onClick = { onUpdateQty(item.cartKey, 1) }) {
                                        Icon(Icons.Filled.AddCircleOutline, contentDescription = "Increase")
                                    }
                                }
                            }
                        }

                        if (editingLineQty) {
                            var customStr by remember { mutableStateOf(item.qty.toString()) }
                            Dialog(onDismissRequest = { editingLineQty = false }) {
                                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp)) {
                                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("${item.medicineName} (${unitText})", fontWeight = FontWeight.Bold)
                                        OutlinedTextField(
                                            value = customStr,
                                            onValueChange = { if (it.all { ch -> ch.isDigit() }) customStr = it },
                                            label = { Text(s.enterQty) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            OutlinedButton({ editingLineQty = false }, Modifier.weight(1f)) { Text(s.cancel) }
                                            Button({
                                                val v = customStr.toIntOrNull() ?: item.qty
                                                onSetQty(item.cartKey, v)
                                                editingLineQty = false
                                            }, Modifier.weight(1f)) { Text(s.save) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(s.subtotal, fontWeight = FontWeight.Bold)
                        Text(formatTaka(subtotal), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { showCartSheet = false; showCheckout = true },
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text(s.checkout)
                    }
                }
            }
        }
    }

    if (showCheckout) {
        CheckoutDialog(
            role = role,
            settings = settings,
            cart = cart,
            customers = customers,
            onDismiss = { showCheckout = false },
            onConfirm = { cust, cName, cPhone, totalDisc, vatPct, cash, bkash, nagad, overrideNeg, note ->
                onCheckout(cust, cName, cPhone, totalDisc, vatPct, cash, bkash, nagad, overrideNeg, note)
                showCheckout = false
            }
        )
    }
}

@Composable
private fun QuantityAndCourseDialog(
    role: UserRole,
    mws: MedicineWithStock,
    initialRateMode: String,
    todayIso: String,
    onDismiss: () -> Unit,
    onAdd: (MedicineBatch, qty: Int, saleUnit: String, rateMode: String, doseNote: String) -> Unit
) {
    val s = LocalAppStrings.current
    val isBn = s.language == AppLanguage.BN
    val med = mws.medicine
    val ppp = med.effectiveUnitsPerBox()
    val hasStrip = parseStripSize(med.stripPacking) > 0 || ppp > 10
    val supportsPiece = ppp > 1

    val sellableBatches = remember(mws, todayIso) {
        mws.batches.filter { it.expiryDate >= todayIso && (it.totalPieces(ppp) > 0 || role.canAllowNegativeStock) }
    }
    var selectedBatch by remember(mws) {
        mutableStateOf(sellableBatches.firstOrNull() ?: mws.batches.firstOrNull())
    }

    var rateMode by remember(med.id) { mutableStateOf(if (initialRateMode.equals("BATCH", true)) "BATCH" else "FIXED") }
    var saleUnit by remember(med.id) { mutableStateOf(if (supportsPiece) "UNIT" else "BOX") }
    val isPieceMode = saleUnit == "UNIT"
    var qtyText by remember(med.id) { mutableStateOf("1") }
    var selectedDays by remember(med.id) { mutableStateOf<Int?>(null) }
    var dosePerDay by remember(med.id) { mutableIntStateOf(1) }

    val qty = qtyText.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val mult = saleUnitMultiplier(saleUnit, isPieceMode, ppp, med.stripPacking)
    val unitPrice = remember(selectedBatch, saleUnit, rateMode, ppp) {
        val b = selectedBatch ?: return@remember 0.0
        val base = if (rateMode == "FIXED") med.effectiveFixedUnitRate(b.sellingPrice) else b.sellingPrice / ppp
        base * mult
    }
    val maxAvail = remember(selectedBatch, saleUnit, ppp) {
        val b = selectedBatch ?: return@remember 0
        (b.totalPieces(ppp) / mult.coerceAtLeast(1)).coerceAtLeast(0)
    }
    val totalPrice = unitPrice * qty
    val isBatchExpired = selectedBatch?.let { it.expiryDate < todayIso } ?: true
    val exceedsStock = !role.canAllowNegativeStock && qty > maxAvail
    val canConfirm = selectedBatch != null && !isBatchExpired && qty > 0 && !exceedsStock

    val doseNote = remember(selectedDays, dosePerDay, isBn) {
        val d = selectedDays ?: return@remember ""
        val schedule = when (dosePerDay) {
            1 -> "1+0+0"
            2 -> "1+0+1"
            3 -> "1+1+1"
            else -> "${dosePerDay}x/day"
        }
        if (isBn) {
            val dLabel = if (d == 30) "১ মাস" else "$d দিন"
            "$dLabel ($schedule)"
        } else {
            val dLabel = if (d == 30) "1 Mo" else "${d}d"
            "$dLabel ($schedule)"
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${med.brandName} ${med.strength}".trim(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${med.genericName} • ${med.unitLabel}${if (med.rackNo.isNotBlank()) " • ${s.rackNo}: ${med.rackNo}" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = s.close)
                    }
                }

                // Batch selector (when >1 batch or none)
                if (mws.batches.isEmpty()) {
                    StatusPill(s.outOfStock, StatusDanger, StatusDangerBg)
                } else {
                    if (mws.batches.size > 1) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(mws.batches, key = { it.id }) { b ->
                                val exp = b.expiryDate < todayIso
                                val selected = selectedBatch?.id == b.id
                                FilterChip(
                                    selected = selected,
                                    enabled = !exp,
                                    onClick = { selectedBatch = b },
                                    label = {
                                        Text(
                                            if (exp) "${b.batchNo} (${s.expired})"
                                            else "${b.batchNo} • ${formatStockSummary(b.availableQty, b.loosePieces, ppp)}",
                                            fontFamily = MonoFontFamily,
                                            fontSize = 11.sp
                                        )
                                    }
                                )
                            }
                        }
                    } else {
                        selectedBatch?.let { b ->
                            Surface(
                                color = if (isBatchExpired) StatusDangerBg else MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (isBatchExpired) "${s.expiredBlocked} (${b.batchNo})"
                                        else "${s.batch}: ${b.batchNo} • Exp: ${b.expiryDate}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isBatchExpired) StatusDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = MonoFontFamily
                                    )
                                    Text(
                                        "${s.availableLabel}: ${formatStockSummary(b.availableQty, b.loosePieces, ppp)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Rate Mode Toggle (Fixed Rate vs Batch Wise)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = rateMode == "FIXED",
                        onClick = { rateMode = "FIXED" },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("dlg_rate_fixed_btn")
                    ) {
                        Text("Fixed Rate", maxLines = 1)
                    }
                    SegmentedButton(
                        selected = rateMode == "BATCH",
                        onClick = { rateMode = "BATCH" },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("dlg_rate_batch_btn")
                    ) {
                        Text("Batch Wise", maxLines = 1)
                    }
                }

                // Unit / Strip / Box Toggle
                if (supportsPiece) {
                    val unitCount = if (hasStrip) 3 else 2
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = saleUnit == "UNIT",
                            onClick = { saleUnit = "UNIT" },
                            shape = SegmentedButtonDefaults.itemShape(0, unitCount),
                            modifier = Modifier.testTag("mode_unit_btn")
                        ) {
                            Text("Unit", maxLines = 1)
                        }
                        if (hasStrip) {
                            SegmentedButton(
                                selected = saleUnit == "STRIP",
                                onClick = { saleUnit = "STRIP"; selectedDays = null },
                                shape = SegmentedButtonDefaults.itemShape(1, unitCount),
                                modifier = Modifier.testTag("mode_strip_btn")
                            ) {
                                Text("Strip", maxLines = 1)
                            }
                        }
                        SegmentedButton(
                            selected = saleUnit == "BOX",
                            onClick = { saleUnit = "BOX"; selectedDays = null },
                            shape = SegmentedButtonDefaults.itemShape(unitCount - 1, unitCount),
                            modifier = Modifier.testTag("mode_box_btn")
                        ) {
                            Text("Box", maxLines = 1)
                        }
                    }
                }

                // Editable Quantity Input + -/+ steppers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            selectedDays = null
                            val next = (qty - 1).coerceAtLeast(1)
                            qtyText = next.toString()
                        },
                        modifier = Modifier.size(50.dp).testTag("qty_minus_btn")
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "Decrease")
                    }
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { input ->
                            if (input.all { it.isDigit() } && input.length <= 5) {
                                selectedDays = null
                                qtyText = input
                            }
                        },
                        label = { Text("${s.enterQty} (${if (isPieceMode && supportsPiece) s.pcsShort else s.stripShort})") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            textAlign = TextAlign.Center
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("pos_qty_input")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            selectedDays = null
                            qtyText = (qty + 1).toString()
                        },
                        modifier = Modifier.size(50.dp).testTag("qty_plus_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Increase")
                    }
                }

                // Quick Piece / Qty Chips (1, 2, 5, 10, 15, 20, 30)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.quickPieces, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val quickOptions = listOf(1, 2, 5, 10, 15, 20, 30)
                        items(quickOptions) { q ->
                            val selected = selectedDays == null && qty == q
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedDays = null
                                    qtyText = q.toString()
                                },
                                label = {
                                    Text(
                                        "$q ${if (isPieceMode && supportsPiece) s.pcsShort else s.stripShort}",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                modifier = Modifier.testTag("quick_qty_$q")
                            )
                        }
                    }
                }

                // Course Duration (1 day, 3 days, 7 days, 15 days, 1 month) + Daily Dose multiplier
                if (supportsPiece) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.courseDuration, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        val courseOptions = listOf(
                            1 to s.day1,
                            3 to s.days3,
                            7 to s.days7,
                            15 to s.days15,
                            30 to s.month1
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(courseOptions) { (days, label) ->
                                FilterChip(
                                    selected = selectedDays == days,
                                    onClick = {
                                        saleUnit = "UNIT"
                                        selectedDays = days
                                        qtyText = (days * dosePerDay).toString()
                                    },
                                    label = { Text(label, fontWeight = FontWeight.SemiBold) },
                                    modifier = Modifier.testTag("course_days_$days")
                                )
                            }
                        }

                        // Daily Dose selector
                        Text(s.dailyDose, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            val doses = listOf(1 to "1+0+0", 2 to "1+0+1", 3 to "1+1+1", 4 to "4x")
                            doses.forEach { (d, label) ->
                                FilterChip(
                                    selected = dosePerDay == d,
                                    onClick = {
                                        dosePerDay = d
                                        val curDays = selectedDays ?: 1
                                        saleUnit = "UNIT"
                                        selectedDays = curDays
                                        qtyText = (curDays * d).toString()
                                    },
                                    label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Live summary strip
                Surface(
                    color = if (exceedsStock) StatusDangerBg else MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                if (exceedsStock) "Only $maxAvail available!"
                                else "${if (rateMode == "FIXED") "Fixed" else "Batch"} Rate: ${formatTaka(unitPrice)} / ${saleUnit.lowercase()}" +
                                    (if (doseNote.isNotBlank()) " • $doseNote" else ""),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (exceedsStock) StatusDanger else MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${s.availableLabel}: $maxAvail ${saleUnit.lowercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            formatTaka(totalPrice),
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (exceedsStock) StatusDanger else EmeraldPrimary
                        )
                    }
                }

                Button(
                    enabled = canConfirm,
                    onClick = {
                        selectedBatch?.let { b ->
                            onAdd(b, qty, saleUnit, rateMode, doseNote)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("add_to_cart_confirm_btn")
                ) {
                    Icon(Icons.Filled.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${s.addToCart} • ${formatTaka(totalPrice)}", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckoutDialog(
    role: UserRole,
    settings: PharmacySettings,
    cart: List<CartItem>,
    customers: List<Customer>,
    onDismiss: () -> Unit,
    onConfirm: (Customer?, String, String, Double, Double, Double, Double, Double, Boolean, String) -> Unit
) {
    val s = LocalAppStrings.current
    val subtotal = cart.sumOf { it.lineTotal }
    var discPctStr by remember { mutableStateOf("0") }
    var flatDiscStr by remember { mutableStateOf("0") }
    var vatPctStr by remember { mutableStateOf(if (settings.defaultVatPercent > 0) "%.2f".format(settings.defaultVatPercent).trimEnd('0').trimEnd('.') else "0") }
    var selectedCustomer by remember { mutableStateOf<Customer?>(null) }
    var customerNameInput by remember { mutableStateOf("") }
    var customerPhoneInput by remember { mutableStateOf("") }
    var custExpanded by remember { mutableStateOf(false) }

    val discPct = discPctStr.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
    val flatDisc = flatDiscStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val vatPct = vatPctStr.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
    val pctDiscAmt = subtotal * (discPct / 100.0)
    val totalDiscount = (pctDiscAmt + flatDisc).coerceIn(0.0, subtotal)
    val taxable = (subtotal - totalDiscount).coerceAtLeast(0.0)
    val vatAmount = taxable * (vatPct / 100.0)
    val netTotal = (taxable + vatAmount).coerceAtLeast(0.0)

    var cashStr by remember { mutableStateOf("%.0f".format(netTotal)) }
    var bkashStr by remember { mutableStateOf("0") }
    var nagadStr by remember { mutableStateOf("0") }
    var note by remember { mutableStateOf("") }
    var allowNegOverride by remember { mutableStateOf(false) }

    val cash = cashStr.toDoubleOrNull() ?: 0.0
    val bkash = bkashStr.toDoubleOrNull() ?: 0.0
    val nagad = nagadStr.toDoubleOrNull() ?: 0.0
    val paid = cash + bkash + nagad
    val due = (netTotal - paid).coerceAtLeast(0.0)
    val change = (paid - netTotal).coerceAtLeast(0.0)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(s.checkout, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

                // Existing customer quick picker
                ExposedDropdownMenuBox(
                    expanded = custExpanded,
                    onExpandedChange = { custExpanded = !custExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedCustomer?.let { "${it.name} (${s.due}: ${formatTaka(it.dueBalance)})" } ?: s.walkInCustomer,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(s.customer) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = custExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(expanded = custExpanded, onDismissRequest = { custExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(s.walkInCustomer) },
                            onClick = {
                                selectedCustomer = null
                                customerNameInput = ""
                                customerPhoneInput = ""
                                custExpanded = false
                            }
                        )
                        customers.forEach { c ->
                            DropdownMenuItem(
                                text = { Text("${c.name} • ${c.phone}") },
                                onClick = {
                                    selectedCustomer = c
                                    customerNameInput = c.name
                                    customerPhoneInput = c.phone
                                    custExpanded = false
                                }
                            )
                        }
                    }
                }

                // Free-text prescription / customer name & phone (auto-saved on checkout)
                OutlinedTextField(
                    value = customerNameInput,
                    onValueChange = {
                        customerNameInput = it
                        if (selectedCustomer != null && !selectedCustomer!!.name.equals(it.trim(), ignoreCase = true)) {
                            selectedCustomer = null
                        }
                    },
                    label = { Text(s.customerNameOptional) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth().testTag("checkout_customer_name_input")
                )
                OutlinedTextField(
                    value = customerPhoneInput,
                    onValueChange = { customerPhoneInput = it },
                    label = { Text(s.customerPhoneOptional) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth().testTag("checkout_customer_phone_input")
                )
                Text(
                    s.autoSaveCustomerHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = discPctStr,
                        onValueChange = { discPctStr = it },
                        label = { Text(s.discountPercent) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("checkout_discount_pct_input")
                    )
                    OutlinedTextField(
                        value = flatDiscStr,
                        onValueChange = { flatDiscStr = it },
                        label = { Text(s.flatDiscount) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("checkout_flat_discount_input")
                    )
                    OutlinedTextField(
                        value = vatPctStr,
                        onValueChange = { vatPctStr = it },
                        label = { Text("VAT %") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(0.8f).testTag("checkout_vat_pct_input")
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(s.subtotal, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatTaka(subtotal), fontFamily = MonoFontFamily, style = MaterialTheme.typography.bodySmall)
                        }
                        if (totalDiscount > 0.009) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(s.discount, style = MaterialTheme.typography.bodySmall, color = StatusDanger)
                                Text("-${formatTaka(totalDiscount)}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.bodySmall, color = StatusDanger)
                            }
                        }
                        if (vatAmount > 0.009) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("VAT (${"%.1f".format(vatPct)}%)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("+${formatTaka(vatAmount)}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.netTotal, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                formatTaka(netTotal),
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldPrimary
                            )
                        }
                    }
                }

                Text(s.splitPayment, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = cashStr,
                        onValueChange = { cashStr = it },
                        label = { Text(s.cash) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = bkashStr,
                        onValueChange = { bkashStr = it },
                        label = { Text(s.bkash) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = nagadStr,
                        onValueChange = { nagadStr = it },
                        label = { Text(s.nagad) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${s.paidTotal}: ${formatTaka(paid)}", style = MaterialTheme.typography.labelMedium)
                    if (due > 0.01) {
                        Text("${s.dueAmount}: ${formatTaka(due)}", color = StatusDanger, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    } else if (change > 0.01) {
                        Text("${s.changeReturn}: ${formatTaka(change)}", color = StatusSuccess, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(s.reason) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (role.canAllowNegativeStock) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowNegOverride, onCheckedChange = { allowNegOverride = it })
                        Text(s.allowNegativeOverride, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        onClick = {
                            onConfirm(
                                selectedCustomer,
                                customerNameInput.trim(),
                                customerPhoneInput.trim(),
                                totalDiscount,
                                vatPct,
                                cash,
                                bkash,
                                nagad,
                                allowNegOverride,
                                note
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("confirm_sale_button")
                    ) {
                        Text(s.completeSale, maxLines = 1)
                    }
                }
            }
        }
    }
}
