package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.*
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

        private fun readResString(context: Context, name: String): String? {
            val res = context.resources
            val pkgCandidates = listOf(context.packageName, "com.example").distinct()
            for (pkg in pkgCandidates) {
                val id = res.getIdentifier(name, "string", pkg)
                if (id != 0) {
                    val value = runCatching { res.getString(id) }.getOrNull()
                    if (!value.isNullOrBlank()) return value
                }
            }
            return null
        }

        @Synchronized
        fun ensureFirebaseApp(context: Context): FirebaseApp? {
            val appCtx = context.applicationContext ?: context
            runCatching { FirebaseApp.getApps(appCtx).firstOrNull() }.getOrNull()?.let { return it }
            runCatching { FirebaseApp.initializeApp(appCtx) }.getOrNull()?.let { return it }

            val appId = readResString(appCtx, "google_app_id")
            val apiKey = readResString(appCtx, "google_api_key")
            val dbUrl = readResString(appCtx, "firebase_database_url") ?: RTDB_URL
            val projectId = readResString(appCtx, "project_id")
            val senderId = readResString(appCtx, "gcm_defaultSenderId")
            val bucket = readResString(appCtx, "google_storage_bucket")

            if (appId.isNullOrBlank() || apiKey.isNullOrBlank() || projectId.isNullOrBlank()) {
                Log.w(TAG, "Firebase resources missing (google_app_id/google_api_key/project_id) in APK")
                return null
            }

            return runCatching {
                val options = FirebaseOptions.Builder()
                    .setApplicationId(appId)
                    .setApiKey(apiKey)
                    .setDatabaseUrl(dbUrl)
                    .setProjectId(projectId)
                    .apply {
                        if (!senderId.isNullOrBlank()) setGcmSenderId(senderId)
                        if (!bucket.isNullOrBlank()) setStorageBucket(bucket)
                    }
                    .build()
                FirebaseApp.initializeApp(appCtx, options)
            }.onFailure { e ->
                Log.w(TAG, "Fallback FirebaseApp.initializeApp failed: ${e.message}")
            }.getOrNull()
        }
    }

    private fun getDatabaseInstance(): FirebaseDatabase {
        val app = ensureFirebaseApp(context)
            ?: throw IllegalStateException("Firebase config missing — rebuild APK with app/google-services.json")
        val dbUrl = app.options.databaseUrl?.takeIf { it.isNotBlank() } ?: RTDB_URL
        return FirebaseDatabase.getInstance(app, dbUrl)
    }

    private fun getOrInitDatabaseRef(): DatabaseReference {
        databaseRef?.let { return it }
        return getDatabaseInstance().getReference(ROOT_PATH).also { databaseRef = it }
    }

    private val dao = db.pharmacyDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(CloudSyncStatus())
    val status: StateFlow<CloudSyncStatus> = _status.asStateFlow()

    private var databaseRef: DatabaseReference? = null
    private var metaListener: ValueEventListener? = null
    private var rootDeleteListener: ChildEventListener? = null
    private val nodeDeleteListeners = mutableMapOf<String, ChildEventListener>()
    private var pushJob: Job? = null
    private var reconcileJob: Job? = null
    private var deviceId: String = ""
    private val syncMutex = Mutex()
    @Volatile
    private var lastAppliedAt: Long = 0L
    @Volatile
    private var isApplyingRemote: Boolean = false
    @Volatile
    private var isPushing: Boolean = false
    @Volatile
    private var hasPendingLocalChanges: Boolean = false
    @Volatile
    private var pendingDeletes: Set<String> = emptySet()
    @Volatile
    private var permissionBlockedUntilMs: Long = 0L
    @Volatile
    private var started: Boolean = false

    private val watchedDeleteNodes = listOf(
        "medicines", "batches", "customers", "suppliers",
        "sales", "saleItems", "purchases", "purchaseItems",
        "purchaseReturns", "purchaseReturnItems", "expenses",
        "payments", "stockLedger"
    )

    private fun isPermissionBackoffActive(): Boolean =
        System.currentTimeMillis() < permissionBlockedUntilMs

    private fun markPermissionDenied() {
        permissionBlockedUntilMs = System.currentTimeMillis() + 30_000L
    }

    private suspend fun hasLocalData(): Boolean =
        dao.getAllMedicinesOnce().isNotEmpty() ||
            dao.getAllBatchesOnce().isNotEmpty() ||
            dao.getAllSalesOnce().isNotEmpty() ||
            dao.getAllPurchasesOnce().isNotEmpty() ||
            dao.getAllCustomersOnce().isNotEmpty() ||
            dao.getAllSuppliersOnce().isNotEmpty() ||
            dao.getAllUsersOnce().size > 1

    fun startRealtimeSync() {
        if (started) return
        started = true

        scope.launch {
            try {
                deviceId = prefs.getOrCreateDeviceId()
                lastAppliedAt = prefs.lastSyncAtFlow().first()
                hasPendingLocalChanges = prefs.hasPendingLocalChangesFlow().first()
                pendingDeletes = prefs.pendingDeletesFlow().first()
                _status.value = _status.value.copy(lastSyncedAt = lastAppliedAt)

                getOrInitDatabaseRef()

                if (!isNetworkAvailable()) {
                    _status.value = _status.value.copy(
                        state = CloudSyncState.OFFLINE,
                        message = "Offline — changes saved locally"
                    )
                }

                // Initial check: pull & reconcile with cloud (never blindly re-push deleted data)
                initialHandshake()

                // Real-time listeners on syncMeta and removals for instant PC <-> Android <-> Console sync
                ensureMetaListener()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize Firebase sync", e)
                _status.value = _status.value.copy(
                    state = CloudSyncState.ERROR,
                    message = friendlyError(e.message)
                )
            }
        }
    }

    private fun scheduleReconcilePull() {
        if (isPushing || isApplyingRemote || hasPendingLocalChanges) return
        reconcileJob?.cancel()
        reconcileJob = scope.launch {
            delay(350L)
            if (isPushing || isApplyingRemote || hasPendingLocalChanges) return@launch
            pullFromCloudInternal(expectedRemoteAt = null, isManual = false)
        }
    }

    private fun ensureDeleteListeners() {
        val ref = databaseRef ?: return
        if (rootDeleteListener == null) {
            val l = object : ChildEventListener {
                override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildRemoved(snapshot: DataSnapshot) {
                    Log.i(TAG, "Cloud node removed: ${snapshot.key}")
                    scheduleReconcilePull()
                }
                override fun onCancelled(error: DatabaseError) {
                    rootDeleteListener = null
                }
            }
            rootDeleteListener = l
            ref.addChildEventListener(l)
        }
        for (node in watchedDeleteNodes) {
            if (nodeDeleteListeners.containsKey(node)) continue
            val l = object : ChildEventListener {
                override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildRemoved(snapshot: DataSnapshot) {
                    Log.i(TAG, "Cloud record removed: $node/${snapshot.key}")
                    scheduleReconcilePull()
                }
                override fun onCancelled(error: DatabaseError) {
                    nodeDeleteListeners.remove(node)
                }
            }
            nodeDeleteListeners[node] = l
            ref.child(node).addChildEventListener(l)
        }
    }

    private fun ensureMetaListener() {
        ensureDeleteListeners()
        if (metaListener != null) return
        val ref = databaseRef ?: return
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val remoteAt = snapshot.child("lastUpdatedAt").getValueLong(0L)
                val remoteBy = snapshot.child("lastUpdatedBy").getValueString()
                if (remoteAt <= 0L) return
                if (isPushing || isApplyingRemote) return
                if (remoteBy == deviceId || remoteAt <= lastAppliedAt) return
                scope.launch {
                    pullFromCloudInternal(expectedRemoteAt = remoteAt)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "syncMeta listener cancelled: ${error.message}")
                metaListener = null
                if (isPermissionDenied(error.message)) markPermissionDenied()
                _status.value = _status.value.copy(
                    state = CloudSyncState.ERROR,
                    message = friendlyError(error.message)
                )
            }
        }
        metaListener = listener
        ref.child("syncMeta").addValueEventListener(listener)
    }

    fun refreshSyncNow() {
        if (!started) {
            startRealtimeSync()
            return
        }
        if (isPushing || isApplyingRemote) return
        scope.launch {
            runCatching {
                permissionBlockedUntilMs = 0L
                if (deviceId.isBlank()) deviceId = prefs.getOrCreateDeviceId()
                if (lastAppliedAt <= 0L) lastAppliedAt = prefs.lastSyncAtFlow().first()
                getOrInitDatabaseRef()
                if (!isNetworkAvailable()) {
                    _status.value = _status.value.copy(
                        state = CloudSyncState.OFFLINE,
                        message = "Offline — changes saved locally"
                    )
                    return@launch
                }
                initialHandshake()
                ensureMetaListener()
            }.onFailure { e ->
                Log.w(TAG, "Foreground sync refresh failed: ${e.message}")
            }
        }
    }

    fun schedulePush() {
        if (isApplyingRemote) return
        hasPendingLocalChanges = true
        scope.launch { prefs.setHasPendingLocalChanges(true) }
        if (isPermissionBackoffActive()) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(1200L)
            pushAllNow(isManual = false)
        }
    }

    fun scheduleDelete(vararg paths: String) {
        val clean = paths.map { it.trim().trim('/') }.filter { it.isNotBlank() }
        if (clean.isEmpty()) return
        hasPendingLocalChanges = true
        pendingDeletes = pendingDeletes + clean
        scope.launch { prefs.addPendingDeletes(clean) }
        if (isPermissionBackoffActive()) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(800L)
            pushAllNow(isManual = false)
        }
    }

    suspend fun pushAllNow(isManual: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        if (isManual) permissionBlockedUntilMs = 0L
        else if (isPermissionBackoffActive()) {
            return@withContext Result.failure(IllegalStateException("Permission backoff active"))
        }
        if (!isNetworkAvailable()) {
            _status.value = _status.value.copy(
                state = CloudSyncState.OFFLINE,
                message = "Offline — queued locally"
            )
            return@withContext Result.failure(IllegalStateException("No internet connection"))
        }
        val ref = runCatching {
            getOrInitDatabaseRef()
        }.getOrElse { e ->
            _status.value = _status.value.copy(
                state = CloudSyncState.ERROR,
                message = friendlyError(e.message)
            )
            return@withContext Result.failure(e)
        }
        if (deviceId.isBlank()) deviceId = prefs.getOrCreateDeviceId()

        // Guard against a fresh/empty install overwriting existing cloud data on automatic push
        if (!isManual && !hasLocalData()) {
            val remoteAt = runCatching {
                withTimeout(10_000L) { ref.child("syncMeta/lastUpdatedAt").get().awaitTask().getValueLong(0L) }
            }.getOrDefault(0L)
            if (remoteAt > 0L) {
                return@withContext pullFromCloudInternal(expectedRemoteAt = remoteAt)
            }
        }

        syncMutex.withLock {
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
                    "defaultVatPercent" to st.defaultVatPercent.finiteOrZero(),
                    "thermalWidthMm" to st.thermalWidthMm,
                    "openingCashBalance" to st.openingCashBalance.finiteOrZero(),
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
                        "vatPercent" to m.vatPercent.finiteOrZero(),
                        "rackNo" to m.rackNo,
                        "boxPacking" to m.boxPacking,
                        "unitsPerBox" to m.unitsPerBox,
                        "stripPacking" to m.stripPacking,
                        "fixedSaleRate" to m.fixedSaleRate.finiteOrZero(),
                        "status" to m.status,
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
                        "purchasePrice" to b.purchasePrice.finiteOrZero(),
                        "sellingPrice" to b.sellingPrice.finiteOrZero(),
                        "wholesalePrice" to b.wholesalePrice.finiteOrZero(),
                        "availableQty" to b.availableQty,
                        "loosePieces" to b.loosePieces,
                        "initialQty" to b.initialQty,
                        "supplierId" to b.supplierId,
                        "mrp" to b.mrp.finiteOrZero(),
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
                        "doseNote" to si.doseNote,
                        "saleUnit" to si.saleUnit,
                        "rateMode" to si.rateMode
                    )
                },
                "purchases" to dao.getAllPurchasesOnce().associate { p ->
                    p.id.toString() to mapOf(
                        "id" to p.id,
                        "invoiceNo" to p.invoiceNo,
                        "clientRequestId" to p.clientRequestId,
                        "supplierId" to p.supplierId,
                        "supplierName" to p.supplierName,
                        "totalAmount" to p.totalAmount.finiteOrZero(),
                        "paidAmount" to p.paidAmount.finiteOrZero(),
                        "dueAmount" to p.dueAmount.finiteOrZero(),
                        "paymentMethod" to p.paymentMethod,
                        "note" to p.note,
                        "discountAmount" to p.discountAmount.finiteOrZero(),
                        "status" to p.status,
                        "totalQuantity" to p.totalQuantity,
                        "createdBy" to p.createdBy,
                        "purchaseDate" to p.purchaseDate,
                        "updatedAt" to p.updatedAt,
                        "updatedBy" to p.updatedBy
                    )
                },
                "purchaseItems" to dao.getAllPurchaseItemsOnce().associate { pi ->
                    pi.id.toString() to mapOf(
                        "id" to pi.id,
                        "purchaseId" to pi.purchaseId,
                        "medicineId" to pi.medicineId,
                        "medicineName" to pi.medicineName,
                        "batchId" to pi.batchId,
                        "batchNo" to pi.batchNo,
                        "mfgDate" to pi.mfgDate,
                        "expiryDate" to pi.expiryDate,
                        "qty" to pi.qty,
                        "purchasePrice" to pi.purchasePrice.finiteOrZero(),
                        "purchaseRatePerUnit" to pi.purchaseRatePerUnit.finiteOrZero(),
                        "salePricePerUnit" to pi.salePricePerUnit.finiteOrZero(),
                        "sellingPrice" to pi.sellingPrice.finiteOrZero(),
                        "wholesalePrice" to pi.wholesalePrice.finiteOrZero(),
                        "lineTotal" to pi.lineTotal.finiteOrZero(),
                        "unitsPerBox" to pi.unitsPerBox,
                        "mrp" to pi.mrp.finiteOrZero(),
                        "returnedQty" to pi.returnedQty
                    )
                },
                "purchaseReturns" to dao.getAllPurchaseReturnsOnce().associate { pr ->
                    pr.id.toString() to mapOf(
                        "id" to pr.id,
                        "originalPurchaseId" to pr.originalPurchaseId,
                        "originalInvoiceNo" to pr.originalInvoiceNo,
                        "returnInvoiceNo" to pr.returnInvoiceNo,
                        "returnDate" to pr.returnDate,
                        "returnAmount" to pr.returnAmount.finiteOrZero(),
                        "totalQty" to pr.totalQty,
                        "reason" to pr.reason,
                        "status" to pr.status,
                        "createdAt" to pr.createdAt,
                        "createdBy" to pr.createdBy
                    )
                },
                "purchaseReturnItems" to dao.getAllPurchaseReturnItemsOnce().associate { pri ->
                    pri.id.toString() to mapOf(
                        "id" to pri.id,
                        "returnId" to pri.returnId,
                        "purchaseItemId" to pri.purchaseItemId,
                        "medicineId" to pri.medicineId,
                        "medicineName" to pri.medicineName,
                        "batchId" to pri.batchId,
                        "batchNo" to pri.batchNo,
                        "quantity" to pri.quantity,
                        "returnRate" to pri.returnRate.finiteOrZero(),
                        "lineTotal" to pri.lineTotal.finiteOrZero()
                    )
                },
                "purchaseAuditLogs" to dao.getAllPurchaseAuditLogsOnce().take(300).associate { pal ->
                    pal.id.toString() to mapOf(
                        "id" to pal.id,
                        "purchaseId" to pal.purchaseId,
                        "invoiceNo" to pal.invoiceNo,
                        "action" to pal.action,
                        "oldData" to pal.oldData,
                        "newData" to pal.newData,
                        "createdAt" to pal.createdAt,
                        "createdBy" to pal.createdBy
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

                val sentDeletes = pendingDeletes.toSet()
                val patch = hashMapOf<String, Any?>(
                    "settings" to payload["settings"],
                    "syncMeta" to payload["syncMeta"]
                )
                @Suppress("UNCHECKED_CAST")
                fun addRecords(collectionKey: String) {
                    val map = payload[collectionKey] as? Map<String, Any?> ?: return
                    if (map.isEmpty()) return
                    for ((idKey, record) in map) {
                        val path = "$collectionKey/$idKey"
                        if (path !in sentDeletes) {
                            patch[path] = record
                        }
                    }
                }
                listOf(
                    "users", "medicines", "batches", "customers", "suppliers",
                    "sales", "saleItems", "purchases", "purchaseItems",
                    "purchaseReturns", "purchaseReturnItems", "purchaseAuditLogs",
                    "expenses", "payments", "stockLedger", "auditLogs"
                ).forEach(::addRecords)
                for (delPath in sentDeletes) {
                    patch[delPath] = null
                }

                isPushing = true
                try {
                    withTimeout(20_000L) {
                        ref.updateChildren(patch).awaitTask()
                    }
                    // Best-effort mirror to structured /pharmacy node for cross-platform integrations
                    runCatching {
                        val pharmacyPatch = hashMapOf<String, Any?>()
                        @Suppress("UNCHECKED_CAST")
                        fun addMirror(srcKey: String, dstKey: String) {
                            val map = payload[srcKey] as? Map<String, Any?> ?: return
                            if (map.isEmpty()) return
                            for ((idKey, record) in map) {
                                val srcPath = "$srcKey/$idKey"
                                if (srcPath !in sentDeletes) {
                                    pharmacyPatch["$dstKey/$idKey"] = record
                                }
                            }
                        }
                        addMirror("purchases", "purchases")
                        addMirror("purchaseItems", "purchase_items")
                        addMirror("batches", "medicine_batches")
                        addMirror("purchaseReturns", "purchase_returns")
                        addMirror("purchaseReturnItems", "purchase_return_items")
                        addMirror("stockLedger", "stock_ledger")
                        addMirror("purchaseAuditLogs", "purchase_audit_logs")
                        for (delPath in sentDeletes) {
                            val parts = delPath.split("/", limit = 2)
                            if (parts.size == 2) {
                                val mirrorDst = when (parts[0]) {
                                    "purchases" -> "purchases"
                                    "purchaseItems" -> "purchase_items"
                                    "batches" -> "medicine_batches"
                                    "purchaseReturns" -> "purchase_returns"
                                    "purchaseReturnItems" -> "purchase_return_items"
                                    "stockLedger" -> "stock_ledger"
                                    "purchaseAuditLogs" -> "purchase_audit_logs"
                                    else -> null
                                }
                                if (mirrorDst != null) pharmacyPatch["$mirrorDst/${parts[1]}"] = null
                            }
                        }
                        if (pharmacyPatch.isNotEmpty()) {
                            withTimeout(12_000L) {
                                getDatabaseInstance().getReference("pharmacy").updateChildren(pharmacyPatch).awaitTask()
                            }
                        }
                    }.onFailure { mirrorErr ->
                        Log.w(TAG, "Optional /pharmacy mirror skipped: ${mirrorErr.message}")
                    }
                    lastAppliedAt = now
                    prefs.setLastSyncAt(now)
                    pendingDeletes = pendingDeletes - sentDeletes
                    prefs.clearPendingDeletes(sentDeletes)
                    hasPendingLocalChanges = false
                    prefs.setHasPendingLocalChanges(false)
                    permissionBlockedUntilMs = 0L
                    ensureMetaListener()
                    _status.value = _status.value.copy(
                        state = CloudSyncState.SYNCED,
                        lastSyncedAt = now,
                        message = "Synced with Firebase"
                    )
                } finally {
                    isPushing = false
                }
                Unit
            }.onFailure { e ->
                if (isPermissionDenied(e.message)) {
                    markPermissionDenied()
                    Log.w(TAG, "Push blocked: Firebase RTDB rules deny write to /$ROOT_PATH")
                } else {
                    Log.w(TAG, "Push failed: ${e.message}")
                }
                _status.value = _status.value.copy(
                    state = CloudSyncState.ERROR,
                    message = friendlyError(e.message)
                )
            }
        }
    }

    suspend fun pullNow(): Result<Unit> = withContext(Dispatchers.IO) {
        permissionBlockedUntilMs = 0L
        pullFromCloudInternal(expectedRemoteAt = null, isManual = true)
    }

    private suspend fun clearLocalBusinessData() {
        db.withTransaction {
            dao.clearSaleItems()
            dao.clearSales()
            dao.clearPurchaseReturnItems()
            dao.clearPurchaseReturns()
            dao.clearPurchaseAuditLogs()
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
        }
    }

    private suspend fun initialHandshake() {
        if (!isNetworkAvailable()) return
        val ref = databaseRef ?: return
        runCatching {
            val metaSnap = withTimeout(15_000L) {
                ref.child("syncMeta").get().awaitTask()
            }
            permissionBlockedUntilMs = 0L
            val remoteAt = metaSnap.child("lastUpdatedAt").getValueLong(0L)
            if (remoteAt > 0L) {
                // Always reconcile on launch/resume when no local changes are pending so Firebase Console deletes take effect
                if (!hasPendingLocalChanges) {
                    pullFromCloudInternal(expectedRemoteAt = remoteAt, isManual = false)
                } else {
                    pushAllNow(isManual = false)
                }
            } else {
                // remoteAt == 0: either /medidesk was deleted in Firebase Console or never initialized
                if (hasPendingLocalChanges) {
                    pushAllNow(isManual = false)
                } else if (lastAppliedAt > 0L) {
                    pullFromCloudInternal(expectedRemoteAt = null, isManual = false)
                } else {
                    _status.value = _status.value.copy(
                        state = CloudSyncState.SYNCED,
                        message = "Connected to Firebase"
                    )
                }
            }
        }.onFailure { e ->
            if (isPermissionDenied(e.message)) {
                markPermissionDenied()
                Log.w(TAG, "Initial handshake blocked: Firebase RTDB rules deny read on /$ROOT_PATH")
            } else {
                Log.w(TAG, "Initial handshake failed: ${e.message}")
            }
            _status.value = _status.value.copy(
                state = CloudSyncState.ERROR,
                message = friendlyError(e.message)
            )
        }
    }

    private suspend fun pullFromCloudInternal(expectedRemoteAt: Long?, isManual: Boolean = false): Result<Unit> {
        if (!isNetworkAvailable()) {
            _status.value = _status.value.copy(
                state = CloudSyncState.OFFLINE,
                message = "Offline — using local data"
            )
            return Result.failure(IllegalStateException("No internet connection"))
        }
        val ref = runCatching {
            getOrInitDatabaseRef()
        }.getOrElse { e ->
            _status.value = _status.value.copy(
                state = CloudSyncState.ERROR,
                message = friendlyError(e.message)
            )
            return Result.failure(e)
        }

        return syncMutex.withLock {
            runCatching {
                _status.value = _status.value.copy(state = CloudSyncState.SYNCING, message = "Syncing from cloud...")
                val snap = withTimeout(20_000L) {
                    ref.get().awaitTask()
                }
                if (!snap.exists()) {
                    ensureMetaListener()
                    if ((!hasPendingLocalChanges && lastAppliedAt > 0L) || isManual) {
                        isApplyingRemote = true
                        try {
                            clearLocalBusinessData()
                            lastAppliedAt = 0L
                            prefs.setLastSyncAt(0L)
                            hasPendingLocalChanges = false
                            prefs.setHasPendingLocalChanges(false)
                            pendingDeletes = emptySet()
                            prefs.clearPendingDeletes()
                        } finally {
                            isApplyingRemote = false
                        }
                        _status.value = _status.value.copy(
                            state = CloudSyncState.SYNCED,
                            lastSyncedAt = 0L,
                            message = "Cloud cleared — local data cleared"
                        )
                    } else {
                        _status.value = _status.value.copy(
                            state = CloudSyncState.SYNCED,
                            message = "Cloud empty — ready to push"
                        )
                    }
                    return@runCatching
                }

                isApplyingRemote = true
                try {
                    val users = snap.child("users").children.mapNotNull { it.toUserAccount() }
                        .distinctBy { it.username.trim().lowercase() }
                    val medicines = snap.child("medicines").children.mapNotNull { it.toMedicine() }
                        .distinctBy { it.id }
                    val batches = snap.child("batches").children.mapNotNull { it.toBatch() }
                        .distinctBy { it.id }
                    val customers = snap.child("customers").children.mapNotNull { it.toCustomer() }
                        .distinctBy { it.id }
                    val suppliers = snap.child("suppliers").children.mapNotNull { it.toSupplier() }
                        .distinctBy { it.id }
                    val sales = snap.child("sales").children.mapNotNull { it.toSale() }
                        .distinctBy { it.invoiceNo }
                        .distinctBy { it.clientRequestId }
                    val saleItems = snap.child("saleItems").children.mapNotNull { it.toSaleItem() }
                        .distinctBy { it.id }
                    val purchases = snap.child("purchases").children.mapNotNull { it.toPurchase() }
                        .distinctBy { it.invoiceNo }
                        .distinctBy { it.clientRequestId.ifBlank { it.invoiceNo } }
                    val purchaseItems = snap.child("purchaseItems").children.mapNotNull { it.toPurchaseItem() }
                        .distinctBy { it.id }
                    val purchaseReturns = snap.child("purchaseReturns").children.mapNotNull { it.toPurchaseReturn() }
                        .distinctBy { it.returnInvoiceNo }
                    val purchaseReturnItems = snap.child("purchaseReturnItems").children.mapNotNull { it.toPurchaseReturnItem() }
                        .distinctBy { it.id }
                    val purchaseAuditLogs = snap.child("purchaseAuditLogs").children.mapNotNull { it.toPurchaseAuditLog() }
                        .distinctBy { it.id }
                    val expenses = snap.child("expenses").children.mapNotNull { it.toExpense() }
                        .distinctBy { it.id }
                    val payments = snap.child("payments").children.mapNotNull { it.toPayment() }
                        .distinctBy { it.id }
                    val ledger = snap.child("stockLedger").children.mapNotNull { it.toLedger() }
                        .distinctBy { it.id }
                    val logs = snap.child("auditLogs").children.mapNotNull { it.toAuditLog() }
                        .distinctBy { it.id }

                    val reconcileDeletes = isManual || !hasPendingLocalChanges
                    db.withTransaction {
                        if (reconcileDeletes) {
                            // Atomic mirror of Firebase RTDB: removes records/collections deleted in Firebase
                            dao.clearSaleItems()
                            dao.clearSales()
                            dao.clearPurchaseReturnItems()
                            dao.clearPurchaseReturns()
                            dao.clearPurchaseAuditLogs()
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
                            if (users.isNotEmpty()) dao.clearUsers()
                        }

                        if (users.isNotEmpty()) dao.insertUsersReplace(users)
                        if (customers.isNotEmpty()) dao.insertCustomersReplace(customers)
                        if (suppliers.isNotEmpty()) dao.insertSuppliersReplace(suppliers)
                        if (medicines.isNotEmpty()) dao.insertMedicinesReplace(medicines)
                        if (batches.isNotEmpty()) dao.insertBatchesReplace(batches)
                        if (sales.isNotEmpty()) dao.insertSalesReplace(sales)
                        if (saleItems.isNotEmpty()) dao.insertSaleItemsReplace(saleItems)
                        if (purchases.isNotEmpty()) dao.insertPurchasesReplace(purchases)
                        if (purchaseItems.isNotEmpty()) dao.insertPurchaseItemsReplace(purchaseItems)
                        if (purchaseReturns.isNotEmpty()) dao.insertPurchaseReturnsReplace(purchaseReturns)
                        if (purchaseReturnItems.isNotEmpty()) dao.insertPurchaseReturnItemsReplace(purchaseReturnItems)
                        if (purchaseAuditLogs.isNotEmpty()) dao.insertPurchaseAuditLogsReplace(purchaseAuditLogs)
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
                    if (isManual) {
                        hasPendingLocalChanges = false
                        prefs.setHasPendingLocalChanges(false)
                        pendingDeletes = emptySet()
                        prefs.clearPendingDeletes()
                    }
                    permissionBlockedUntilMs = 0L
                    ensureMetaListener()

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
                if (isPermissionDenied(e.message)) {
                    markPermissionDenied()
                    Log.w(TAG, "Pull blocked: Firebase RTDB rules deny read on /$ROOT_PATH")
                } else {
                    Log.w(TAG, "Pull failed: ${e.message}")
                }
                _status.value = _status.value.copy(
                    state = CloudSyncState.ERROR,
                    message = friendlyError(e.message)
                )
            }
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isPermissionDenied(raw: String?): Boolean {
        val msg = raw.orEmpty()
        return msg.contains("permission", ignoreCase = true) || msg.contains("401")
    }

    private fun friendlyError(raw: String?): String {
        val msg = raw.orEmpty()
        return when {
            msg.contains("not initialized", ignoreCase = true) || msg.contains("config missing", ignoreCase = true) ->
                "Firebase config missing — rebuild APK with app/google-services.json"
            isPermissionDenied(msg) ->
                "Permission denied — update Firebase RTDB Rules for /medidesk"
            msg.contains("timed out", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                "Connection timed out — check internet"
            msg.contains("network", ignoreCase = true) || msg.contains("unreachable", ignoreCase = true) ->
                "Network unavailable"
            msg.isBlank() -> "Sync failed"
            else -> msg.take(75)
        }
    }

    private fun Double.finiteOrZero(): Double = if (isFinite()) this else 0.0

    private fun DataSnapshot.getValueString(default: String = ""): String =
        value?.toString() ?: default

    private fun DataSnapshot.getValueLong(default: Long = 0L): Long = when (val v = value) {
        is Long -> v
        is Int -> v.toLong()
        is Double -> if (v.isFinite()) v.toLong() else default
        is String -> v.toLongOrNull() ?: default
        else -> default
    }

    private fun DataSnapshot.getValueNullableLong(): Long? = when (val v = value) {
        null -> null
        is Long -> v.takeIf { it > 0L }
        is Int -> v.toLong().takeIf { it > 0L }
        is Double -> if (v.isFinite()) v.toLong().takeIf { it > 0L } else null
        is String -> v.toLongOrNull()?.takeIf { it > 0L }
        else -> null
    }

    private fun DataSnapshot.getValueInt(default: Int = 0): Int = getValueLong(default.toLong()).toInt()

    private fun DataSnapshot.getValueDouble(default: Double = 0.0): Double = when (val v = value) {
        is Double -> if (v.isFinite()) v else default
        is Long -> v.toDouble()
        is Int -> v.toDouble()
        is String -> v.toDoubleOrNull()?.takeIf { it.isFinite() } ?: default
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
            boxPacking = child("boxPacking").getValueString(),
            unitsPerBox = child("unitsPerBox").getValueInt(parsePcsPerPack(child("unitLabel").getValueString("Strip (10)"))).coerceAtLeast(1),
            stripPacking = child("stripPacking").getValueString(),
            fixedSaleRate = child("fixedSaleRate").getValueDouble(0.0),
            status = child("status").getValueString("ACTIVE").ifBlank { "ACTIVE" },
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
            mrp = child("mrp").getValueDouble(0.0),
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
            doseNote = child("doseNote").getValueString(),
            saleUnit = child("saleUnit").getValueString(),
            rateMode = child("rateMode").getValueString("BATCH").ifBlank { "BATCH" }
        )
    }

    private fun DataSnapshot.toPurchase(): Purchase? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val inv = child("invoiceNo").getValueString()
        if (id <= 0L || inv.isBlank()) return null
        val pDate = child("purchaseDate").getValueLong(System.currentTimeMillis())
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
            discountAmount = child("discountAmount").getValueDouble(0.0),
            status = child("status").getValueString("COMPLETED").ifBlank { "COMPLETED" },
            createdBy = child("createdBy").getValueString(),
            purchaseDate = pDate,
            clientRequestId = child("clientRequestId").getValueString(inv).ifBlank { inv },
            totalQuantity = child("totalQuantity").getValueInt(0),
            updatedAt = child("updatedAt").getValueLong(pDate),
            updatedBy = child("updatedBy").getValueString()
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
            lineTotal = child("lineTotal").getValueDouble(),
            unitsPerBox = child("unitsPerBox").getValueInt(1).coerceAtLeast(1),
            mrp = child("mrp").getValueDouble(0.0),
            returnedQty = child("returnedQty").getValueInt(0),
            batchId = child("batchId").getValueLong(0L),
            purchaseRatePerUnit = child("purchaseRatePerUnit").getValueDouble(0.0),
            salePricePerUnit = child("salePricePerUnit").getValueDouble(0.0)
        )
    }

    private fun DataSnapshot.toPurchaseReturn(): PurchaseReturn? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        val retInv = child("returnInvoiceNo").getValueString()
        if (id <= 0L || retInv.isBlank()) return null
        val rDate = child("returnDate").getValueLong(System.currentTimeMillis())
        return PurchaseReturn(
            id = id,
            originalPurchaseId = child("originalPurchaseId").getValueLong(),
            originalInvoiceNo = child("originalInvoiceNo").getValueString(),
            returnInvoiceNo = retInv,
            returnDate = rDate,
            returnAmount = child("returnAmount").getValueDouble(),
            totalQty = child("totalQty").getValueInt(),
            reason = child("reason").getValueString(),
            status = child("status").getValueString("COMPLETED").ifBlank { "COMPLETED" },
            createdAt = child("createdAt").getValueLong(rDate),
            createdBy = child("createdBy").getValueString()
        )
    }

    private fun DataSnapshot.toPurchaseReturnItem(): PurchaseReturnItem? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return PurchaseReturnItem(
            id = id,
            returnId = child("returnId").getValueLong(),
            purchaseItemId = child("purchaseItemId").getValueLong(),
            medicineId = child("medicineId").getValueLong(),
            medicineName = child("medicineName").getValueString(),
            batchId = child("batchId").getValueLong(),
            batchNo = child("batchNo").getValueString(),
            quantity = child("quantity").getValueInt(),
            returnRate = child("returnRate").getValueDouble(),
            lineTotal = child("lineTotal").getValueDouble()
        )
    }

    private fun DataSnapshot.toPurchaseAuditLog(): PurchaseAuditLog? {
        if (!exists()) return null
        val id = child("id").getValueLong(key?.toLongOrNull() ?: 0L)
        if (id <= 0L) return null
        return PurchaseAuditLog(
            id = id,
            purchaseId = child("purchaseId").getValueLong(),
            invoiceNo = child("invoiceNo").getValueString(),
            action = child("action").getValueString(),
            oldData = child("oldData").getValueString(),
            newData = child("newData").getValueString(),
            createdAt = child("createdAt").getValueLong(System.currentTimeMillis()),
            createdBy = child("createdBy").getValueString()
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
