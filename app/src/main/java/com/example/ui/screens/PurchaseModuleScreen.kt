package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.data.repository.PurchaseDetailsData
import com.example.data.repository.PurchaseLineRequest
import com.example.data.repository.PurchaseReturnLineRequest
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.formatDateTime
import com.example.ui.i18n.formatIsoDate
import com.example.ui.i18n.formatTaka
import com.example.ui.theme.*
import com.example.util.UserRole
import java.util.Calendar
import java.util.Locale

private const val HISTORY_PAGE_SIZE = 15

@Composable
fun PurchaseModuleScreen(
    role: UserRole,
    settings: PharmacySettings,
    purchases: List<Purchase>,
    purchaseItems: List<PurchaseItem>,
    purchaseReturns: List<PurchaseReturn>,
    purchaseReturnItems: List<PurchaseReturnItem>,
    suppliers: List<Supplier>,
    medicines: List<Medicine>,
    batches: List<MedicineBatch>,
    onBack: () -> Unit,
    onCreatePurchase: (
        purchaseDate: Long,
        supplierId: Long,
        invoiceNo: String,
        paidAmount: Double,
        method: String,
        lines: List<PurchaseLineRequest>,
        note: String,
        discountAmount: Double,
        onDone: (Long) -> Unit
    ) -> Unit,
    onEditPurchase: (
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
    ) -> Unit,
    onCancelPurchase: (purchaseId: Long, reason: String, onDone: () -> Unit) -> Unit,
    onProcessReturn: (
        originalPurchaseId: Long,
        returnInvoiceNo: String,
        returnDate: Long,
        reason: String,
        lines: List<PurchaseReturnLineRequest>,
        onDone: () -> Unit
    ) -> Unit,
    onPrintInvoiceA4: (PurchaseDetailsData) -> Unit,
    onShareInvoicePdf: (PurchaseDetailsData) -> Unit,
    onExportReportPdf: (title: String, periodLabel: String, summary: List<Pair<String, String>>, rows: List<List<String>>) -> Unit,
    onExportReportCsv: (title: String, periodLabel: String, headers: List<String>, rows: List<List<String>>) -> Unit
) {
    val isBn = settings.language == AppLanguage.BN
    val s = LocalAppStrings.current
    var activeTab by remember { mutableIntStateOf(0) } // 0=Dash, 1=New, 2=History, 3=Return, 4=Reports
    var detailTarget by remember { mutableStateOf<Purchase?>(null) }
    var editingDetails by remember { mutableStateOf<PurchaseDetailsData?>(null) }
    var preselectedReturnPurchaseId by remember { mutableStateOf<Long?>(null) }
    var cancelTarget by remember { mutableStateOf<Purchase?>(null) }
    var cancelReason by remember { mutableStateOf("") }

    BackHandler {
        if (editingDetails != null) {
            editingDetails = null
            activeTab = 2
        } else if (activeTab != 0) {
            activeTab = 0
        } else {
            onBack()
        }
    }

    val itemsByPurchase = remember(purchaseItems) { purchaseItems.groupBy { it.purchaseId } }
    val medById = remember(medicines) { medicines.associateBy { it.id } }

    // Metrics computed live from Room state
    val todayStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val monthStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val activePurchases = remember(purchases) { purchases.filter { it.status != "CANCELLED" } }
    val todayAmount = remember(activePurchases, todayStart) {
        activePurchases.filter { it.purchaseDate >= todayStart }.sumOf { it.totalAmount }
    }
    val monthAmount = remember(activePurchases, monthStart) {
        activePurchases.filter { it.purchaseDate >= monthStart }.sumOf { it.totalAmount }
    }
    val totalInvoices = activePurchases.size
    val totalReturns = purchaseReturns.size
    val totalPurchasedUnits = remember(activePurchases, itemsByPurchase) {
        activePurchases.sumOf { p ->
            if (p.totalQuantity > 0) p.totalQuantity
            else itemsByPurchase[p.id].orEmpty().sumOf { it.qty }
        }
    }

    val tabTitles = if (isBn) {
        listOf("ড্যাশবোর্ড", "নতুন ক্রয়", "ইতিহাস", "রিটার্ন", "রিপোর্ট")
    } else {
        listOf("Dashboard", "New Purchase", "History", "Return", "Reports")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (editingDetails != null) { editingDetails = null; activeTab = 2 }
                            else if (activeTab != 0) activeTab = 0
                            else onBack()
                        },
                        modifier = Modifier.testTag("purchase_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = if (isBn) "পিছনে" else "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isBn) "ক্রয় ব্যবস্থাপনা" else "Purchase Management",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (editingDetails != null) "Editing ${editingDetails!!.purchase.invoiceNo}"
                            else if (isBn) "ক্রয় • ব্যাচ • রিটার্ন • রিপোর্ট" else "Invoices • Batches • Returns • Reports",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                ScrollableTabRow(selectedTabIndex = activeTab, edgePadding = 12.dp) {
                    tabTitles.forEachIndexed { idx, title ->
                        Tab(
                            selected = activeTab == idx,
                            onClick = {
                                if (idx != 1) editingDetails = null
                                activeTab = idx
                            },
                            text = { Text(title, fontWeight = if (activeTab == idx) FontWeight.Bold else FontWeight.Medium) },
                            modifier = Modifier.testTag("purchase_tab_$idx")
                        )
                    }
                }
            }
        }

        when (activeTab) {
            0 -> PurchaseDashboardTab(
                isBn = isBn,
                todayAmount = todayAmount,
                monthAmount = monthAmount,
                totalInvoices = totalInvoices,
                totalReturns = totalReturns,
                totalPurchasedUnits = totalPurchasedUnits,
                recentInvoices = purchases.take(10),
                itemsByPurchase = itemsByPurchase,
                onNavigateTab = { idx ->
                    editingDetails = null
                    activeTab = idx
                },
                onOpenDetails = { detailTarget = it }
            )
            1 -> {
                if (!role.canManagePurchases) {
                    EmptyStateView("Access Denied", "Only authorized staff can create or edit purchases.")
                } else {
                    PurchaseInvoiceFormSection(
                        isBn = isBn,
                        editing = editingDetails,
                        existingPurchases = purchases,
                        suppliers = suppliers,
                        medicines = medicines,
                        onCancelEdit = {
                            editingDetails = null
                            activeTab = 2
                        },
                        onSubmitNew = { date, supId, invNo, paid, method, lines, note, disc, onDone ->
                            onCreatePurchase(date, supId, invNo, paid, method, lines, note, disc) { createdId ->
                                onDone()
                                activeTab = 2
                            }
                        },
                        onSubmitEdit = { pId, date, invNo, supId, paid, method, lines, note, disc, onDone ->
                            onEditPurchase(pId, date, invNo, supId, paid, method, lines, note, disc) {
                                editingDetails = null
                                onDone()
                                activeTab = 2
                            }
                        }
                    )
                }
            }
            2 -> PurchaseHistoryTab(
                isBn = isBn,
                role = role,
                purchases = purchases,
                itemsByPurchase = itemsByPurchase,
                onView = { detailTarget = it },
                onEdit = { p ->
                    editingDetails = PurchaseDetailsData(p, itemsByPurchase[p.id].orEmpty())
                    activeTab = 1
                },
                onReturn = { p ->
                    preselectedReturnPurchaseId = p.id
                    activeTab = 3
                },
                onPrint = { p ->
                    onPrintInvoiceA4(PurchaseDetailsData(p, itemsByPurchase[p.id].orEmpty()))
                },
                onCancel = { p ->
                    cancelReason = ""
                    cancelTarget = p
                }
            )
            3 -> {
                if (!role.canManagePurchases) {
                    EmptyStateView("Access Denied", "Only authorized staff can process purchase returns.")
                } else {
                    PurchaseReturnSection(
                        isBn = isBn,
                        purchases = purchases,
                        purchaseItems = purchaseItems,
                        purchaseReturns = purchaseReturns,
                        preselectedPurchaseId = preselectedReturnPurchaseId,
                        onClearPreselect = { preselectedReturnPurchaseId = null },
                        onProcessReturn = onProcessReturn
                    )
                }
            }
            4 -> PurchaseReportsSection(
                isBn = isBn,
                purchases = purchases,
                purchaseItems = purchaseItems,
                purchaseReturns = purchaseReturns,
                purchaseReturnItems = purchaseReturnItems,
                suppliers = suppliers,
                medicines = medicines,
                onExportPdf = onExportReportPdf,
                onExportCsv = onExportReportCsv
            )
        }
    }

    detailTarget?.let { p ->
        val details = PurchaseDetailsData(p, itemsByPurchase[p.id].orEmpty())
        PurchaseDetailsDialog(
            details = details,
            settings = settings,
            medicinesById = medById,
            canEdit = role.canManagePurchases && p.status != "CANCELLED" && p.status != "RETURNED",
            canReturn = role.canManagePurchases && p.status != "CANCELLED" && p.status != "RETURNED",
            onPrintA4 = { onPrintInvoiceA4(details) },
            onSharePdf = { onShareInvoicePdf(details) },
            onEdit = {
                detailTarget = null
                editingDetails = details
                activeTab = 1
            },
            onReturn = {
                detailTarget = null
                preselectedReturnPurchaseId = p.id
                activeTab = 3
            },
            onDismiss = { detailTarget = null }
        )
    }

    cancelTarget?.let { p ->
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text(if (isBn) "ইনভয়েস বাতিল করুন?" else "Cancel Invoice ${p.invoiceNo}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isBn) "ইতিহাস স্থায়ীভাবে মুছে ফেলা হবে না। স্টক ও সাপ্লায়ার ব্যালেন্স রিভার্স হবে।"
                        else "Invoice history is preserved with CANCELLED status. Stock and supplier balance will be reversed safely.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = cancelReason,
                        onValueChange = { cancelReason = it },
                        label = { Text(if (isBn) "কারণ" else "Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = StatusDanger),
                    onClick = {
                        onCancelPurchase(p.id, cancelReason.trim()) {
                            cancelTarget = null
                        }
                    }
                ) { Text(if (isBn) "বাতিল নিশ্চিত" else "Cancel Invoice") }
            },
            dismissButton = {
                TextButton(onClick = { cancelTarget = null }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
private fun PurchaseDashboardTab(
    isBn: Boolean,
    todayAmount: Double,
    monthAmount: Double,
    totalInvoices: Int,
    totalReturns: Int,
    totalPurchasedUnits: Int,
    recentInvoices: List<Purchase>,
    itemsByPurchase: Map<Long, List<PurchaseItem>>,
    onNavigateTab: (Int) -> Unit,
    onOpenDetails: (Purchase) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                PurchaseKpiCard(
                    title = if (isBn) "আজকের ক্রয়" else "Today's Purchase",
                    value = formatTaka(todayAmount),
                    icon = Icons.Filled.Today,
                    accent = EmeraldPrimary,
                    bg = MintContainer,
                    modifier = Modifier.weight(1f)
                )
                PurchaseKpiCard(
                    title = if (isBn) "মাসিক ক্রয়" else "Monthly Purchase",
                    value = formatTaka(monthAmount),
                    icon = Icons.Filled.CalendarMonth,
                    accent = StatusInfo,
                    bg = StatusInfoBg,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                PurchaseKpiCard(
                    title = if (isBn) "মোট ইনভয়েস" else "Total Invoices",
                    value = totalInvoices.toString(),
                    icon = Icons.Filled.ReceiptLong,
                    accent = StatusSuccess,
                    bg = StatusSuccessBg,
                    modifier = Modifier.weight(1f)
                )
                PurchaseKpiCard(
                    title = if (isBn) "মোট রিটার্ন" else "Total Returns",
                    value = totalReturns.toString(),
                    icon = Icons.AutoMirrored.Filled.Undo,
                    accent = StatusWarning,
                    bg = StatusWarningBg,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            PurchaseKpiCard(
                title = if (isBn) "মোট ক্রয়কৃত ইউনিট (Smallest Unit)" else "Total Purchased Products (Units)",
                value = "$totalPurchasedUnits units",
                icon = Icons.Filled.Inventory2,
                accent = EmeraldPrimary,
                bg = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Text(
                if (isBn) "দ্রুত নেভিগেশন" else "Quick Actions",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionTile(
                        title = if (isBn) "নতুন ক্রয়" else "New Purchase",
                        icon = Icons.Filled.AddShoppingCart,
                        onClick = { onNavigateTab(1) },
                        modifier = Modifier.weight(1f).testTag("purchase_quick_new")
                    )
                    QuickActionTile(
                        title = if (isBn) "ক্রয় ইতিহাস" else "Purchase History",
                        icon = Icons.Filled.History,
                        onClick = { onNavigateTab(2) },
                        modifier = Modifier.weight(1f).testTag("purchase_quick_history")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionTile(
                        title = if (isBn) "ক্রয় রিটার্ন" else "Purchase Return",
                        icon = Icons.AutoMirrored.Filled.Undo,
                        onClick = { onNavigateTab(3) },
                        modifier = Modifier.weight(1f).testTag("purchase_quick_return")
                    )
                    QuickActionTile(
                        title = if (isBn) "ক্রয় রিপোর্ট" else "Purchase Reports",
                        icon = Icons.Filled.Assessment,
                        onClick = { onNavigateTab(4) },
                        modifier = Modifier.weight(1f).testTag("purchase_quick_reports")
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isBn) "সাম্প্রতিক ক্রয় ইনভয়েস" else "Recent Purchase Invoices",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { onNavigateTab(2) }) {
                    Text(if (isBn) "সব দেখুন" else "View All")
                }
            }
        }
        if (recentInvoices.isEmpty()) {
            item {
                EmptyStateView(
                    if (isBn) "কোনো ক্রয় ইনভয়েস নেই" else "No Purchases Yet",
                    if (isBn) "নতুন ক্রয় ট্যাব থেকে প্রথম ইনভয়েস তৈরি করুন।" else "Tap New Purchase to record your first supplier invoice."
                )
            }
        } else {
            items(recentInvoices, key = { it.id }) { p ->
                val pItems = itemsByPurchase[p.id].orEmpty()
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable { onOpenDetails(p) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(p.invoiceNo, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                            Text(
                                "${p.supplierName} • ${pItems.size} items • ${p.totalQuantity.takeIf { it > 0 } ?: pItems.sumOf { it.qty }} u",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(formatDateTime(p.purchaseDate), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(formatTaka(p.totalAmount), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                            PurchaseStatusBadge(p.status)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PurchaseHistoryTab(
    isBn: Boolean,
    role: UserRole,
    purchases: List<Purchase>,
    itemsByPurchase: Map<Long, List<PurchaseItem>>,
    onView: (Purchase) -> Unit,
    onEdit: (Purchase) -> Unit,
    onReturn: (Purchase) -> Unit,
    onPrint: (Purchase) -> Unit,
    onCancel: (Purchase) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var dateMode by remember { mutableIntStateOf(0) } // 0=All, 1=Today, 2=Month, 3=Custom
    var customStartMs by remember { mutableStateOf<Long?>(null) }
    var customEndMs by remember { mutableStateOf<Long?>(null) }
    var page by remember { mutableIntStateOf(0) }

    val filtered = remember(purchases, itemsByPurchase, query, dateMode, customStartMs, customEndMs) {
        val q = query.trim().lowercase(Locale.US)
        val cal = Calendar.getInstance()
        val todayMs = cal.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val monthMs = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

        purchases.filter { p ->
            val matchDate = when (dateMode) {
                1 -> p.purchaseDate >= todayMs
                2 -> p.purchaseDate >= monthMs
                3 -> {
                    val sOk = customStartMs == null || p.purchaseDate >= customStartMs!!
                    val eOk = customEndMs == null || p.purchaseDate <= customEndMs!! + 86_399_999L
                    sOk && eOk
                }
                else -> true
            }
            if (!matchDate) return@filter false
            if (q.isEmpty()) return@filter true
            val pItems = itemsByPurchase[p.id].orEmpty()
            p.invoiceNo.lowercase(Locale.US).contains(q) ||
                p.supplierName.lowercase(Locale.US).contains(q) ||
                pItems.any {
                    it.medicineName.lowercase(Locale.US).contains(q) ||
                        it.batchNo.lowercase(Locale.US).contains(q)
                }
        }
    }

    LaunchedEffect(filtered.size) {
        val maxPage = ((filtered.size - 1).coerceAtLeast(0)) / HISTORY_PAGE_SIZE
        if (page > maxPage) page = maxPage
    }

    val totalPages = ((filtered.size + HISTORY_PAGE_SIZE - 1) / HISTORY_PAGE_SIZE).coerceAtLeast(1)
    val pageItems = remember(filtered, page) {
        val start = page * HISTORY_PAGE_SIZE
        filtered.drop(start).take(HISTORY_PAGE_SIZE)
    }

    fun pickDate(currentMs: Long?, onPicked: (Long) -> Unit) {
        val c = Calendar.getInstance().apply { if (currentMs != null) timeInMillis = currentMs }
        DatePickerDialog(context, { _, y, m, d ->
            val picked = Calendar.getInstance().apply {
                set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            onPicked(picked)
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; page = 0 },
                    placeholder = { Text(if (isBn) "ইনভয়েস, ওষুধ বা ব্যাচ নম্বর খুঁজুন" else "Search Invoice No, Medicine, Batch No") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("purchase_history_search")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = if (isBn) listOf("সব", "আজ", "এই মাস", "তারিখ সীমা") else listOf("All", "Today", "This Month", "Date Range")
                    items(labels.size) { idx ->
                        FilterChip(
                            selected = dateMode == idx,
                            onClick = { dateMode = idx; page = 0 },
                            label = { Text(labels[idx]) }
                        )
                    }
                }
                if (dateMode == 3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pickDate(customStartMs) { customStartMs = it } }, modifier = Modifier.weight(1f)) {
                            Text(customStartMs?.let { formatIsoDate(it) } ?: "From Date")
                        }
                        OutlinedButton(onClick = { pickDate(customEndMs) { customEndMs = it } }, modifier = Modifier.weight(1f)) {
                            Text(customEndMs?.let { formatIsoDate(it) } ?: "To Date")
                        }
                    }
                }
            }
        }

        if (pageItems.isEmpty()) {
            EmptyStateView(
                if (isBn) "কোনো ইনভয়েস পাওয়া যায়নি" else "No Matching Invoices",
                if (isBn) "সার্চ বা তারিখ ফিল্টার পরিবর্তন করুন।" else "Try adjusting your search or date filter."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(pageItems, key = { it.id }) { p ->
                    val pItems = itemsByPurchase[p.id].orEmpty()
                    val units = p.totalQuantity.takeIf { it > 0 } ?: pItems.sumOf { it.qty }
                    val editable = role.canManagePurchases && p.status != "CANCELLED" && p.status != "RETURNED"
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(p.invoiceNo, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    Text(p.supplierName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "${formatDateTime(p.purchaseDate)} • ${pItems.size} products • $units units",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(formatTaka(p.totalAmount), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                                    PurchaseStatusBadge(p.status)
                                }
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { onView(p) }) {
                                    Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isBn) "বিস্তারিত" else "View")
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (editable) {
                                        IconButton(onClick = { onEdit(p) }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit invoice", modifier = Modifier.size(20.dp))
                                        }
                                        IconButton(onClick = { onReturn(p) }) {
                                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Purchase return", modifier = Modifier.size(20.dp), tint = StatusWarning)
                                        }
                                    }
                                    IconButton(onClick = { onPrint(p) }) {
                                        Icon(Icons.Filled.Print, contentDescription = "Print A4 invoice", modifier = Modifier.size(20.dp), tint = EmeraldPrimary)
                                    }
                                    if (role.canManagePurchases && p.status != "CANCELLED") {
                                        IconButton(onClick = { onCancel(p) }) {
                                            Icon(Icons.Filled.Cancel, contentDescription = "Cancel invoice", modifier = Modifier.size(20.dp), tint = StatusDanger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Pagination footer
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(enabled = page > 0, onClick = { page-- }) {
                        Text(if (isBn) "আগের পাতা" else "Previous")
                    }
                    Text(
                        "Page ${page + 1} / $totalPages (${filtered.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily
                    )
                    TextButton(enabled = page + 1 < totalPages, onClick = { page++ }) {
                        Text(if (isBn) "পরের পাতা" else "Next")
                    }
                }
            }
        }
    }
}

@Composable
private fun PurchaseKpiCard(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(value, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, color = accent)
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun PurchaseStatusBadge(status: String) {
    val (fg, bg) = when (status.uppercase()) {
        "COMPLETED" -> StatusSuccess to StatusSuccessBg
        "PARTIAL_RETURN" -> StatusWarning to StatusWarningBg
        "RETURNED" -> StatusInfo to StatusInfoBg
        "CANCELLED" -> StatusDanger to StatusDangerBg
        else -> StatusInfo to StatusInfoBg
    }
    StatusPill(status.replace("_", " "), fg, bg)
}
