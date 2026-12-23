package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.local.*
import com.example.data.repository.PurchaseLineRequest
import com.example.ui.components.RoleBadge
import com.example.ui.components.StatusPill
import com.example.ui.i18n.*
import com.example.ui.state.MedicineWithStock
import com.example.ui.theme.*
import com.example.util.UserRole

enum class MoreSection {
    HUB, SALES_HISTORY, PURCHASES, PARTIES, ALERTS, SETTINGS, AUDIT_LOGS, USERS
}

@Composable
fun MoreHubScreen(
    user: UserAccount,
    role: UserRole,
    settings: PharmacySettings,
    alertCount: Int,
    onOpenSection: (MoreSection) -> Unit,
    onSignOut: () -> Unit
) {
    val s = LocalAppStrings.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Text(user.displayName.take(1), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(user.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${user.username} • ${settings.pharmacyName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RoleBadge(role, settings.language)
                    }
                }
            }
        }

        item { HubMenuRow(s.salesHistory, "Reprint invoices & sales return", Icons.Filled.ReceiptLong, EmeraldPrimary) { onOpenSection(MoreSection.SALES_HISTORY) } }
        item { HubMenuRow(s.purchases, "Record supplier stock purchases", Icons.Filled.LocalShipping, TealSecondary) { onOpenSection(MoreSection.PURCHASES) } }
        item { HubMenuRow("${s.customers} & ${s.suppliers}", "Due collection & payables", Icons.Filled.People, StatusInfo) { onOpenSection(MoreSection.PARTIES) } }
        item {
            HubMenuRow(
                s.alertsCenter,
                "Low stock, near-expiry & expired",
                Icons.Filled.NotificationsActive,
                if (alertCount > 0) StatusDanger else StatusWarning,
                badge = if (alertCount > 0) alertCount.toString() else null
            ) { onOpenSection(MoreSection.ALERTS) }
        }
        if (role.canManageUsers) {
            item { HubMenuRow(s.userRoles, "Manage staff & permissions", Icons.Filled.AdminPanelSettings, Color(0xFF5E35B1)) { onOpenSection(MoreSection.USERS) } }
        }
        if (role.canViewAuditLogs) {
            item { HubMenuRow(s.auditLogs, "Activity & stock adjustment trail", Icons.Filled.History, InkSecondary) { onOpenSection(MoreSection.AUDIT_LOGS) } }
        }
        item { HubMenuRow(s.settings, "Profile, VAT, EN/বাংলা, theme, backup", Icons.Filled.Settings, EmeraldPrimary) { onOpenSection(MoreSection.SETTINGS) } }

        item {
            OutlinedButton(
                onClick = onSignOut,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusDanger),
                border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(s.signOut, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HubMenuRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    badge: String? = null,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f))
            ) {
                Icon(icon, contentDescription = null, tint = tint)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (badge != null) {
                StatusPill(badge, Color.White, StatusDanger)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreenScaffold(title: String, onBack: () -> Unit, fab: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = fab,
        content = content
    )
}

@Composable
fun SalesHistoryScreen(
    role: UserRole,
    sales: List<Sale>,
    onBack: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
    onProcessReturn: (saleId: Long, reason: String) -> Unit
) {
    val s = LocalAppStrings.current
    var returnTarget by remember { mutableStateOf<Sale?>(null) }

    SubScreenScaffold(title = s.salesHistory, onBack = onBack) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(sales, key = { it.id }) { sale ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(sale.invoiceNo, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                                Text("${sale.customerName} • ${formatDateTime(sale.saleDate)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(formatTaka(sale.netTotal), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (sale.status == "RETURNED") StatusPill("RETURNED", StatusDanger, StatusDangerBg)
                            else if (sale.dueAmount > 0) StatusPill("${s.due}: ${formatTaka(sale.dueAmount)}", StatusDanger, StatusDangerBg)
                            else StatusPill("PAID", StatusSuccess, StatusSuccessBg)
                            StatusPill("${s.grossProfit}: ${formatTaka(sale.grossProfit)}", StatusInfo, StatusInfoBg)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onOpenReceipt(sale.id) }, modifier = Modifier.weight(1f)) {
                                Text(s.reprintReceipt)
                            }
                            if (role.canProcessReturn && sale.status != "RETURNED") {
                                OutlinedButton(
                                    onClick = { returnTarget = sale },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusDanger),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(s.salesReturn)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    returnTarget?.let { sale ->
        var reason by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { returnTarget = null }) {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${s.salesReturn}: ${sale.invoiceNo}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(reason, { reason = it }, label = { Text(s.reason) }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton({ returnTarget = null }, Modifier.weight(1f)) { Text(s.cancel) }
                        Button({
                            onProcessReturn(sale.id, reason)
                            returnTarget = null
                        }, colors = ButtonDefaults.buttonColors(containerColor = StatusDanger), modifier = Modifier.weight(1f)) { Text(s.salesReturn) }
                    }
                }
            }
        }
    }
}

@Composable
fun PurchasesScreen(
    role: UserRole,
    purchases: List<Purchase>,
    suppliers: List<Supplier>,
    medicines: List<Medicine>,
    onBack: () -> Unit,
    onRecordPurchase: (Long, String, Double, String, List<PurchaseLineRequest>, String, Double, () -> Unit) -> Unit,
    onPurchaseReturn: (purchaseId: Long, reason: String) -> Unit
) {
    val s = LocalAppStrings.current
    var showAdd by remember { mutableStateOf(false) }
    var returnTarget by remember { mutableStateOf<Purchase?>(null) }

    SubScreenScaffold(
        title = s.purchases,
        onBack = onBack,
        fab = {
            if (role.canManagePurchases && suppliers.isNotEmpty() && medicines.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { showAdd = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(s.recordPurchase) }
                )
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(purchases, key = { it.id }) { p ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${p.invoiceNo} • ${p.supplierName}", fontWeight = FontWeight.Bold)
                                Text("${p.paymentMethod} • ${formatDateTime(p.purchaseDate)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(formatTaka(p.totalAmount), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = TealSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (p.status.equals("RETURNED", ignoreCase = true)) {
                                StatusPill("RETURNED", StatusDanger, StatusDangerBg)
                            } else if (p.dueAmount > 0) {
                                StatusPill("${s.due}: ${formatTaka(p.dueAmount)}", StatusDanger, StatusDangerBg)
                            } else {
                                StatusPill("PAID", StatusSuccess, StatusSuccessBg)
                            }
                            if (p.discountAmount > 0.0) {
                                StatusPill("Disc ${formatTaka(p.discountAmount)}", StatusInfo, StatusInfoBg)
                            }
                        }
                        if (role.canManagePurchases && !p.status.equals("RETURNED", ignoreCase = true)) {
                            OutlinedButton(
                                onClick = { returnTarget = p },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusDanger),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Purchase Return")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        RecordPurchaseDialog(
            suppliers = suppliers,
            medicines = medicines,
            onDismiss = { showAdd = false },
            onSave = { supId, poNo, paid, method, lines, note, disc ->
                onRecordPurchase(supId, poNo, paid, method, lines, note, disc) { showAdd = false }
            }
        )
    }

    returnTarget?.let { po ->
        var reason by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { returnTarget = null }) {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Purchase Return: ${po.invoiceNo}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("Batch stock & supplier balance will be adjusted automatically.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(reason, { reason = it }, label = { Text(s.reason) }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton({ returnTarget = null }, Modifier.weight(1f)) { Text(s.cancel) }
                        Button({
                            onPurchaseReturn(po.id, reason)
                            returnTarget = null
                        }, colors = ButtonDefaults.buttonColors(containerColor = StatusDanger), modifier = Modifier.weight(1f)) {
                            Text("Confirm")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordPurchaseDialog(
    suppliers: List<Supplier>,
    medicines: List<Medicine>,
    onDismiss: () -> Unit,
    onSave: (Long, String, Double, String, List<PurchaseLineRequest>, String, Double) -> Unit
) {
    val s = LocalAppStrings.current
    var selectedSup by remember { mutableStateOf(suppliers.first()) }
    var selectedMed by remember { mutableStateOf(medicines.first()) }
    var supExp by remember { mutableStateOf(false) }
    var medExp by remember { mutableStateOf(false) }
    var poNo by remember { mutableStateOf("") }
    var batchNo by remember { mutableStateOf("B-${System.currentTimeMillis() % 10000}") }
    var expDate by remember { mutableStateOf("2028-06-30") }
    var qtyStr by remember { mutableStateOf("10") }
    var upbStr by remember { mutableStateOf(selectedMed.effectiveUnitsPerBox().toString()) }
    var buyStr by remember { mutableStateOf("") }
    var mrpStr by remember { mutableStateOf("") }
    var sellStr by remember { mutableStateOf("") }
    var discountStr by remember { mutableStateOf("0") }
    var paidStr by remember { mutableStateOf("") }

    val qty = qtyStr.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val upb = upbStr.toIntOrNull()?.coerceAtLeast(1) ?: 1
    val buy = buyStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val discount = discountStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val gross = qty * buy
    val netTotal = (gross - discount).coerceAtLeast(0.0)
    val unitBuy = buy / upb

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.recordPurchase, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ExposedDropdownMenuBox(supExp, { supExp = !supExp }) {
                    OutlinedTextField(selectedSup.name, {}, readOnly = true, label = { Text(s.suppliers) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(supExp) }, modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                    ExposedDropdownMenu(supExp, { supExp = false }) {
                        suppliers.forEach { sup -> DropdownMenuItem(text = { Text(sup.name) }, onClick = { selectedSup = sup; supExp = false }) }
                    }
                }
                ExposedDropdownMenuBox(medExp, { medExp = !medExp }) {
                    OutlinedTextField(selectedMed.brandName, {}, readOnly = true, label = { Text(s.brandName) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(medExp) }, modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                    ExposedDropdownMenu(medExp, { medExp = false }) {
                        medicines.forEach { med ->
                            DropdownMenuItem(
                                text = { Text(med.brandName) },
                                onClick = {
                                    selectedMed = med
                                    upbStr = med.effectiveUnitsPerBox().toString()
                                    medExp = false
                                }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(poNo, { poNo = it }, label = { Text("PO #") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(batchNo, { batchNo = it }, label = { Text(s.batch) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(expDate, { expDate = it }, label = { Text("Expiry (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(qtyStr, { qtyStr = it }, label = { Text("Box Qty") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(upbStr, { upbStr = it }, label = { Text("Units/Box") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(buyStr, { buyStr = it }, label = { Text("Buy/Box ৳") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(mrpStr, { mrpStr = it }, label = { Text("MRP/Box ৳") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(sellStr, { sellStr = it }, label = { Text("Sale/Box ৳") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(discountStr, { discountStr = it }, label = { Text("Discount ৳") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Text(
                    "Auto Per-Unit Buy: ${formatTaka(unitBuy)} • Total Units: ${qty * upb} • Net: ${formatTaka(netTotal)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = EmeraldPrimary
                )
                OutlinedTextField(paidStr, { paidStr = it }, label = { Text("Paid now (Net: ${formatTaka(netTotal)})") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onDismiss, Modifier.weight(1f)) { Text(s.cancel) }
                    Button({
                        val mrpVal = mrpStr.toDoubleOrNull() ?: 0.0
                        val sellVal = sellStr.toDoubleOrNull() ?: if (mrpVal > 0) mrpVal else buy
                        val line = PurchaseLineRequest(
                            medicineId = selectedMed.id,
                            medicineName = selectedMed.brandName,
                            batchNo = batchNo,
                            mfgDate = formatIsoDate(System.currentTimeMillis()),
                            expiryDate = expDate,
                            qty = qty,
                            purchasePrice = buy,
                            sellingPrice = sellVal,
                            wholesalePrice = (buy + sellVal) / 2.0,
                            unitsPerBox = upb,
                            mrp = if (mrpVal > 0) mrpVal else sellVal
                        )
                        onSave(selectedSup.id, poNo, paidStr.toDoubleOrNull() ?: netTotal, "CASH", listOf(line), "Purchase entry", discount)
                    }, enabled = qty > 0 && buy > 0.0, modifier = Modifier.weight(1f)) { Text(s.save) }
                }
            }
        }
    }
}

@Composable
fun PartiesScreen(
    customers: List<Customer>,
    suppliers: List<Supplier>,
    onBack: () -> Unit,
    onAddCustomer: (String, String, String, Double, () -> Unit) -> Unit,
    onCollectDue: (Long, Double, String, String, () -> Unit) -> Unit,
    onAddSupplier: (String, String, String, String, Double, () -> Unit) -> Unit,
    onPaySupplier: (Long, Double, String, String, () -> Unit) -> Unit
) {
    val s = LocalAppStrings.current
    var tab by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var settleCust by remember { mutableStateOf<Customer?>(null) }
    var settleSup by remember { mutableStateOf<Supplier?>(null) }

    SubScreenScaffold(
        title = "${s.customers} & ${s.suppliers}",
        onBack = onBack,
        fab = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(s.addParty) }
            )
        }
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(s.customers) })
                Tab(tab == 1, { tab = 1 }, text = { Text(s.suppliers) })
            }
            if (tab == 0) {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(customers, key = { it.id }) { c ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.name, fontWeight = FontWeight.Bold)
                                    Text("${c.phone} • ${c.address}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${s.due}: ${formatTaka(c.dueBalance)}", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = if (c.dueBalance > 0) StatusDanger else StatusSuccess)
                                }
                                if (c.dueBalance > 0) {
                                    Button(onClick = { settleCust = c }) { Text(s.collectDue) }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(suppliers, key = { it.id }) { sup ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sup.name, fontWeight = FontWeight.Bold)
                                    Text("${sup.company} • ${sup.phone}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${s.payables}: ${formatTaka(sup.payableBalance)}", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = if (sup.payableBalance > 0) StatusDanger else StatusSuccess)
                                }
                                if (sup.payableBalance > 0) {
                                    Button(onClick = { settleSup = sup }) { Text(s.payDue) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var company by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var addr by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showAdd = false }) {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (tab == 0) s.customers else s.suppliers, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(name, { name = it }, label = { Text(s.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (tab == 1) OutlinedTextField(company, { company = it }, label = { Text(s.company) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(phone, { phone = it }, label = { Text(s.phone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(addr, { addr = it }, label = { Text(s.address) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton({ showAdd = false }, Modifier.weight(1f)) { Text(s.cancel) }
                        Button({
                            if (tab == 0) onAddCustomer(name, phone, addr, 0.0) { showAdd = false }
                            else onAddSupplier(name, company, phone, addr, 0.0) { showAdd = false }
                        }, Modifier.weight(1f)) { Text(s.save) }
                    }
                }
            }
        }
    }

    settleCust?.let { c ->
        SettleDueDialog(title = "${s.collectDue}: ${c.name}", maxAmount = c.dueBalance, onDismiss = { settleCust = null }) { amt, method, note ->
            onCollectDue(c.id, amt, method, note) { settleCust = null }
        }
    }

    settleSup?.let { sup ->
        SettleDueDialog(title = "${s.payDue}: ${sup.name}", maxAmount = sup.payableBalance, onDismiss = { settleSup = null }) { amt, method, note ->
            onPaySupplier(sup.id, amt, method, note) { settleSup = null }
        }
    }
}

@Composable
private fun SettleDueDialog(title: String, maxAmount: Double, onDismiss: () -> Unit, onConfirm: (Double, String, String) -> Unit) {
    val s = LocalAppStrings.current
    var amtStr by remember { mutableStateOf("%.0f".format(maxAmount)) }
    var method by remember { mutableStateOf("CASH") }
    var note by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(amtStr, { amtStr = it }, label = { Text("Amount (max ${formatTaka(maxAmount)})") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("CASH", "BKASH", "NAGAD").forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text(s.reason) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onDismiss, Modifier.weight(1f)) { Text(s.cancel) }
                    Button({ onConfirm(amtStr.toDoubleOrNull() ?: 0.0, method, note) }, Modifier.weight(1f)) { Text(s.save) }
                }
            }
        }
    }
}

@Composable
fun AlertsScreen(
    medicines: List<MedicineWithStock>,
    onBack: () -> Unit,
    onSendNotification: () -> Unit
) {
    val s = LocalAppStrings.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) onSendNotification()
    }
    val lowList = medicines.filter { it.isLowStock }
    val nearList = medicines.filter { it.isNearExpiry }
    val expList = medicines.filter { it.hasExpiredBatch }

    SubScreenScaffold(title = s.alertsCenter, onBack = onBack) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else onSendNotification()
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(s.sendAlertNotif)
                }
            }
            if (expList.isNotEmpty()) {
                item { Text("${s.expired} (${expList.size})", fontWeight = FontWeight.Bold, color = StatusDanger) }
                items(expList) { m -> AlertRow(m.medicine.brandName, m.medicine.genericName, s.expiredBlocked, StatusDanger, StatusDangerBg) }
            }
            if (nearList.isNotEmpty()) {
                item { Text("${s.nearExpiry} (${nearList.size})", fontWeight = FontWeight.Bold, color = StatusWarning) }
                items(nearList) { m -> AlertRow(m.medicine.brandName, "Exp: ${m.nearestExpiry ?: "-"}", s.nearExpiry, StatusWarning, StatusWarningBg) }
            }
            if (lowList.isNotEmpty()) {
                item { Text("${s.lowStock} (${lowList.size})", fontWeight = FontWeight.Bold, color = StatusWarning) }
                items(lowList) { m -> AlertRow(m.medicine.brandName, "Avail: ${m.sellableQty} / Min: ${m.medicine.minStockAlert}", s.lowStock, StatusWarning, StatusWarningBg) }
            }
        }
    }
}

@Composable
private fun AlertRow(title: String, subtitle: String, badge: String, fg: Color, bg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = InkPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = InkSecondary)
            }
            StatusPill(badge, fg, Color.White)
        }
    }
}

@Composable
fun SettingsScreen(
    role: UserRole,
    settings: PharmacySettings,
    syncStatus: com.example.data.remote.CloudSyncStatus,
    onBack: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onSaveProfile: (String, String, String, String, Double, Int, String) -> Unit,
    onPushCloud: () -> Unit,
    onPullCloud: () -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: (String, () -> Unit) -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var name by remember { mutableStateOf(settings.pharmacyName) }
    var addr by remember { mutableStateOf(settings.pharmacyAddress) }
    var phone by remember { mutableStateOf(settings.pharmacyPhone) }
    var lic by remember { mutableStateOf(settings.licenseNo) }
    var vat by remember { mutableStateOf(settings.defaultVatPercent.toString()) }
    var widthMm by remember { mutableIntStateOf(settings.thermalWidthMm) }
    var footer by remember { mutableStateOf(settings.receiptFooter) }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (!text.isNullOrBlank()) onRestoreBackup(text) {}
        }
    }

    SubScreenScaffold(title = s.settings, onBack = onBack) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Language & Theme card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.languageLabel, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(settings.language == AppLanguage.EN, { onLanguageChange(AppLanguage.EN) }, label = { Text("English") })
                        FilterChip(settings.language == AppLanguage.BN, { onLanguageChange(AppLanguage.BN) }, label = { Text("বাংলা") })
                    }
                    HorizontalDivider()
                    Text(s.themeLabel, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(settings.themePreference == ThemePreference.SYSTEM, { onThemeChange(ThemePreference.SYSTEM) }, label = { Text(s.themeSystem) })
                        FilterChip(settings.themePreference == ThemePreference.LIGHT, { onThemeChange(ThemePreference.LIGHT) }, label = { Text(s.themeLight) })
                        FilterChip(settings.themePreference == ThemePreference.DARK, { onThemeChange(ThemePreference.DARK) }, label = { Text(s.themeDark) })
                    }
                }
            }

            // Pharmacy profile card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.pharmacyProfile, fontWeight = FontWeight.Bold)
                    OutlinedTextField(name, { name = it }, label = { Text(s.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(addr, { addr = it }, label = { Text(s.address) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(phone, { phone = it }, label = { Text(s.phone) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(lic, { lic = it }, label = { Text(s.licenseNo) }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(vat, { vat = it }, label = { Text("${s.vat} %") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    }
                    Text(s.thermalWidth, style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(widthMm == 58, { widthMm = 58 }, label = { Text("58 mm") })
                        FilterChip(widthMm == 80, { widthMm = 80 }, label = { Text("80 mm") })
                    }
                    OutlinedTextField(footer, { footer = it }, label = { Text("Receipt Footer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (role.canEditSettings) {
                        Button(
                            onClick = { onSaveProfile(name, addr, phone, lic, vat.toDoubleOrNull() ?: 0.0, widthMm, footer) },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text(s.save) }
                    }
                }
            }

            // Firebase Cloud Sync card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                val (badgeLabel, badgeFg, badgeBg) = when (syncStatus.state) {
                    com.example.data.remote.CloudSyncState.SYNCED -> Triple("SYNCED", StatusSuccess, MintContainer)
                    com.example.data.remote.CloudSyncState.SYNCING -> Triple("SYNCING", EmeraldPrimary, MintContainer)
                    com.example.data.remote.CloudSyncState.OFFLINE -> Triple("OFFLINE", StatusWarning, StatusWarningBg)
                    com.example.data.remote.CloudSyncState.ERROR -> Triple("ERROR", StatusDanger, StatusDangerBg)
                    com.example.data.remote.CloudSyncState.IDLE -> Triple("READY", InkSecondary, MaterialTheme.colorScheme.surfaceVariant)
                }
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (settings.language == AppLanguage.BN) "ক্লাউড সিঙ্ক (Firebase RTDB)" else "Cloud Sync (Firebase RTDB)",
                            fontWeight = FontWeight.Bold
                        )
                        StatusPill(badgeLabel, badgeFg, badgeBg)
                    }
                    Text(
                        "${syncStatus.message} • Last: ${syncStatus.lastSyncedFormatted}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Project: chat-881cc (/medidesk)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (syncStatus.state == com.example.data.remote.CloudSyncState.ERROR &&
                        syncStatus.message.contains("Permission", ignoreCase = true)
                    ) {
                        val rtdbRules = "{\n  \"rules\": {\n    \"medidesk\": {\n      \".read\": true,\n      \".write\": true\n    },\n    \"pharmacy\": {\n      \".read\": true,\n      \".write\": true\n    }\n  }\n}"
                        Surface(
                            color = StatusDangerBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    if (settings.language == AppLanguage.BN)
                                        "Firebase Console → Realtime Database → Rules-এ নিচের rule publish করুন:"
                                    else
                                        "Open Firebase Console → Realtime Database → Rules and publish:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusDanger
                                )
                                Text(
                                    rtdbRules,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = InkPrimary
                                )
                                TextButton(
                                    onClick = {
                                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Firebase RTDB Rules", rtdbRules))
                                        android.widget.Toast.makeText(context, "Rules copied", android.widget.Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.testTag("copy_rtdb_rules_button")
                                ) {
                                    Text(if (settings.language == AppLanguage.BN) "Rules কপি করুন" else "Copy Rules")
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onPushCloud,
                            modifier = Modifier.weight(1f).testTag("push_cloud_button")
                        ) {
                            Text(if (settings.language == AppLanguage.BN) "ক্লাউডে পাঠান" else "Push Now")
                        }
                        OutlinedButton(
                            onClick = onPullCloud,
                            modifier = Modifier.weight(1f).testTag("pull_cloud_button")
                        ) {
                            Text(if (settings.language == AppLanguage.BN) "ক্লাউড থেকে নিন" else "Pull Now")
                        }
                    }
                }
            }

            // Backup & Restore
            if (role.canBackupRestore) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(s.backupRestore, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) { Text(s.exportBackup) }
                            OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) }, modifier = Modifier.weight(1f)) { Text(s.importBackup) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UsersScreen(
    users: List<UserAccount>,
    language: AppLanguage,
    onBack: () -> Unit,
    onAddUser: (String, String, String, UserRole, String, () -> Unit) -> Unit,
    onToggleActive: (UserAccount, Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    var showAdd by remember { mutableStateOf(false) }

    SubScreenScaffold(
        title = s.userRoles,
        onBack = onBack,
        fab = { ExtendedFloatingActionButton(onClick = { showAdd = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text(s.addUser) }) }
    ) { pad ->
        LazyColumn(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(users, key = { it.id }) { u ->
                val r = UserRole.fromNameSafe(u.role)
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(u.displayName, fontWeight = FontWeight.Bold)
                            Text("@${u.username} • ${u.email}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RoleBadge(r, language)
                        }
                        Switch(checked = u.active, onCheckedChange = { onToggleActive(u, it) })
                    }
                }
            }
        }
    }

    if (showAdd) {
        var username by remember { mutableStateOf("") }
        var fullName by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var pin by remember { mutableStateOf("") }
        var selectedRole by remember { mutableStateOf(UserRole.SALES_STAFF) }
        val isValid = fullName.isNotBlank() && username.isNotBlank() && pin.length >= 4
        Dialog(onDismissRequest = { showAdd = false }) {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(18.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.addUser, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(fullName, { fullName = it }, label = { Text(s.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(username, { username = it }, label = { Text(s.username) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(pin, { pin = it }, label = { Text("${s.passwordOrPin} (min 4 chars)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text(s.selectRole, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        UserRole.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { r ->
                                    FilterChip(
                                        selected = selectedRole == r,
                                        onClick = { selectedRole = r },
                                        label = {
                                            Text(
                                                if (language == AppLanguage.BN) r.labelBn else r.labelEn,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.weight(1f).testTag("role_chip_${r.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton({ showAdd = false }, Modifier.weight(1f)) { Text(s.cancel) }
                        Button(
                            enabled = isValid,
                            onClick = { onAddUser(username, fullName, email, selectedRole, pin) { showAdd = false } },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.save) }
                    }
                }
            }
        }
    }
}

@Composable
fun AuditLogsScreen(logs: List<AuditLog>, onBack: () -> Unit) {
    val s = LocalAppStrings.current
    SubScreenScaffold(title = s.auditLogs, onBack = onBack) { pad ->
        LazyColumn(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(logs, key = { it.id }) { log ->
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatusPill(log.action, EmeraldPrimary, MintContainer)
                            Text(formatDateTime(log.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(log.details, style = MaterialTheme.typography.bodySmall)
                        Text("${log.actorName} (${log.actorRole})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
