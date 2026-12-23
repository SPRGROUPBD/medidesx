package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.local.Expense
import com.example.data.local.PaymentRecord
import com.example.data.local.PharmacySettings
import com.example.data.local.Sale
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.formatDateTime
import com.example.ui.i18n.formatTaka
import com.example.ui.state.PeriodFinancials
import com.example.ui.state.ReportPeriod
import com.example.ui.theme.*
import com.example.util.UserRole

@Composable
fun AccountsScreen(
    role: UserRole,
    settings: PharmacySettings,
    daily: PeriodFinancials,
    monthly: PeriodFinancials,
    yearly: PeriodFinancials,
    closingCash: Double,
    receivables: Double,
    payables: Double,
    expenses: List<Expense>,
    payments: List<PaymentRecord>,
    sales: List<Sale>,
    onUpdateOpeningCash: (Double) -> Unit,
    onAddExpense: (title: String, category: String, amount: Double, method: String, notes: String, () -> Unit) -> Unit,
    onExportPdf: (String, PeriodFinancials) -> Unit,
    onExportCsv: (String) -> Unit
) {
    val s = LocalAppStrings.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 Summary, 1 Expenses, 2 Payments
    var period by remember { mutableStateOf(ReportPeriod.DAILY) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var showOpeningCashDialog by remember { mutableStateOf(false) }

    val active = when (period) {
        ReportPeriod.DAILY -> daily
        ReportPeriod.MONTHLY -> monthly
        ReportPeriod.YEARLY -> yearly
    }
    val periodLabel = when (period) {
        ReportPeriod.DAILY -> s.daily
        ReportPeriod.MONTHLY -> s.monthly
        ReportPeriod.YEARLY -> s.yearly
    }

    if (!role.canAccessAccounts) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = StatusWarning)
                Text(s.accessDenied, style = MaterialTheme.typography.titleMedium)
            }
        }
        return
    }

    Scaffold(
        floatingActionButton = {
            if (selectedTab == 1 && role.canManageExpenses) {
                ExtendedFloatingActionButton(
                    onClick = { showExpenseDialog = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(s.addExpense) },
                    modifier = Modifier.testTag("accounts_add_expense_fab")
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
                    Text(s.navAccounts, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(s.cashBook) })
                        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(s.expenses) })
                        Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text(s.paymentHistory) })
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                val opts = listOf(ReportPeriod.DAILY to s.daily, ReportPeriod.MONTHLY to s.monthly, ReportPeriod.YEARLY to s.yearly)
                                opts.forEachIndexed { idx, (p, label) ->
                                    SegmentedButton(
                                        selected = period == p,
                                        onClick = { period = p },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = opts.size)
                                    ) { Text(label) }
                                }
                            }
                        }

                        // Cash Book card
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(s.cashBook, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                        TextButton(onClick = { showOpeningCashDialog = true }) { Text("Edit Opening") }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column {
                                            Text(s.openingBalance, style = MaterialTheme.typography.labelSmall)
                                            Text(formatTaka(settings.openingCashBalance), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(s.closingBalance, style = MaterialTheme.typography.labelSmall)
                                            Text(formatTaka(closingCash), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = EmeraldPrimary)
                                        }
                                    }
                                    Text(
                                        s.unpaidDueExcluded,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }

                        // P&L grid
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiMetricCard(s.grossProfit, formatTaka(active.grossProfit), "$periodLabel", Icons.Filled.TrendingUp, StatusSuccess, StatusSuccessBg, Modifier.weight(1f))
                                KpiMetricCard(s.netProfit, formatTaka(active.netProfit), "After expenses", Icons.Filled.AccountBalanceWallet, StatusInfo, StatusInfoBg, Modifier.weight(1f))
                            }
                        }
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiMetricCard(s.todaySales.replace("Today ", ""), formatTaka(active.grossSales), "${active.salesCount} invoices", Icons.Filled.PointOfSale, EmeraldPrimary, MintContainer, Modifier.weight(1f))
                                KpiMetricCard(s.expenses, formatTaka(active.expensesTotal), "Operating cost", Icons.Filled.MoneyOff, StatusDanger, StatusDangerBg, Modifier.weight(1f))
                            }
                        }
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiMetricCard(s.receivables, formatTaka(receivables), "Customer due", Icons.Filled.CallReceived, StatusWarning, StatusWarningBg, Modifier.weight(1f))
                                KpiMetricCard(s.payables, formatTaka(payables), "Supplier due", Icons.Filled.CallMade, PayBkashColor, Color(0xFFFCE4EC), Modifier.weight(1f))
                            }
                        }

                        // Breakdown card
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${s.cashCollected} ($periodLabel)", fontWeight = FontWeight.Bold)
                                    MetricRow(s.cash, formatTaka(active.cashCollected))
                                    MetricRow(s.bkash, formatTaka(active.bkashCollected))
                                    MetricRow(s.nagad, formatTaka(active.nagadCollected))
                                    HorizontalDivider()
                                    MetricRow(s.dueAmount, formatTaka(active.creditDueIssued), highlight = true)
                                    MetricRow(s.purchases, formatTaka(active.purchasesTotal))
                                }
                            }
                        }

                        // Export actions
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { onExportPdf(periodLabel, active) },
                                    modifier = Modifier.weight(1f).testTag("export_pdf_button")
                                ) {
                                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.exportPdf)
                                }
                                Button(
                                    onClick = { onExportCsv(periodLabel) },
                                    modifier = Modifier.weight(1f).testTag("export_csv_button")
                                ) {
                                    Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.exportCsv)
                                }
                            }
                        }
                    }
                }
                1 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(expenses, key = { it.id }) { e ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(e.title, fontWeight = FontWeight.Bold)
                                        Text("${e.category} • ${e.paymentMethod} • ${formatDateTime(e.expenseDate)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(formatTaka(e.amount), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = StatusDanger)
                                }
                            }
                        }
                    }
                }
                2 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(payments, key = { it.id }) { p ->
                            val isIn = p.direction == "IN"
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(p.partyName, fontWeight = FontWeight.Bold)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusPill(p.method, StatusInfo, StatusInfoBg)
                                            Text("${p.refNo} • ${formatDateTime(p.paymentDate)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Text(
                                        "${if (isIn) "+" else "-"}${formatTaka(p.amount)}",
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isIn) StatusSuccess else StatusDanger
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExpenseDialog) {
        AddExpenseDialog(
            onDismiss = { showExpenseDialog = false },
            onSave = { title, cat, amt, method, note ->
                onAddExpense(title, cat, amt, method, note) { showExpenseDialog = false }
            }
        )
    }

    if (showOpeningCashDialog) {
        var valStr by remember { mutableStateOf("%.0f".format(settings.openingCashBalance)) }
        Dialog(onDismissRequest = { showOpeningCashDialog = false }) {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.openingBalance, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = valStr,
                        onValueChange = { valStr = it },
                        label = { Text("Amount (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ showOpeningCashDialog = false }, Modifier.weight(1f)) { Text(s.cancel) }
                        Button({
                            onUpdateOpeningCash(valStr.toDoubleOrNull() ?: settings.openingCashBalance)
                            showOpeningCashDialog = false
                        }, Modifier.weight(1f)) { Text(s.save) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String, highlight: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (highlight) StatusDanger else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = if (highlight) StatusDanger else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun AddExpenseDialog(
    onDismiss: () -> Unit,
    onSave: (title: String, category: String, amount: Double, method: String, notes: String) -> Unit
) {
    val s = LocalAppStrings.current
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Utility") }
    var amountStr by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("CASH") }
    var notes by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s.addExpense, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(title, { title = it }, label = { Text(s.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(category, { category = it }, label = { Text(s.category) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(amountStr, { amountStr = it }, label = { Text("Amount (৳)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("CASH", "BKASH", "NAGAD").forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text(s.reason) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(s.cancel) }
                    Button(
                        onClick = { onSave(title, category, amountStr.toDoubleOrNull() ?: 0.0, method, notes) },
                        modifier = Modifier.weight(1f)
                    ) { Text(s.save) }
                }
            }
        }
    }
}
