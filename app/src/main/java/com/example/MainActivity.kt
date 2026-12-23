package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ui.components.ThermalReceiptDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.BengaliStrings
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.screens.*
import com.example.ui.state.MainViewModel
import com.example.ui.theme.MediDeskTheme

enum class AppTab(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    POS("pos", Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale),
    INVENTORY("inventory", Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
    ACCOUNTS("accounts", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    MORE("more", Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as MediDeskApp).container

        setContent {
            val vm: MainViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { MainViewModel(appContainer) }
                }
            )
            MediDeskRoot(vm)
        }
    }
}

@Composable
private fun MediDeskRoot(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currentUser by vm.currentUser.collectAsStateWithLifecycle()
    val role by vm.currentRole.collectAsStateWithLifecycle()
    val loginError by vm.loginError.collectAsStateWithLifecycle()
    val activeReceipt by vm.activeReceipt.collectAsStateWithLifecycle()

    val strings = if (settings.language == AppLanguage.BN) BengaliStrings else EnglishStrings
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.syncManager.refreshSyncNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        vm.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    MediDeskTheme(themePreference = settings.themePreference) {
        CompositionLocalProvider(LocalAppStrings provides strings) {
            if (currentUser == null) {
                LoginScreen(
                    pharmacyName = settings.pharmacyName,
                    language = settings.language,
                    errorMessage = loginError,
                    onLanguageChange = vm::setLanguage,
                    onSignIn = vm::signIn,
                    onClearError = vm::clearLoginError
                )
            } else {
                val user = currentUser!!
                var activeTab by remember { mutableStateOf(AppTab.HOME) }
                var moreSection by remember { mutableStateOf(MoreSection.HUB) }
                var showQuickExpense by remember { mutableStateOf(false) }

                val medicinesWithStock by vm.medicinesWithStock.collectAsStateWithLifecycle()
                val medicines by vm.medicines.collectAsStateWithLifecycle()
                val customers by vm.customers.collectAsStateWithLifecycle()
                val suppliers by vm.suppliers.collectAsStateWithLifecycle()
                val sales by vm.sales.collectAsStateWithLifecycle()
                val purchases by vm.purchases.collectAsStateWithLifecycle()
                val purchaseItems by vm.purchaseItems.collectAsStateWithLifecycle()
                val purchaseReturns by vm.purchaseReturns.collectAsStateWithLifecycle()
                val purchaseReturnItems by vm.purchaseReturnItems.collectAsStateWithLifecycle()
                val batches by vm.batches.collectAsStateWithLifecycle()
                val expenses by vm.expenses.collectAsStateWithLifecycle()
                val payments by vm.payments.collectAsStateWithLifecycle()
                val ledger by vm.stockLedger.collectAsStateWithLifecycle()
                val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
                val users by vm.users.collectAsStateWithLifecycle()
                val cart by vm.cart.collectAsStateWithLifecycle()
                val posRateMode by vm.posRateMode.collectAsStateWithLifecycle()
                val today by vm.todayFinancials.collectAsStateWithLifecycle()
                val monthly by vm.monthlyFinancials.collectAsStateWithLifecycle()
                val yearly by vm.yearlyFinancials.collectAsStateWithLifecycle()
                val closingCash by vm.cashClosingBalance.collectAsStateWithLifecycle()
                val stockValue by vm.stockValue.collectAsStateWithLifecycle()
                val receivables by vm.totalReceivables.collectAsStateWithLifecycle()
                val payables by vm.totalPayables.collectAsStateWithLifecycle()
                val chartPoints by vm.last7DaysChart.collectAsStateWithLifecycle()
                val openScanner by vm.openScannerTrigger.collectAsStateWithLifecycle()
                val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()

                val lowCount = medicinesWithStock.count { it.isLowStock }
                val nearCount = medicinesWithStock.count { it.isNearExpiry }
                val expCount = medicinesWithStock.count { it.hasExpiredBatch }
                val totalAlerts = lowCount + nearCount + expCount

                val tabLabel: (AppTab) -> String = { tab ->
                    when (tab) {
                        AppTab.HOME -> strings.navHome
                        AppTab.POS -> strings.navPos
                        AppTab.INVENTORY -> strings.navInventory
                        AppTab.ACCOUNTS -> strings.navAccounts
                        AppTab.MORE -> strings.navMore
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isExpanded = maxWidth >= 600.dp

                    val contentBlock: @Composable (Modifier) -> Unit = { mod ->
                        Box(modifier = mod) {
                            when (activeTab) {
                                AppTab.HOME -> DashboardScreen(
                                    user = user,
                                    role = role,
                                    settings = settings,
                                    today = today,
                                    stockValue = stockValue,
                                    lowStockCount = lowCount,
                                    nearExpiryCount = nearCount,
                                    expiredCount = expCount,
                                    receivables = receivables,
                                    payables = payables,
                                    chartPoints = chartPoints,
                                    recentSales = sales,
                                    onLanguageChange = vm::setLanguage,
                                    onNavigatePos = { scan ->
                                        if (scan) vm.requestOpenScanner(true)
                                        activeTab = AppTab.POS
                                    },
                                    onNavigateInventory = { activeTab = AppTab.INVENTORY },
                                    onNavigateAccounts = { activeTab = AppTab.ACCOUNTS },
                                    onNavigateAlerts = {
                                        activeTab = AppTab.MORE
                                        moreSection = MoreSection.ALERTS
                                    },
                                    onNavigateSalesHistory = {
                                        activeTab = AppTab.MORE
                                        moreSection = MoreSection.SALES_HISTORY
                                    },
                                    onOpenReceipt = vm::openReceiptForSale,
                                    onQuickExpense = {
                                        if (role.canManageExpenses) showQuickExpense = true
                                        else vm.emitMsg(strings.accessDenied)
                                    }
                                )
                                AppTab.POS -> PosScreen(
                                    role = role,
                                    settings = settings,
                                    medicines = medicinesWithStock,
                                    customers = customers,
                                    cart = cart,
                                    posRateMode = posRateMode,
                                    onPosRateModeChange = vm::setPosRateMode,
                                    openScannerInitially = openScanner,
                                    onScannerHandled = { vm.requestOpenScanner(false) },
                                    onBarcodeScanned = vm::addToCartByBarcode,
                                    onAddBatch = { med, b, qty, saleUnit, rateMode, doseNote ->
                                        vm.addBatchToCart(med, b, qty, saleUnit, rateMode, doseNote)
                                    },
                                    onUpdateQty = vm::updateCartQty,
                                    onSetQty = vm::setCartQty,
                                    onClearCart = vm::clearCart,
                                    onCheckout = { c, cName, cPhone, totalDisc, vatPct, cash, bk, ng, ov, note ->
                                        vm.checkoutSale(c, cName, cPhone, totalDisc, vatPct, cash, bk, ng, ov, note) {}
                                    }
                                )
                                AppTab.INVENTORY -> InventoryScreen(
                                    role = role,
                                    medicines = medicinesWithStock,
                                    ledger = ledger,
                                    onSaveMedicineWithRate = vm::saveMedicineWithRate,
                                    onAddBatch = vm::addBatch,
                                    onUpdateBatchPrices = vm::updateBatchPrices,
                                    onAdjustStock = vm::adjustStock
                                )
                                AppTab.ACCOUNTS -> AccountsScreen(
                                    role = role,
                                    settings = settings,
                                    daily = today,
                                    monthly = monthly,
                                    yearly = yearly,
                                    closingCash = closingCash,
                                    receivables = receivables,
                                    payables = payables,
                                    expenses = expenses,
                                    payments = payments,
                                    sales = sales,
                                    onUpdateOpeningCash = vm::setOpeningCash,
                                    onAddExpense = vm::addExpense,
                                    onExportPdf = { label, p ->
                                        vm.exportManager.shareReportPdf(
                                            title = "Financial Report",
                                            periodLabel = label,
                                            settings = settings,
                                            summaryLines = listOf(
                                                "Sales Total" to "Tk ${"%.2f".format(p.grossSales)}",
                                                "Purchases" to "Tk ${"%.2f".format(p.purchasesTotal)}",
                                                "Expenses" to "Tk ${"%.2f".format(p.expensesTotal)}",
                                                "Gross Profit" to "Tk ${"%.2f".format(p.grossProfit)}",
                                                "Net Profit" to "Tk ${"%.2f".format(p.netProfit)}",
                                                "Cash Received" to "Tk ${"%.2f".format(p.cashCollected)}",
                                                "bKash Received" to "Tk ${"%.2f".format(p.bkashCollected)}",
                                                "Nagad Received" to "Tk ${"%.2f".format(p.nagadCollected)}",
                                                "Credit Due (Unpaid)" to "Tk ${"%.2f".format(p.creditDueIssued)}",
                                                "Customer Receivables" to "Tk ${"%.2f".format(receivables)}",
                                                "Supplier Payables" to "Tk ${"%.2f".format(payables)}"
                                            ),
                                            sales = sales
                                        )
                                    },
                                    onExportCsv = { label -> vm.exportManager.shareSalesCsv(label, sales) }
                                )
                                AppTab.MORE -> when (moreSection) {
                                    MoreSection.HUB -> MoreHubScreen(
                                        user = user,
                                        role = role,
                                        settings = settings,
                                        alertCount = totalAlerts,
                                        onOpenSection = { moreSection = it },
                                        onSignOut = vm::signOut
                                    )
                                    MoreSection.SALES_HISTORY -> SalesHistoryScreen(
                                        role = role,
                                        sales = sales,
                                        onBack = { moreSection = MoreSection.HUB },
                                        onOpenReceipt = vm::openReceiptForSale,
                                        onProcessReturn = vm::processReturn
                                    )
                                    MoreSection.PURCHASES -> PurchaseModuleScreen(
                                        role = role,
                                        settings = settings,
                                        purchases = purchases,
                                        purchaseItems = purchaseItems,
                                        purchaseReturns = purchaseReturns,
                                        purchaseReturnItems = purchaseReturnItems,
                                        suppliers = suppliers,
                                        medicines = medicines,
                                        batches = batches,
                                        onBack = { moreSection = MoreSection.HUB },
                                        onCreatePurchase = { date, supId, invNo, paid, method, lines, note, disc, onDone ->
                                            vm.recordPurchaseDetailed(date, supId, invNo, paid, method, lines, note, disc, onDone = onDone)
                                        },
                                        onEditPurchase = vm::editPurchaseInvoice,
                                        onCancelPurchase = vm::cancelPurchaseInvoice,
                                        onProcessReturn = vm::processDetailedPurchaseReturn,
                                        onPrintInvoiceA4 = { details ->
                                            val activity = context.findActivity()
                                            if (activity != null) {
                                                vm.exportManager.printPurchaseInvoiceA4(activity, details, settings)
                                            } else {
                                                vm.exportManager.sharePurchaseInvoicePdf(details, settings)
                                            }
                                        },
                                        onShareInvoicePdf = { details ->
                                            vm.exportManager.sharePurchaseInvoicePdf(details, settings)
                                        },
                                        onExportReportPdf = { title, period, summary, rows ->
                                            vm.exportManager.sharePurchaseReportPdf(title, period, settings, summary, rows)
                                        },
                                        onExportReportCsv = { title, period, headers, rows ->
                                            vm.exportManager.sharePurchaseReportCsv(title, period, headers, rows)
                                        }
                                    )
                                    MoreSection.PARTIES -> PartiesScreen(
                                        customers = customers,
                                        suppliers = suppliers,
                                        onBack = { moreSection = MoreSection.HUB },
                                        onAddCustomer = vm::saveCustomer,
                                        onCollectDue = vm::collectCustomerDue,
                                        onAddSupplier = vm::saveSupplier,
                                        onPaySupplier = vm::paySupplierDue
                                    )
                                    MoreSection.ALERTS -> AlertsScreen(
                                        medicines = medicinesWithStock,
                                        onBack = { moreSection = MoreSection.HUB },
                                        onSendNotification = vm::sendAlertsNotification
                                    )
                                    MoreSection.SETTINGS -> SettingsScreen(
                                        role = role,
                                        settings = settings,
                                        syncStatus = syncStatus,
                                        onBack = { moreSection = MoreSection.HUB },
                                        onLanguageChange = vm::setLanguage,
                                        onThemeChange = vm::setTheme,
                                        onSaveProfile = vm::saveProfile,
                                        onPushCloud = vm::pushToCloudNow,
                                        onPullCloud = vm::pullFromCloudNow,
                                        onExportBackup = vm::exportBackupAndShare,
                                        onRestoreBackup = vm::restoreBackupJson
                                    )
                                    MoreSection.USERS -> UsersScreen(
                                        users = users,
                                        language = settings.language,
                                        onBack = { moreSection = MoreSection.HUB },
                                        onAddUser = vm::createUser,
                                        onToggleActive = vm::toggleUserActive
                                    )
                                    MoreSection.AUDIT_LOGS -> AuditLogsScreen(
                                        logs = auditLogs,
                                        onBack = { moreSection = MoreSection.HUB }
                                    )
                                }
                            }
                        }
                    }

                    if (isExpanded) {
                        Scaffold(
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            contentWindowInsets = WindowInsets(0, 0, 0, 0)
                        ) { pad ->
                            Row(modifier = Modifier.fillMaxSize().padding(pad)) {
                                NavigationRail(modifier = Modifier.statusBarsPadding().navigationBarsPadding()) {
                                    AppTab.entries.forEach { tab ->
                                        val selected = activeTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = {
                                                activeTab = tab
                                                if (tab == AppTab.MORE) moreSection = MoreSection.HUB
                                            },
                                            icon = {
                                                Icon(
                                                    if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tabLabel(tab)
                                                )
                                            },
                                            label = { Text(tabLabel(tab)) },
                                            modifier = Modifier.testTag("nav_${tab.route}")
                                        )
                                    }
                                }
                                contentBlock(Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    } else {
                        Scaffold(
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            bottomBar = {
                                NavigationBar(
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    AppTab.entries.forEach { tab ->
                                        val selected = activeTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                activeTab = tab
                                                if (tab == AppTab.MORE) moreSection = MoreSection.HUB
                                            },
                                            icon = {
                                                BadgedBox(
                                                    badge = {
                                                        if (tab == AppTab.MORE && totalAlerts > 0) {
                                                            Badge { Text(totalAlerts.toString()) }
                                                        } else if (tab == AppTab.POS && cart.isNotEmpty()) {
                                                            Badge { Text(cart.sumOf { it.qty }.toString()) }
                                                        }
                                                    }
                                                ) {
                                                    Icon(
                                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tabLabel(tab)
                                                    )
                                                }
                                            },
                                            label = { Text(tabLabel(tab), maxLines = 1) },
                                            modifier = Modifier.testTag("nav_${tab.route}")
                                        )
                                    }
                                }
                            }
                        ) { pad ->
                            contentBlock(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding()))
                        }
                    }
                }

                if (showQuickExpense) {
                    AddExpenseDialog(
                        onDismiss = { showQuickExpense = false },
                        onSave = { t, c, a, m, n ->
                            vm.addExpense(t, c, a, m, n) { showQuickExpense = false }
                        }
                    )
                }

                activeReceipt?.let { receipt ->
                    ThermalReceiptDialog(
                        receipt = receipt,
                        settings = settings,
                        onPrint = {
                            val activity = context.findActivity()
                            if (activity != null) {
                                vm.exportManager.printReceiptPdf(activity, receipt, settings)
                            } else {
                                vm.exportManager.shareReceiptPdf(receipt, settings)
                            }
                        },
                        onSharePdf = { vm.exportManager.shareReceiptPdf(receipt, settings) },
                        onDismiss = vm::dismissReceipt
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
