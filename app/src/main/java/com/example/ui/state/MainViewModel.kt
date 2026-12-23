package com.example.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.*
import com.example.data.repository.CartLineRequest
import com.example.data.repository.PurchaseDetailsData
import com.example.data.repository.PurchaseLineRequest
import com.example.data.repository.PurchaseReturnLineRequest
import com.example.data.repository.SaleReceiptData
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.formatIsoDate
import com.example.ui.theme.ThemePreference
import com.example.util.UserRole
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class MedicineWithStock(
    val medicine: Medicine,
    val batches: List<MedicineBatch>,
    val totalAvailableQty: Int,
    val sellableQty: Int,
    val nearestExpiry: String?,
    val isLowStock: Boolean,
    val isNearExpiry: Boolean,
    val hasExpiredBatch: Boolean
)

data class CartItem(
    val batchId: Long,
    val medicineId: Long,
    val medicineName: String,
    val batchNo: String,
    val expiryDate: String,
    val availableQty: Int, // max selectable in current unit mode
    val unitPrice: Double,
    val purchasePrice: Double,
    val qty: Int,
    val isPieceMode: Boolean = false,
    val pcsPerPack: Int = 1,
    val doseNote: String = "",
    val saleUnit: String = "UNIT", // UNIT, STRIP, BOX
    val stripPacking: String = "",
    val rateMode: String = "BATCH" // FIXED, BATCH
) {
    val cartKey: String get() = "${batchId}_${saleUnit}_${rateMode}"
    val lineTotal: Double get() = unitPrice * qty
}

data class DailyChartPoint(
    val label: String,
    val sales: Double,
    val profit: Double
)

enum class ReportPeriod { DAILY, MONTHLY, YEARLY }

data class PeriodFinancials(
    val period: ReportPeriod,
    val salesCount: Int = 0,
    val grossSales: Double = 0.0,
    val purchasesTotal: Double = 0.0,
    val expensesTotal: Double = 0.0,
    val grossProfit: Double = 0.0,
    val netProfit: Double = 0.0,
    val cashCollected: Double = 0.0,
    val bkashCollected: Double = 0.0,
    val nagadCollected: Double = 0.0,
    val creditDueIssued: Double = 0.0
)

class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.repository
    private val prefs = container.preferences
    val syncManager = container.syncManager
    val syncStatus = syncManager.status
    val exportManager = container.exportManager
    val notificationHelper = container.notificationHelper

    val settings: StateFlow<PharmacySettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PharmacySettings())

    val users: StateFlow<List<UserAccount>> = repo.users
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val medicines: StateFlow<List<Medicine>> = repo.medicines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val batches: StateFlow<List<MedicineBatch>> = repo.batches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<Customer>> = repo.customers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suppliers: StateFlow<List<Supplier>> = repo.suppliers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sales: StateFlow<List<Sale>> = repo.sales
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchases: StateFlow<List<Purchase>> = repo.purchases
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchaseItems: StateFlow<List<PurchaseItem>> = repo.purchaseItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchaseReturns: StateFlow<List<PurchaseReturn>> = repo.purchaseReturns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchaseReturnItems: StateFlow<List<PurchaseReturnItem>> = repo.purchaseReturnItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchaseAuditLogs: StateFlow<List<PurchaseAuditLog>> = repo.purchaseAuditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<Expense>> = repo.expenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val payments: StateFlow<List<PaymentRecord>> = repo.payments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockLedger: StateFlow<List<StockLedgerEntry>> = repo.stockLedger
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> = repo.auditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentUser = MutableStateFlow<UserAccount?>(null)
    val currentUser: StateFlow<UserAccount?> = _currentUser.asStateFlow()

    val currentRole: StateFlow<UserRole> = currentUser
        .map { if (it == null) UserRole.SALES_STAFF else UserRole.fromNameSafe(it.role) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserRole.SALES_STAFF)

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart: StateFlow<List<CartItem>> = _cart.asStateFlow()

    private val _posRateMode = MutableStateFlow("FIXED") // FIXED or BATCH
    val posRateMode: StateFlow<String> = _posRateMode.asStateFlow()

    fun setPosRateMode(mode: String) {
        _posRateMode.value = if (mode.equals("BATCH", ignoreCase = true)) "BATCH" else "FIXED"
    }

    private var pendingClientRequestId: String = UUID.randomUUID().toString()

    private val _activeReceipt = MutableStateFlow<SaleReceiptData?>(null)
    val activeReceipt: StateFlow<SaleReceiptData?> = _activeReceipt.asStateFlow()

    private val _openScannerTrigger = MutableStateFlow(false)
    val openScannerTrigger: StateFlow<Boolean> = _openScannerTrigger.asStateFlow()

    init {
        // Restore logged-in staff session if persisted
        viewModelScope.launch {
            val savedId = prefs.settingsFlow.first().loggedInUserId
            if (savedId > 0L) {
                val u = repo.getUserById(savedId)
                if (u != null && u.active) {
                    _currentUser.value = u
                }
            }
        }
    }

    val medicinesWithStock: StateFlow<List<MedicineWithStock>> = combine(medicines, batches) { meds, bats ->
        val todayIso = formatIsoDate(System.currentTimeMillis())
        val nearCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 60) }
        val nearIso = formatIsoDate(nearCal.timeInMillis)
        val grouped = bats.groupBy { it.medicineId }

        meds.map { med ->
            val medBatches = grouped[med.id].orEmpty().sortedBy { it.expiryDate }
            val totalQty = medBatches.sumOf { it.availableQty }
            val sellableBatches = medBatches.filter { it.expiryDate >= todayIso && it.availableQty > 0 }
            val sellableQty = sellableBatches.sumOf { it.availableQty }
            val hasExpired = medBatches.any { it.expiryDate < todayIso && it.availableQty > 0 }
            val isNear = medBatches.any { it.expiryDate >= todayIso && it.expiryDate <= nearIso && it.availableQty > 0 }
            MedicineWithStock(
                medicine = med,
                batches = medBatches,
                totalAvailableQty = totalQty,
                sellableQty = sellableQty,
                nearestExpiry = sellableBatches.firstOrNull()?.expiryDate ?: medBatches.firstOrNull()?.expiryDate,
                isLowStock = sellableQty <= med.minStockAlert,
                isNearExpiry = isNear,
                hasExpiredBatch = hasExpired
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockValue: StateFlow<Double> = batches.map { list ->
        list.filter { it.availableQty > 0 }.sumOf { it.availableQty * it.purchasePrice }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val totalReceivables: StateFlow<Double> = customers.map { list ->
        list.sumOf { it.dueBalance }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val totalPayables: StateFlow<Double> = suppliers.map { list ->
        list.sumOf { it.payableBalance }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val todayFinancials: StateFlow<PeriodFinancials> = combine(sales, purchases, expenses, payments) { s, p, e, pay ->
        computePeriod(ReportPeriod.DAILY, s, p, e, pay)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PeriodFinancials(ReportPeriod.DAILY))

    val monthlyFinancials: StateFlow<PeriodFinancials> = combine(sales, purchases, expenses, payments) { s, p, e, pay ->
        computePeriod(ReportPeriod.MONTHLY, s, p, e, pay)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PeriodFinancials(ReportPeriod.MONTHLY))

    val yearlyFinancials: StateFlow<PeriodFinancials> = combine(sales, purchases, expenses, payments) { s, p, e, pay ->
        computePeriod(ReportPeriod.YEARLY, s, p, e, pay)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PeriodFinancials(ReportPeriod.YEARLY))

    val last7DaysChart: StateFlow<List<DailyChartPoint>> = sales.map { allSales ->
        val dayFmt = SimpleDateFormat("EEE", Locale.US)
        val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val active = allSales.filter { it.status != "RETURNED" }
        (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
            val key = isoFmt.format(cal.time)
            val daySales = active.filter { isoFmt.format(it.saleDate) == key }
            DailyChartPoint(
                label = dayFmt.format(cal.time),
                sales = daySales.sumOf { it.netTotal },
                profit = daySales.sumOf { it.grossProfit }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashClosingBalance: StateFlow<Double> = combine(settings, payments) { st, pay ->
        val startMs = periodStartMillis(ReportPeriod.DAILY)
        val cashIn = pay.filter { it.paymentDate >= startMs && it.direction == "IN" && it.method == "CASH" }.sumOf { it.amount }
        val cashOut = pay.filter { it.paymentDate >= startMs && it.direction == "OUT" && it.method == "CASH" }.sumOf { it.amount }
        st.openingCashBalance + cashIn - cashOut
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 5000.0)

    private fun periodStartMillis(period: ReportPeriod): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        when (period) {
            ReportPeriod.DAILY -> Unit
            ReportPeriod.MONTHLY -> cal.set(Calendar.DAY_OF_MONTH, 1)
            ReportPeriod.YEARLY -> cal.set(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun computePeriod(
        period: ReportPeriod,
        allSales: List<Sale>,
        allPurchases: List<Purchase>,
        allExpenses: List<Expense>,
        allPayments: List<PaymentRecord>
    ): PeriodFinancials {
        val startMs = periodStartMillis(period)
        val pSales = allSales.filter { it.saleDate >= startMs && it.status != "RETURNED" }
        val pPurch = allPurchases.filter { it.purchaseDate >= startMs && it.status != "RETURNED" }
        val pExp = allExpenses.filter { it.expenseDate >= startMs }
        val pPayIn = allPayments.filter { it.paymentDate >= startMs && it.direction == "IN" }

        val grossProfit = pSales.sumOf { it.grossProfit }
        val expTotal = pExp.sumOf { it.amount }
        return PeriodFinancials(
            period = period,
            salesCount = pSales.size,
            grossSales = pSales.sumOf { it.netTotal },
            purchasesTotal = pPurch.sumOf { it.totalAmount },
            expensesTotal = expTotal,
            grossProfit = grossProfit,
            netProfit = grossProfit - expTotal,
            cashCollected = pPayIn.filter { it.method == "CASH" }.sumOf { it.amount },
            bkashCollected = pPayIn.filter { it.method == "BKASH" }.sumOf { it.amount },
            nagadCollected = pPayIn.filter { it.method == "NAGAD" }.sumOf { it.amount },
            creditDueIssued = pSales.sumOf { it.dueAmount }
        )
    }

    // Auth
    fun signIn(username: String, pin: String) {
        viewModelScope.launch {
            _loginError.value = null
            val user = repo.authenticate(username, pin)
            if (user == null) {
                _loginError.value = if (settings.value.language == AppLanguage.BN) {
                    "ভুল ইউজারনেম বা পিন"
                } else {
                    "Invalid username or PIN"
                }
            } else {
                _currentUser.value = user
                prefs.setLoggedInUserId(user.id)
            }
        }
    }

    fun clearLoginError() { _loginError.value = null }

    fun signOut() {
        viewModelScope.launch {
            _currentUser.value = null
            _cart.value = emptyList()
            _activeReceipt.value = null
            prefs.setLoggedInUserId(-1L)
        }
    }

    // Settings
    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { prefs.setLanguage(lang) }
    }

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { prefs.setTheme(theme) }
    }

    fun setOpeningCash(amount: Double) {
        viewModelScope.launch {
            prefs.setOpeningCash(amount.coerceAtLeast(0.0))
            syncManager.schedulePush()
            emitMsg("Opening cash updated")
        }
    }

    fun saveProfile(name: String, address: String, phone: String, license: String, vat: Double, widthMm: Int, footer: String) {
        viewModelScope.launch {
            prefs.updateProfile(name, address, phone, license, vat, widthMm, footer)
            syncManager.schedulePush()
            emitMsg("Pharmacy settings saved")
        }
    }

    fun pushToCloudNow() {
        viewModelScope.launch {
            syncManager.pushAllNow(isManual = true)
                .onSuccess { emitMsg("Cloud backup synced to Firebase") }
                .onFailure { emitMsg(syncStatus.value.message.ifBlank { "Cloud push failed" }) }
        }
    }

    fun pullFromCloudNow() {
        viewModelScope.launch {
            syncManager.pullNow()
                .onSuccess { emitMsg("Latest data pulled from Firebase") }
                .onFailure { emitMsg(syncStatus.value.message.ifBlank { "Cloud pull failed" }) }
        }
    }

    fun requestOpenScanner(open: Boolean) {
        _openScannerTrigger.value = open
    }

    // POS Cart
    fun addToCartByBarcode(code: String): Boolean {
        val clean = code.trim()
        if (clean.isEmpty()) return false
        val item = medicinesWithStock.value.firstOrNull { it.medicine.barcode.equals(clean, ignoreCase = true) }
            ?: medicinesWithStock.value.firstOrNull { it.medicine.brandName.equals(clean, ignoreCase = true) }
        if (item == null) {
            emitMsg("No medicine found for barcode: $clean")
            return false
        }
        if (item.medicine.status.equals("INACTIVE", ignoreCase = true)) {
            emitMsg("${item.medicine.brandName} is INACTIVE and blocked from sale")
            return false
        }
        val todayIso = formatIsoDate(System.currentTimeMillis())
        val upb = item.medicine.effectiveUnitsPerBox()
        val validBatch = item.batches.firstOrNull { it.expiryDate >= todayIso && it.totalPieces(upb) > 0 }
        if (validBatch == null) {
            val expiredOnly = item.batches.any { it.expiryDate < todayIso && it.totalPieces(upb) > 0 }
            emitMsg(if (expiredOnly) "Expired stock blocked for ${item.medicine.brandName}" else "Out of stock: ${item.medicine.brandName}")
            return false
        }
        addBatchToCart(
            medicine = item.medicine,
            batch = validBatch,
            qtyToAdd = 1,
            saleUnit = if (upb > 1) "UNIT" else "BOX",
            rateMode = _posRateMode.value
        )
        return true
    }

    fun addBatchToCart(
        medicine: Medicine,
        batch: MedicineBatch,
        qtyToAdd: Int = 1,
        saleUnit: String = "",
        rateMode: String = "",
        doseNote: String = "",
        allowExpiredOrZero: Boolean = false
    ) {
        if (medicine.status.equals("INACTIVE", ignoreCase = true)) {
            emitMsg("${medicine.brandName} is INACTIVE and blocked from sale")
            return
        }
        val todayIso = formatIsoDate(System.currentTimeMillis())
        if (!allowExpiredOrZero && batch.expiryDate < todayIso) {
            emitMsg("Expired batch blocked (${batch.batchNo})")
            return
        }
        val cleanQty = qtyToAdd.coerceAtLeast(1)
        val upb = medicine.effectiveUnitsPerBox()
        val effUnit = saleUnit.ifBlank { if (upb > 1) "UNIT" else "BOX" }.uppercase()
        val effRateMode = rateMode.ifBlank { _posRateMode.value }.uppercase()
        val isPiece = effUnit == "UNIT" && upb > 1
        val mult = saleUnitMultiplier(effUnit, isPiece, upb, medicine.stripPacking)
        val totalPcsAvail = batch.totalPieces(upb)
        val maxInMode = (totalPcsAvail / mult.coerceAtLeast(1)).coerceAtLeast(0)
        val basePerUnit = if (effRateMode == "FIXED") {
            medicine.effectiveFixedUnitRate(batch.sellingPrice)
        } else {
            batch.sellingPrice / upb
        }
        val unitPrice = basePerUnit * mult
        val unitCost = (batch.purchasePrice / upb) * mult
        val targetKey = "${batch.id}_${effUnit}_${effRateMode}"

        val role = currentRole.value
        val existing = _cart.value.firstOrNull { it.cartKey == targetKey }
        val nextQty = (existing?.qty ?: 0) + cleanQty
        if (nextQty > maxInMode && !role.canAllowNegativeStock) {
            val unitWord = effUnit.lowercase()
            emitMsg("Only $maxInMode $unitWord available in batch ${batch.batchNo}")
            return
        }
        _cart.update { list ->
            if (existing != null) {
                list.map {
                    if (it.cartKey == targetKey) {
                        it.copy(
                            qty = nextQty,
                            unitPrice = unitPrice,
                            doseNote = doseNote.ifBlank { it.doseNote },
                            availableQty = maxInMode
                        )
                    } else it
                }
            } else {
                list + CartItem(
                    batchId = batch.id,
                    medicineId = medicine.id,
                    medicineName = medicine.brandName,
                    batchNo = batch.batchNo,
                    expiryDate = batch.expiryDate,
                    availableQty = maxInMode,
                    unitPrice = unitPrice,
                    purchasePrice = unitCost,
                    qty = cleanQty,
                    isPieceMode = isPiece,
                    pcsPerPack = upb,
                    doseNote = doseNote,
                    saleUnit = effUnit,
                    stripPacking = medicine.stripPacking,
                    rateMode = effRateMode
                )
            }
        }
        emitMsg("Added $cleanQty ${effUnit.lowercase()} ($effRateMode) • ${medicine.brandName}")
    }

    fun updateCartQty(cartKey: String, delta: Int) {
        val role = currentRole.value
        _cart.update { list ->
            list.mapNotNull { item ->
                if (item.cartKey != cartKey) item
                else {
                    val newQty = item.qty + delta
                    when {
                        newQty <= 0 -> null
                        newQty > item.availableQty && !role.canAllowNegativeStock -> {
                            emitMsg("Max available: ${item.availableQty}")
                            item
                        }
                        else -> item.copy(qty = newQty)
                    }
                }
            }
        }
    }

    fun setCartQty(cartKey: String, exactQty: Int) {
        val role = currentRole.value
        _cart.update { list ->
            list.mapNotNull { item ->
                if (item.cartKey != cartKey) item
                else when {
                    exactQty <= 0 -> null
                    exactQty > item.availableQty && !role.canAllowNegativeStock -> {
                        emitMsg("Max available: ${item.availableQty}")
                        item.copy(qty = item.availableQty.coerceAtLeast(1))
                    }
                    else -> item.copy(qty = exactQty)
                }
            }
        }
    }

    fun clearCart() {
        _cart.value = emptyList()
        pendingClientRequestId = UUID.randomUUID().toString()
    }

    fun checkoutSale(
        customer: Customer?,
        customerName: String,
        customerPhone: String,
        discountAmount: Double,
        vatPercent: Double,
        cashPaid: Double,
        bkashPaid: Double,
        nagadPaid: Double,
        allowNegativeOverride: Boolean,
        note: String,
        onSuccess: () -> Unit
    ) {
        val actor = currentUser.value ?: return
        val lines = _cart.value.map {
            CartLineRequest(
                medicineId = it.medicineId,
                medicineName = it.medicineName,
                batchId = it.batchId,
                batchNo = it.batchNo,
                expiryDate = it.expiryDate,
                qty = it.qty,
                unitPrice = it.unitPrice,
                isPieceMode = it.isPieceMode,
                pcsPerPack = it.pcsPerPack,
                doseNote = it.doseNote,
                saleUnit = it.saleUnit,
                stripPacking = it.stripPacking,
                rateMode = it.rateMode
            )
        }
        viewModelScope.launch {
            val resolvedName = customerName.trim().ifBlank { customer?.name ?: "Walk-in Customer" }
            val resolvedId = if (customer != null && customer.name.equals(resolvedName, ignoreCase = true)) customer.id else null
            repo.completeSale(
                actor = actor,
                clientRequestId = pendingClientRequestId,
                lines = lines,
                customerId = resolvedId,
                customerName = resolvedName,
                customerPhone = customerPhone,
                discountAmount = discountAmount,
                vatPercent = vatPercent,
                cashPaid = cashPaid,
                bkashPaid = bkashPaid,
                nagadPaid = nagadPaid,
                allowNegativeOverride = allowNegativeOverride,
                note = note
            ).onSuccess { receipt ->
                _activeReceipt.value = receipt
                clearCart()
                syncManager.schedulePush()
                emitMsg("Invoice ${receipt.sale.invoiceNo} completed!")
                onSuccess()
            }.onFailure { err ->
                emitMsg(err.message ?: "Checkout failed")
            }
        }
    }

    fun openReceiptForSale(saleId: Long) {
        viewModelScope.launch {
            _activeReceipt.value = repo.getSaleReceipt(saleId)
        }
    }

    fun dismissReceipt() {
        _activeReceipt.value = null
    }

    fun processReturn(saleId: Long, reason: String) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.processFullSaleReturn(actor, saleId, reason)
                .onSuccess { syncManager.schedulePush(); emitMsg("Sales return processed & stock restored") }
                .onFailure { emitMsg(it.message ?: "Return failed") }
        }
    }

    // Inventory actions
    fun saveMedicine(medicine: Medicine, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.saveMedicine(actor, medicine)
                .onSuccess { syncManager.schedulePush(); emitMsg("Medicine saved"); onDone() }
                .onFailure { emitMsg(it.message ?: "Save failed") }
        }
    }

    fun saveMedicineWithRate(
        medicine: Medicine,
        purchasePrice: Double?,
        sellingPrice: Double?,
        wholesalePrice: Double?,
        openingQty: Int,
        batchNo: String,
        expiryDate: String,
        applyPriceToAllBatches: Boolean,
        onDone: () -> Unit = {}
    ) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.saveMedicineWithRate(
                actor = actor,
                medicine = medicine,
                purchasePrice = purchasePrice,
                sellingPrice = sellingPrice,
                wholesalePrice = wholesalePrice,
                openingQty = openingQty,
                batchNo = batchNo,
                expiryDate = expiryDate,
                applyPriceToAllBatches = applyPriceToAllBatches
            ).onSuccess { syncManager.schedulePush(); emitMsg("Medicine & rate saved"); onDone() }
                .onFailure { emitMsg(it.message ?: "Save failed") }
        }
    }

    fun updateBatchPrices(
        batch: MedicineBatch,
        medicineName: String,
        purchasePrice: Double,
        sellingPrice: Double,
        wholesalePrice: Double,
        expiryDate: String,
        onDone: () -> Unit = {}
    ) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.updateBatchPrices(actor, batch, medicineName, purchasePrice, sellingPrice, wholesalePrice, expiryDate)
                .onSuccess { syncManager.schedulePush(); emitMsg("Batch rate updated"); onDone() }
                .onFailure { emitMsg(it.message ?: "Update failed") }
        }
    }

    fun deleteMedicine(medicine: Medicine) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.deleteMedicine(actor, medicine)
                .onSuccess { syncManager.scheduleDelete("medicines/${medicine.id}"); emitMsg("Medicine deleted") }
                .onFailure { emitMsg(it.message ?: "Delete failed") }
        }
    }

    fun addBatch(batch: MedicineBatch, medicineName: String, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.addBatch(actor, batch, medicineName)
                .onSuccess { syncManager.schedulePush(); emitMsg("Batch ${batch.batchNo} added"); onDone() }
                .onFailure { emitMsg(it.message ?: "Batch add failed") }
        }
    }

    fun adjustStock(batchId: Long, medicineName: String, deltaQty: Int, reason: String, overrideNegative: Boolean, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.adjustStock(actor, batchId, medicineName, deltaQty, reason, overrideNegative)
                .onSuccess { syncManager.schedulePush(); emitMsg("Stock adjusted & logged"); onDone() }
                .onFailure { emitMsg(it.message ?: "Adjustment failed") }
        }
    }

    // Purchases & Parties & Expenses
    fun recordPurchase(
        supplierId: Long,
        poNo: String,
        paidAmount: Double,
        method: String,
        lines: List<PurchaseLineRequest>,
        note: String,
        discountAmount: Double = 0.0,
        onDone: () -> Unit
    ) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.recordPurchase(actor, supplierId, poNo, paidAmount, method, lines, note, discountAmount)
                .onSuccess { syncManager.schedulePush(); emitMsg("Purchase recorded & stock updated"); onDone() }
                .onFailure { emitMsg(it.message ?: "Purchase failed") }
        }
    }

    fun recordPurchaseDetailed(
        purchaseDate: Long,
        supplierId: Long,
        invoiceNo: String,
        paidAmount: Double,
        method: String,
        lines: List<PurchaseLineRequest>,
        note: String,
        discountAmount: Double = 0.0,
        clientRequestId: String = UUID.randomUUID().toString(),
        onDone: (Long) -> Unit = {}
    ) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.recordPurchaseDetailed(
                actor = actor,
                clientRequestId = clientRequestId,
                purchaseDate = purchaseDate,
                supplierId = supplierId,
                invoiceNo = invoiceNo,
                paidAmount = paidAmount,
                paymentMethod = method,
                lines = lines,
                note = note,
                discountAmount = discountAmount
            ).onSuccess { id ->
                syncManager.schedulePush()
                emitMsg("Purchase invoice saved & stock updated")
                onDone(id)
            }.onFailure { emitMsg(it.message ?: "Purchase failed") }
        }
    }

    fun editPurchaseInvoice(
        purchaseId: Long,
        newDate: Long,
        newInvoiceNo: String,
        newSupplierId: Long,
        newPaidAmount: Double,
        newPaymentMethod: String,
        newLines: List<PurchaseLineRequest>,
        newNote: String,
        newDiscountAmount: Double = 0.0,
        onDone: () -> Unit = {}
    ) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.editPurchaseInvoice(
                actor = actor,
                purchaseId = purchaseId,
                newDate = newDate,
                newInvoiceNo = newInvoiceNo,
                newSupplierId = newSupplierId,
                newPaidAmount = newPaidAmount,
                newPaymentMethod = newPaymentMethod,
                newLines = newLines,
                newNote = newNote,
                newDiscountAmount = newDiscountAmount
            ).onSuccess {
                syncManager.schedulePush()
                emitMsg("Purchase invoice updated & stock adjusted")
                onDone()
            }.onFailure { emitMsg(it.message ?: "Update failed") }
        }
    }

    fun cancelPurchaseInvoice(purchaseId: Long, reason: String, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.cancelPurchaseInvoice(actor, purchaseId, reason)
                .onSuccess {
                    syncManager.schedulePush()
                    emitMsg("Purchase invoice cancelled & stock reversed")
                    onDone()
                }
                .onFailure { emitMsg(it.message ?: "Cancel failed") }
        }
    }

    fun processDetailedPurchaseReturn(
        originalPurchaseId: Long,
        returnInvoiceNo: String,
        returnDate: Long,
        reason: String,
        lines: List<PurchaseReturnLineRequest>,
        onDone: () -> Unit = {}
    ) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.processDetailedPurchaseReturn(
                actor = actor,
                originalPurchaseId = originalPurchaseId,
                returnInvoiceNo = returnInvoiceNo,
                returnDate = returnDate,
                reason = reason,
                lines = lines
            ).onSuccess {
                syncManager.schedulePush()
                emitMsg("Purchase return saved & batch stock reduced")
                onDone()
            }.onFailure { emitMsg(it.message ?: "Purchase return failed") }
        }
    }

    fun loadPurchaseDetails(purchaseId: Long, onLoaded: (PurchaseDetailsData?) -> Unit) {
        viewModelScope.launch {
            onLoaded(repo.getPurchaseDetails(purchaseId))
        }
    }

    fun processPurchaseReturn(purchaseId: Long, reason: String) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.processPurchaseReturn(actor, purchaseId, reason)
                .onSuccess { syncManager.schedulePush(); emitMsg("Purchase return processed & stock adjusted") }
                .onFailure { emitMsg(it.message ?: "Purchase return failed") }
        }
    }

    fun saveCustomer(name: String, phone: String, address: String, due: Double, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.saveCustomer(actor, Customer(name = name, phone = phone, address = address, dueBalance = due))
                .onSuccess { syncManager.schedulePush(); emitMsg("Customer saved"); onDone() }
                .onFailure { emitMsg(it.message ?: "Failed") }
        }
    }

    fun collectCustomerDue(customerId: Long, amount: Double, method: String, note: String, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.collectCustomerDue(actor, customerId, amount, method, note)
                .onSuccess { syncManager.schedulePush(); emitMsg("Payment collected"); onDone() }
                .onFailure { emitMsg(it.message ?: "Failed") }
        }
    }

    fun saveSupplier(name: String, company: String, phone: String, address: String, payable: Double, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.saveSupplier(actor, Supplier(name = name, company = company, phone = phone, address = address, payableBalance = payable))
                .onSuccess { syncManager.schedulePush(); emitMsg("Supplier saved"); onDone() }
                .onFailure { emitMsg(it.message ?: "Failed") }
        }
    }

    fun paySupplierDue(supplierId: Long, amount: Double, method: String, note: String, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.paySupplierDue(actor, supplierId, amount, method, note)
                .onSuccess { syncManager.schedulePush(); emitMsg("Supplier paid"); onDone() }
                .onFailure { emitMsg(it.message ?: "Failed") }
        }
    }

    fun addExpense(title: String, category: String, amount: Double, method: String, notes: String, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.addExpense(actor, title, category, amount, method, notes)
                .onSuccess { syncManager.schedulePush(); emitMsg("Expense saved"); onDone() }
                .onFailure { emitMsg(it.message ?: "Failed") }
        }
    }

    // Users & Backup
    fun createUser(username: String, displayName: String, email: String, role: UserRole, pin: String, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.createUser(actor, username, displayName, email, role, pin)
                .onSuccess { syncManager.schedulePush(); emitMsg("Staff account created"); onDone() }
                .onFailure { emitMsg(it.message ?: "Failed") }
        }
    }

    fun toggleUserActive(target: UserAccount, active: Boolean) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.toggleUserActive(actor, target, active)
                .onSuccess { syncManager.schedulePush(); emitMsg("Staff status updated") }
                .onFailure { emitMsg(it.message ?: "Failed") }
        }
    }

    fun exportBackupAndShare() {
        viewModelScope.launch {
            try {
                val json = repo.exportBackupJson()
                exportManager.shareJsonBackup(json)
                emitMsg("JSON backup prepared")
            } catch (e: Exception) {
                emitMsg("Backup failed: ${e.message}")
            }
        }
    }

    fun restoreBackupJson(json: String, onDone: () -> Unit = {}) {
        val actor = currentUser.value ?: return
        viewModelScope.launch {
            repo.importBackupJson(actor, json)
                .onSuccess { count -> syncManager.schedulePush(); emitMsg("Restored $count records"); onDone() }
                .onFailure { emitMsg(it.message ?: "Restore failed") }
        }
    }

    fun sendAlertsNotification() {
        val list = medicinesWithStock.value
        val low = list.count { it.isLowStock }
        val near = list.count { it.isNearExpiry }
        val exp = list.count { it.hasExpiredBatch }
        val sent = notificationHelper.showStockAlertNotification(low, near, exp)
        emitMsg(if (sent) "Alert notification sent!" else "Allow notification permission to send alerts")
    }

    fun emitMsg(msg: String) {
        _snackbarMessage.tryEmit(msg)
    }
}
