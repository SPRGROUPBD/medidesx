package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.*
import com.google.firebase.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.google.android.gms.tasks.Task
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CloudSyncState {
    IDLE,
    SYNCING,
    SYNCED,
    OFFLINE,
    ERROR
}

data class CloudSyncStatus(
    val state: CloudSyncState = CloudSyncState.IDLE,
    val lastSyncedAt: Long = 0L,
    val message: String = "Ready",
    val projectUrl: String = FirebaseSyncManager.RTDB_URL
) {
    val lastSyncedFormatted: String
        get() = if (lastSyncedAt <= 0L) "Never"
        else SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.US).format(Date(lastSyncedAt))
}

class FirebaseSyncManager(
    private val context: Context,
    private val db: PharmacyDatabase,
    private val prefs: PreferencesManager
) {
    companion object {
        const val RTDB_URL = "https://chat-881cc-default-rtdb.europe-west1.firebasedatabase.app"
        const val ROOT_PATH = "medidesk"
        private const val TAG = "FirebaseSync"
    }

    private val dao = db.pharmacyDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(CloudSyncStatus())
    val status: StateFlow<CloudSyncStatus> = _status.asStateFlow()

    private var databaseRef: DatabaseReference? = null
    private var metaListener: ValueEventListener? = null
    private var pushJob: Job? = null
    private var deviceId: String = ""
    @Volatile
    private var lastAppliedAt: Long = 0L
    @Volatile
    private var isApplyingRemote: Boolean = false
    @Volatile
    private var started: Boolean = false

    fun startRealtimeSync() {
        if (started) return
        started = true

        scope.launch {
            try {
                deviceId = prefs.getOrCreateDeviceId()
                lastAppliedAt = prefs.lastSyncAtFlow().first()
                _status.value = _status.value.copy(lastSyncedAt = lastAppliedAt)

                val fbDb = FirebaseDatabase.getInstance(RTDB_URL)
                databaseRef = fbDb.getReference(ROOT_PATH)

                if (!isNetworkAvailable()) {
                    _status.value = _status.value.copy(
                        state = CloudSyncState.OFFLINE,
                        message = "Offline — changes saved locally"
                    )
                }

                // Initial check: pull if cloud has data, otherwise push if local has data
                initialHandshake()

                // Real-time listener on syncMeta for instant PC <-> Android sync
                val listener = object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val remoteAt = snapshot.child("lastUpdatedAt").getValueLong(0L)
                        val remoteBy = snapshot.child("lastUpdatedBy").getValueString()
                        if (remoteAt <= 0L) return
                        if (remoteBy == deviceId || remoteAt <= lastAppliedAt) return
                        scope.launch {
                            pullFromCloudInternal(expectedRemoteAt = remoteAt)
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {
                        Log.w(TAG, "syncMeta listener cancelled: ${error.message}")
                        _status.value = _status.value.copy(
                            state = CloudSyncState.ERROR,
                            message = friendlyError(error.message)
                        )
                    }
                }
                metaListener = listener
                databaseRef?.child("syncMeta")?.addValueEventListener(listener)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize Firebase sync", e)
                _status.value = _status.value.copy(
                    state = CloudSyncState.ERROR,
                    message = friendlyError(e.message)
                )
            }
        }
    }

    fun schedulePush() {
        if (isApplyingRemote) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(1200L)
            pushAllNow()
        }
    }

    suspend fun pushAllNow(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            _status.value = _status.value.copy(
                state = CloudSyncState.OFFLINE,
                message = "Offline — queued locally"
            )
            return@withContext Result.failure(IllegalStateException("No internet connection"))
        }
        val ref = databaseRef ?: runCatching {
            FirebaseDatabase.getInstance(RTDB_URL).getReference(ROOT_PATH).also { databaseRef = it }
        }.getOrElse {
            return@withContext Result.failure(it)
        }
        if (deviceId.isBlank()) deviceId = prefs.getOrCreateDeviceId()

        runCatching {
            _status.value = _status.value.copy(state = CloudSyncState.SYNCING, message = "Pushing to cloud...")
            val now = System.currentTimeMillis()
            val st = prefs.settingsFlow.first()

            val payload = hashMapOf<String, Any?>(
                "settings" to mapOf(
                    "pharmacyName" to st.pharmacyName,
                    "pharmacyAddress" to st.pharmacyAddress,
                    "pharmacyPhone" to st.pharmacyPhone,
                    "licenseNo" to st.licenseNo,
                    "receiptFooter" to st.receiptFooter,
                    "defaultVatPercent" to st.defaultVatPercent,
                    "thermalWidthMm" to st.thermalWidthMm,
                    "openingCashBalance" to st.openingCashBalance,
                    "language" to st.language.code,
                    "themeMode" to st.themePreference.name
                ),
                "users" to dao.getAllUsersOnce().associate { u ->
                    u.id.toString() to mapOf(
                        "id" to u.id,
                        "username" to u.username,
                        "displayName" to u.displayName,
                        "email" to u.email,
                        "role" to u.role,
                        "passwordHash" to u.passwordHash,
                        "active" to u.active,
                        "createdAt" to u.createdAt
                    )
                },
                "medicines" to dao.getAllMedicinesOnce().associate { m ->
                    m.id.toString() to mapOf(
                        "id" to m.id,
                        "brandName" to m.brandName,
                        "genericName" to m.genericName,
                        "manufacturer" to m.manufacturer,
                        "category" to m.category,
                        "dosageForm" to m.dosageForm,
                        "strength" to m.strength,
                        "barcode" to m.barcode,
                        "unitLabel" to m.unitLabel,
                        "minStockAlert" to m.minStockAlert,
                        "vatPercent" to m.vatPercent,
                        "rackNo" to m.rackNo,
                        "createdAt" to m.createdAt
                    )
                },
                "batches" to dao.getAllBatchesOnce().associate { b ->
                    b.id.toString() to mapOf(
                        "id" to b.id,
                        "medicineId" to b.medicineId,
                        "batchNo" to b.batchNo,
                        "mfgDate" to b.mfgDate,
                        "expiryDate" to b.expiryDate,
                        "purchasePrice" to b.purchasePrice,
                        "sellingPrice" to b.sellingPrice,
                        "wholesalePrice" to b.wholesalePrice,
                        "availableQty" to b.availableQty,
                        "loosePieces" to b.loosePieces,
                        "initialQty" to b.initialQty,
                        "supplierId" to b.supplierId,
                        "createdAt" to b.createdAt
                    )
                },
                "customers" to dao.getAllCustomersOnce().associate { c ->
                    c.id.toString() to mapOf(
                        "id" to c.id,
                        "name" to c.name,
                        "phone" to c.phone,
                        "address" to c.address,
                        "dueBalance" to c.dueBalance,
                        "totalPurchased" to c.totalPurchased,
                        "notes" to c.notes,
                        "createdAt" to c.createdAt
                    )
                },
                "suppliers" to dao.getAllSuppliersOnce().associate { s ->
                    s.id.toString() to mapOf(
                        "id" to s.id,
                        "name" to s.name,
                        "company" to s.company,
                        "phone" to s.phone,
                        "address" to s.address,
                        "payableBalance" to s.payableBalance,
                        "totalSupplied" to s.totalSupplied,
                        "createdAt" to s.createdAt
                    )
                },
                "sales" to dao.getAllSalesOnce().associate { s ->
                    s.id.toString() to mapOf(
                        "id" to s.id,
                        "invoiceNo" to s.invoiceNo,
                        "clientRequestId" to s.clientRequestId,
                        "customerId" to s.customerId,
                        "customerName" to s.customerName,
                        "subtotal" to s.subtotal,
                        "discountAmount" to s.discountAmount,
                        "vatAmount" to s.vatAmount,
                        "netTotal" to s.netTotal,
                        "cashPaid" to s.cashPaid,
                        "bkashPaid" to s.bkashPaid,
                        "nagadPaid" to s.nagadPaid,
                        "dueAmount" to s.dueAmount,
                        "changeAmount" to s.changeAmount,
                        "totalCost" to s.totalCost,
                        "grossProfit" to s.grossProfit,
                        "status" to s.status,
                        "createdBy" to s.createdBy,
                        "note" to s.note,
                        "saleDate" to s.saleDate
                    )
                },
                "saleItems" to dao.getAllSaleItemsOnce().associate { si ->
                    si.id.toString() to mapOf(
                        "id" to si.id,
                        "saleId" to si.saleId,
                        "medicineId" to si.medicineId,
                        "batchId" to si.batchId,
                        "medicineName" to si.medicineName,
                        "batchNo" to si.batchNo,
                        "expiryDate" to si.expiryDate,
                        "qty" to si.qty,
                        "returnedQty" to si.returnedQty,
                        "unitPrice" to si.unitPrice,
                        "unitCost" to si.unitCost,
                        "lineTotal" to si.lineTotal,
                        "lineProfit" to si.lineProfit,
                        "isPieceMode" to si.isPieceMode,
                        "pcsPerPack" to si.pcsPerPack,
                        "doseNote" to si.doseNote
                    )
                },
                "purchases" to dao.getAllPurchasesOnce().associate { p ->
                    p.id.toString() to mapOf(
                        "id" to p.id,
                        "invoiceNo" to p.invoiceNo,
                        "supplierId" to p.supplierId,
                        "supplierName" to p.supplierName,
                        "totalAmount" to p.totalAmount,
                        "paidAmount" to p.paidAmount,
                        "dueAmount" to p.dueAmount,
                        "paymentMethod" to p.paymentMethod,
                        "note" to p.note,
                        "createdBy" to p.createdBy,
                        "purchaseDate" to p.purchaseDate
                    )
                },
                "purchaseItems" to dao.getAllPurchaseItemsOnce().associate { pi ->
                    pi.id.toString() to mapOf(
                        "id" to pi.id,
                        "purchaseId" to pi.purchaseId,
                        "medicineId" to pi.medicineId,
                        "medicineName" to pi.medicineName,
                        "batchNo" to pi.batchNo,
                        "mfgDate" to pi.mfgDate,
                        "expiryDate" to pi.expiryDate,
                        "qty" to pi.qty,
                        "purchasePrice" to pi.purchasePrice,
                        "sellingPrice" to pi.sellingPrice,
                        "wholesalePrice" to pi.wholesalePrice,
                        "lineTotal" to pi.lineTotal
                    )
                },
                "expenses" to dao.getAllExpensesOnce().associate { e ->
                    e.id.toString() to mapOf(
                        "id" to e.id,
                        "title" to e.title,
                        "category" to e.category,
                        "amount" to e.amount,
                        "paymentMethod" to e.paymentMethod,
                        "notes" to e.notes,
                        "createdBy" to e.createdBy,
                        "expenseDate" to e.expenseDate
                    )
                },
                "payments" to dao.getAllPaymentsOnce().take(300).associate { p ->
                    p.id.toString() to mapOf(
                        "id" to p.id,
                        "direction" to p.direction,
                        "partyType" to p.partyType,
                        "partyId" to p.partyId,
                        "partyName" to p.partyName,
                        "refNo" to p.refNo,
                        "amount" to p.amount,
                        "method" to p.method,
                        "note" to p.note,
                        "createdBy" to p.createdBy,
                        "paymentDate" to p.paymentDate
                    )
                },
                "stockLedger" to dao.getAllLedgerOnce().take(300).associate { l ->
                    l.id.toString() to mapOf(
                        "id" to l.id,
                        "medicineId" to l.medicineId,
                        "medicineName" to l.medicineName,
                        "batchId" to l.batchId,
                        "batchNo" to l.batchNo,
                        "changeType" to l.changeType,
                        "qtyChange" to l.qtyChange,
                        "balanceAfter" to l.balanceAfter,
                        "refNo" to l.refNo,
                        "reason" to l.reason,
                        "createdBy" to l.createdBy,
                        "timestamp" to l.timestamp
                    )
                },
                "auditLogs" to dao.getAllAuditLogsOnce().take(250).associate { a ->
                    a.id.toString() to mapOf(
                        "id" to a.id,
                        "actorName" to a.actorName,
                        "actorRole" to a.actorRole,
                        "action" to a.action,
                        "entityType" to a.entityType,
                        "details" to a.details,
                        "timestamp" to a.timestamp
                    )
                },
                "syncMeta" to mapOf(
                    "lastUpdatedAt" to now,
                    "lastUpdatedBy" to deviceId,
                    "platform" to "ANDROID"
                )
            )

            // Mark locally before write so our own listener won't bounce it back
            lastAppliedAt = now
            ref.setValue(payload).awaitTask()
            prefs.setLastSyncAt(now)
            _status.value = _status.value.copy(
                state = CloudSyncState.SYNCED,
                lastSyncedAt = now,
                message = "Synced with Firebase"
            )
            Unit
        }.onFailure { e ->
            Log.e(TAG, "Push failed", e)
            _status.value = _status.value.copy(
                state = CloudSyncState.ERROR,
                message = friendlyError(e.message)
            )
        }
    }

    suspend fun pullNow(): Result<Unit> = withContext(Dispatchers.IO) {
        pullFromCloudInternal(expectedRemoteAt = null)
    }

    private suspend fun initialHandshake() {
        if (!isNetworkAvailable()) return
        val ref = databaseRef ?: return
        runCatching {
            val metaSnap = ref.child("syncMeta").get().awaitTask()
            val remoteAt = metaSnap.child("lastUpdatedAt").getValueLong(0L)
            if (remoteAt > lastAppliedAt) {
                pullFromCloudInternal(expectedRemoteAt = remoteAt)
            } else if (remoteAt == 0L) {
                val hasLocalData = dao.getAllMedicinesOnce().isNotEmpty() ||
                    dao.getAllSalesOnce().isNotEmpty() ||
                    dao.getAllUsersOnce().size > 1
                if (hasLocalData) {
                    pushAllNow()
                } else {
                    _status.value = _status.value.copy(
                        state = CloudSyncState.SYNCED,
                        message = "Connected to Firebase"
                    )
                }
            } else {
                _status.value = _status.value.copy(
                    state = CloudSyncState.SYNCED,
                    lastSyncedAt = lastAppliedAt,
                    message = "Up to date"
                )
            }
        }.onFailure { e ->
            Log.w(TAG, "Initial handshake failed", e)
            _status.value = _status.value.copy(
                state = CloudSyncState.ERROR,
                message = friendlyError(e.message)
            )
        }
    }

    private suspend fun pullFromCloudInternal(expectedRemoteAt: Long?): Result<Unit> {
        if (!isNetworkAvailable()) {
            _status.value = _status.value.copy(
                state = CloudSyncState.OFFLINE,
                message = "Offline — using local data"
            )
            return Result.failure(IllegalStateException("No internet connection"))
        }
        val ref = databaseRef ?: runCatching {
            FirebaseDatabase.getInstance(RTDB_URL).getReference(ROOT_PATH).also { databaseRef = it }
        }.getOrElse {
            return Result.failure(it)
        }

        return runCatching {
            _status.value = _status.value.copy(state = CloudSyncState.SYNCING, message = "Syncing from cloud...")
            val snap = ref.get().awaitTask()
            if (!snap.exists()) {
                _status.value = _status.value.copy(
                    state = CloudSyncState.SYNCED,
                    message = "Cloud empty — ready to push"
                )
                return@runCatching
            }

            isApplyingRemote = true
            try {
                val users = snap.child("users").children.mapNotNull { it.toUserAccount() }
                val medicines = snap.child("medicines").children.mapNotNull { it.toMedicine() }
                val batches = snap.child("batches").children.mapNotNull { it.toBatch() }
                val customers = snap.child("customers").children.mapNotNull { it.toCustomer() }
                val suppliers = snap.child("suppliers").children.mapNotNull { it.toSupplier() }
                val sales = snap.child("sales").children.mapNotNull { it.toSale() }
                val saleItems = snap.child("saleItems").children.mapNotNull { it.toSaleItem() }
                val purchases = snap.child("purchases").children.mapNotNull { it.toPurchase() }
                val purchaseItems = snap.child("purchaseItems").children.mapNotNull { it.toPurchaseItem() }
                val expenses = snap.child("expenses").children.mapNotNull { it.toExpense() }
                val payments = snap.child("payments").children.mapNotNull { it.toPayment() }
                val ledger = snap.child("stockLedger").children.mapNotNull { it.toLedger() }
                val logs = snap.child("auditLogs").children.mapNotNull { it.toAuditLog() }

                db.withTransaction {
                    dao.clearSaleItems()
                    dao.clearSales()
                    dao.clearPurchaseItems()
                    dao.clearPurchases()
                    dao.clearStockLedger()
                    dao.clearPayments()
                    dao.clearExpenses()
                    dao.clearBatches()
                    dao.clearMedicines()
                    dao.clearCustomers()
                    dao.clearSuppliers()
                    dao.clearAuditLogs()

                    // Never wipe users if cloud node is empty (prevents locking out Super Admin)
                    if (users.isNotEmpty()) {
                        dao.clearUsers()
                        dao.insertUsersReplace(users)
                    }
                    if (customers.isNotEmpty()) dao.insertCustomersReplace(customers)
                    if (suppliers.isNotEmpty()) dao.insertSuppliersReplace(suppliers)
                    if (medicines.isNotEmpty()) dao.insertMedicinesReplace(medicines)
                    if (batches.isNotEmpty()) dao.insertBatchesReplace(batches)
                    if (sales.isNotEmpty()) dao.insertSalesReplace(sales)
                    if (saleItems.isNotEmpty()) dao.insertSaleItemsReplace(saleItems)
                    if (purchases.isNotEmpty()) dao.insertPurchasesReplace(purchases)
                    if (purchaseItems.isNotEmpty()) dao.insertPurchaseItemsReplace(purchaseItems)
                    if (expenses.isNotEmpty()) dao.insertExpensesReplace(expenses)
                    if (payments.isNotEmpty()) dao.insertPaymentsReplace(payments)
                    if (ledger.isNotEmpty()) dao.insertStockLedgerReplace(ledger)
                    if (logs.isNotEmpty()) dao.insertAuditLogsReplace(logs)
                }

                val settingsSnap = snap.child("settings")
                if (settingsSnap.exists()) {
                    prefs.applyRemoteSettings(
                        name = settingsSnap.child("pharmacyName").getValueString("MediDesk Pharmacy"),
                        address = settingsSnap.child("pharmacyAddress").getValueString(),
                        phone = settingsSnap.child("pharmacyPhone").getValueString(),
                        license = settingsSnap.child("licenseNo").getValueString(),
                        vatPercent = settingsSnap.child("defaultVatPercent").getValueDouble(0.0),
                        thermalWidthMm = settingsSnap.child("thermalWidthMm").getValueInt(80),
                        footer = settingsSnap.child("receiptFooter").getValueString("Thank you for visiting."),
                        openingCash = settingsSnap.child("openingCashBalance").getValueDouble(0.0)
                    )
                }

                val remoteAt = expectedRemoteAt
                    ?: snap.child("syncMeta/lastUpdatedAt").getValueLong(System.currentTimeMillis())
                lastAppliedAt = remoteAt
                prefs.setLastSyncAt(remoteAt)

                _status.value = _status.value.copy(
                    state = CloudSyncState.SYNCED,
                    lastSyncedAt = remoteAt,
                    message = "Synced from cloud"
                )
            } finally {
                isApplyingRemote = false
            }
            Unit
        }.onFailure { e ->
            Log.e(TAG, "Pull failed", e)
            _status.value = _status.value.copy(
                state = CloudSyncState.ERROR,
                message = friendlyError(e.message)
            )
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun friendlyError(raw: String?): String {
        val msg = raw.orEmpty()
        return when {
            msg.contains("permission", ignoreCase = true) -> "Permission denied — check Firebase RTDB Rules"
            msg.contains("network", ignoreCase = true) || msg.contains("unreachable", ignoreCase = true) -> "Network unavailable"
            msg.isBlank() -> "Sync failed"
            else -> msg.take(70)
        }
    }

    private fun DataSnapshot.getValueString(default: String = ""): String =
        value?.toString() ?: default

    private fun DataSnapshot.getValueLong(default: Long = 0L): Long = when (val v = value) {
        is Long -> v
        is Int -> v.toLong()
        is Double -> v.toLong()
        is String -> v.toLongOrNull() ?: default
        else -> default
    }

    private fun DataSnapshot.getValueNullableLong(): Long? = when (val v = value) {
        null -> null
        is Long -> v.takeIf { it > 0L }
        is Int -> v.toLong().takeIf { it > 0L }
        is Double -> v.toLong().takeIf { it > 0L }
        is String -> v.toLongOrNull()?.takeIf { it > 0L }
        else -> null
    }

    private fun DataSnapshot.getValueInt(default: Int = 0): Int = getValueLong(default.toLong()).toInt()

    private fun DataSnapshot.getValueDouble(default: Double = 0.0): Double = when (val v = value) {
        is Double -> v
        is Long -> v.toDouble()
        is Int -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: default
        else -> default
    }

    private fun DataSnapshot.getValueBool(default: Boolean = false): Boolean = when (val v = value) {
        is Boolean -> v
        is Long -> v != 0L
        is Int -> v != 0
        is String -> v.equals("true", ignoreCase = true) || v == "1"
        else -> default
    }

    private fun DataSnapshot.toUserAccount(): UserAccount? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val username = child("username").getValueString()
        if (id <= 0L || username.isBlank()) return null
        return UserAccount(
            id = id,
            username = username,
            displayName = child("displayName").getValueString(username),
            email = child("email").getValueString(),
            role = child("role").getValueString("SALES_STAFF"),
            passwordHash = child("passwordHash").getValueString(),
            active = child("active").getValueBool(true),
            createdAt = child("createdAt").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toMedicine(): Medicine? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val brand = child("brandName").getValueString()
        if (id <= 0L || brand.isBlank()) return null
        return Medicine(
            id = id,
            brandName = brand,
            genericName = child("genericName").getValueString(),
            manufacturer = child("manufacturer").getValueString(),
            category = child("category").getValueString(),
            dosageForm = child("dosageForm").getValueString("Tablet"),
            strength = child("strength").getValueString(),
            barcode = child("barcode").getValueString(),
            unitLabel = child("unitLabel").getValueString("Strip (10)"),
            minStockAlert = child("minStockAlert").getValueInt(15),
            vatPercent = child("vatPercent").getValueDouble(0.0),
            rackNo = child("rackNo").getValueString(),
            createdAt = child("createdAt").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toBatch(): MedicineBatch? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return MedicineBatch(
            id = id,
            medicineId = child("medicineId").getValueLong(),
            batchNo = child("batchNo").getValueString(),
            mfgDate = child("mfgDate").getValueString(),
            expiryDate = child("expiryDate").getValueString(),
            purchasePrice = child("purchasePrice").getValueDouble(),
            sellingPrice = child("sellingPrice").getValueDouble(),
            wholesalePrice = child("wholesalePrice").getValueDouble(),
            availableQty = child("availableQty").getValueInt(),
            loosePieces = child("loosePieces").getValueInt(),
            initialQty = child("initialQty").getValueInt(),
            supplierId = child("supplierId").getValueNullableLong(),
            createdAt = child("createdAt").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toCustomer(): Customer? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val name = child("name").getValueString()
        if (id <= 0L || name.isBlank()) return null
        return Customer(
            id = id,
            name = name,
            phone = child("phone").getValueString(),
            address = child("address").getValueString(),
            dueBalance = child("dueBalance").getValueDouble(),
            totalPurchased = child("totalPurchased").getValueDouble(),
            notes = child("notes").getValueString(),
            createdAt = child("createdAt").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toSupplier(): Supplier? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val name = child("name").getValueString()
        if (id <= 0L || name.isBlank()) return null
        return Supplier(
            id = id,
            name = name,
            company = child("company").getValueString(),
            phone = child("phone").getValueString(),
            address = child("address").getValueString(),
            payableBalance = child("payableBalance").getValueDouble(),
            totalSupplied = child("totalSupplied").getValueDouble(),
            createdAt = child("createdAt").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toSale(): Sale? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val inv = child("invoiceNo").getValueString()
        if (id <= 0L || inv.isBlank()) return null
        return Sale(
            id = id,
            invoiceNo = inv,
            clientRequestId = child("clientRequestId").getValueString(inv),
            customerId = child("customerId").getValueNullableLong(),
            customerName = child("customerName").getValueString("Walk-in Customer"),
            subtotal = child("subtotal").getValueDouble(),
            discountAmount = child("discountAmount").getValueDouble(),
            vatAmount = child("vatAmount").getValueDouble(),
            netTotal = child("netTotal").getValueDouble(),
            cashPaid = child("cashPaid").getValueDouble(),
            bkashPaid = child("bkashPaid").getValueDouble(),
            nagadPaid = child("nagadPaid").getValueDouble(),
            dueAmount = child("dueAmount").getValueDouble(),
            changeAmount = child("changeAmount").getValueDouble(),
            totalCost = child("totalCost").getValueDouble(),
            grossProfit = child("grossProfit").getValueDouble(),
            status = child("status").getValueString("COMPLETED"),
            createdBy = child("createdBy").getValueString(),
            note = child("note").getValueString(),
            saleDate = child("saleDate").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toSaleItem(): SaleItem? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return SaleItem(
            id = id,
            saleId = child("saleId").getValueLong(),
            medicineId = child("medicineId").getValueLong(),
            batchId = child("batchId").getValueLong(),
            medicineName = child("medicineName").getValueString(),
            batchNo = child("batchNo").getValueString(),
            expiryDate = child("expiryDate").getValueString(),
            qty = child("qty").getValueInt(),
            returnedQty = child("returnedQty").getValueInt(),
            unitPrice = child("unitPrice").getValueDouble(),
            unitCost = child("unitCost").getValueDouble(),
            lineTotal = child("lineTotal").getValueDouble(),
            lineProfit = child("lineProfit").getValueDouble(),
            isPieceMode = child("isPieceMode").getValueBool(),
            pcsPerPack = child("pcsPerPack").getValueInt(1),
            doseNote = child("doseNote").getValueString()
        )
    }

    private fun DataSnapshot.toPurchase(): Purchase? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val inv = child("invoiceNo").getValueString()
        if (id <= 0L || inv.isBlank()) return null
        return Purchase(
            id = id,
            invoiceNo = inv,
            supplierId = child("supplierId").getValueLong(),
            supplierName = child("supplierName").getValueString(),
            totalAmount = child("totalAmount").getValueDouble(),
            paidAmount = child("paidAmount").getValueDouble(),
            dueAmount = child("dueAmount").getValueDouble(),
            paymentMethod = child("paymentMethod").getValueString("CASH"),
            note = child("note").getValueString(),
            createdBy = child("createdBy").getValueString(),
            purchaseDate = child("purchaseDate").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toPurchaseItem(): PurchaseItem? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return PurchaseItem(
            id = id,
            purchaseId = child("purchaseId").getValueLong(),
            medicineId = child("medicineId").getValueLong(),
            medicineName = child("medicineName").getValueString(),
            batchNo = child("batchNo").getValueString(),
            mfgDate = child("mfgDate").getValueString(),
            expiryDate = child("expiryDate").getValueString(),
            qty = child("qty").getValueInt(),
            purchasePrice = child("purchasePrice").getValueDouble(),
            sellingPrice = child("sellingPrice").getValueDouble(),
            wholesalePrice = child("wholesalePrice").getValueDouble(),
            lineTotal = child("lineTotal").getValueDouble()
        )
    }

    private fun DataSnapshot.toExpense(): Expense? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return Expense(
            id = id,
            title = child("title").getValueString(),
            category = child("category").getValueString("General"),
            amount = child("amount").getValueDouble(),
            paymentMethod = child("paymentMethod").getValueString("CASH"),
            notes = child("notes").getValueString(),
            createdBy = child("createdBy").getValueString(),
            expenseDate = child("expenseDate").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toPayment(): PaymentRecord? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return PaymentRecord(
            id = id,
            direction = child("direction").getValueString("IN"),
            partyType = child("partyType").getValueString("SALE"),
            partyId = child("partyId").getValueNullableLong(),
            partyName = child("partyName").getValueString(),
            refNo = child("refNo").getValueString(),
            amount = child("amount").getValueDouble(),
            method = child("method").getValueString("CASH"),
            note = child("note").getValueString(),
            createdBy = child("createdBy").getValueString(),
            paymentDate = child("paymentDate").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toLedger(): StockLedgerEntry? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return StockLedgerEntry(
            id = id,
            medicineId = child("medicineId").getValueLong(),
            medicineName = child("medicineName").getValueString(),
            batchId = child("batchId").getValueLong(),
            batchNo = child("batchNo").getValueString(),
            changeType = child("changeType").getValueString(),
            qtyChange = child("qtyChange").getValueInt(),
            balanceAfter = child("balanceAfter").getValueInt(),
            refNo = child("refNo").getValueString(),
            reason = child("reason").getValueString(),
            createdBy = child("createdBy").getValueString(),
            timestamp = child("timestamp").getValueLong(System.currentTimeMillis())
        )
    }

    private fun DataSnapshot.toAuditLog(): AuditLog? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return AuditLog(
            id = id,
            actorName = child("actorName").getValueString(),
            actorRole = child("actorRole").getValueString(),
            action = child("action").getValueString(),
            entityType = child("entityType").getValueString(),
            details = child("details").getValueString(),
            timestamp = child("timestamp").getValueLong(System.currentTimeMillis())
        )
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }
}
