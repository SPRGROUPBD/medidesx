package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.*
import com.example.ui.i18n.formatIsoDate
import com.example.util.SecurityHash
import com.example.util.UserRole
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CartLineRequest(
    val medicineId: Long,
    val medicineName: String,
    val batchId: Long,
    val batchNo: String,
    val expiryDate: String,
    val qty: Int,
    val unitPrice: Double,
    val isPieceMode: Boolean = false,
    val pcsPerPack: Int = 1,
    val doseNote: String = ""
)

data class PurchaseLineRequest(
    val medicineId: Long,
    val medicineName: String,
    val batchNo: String,
    val mfgDate: String,
    val expiryDate: String,
    val qty: Int,
    val purchasePrice: Double,
    val sellingPrice: Double,
    val wholesalePrice: Double
)

data class SaleReceiptData(
    val sale: Sale,
    val items: List<SaleItem>
)

class PharmacyRepository(private val db: PharmacyDatabase) {
    private val dao = db.pharmacyDao()

    val users: Flow<List<UserAccount>> = dao.observeUsers()
    val medicines: Flow<List<Medicine>> = dao.observeMedicines()
    val batches: Flow<List<MedicineBatch>> = dao.observeBatches()
    val customers: Flow<List<Customer>> = dao.observeCustomers()
    val suppliers: Flow<List<Supplier>> = dao.observeSuppliers()
    val sales: Flow<List<Sale>> = dao.observeSales()
    val saleItems: Flow<List<SaleItem>> = dao.observeAllSaleItems()
    val purchases: Flow<List<Purchase>> = dao.observePurchases()
    val expenses: Flow<List<Expense>> = dao.observeExpenses()
    val payments: Flow<List<PaymentRecord>> = dao.observePayments()
    val stockLedger: Flow<List<StockLedgerEntry>> = dao.observeStockLedger()
    val auditLogs: Flow<List<AuditLog>> = dao.observeAuditLogs()

    suspend fun authenticate(username: String, rawPassword: String): UserAccount? {
        val user = dao.getUserByUsername(username.trim().lowercase()) ?: return null
        if (!user.active) return null
        return if (user.passwordHash == SecurityHash.hashPassword(rawPassword.trim())) user else null
    }

    suspend fun getUserById(id: Long): UserAccount? = dao.getUserById(id)

    suspend fun createUser(
        actor: UserAccount,
        username: String,
        displayName: String,
        email: String,
        role: UserRole,
        rawPin: String
    ): Result<Long> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageUsers) { "Permission denied" }
        val cleanUser = username.trim().lowercase()
        require(cleanUser.length >= 3) { "Username must be at least 3 characters" }
        require(rawPin.length >= 4) { "PIN/Password must be at least 4 characters" }
        val id = dao.insertUser(
            UserAccount(
                username = cleanUser,
                displayName = displayName.trim(),
                email = email.trim(),
                role = role.name,
                passwordHash = SecurityHash.hashPassword(rawPin)
            )
        )
        dao.insertAuditLog(
            AuditLog(
                actorName = actor.displayName,
                actorRole = actor.role,
                action = "CREATE_USER",
                entityType = "USER",
                details = "Added staff $displayName ($cleanUser) as ${role.name}"
            )
        )
        id
    }

    suspend fun toggleUserActive(actor: UserAccount, target: UserAccount, active: Boolean): Result<Unit> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageUsers) { "Permission denied" }
        check(target.id != actor.id) { "Cannot deactivate yourself" }
        dao.updateUser(target.copy(active = active))
        dao.insertAuditLog(
            AuditLog(
                actorName = actor.displayName,
                actorRole = actor.role,
                action = "USER_STATUS",
                entityType = "USER",
                details = "${target.username} active=$active"
            )
        )
    }

    suspend fun updateUserPassword(actor: UserAccount, target: UserAccount, newPin: String): Result<Unit> = runCatching {
        check(actor.id == target.id || UserRole.fromNameSafe(actor.role).canManageUsers) { "Permission denied" }
        require(newPin.length >= 4) { "PIN must be at least 4 characters" }
        dao.updateUser(target.copy(passwordHash = SecurityHash.hashPassword(newPin)))
        dao.insertAuditLog(
            AuditLog(
                actorName = actor.displayName,
                actorRole = actor.role,
                action = "PASSWORD_RESET",
                entityType = "USER",
                details = "Updated PIN for ${target.username}"
            )
        )
    }

    suspend fun findMedicineByBarcode(barcode: String): Medicine? =
        dao.getMedicineByBarcode(barcode.trim())

    suspend fun saveMedicine(actor: UserAccount, medicine: Medicine): Result<Long> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageMedicines) { "Permission denied" }
        require(medicine.brandName.isNotBlank()) { "Brand name is required" }
        require(medicine.genericName.isNotBlank()) { "Generic name is required" }
        val id = dao.insertMedicine(medicine.copy(brandName = medicine.brandName.trim(), genericName = medicine.genericName.trim(), barcode = medicine.barcode.trim()))
        dao.insertAuditLog(
            AuditLog(
                actorName = actor.displayName,
                actorRole = actor.role,
                action = if (medicine.id == 0L) "CREATE_MEDICINE" else "UPDATE_MEDICINE",
                entityType = "MEDICINE",
                details = "${medicine.brandName} (${medicine.genericName})"
            )
        )
        id
    }

    suspend fun deleteMedicine(actor: UserAccount, medicine: Medicine): Result<Unit> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageMedicines) { "Permission denied" }
        dao.deleteMedicineById(medicine.id)
        dao.insertAuditLog(
            AuditLog(
                actorName = actor.displayName,
                actorRole = actor.role,
                action = "DELETE_MEDICINE",
                entityType = "MEDICINE",
                details = "Deleted ${medicine.brandName}"
            )
        )
    }

    suspend fun saveMedicineWithRate(
        actor: UserAccount,
        medicine: Medicine,
        purchasePrice: Double?,
        sellingPrice: Double?,
        wholesalePrice: Double?,
        openingQty: Int,
        batchNo: String,
        expiryDate: String,
        applyPriceToAllBatches: Boolean
    ): Result<Long> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageMedicines) { "Permission denied" }
        require(medicine.brandName.isNotBlank()) { "Brand name is required" }
        require(medicine.genericName.isNotBlank()) { "Generic name is required" }
        val cleanBuy = (purchasePrice ?: 0.0).coerceAtLeast(0.0)
        val cleanSell = (sellingPrice ?: 0.0).coerceAtLeast(0.0)
        val cleanWhole = (wholesalePrice ?: cleanSell).coerceAtLeast(0.0)

        db.withTransaction {
            val isNew = medicine.id == 0L
            val medId = dao.insertMedicine(
                medicine.copy(
                    brandName = medicine.brandName.trim(),
                    genericName = medicine.genericName.trim(),
                    barcode = medicine.barcode.trim(),
                    rackNo = medicine.rackNo.trim()
                )
            )
            val existingBatches = dao.getBatchesForMedicine(medId)
            val shouldUpdatePrices = sellingPrice != null && (cleanSell > 0.0 || cleanBuy > 0.0)

            if (isNew && (cleanSell > 0.0 || cleanBuy > 0.0 || openingQty > 0)) {
                val safeBatchNo = batchNo.trim().ifBlank { "B-001" }
                val todayIso = formatIsoDate(System.currentTimeMillis())
                val safeExp = expiryDate.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) } ?: "2028-12-31"
                val safeQty = openingQty.coerceAtLeast(0)
                val bId = dao.insertBatch(
                    MedicineBatch(
                        medicineId = medId,
                        batchNo = safeBatchNo,
                        mfgDate = todayIso,
                        expiryDate = safeExp,
                        purchasePrice = cleanBuy,
                        sellingPrice = cleanSell,
                        wholesalePrice = cleanWhole,
                        availableQty = safeQty,
                        initialQty = safeQty
                    )
                )
                if (safeQty > 0) {
                    dao.insertStockLedger(
                        StockLedgerEntry(
                            medicineId = medId,
                            medicineName = medicine.brandName.trim(),
                            batchId = bId,
                            batchNo = safeBatchNo,
                            changeType = "OPENING",
                            qtyChange = safeQty,
                            balanceAfter = safeQty,
                            refNo = "OPEN-$safeBatchNo",
                            reason = "Opening stock on medicine add",
                            createdBy = actor.displayName
                        )
                    )
                }
            } else if (!isNew && shouldUpdatePrices) {
                if (existingBatches.isEmpty()) {
                    val todayIso = formatIsoDate(System.currentTimeMillis())
                    val safeExp = expiryDate.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) } ?: "2028-12-31"
                    dao.insertBatch(
                        MedicineBatch(
                            medicineId = medId,
                            batchNo = batchNo.trim().ifBlank { "B-001" },
                            mfgDate = todayIso,
                            expiryDate = safeExp,
                            purchasePrice = cleanBuy,
                            sellingPrice = cleanSell,
                            wholesalePrice = cleanWhole,
                            availableQty = openingQty.coerceAtLeast(0),
                            initialQty = openingQty.coerceAtLeast(0)
                        )
                    )
                } else {
                    val targets = if (applyPriceToAllBatches) existingBatches else listOf(existingBatches.first())
                    targets.forEach { b ->
                        dao.updateBatch(
                            b.copy(
                                purchasePrice = if (purchasePrice != null) cleanBuy else b.purchasePrice,
                                sellingPrice = cleanSell,
                                wholesalePrice = if (wholesalePrice != null) cleanWhole else b.wholesalePrice
                            )
                        )
                    }
                }
            }

            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = if (isNew) "CREATE_MEDICINE" else "UPDATE_MEDICINE",
                    entityType = "MEDICINE",
                    details = "${medicine.brandName.trim()} (${medicine.unitLabel}) Sell=${"%.2f".format(cleanSell)} Buy=${"%.2f".format(cleanBuy)}"
                )
            )
            medId
        }
    }

    suspend fun updateBatchPrices(
        actor: UserAccount,
        batch: MedicineBatch,
        medicineName: String,
        purchasePrice: Double,
        sellingPrice: Double,
        wholesalePrice: Double,
        expiryDate: String
    ): Result<Unit> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageMedicines) { "Permission denied" }
        require(purchasePrice >= 0.0 && sellingPrice >= 0.0) { "Prices cannot be negative" }
        val cleanExp = expiryDate.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) } ?: batch.expiryDate
        db.withTransaction {
            dao.updateBatch(
                batch.copy(
                    purchasePrice = purchasePrice,
                    sellingPrice = sellingPrice,
                    wholesalePrice = wholesalePrice.coerceAtLeast(0.0),
                    expiryDate = cleanExp
                )
            )
            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "UPDATE_BATCH_RATE",
                    entityType = "BATCH",
                    details = "$medicineName [${batch.batchNo}] Buy=${"%.2f".format(purchasePrice)} Sell=${"%.2f".format(sellingPrice)}"
                )
            )
        }
    }

    suspend fun addBatch(actor: UserAccount, batch: MedicineBatch, medicineName: String): Result<Long> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageMedicines) { "Permission denied" }
        require(batch.batchNo.isNotBlank()) { "Batch number is required" }
        require(batch.expiryDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "Expiry must be YYYY-MM-DD" }
        require(batch.availableQty >= 0) { "Quantity cannot be negative" }
        require(batch.sellingPrice >= 0.0) { "Selling price invalid" }
        db.withTransaction {
            val id = dao.insertBatch(batch.copy(initialQty = batch.availableQty))
            dao.insertStockLedger(
                StockLedgerEntry(
                    medicineId = batch.medicineId,
                    medicineName = medicineName,
                    batchId = id,
                    batchNo = batch.batchNo,
                    changeType = "OPENING",
                    qtyChange = batch.availableQty,
                    balanceAfter = batch.availableQty,
                    refNo = "BATCH-${batch.batchNo}",
                    reason = "Added new batch",
                    createdBy = actor.displayName
                )
            )
            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "ADD_BATCH",
                    entityType = "BATCH",
                    details = "$medicineName batch ${batch.batchNo} qty=${batch.availableQty}"
                )
            )
            id
        }
    }

    suspend fun adjustStock(
        actor: UserAccount,
        batchId: Long,
        medicineName: String,
        deltaQty: Int,
        reason: String,
        allowNegativeOverride: Boolean
    ): Result<Unit> = runCatching {
        val role = UserRole.fromNameSafe(actor.role)
        check(role.canAdjustStock) { "Permission denied" }
        require(reason.isNotBlank()) { "Audit reason is required" }
        db.withTransaction {
            val batch = dao.getBatchById(batchId) ?: error("Batch not found")
            val newQty = batch.availableQty + deltaQty
            if (newQty < 0 && !(allowNegativeOverride && role.canAllowNegativeStock)) {
                error("Negative stock blocked. Super Admin override required.")
            }
            dao.updateBatchQty(batchId, newQty)
            dao.insertStockLedger(
                StockLedgerEntry(
                    medicineId = batch.medicineId,
                    medicineName = medicineName,
                    batchId = batchId,
                    batchNo = batch.batchNo,
                    changeType = "ADJUSTMENT",
                    qtyChange = deltaQty,
                    balanceAfter = newQty,
                    refNo = "ADJ-${System.currentTimeMillis() % 100000}",
                    reason = reason.trim(),
                    createdBy = actor.displayName
                )
            )
            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "STOCK_ADJUST",
                    entityType = "BATCH",
                    details = "$medicineName [${batch.batchNo}] $deltaQty -> $newQty ($reason)"
                )
            )
        }
    }

    /**
     * Atomic POS checkout:
     * - Duplicate billing prevention via unique clientRequestId & invoiceNo
     * - Blocks expired batches strictly
     * - Blocks negative stock unless Super Admin explicitly authorizes override
     * - Calculates exact batch-wise purchase cost and gross profit
     * - Updates customer due balance, payment ledger, stock ledger, and audit log atomically
     */
    suspend fun completeSale(
        actor: UserAccount,
        clientRequestId: String = UUID.randomUUID().toString(),
        lines: List<CartLineRequest>,
        customerId: Long?,
        customerName: String,
        customerPhone: String = "",
        discountAmount: Double,
        vatPercent: Double = 0.0,
        cashPaid: Double,
        bkashPaid: Double,
        nagadPaid: Double,
        allowNegativeOverride: Boolean,
        note: String = ""
    ): Result<SaleReceiptData> = runCatching {
        require(lines.isNotEmpty()) { "Cart is empty" }
        val role = UserRole.fromNameSafe(actor.role)
        val todayIso = formatIsoDate(System.currentTimeMillis())

        db.withTransaction {
            // Duplicate invoice guard
            val existing = dao.getSaleByRequestId(clientRequestId)
            if (existing != null) {
                return@withTransaction SaleReceiptData(existing, dao.getSaleItems(existing.id))
            }

            var subtotal = 0.0
            var totalCost = 0.0

            val validated = lines.map { line ->
                require(line.qty > 0) { "Quantity must be positive" }
                val batch = dao.getBatchById(line.batchId) ?: error("Batch not found for ${line.medicineName}")
                if (batch.expiryDate < todayIso) {
                    error("EXPIRED: ${line.medicineName} (Batch ${batch.batchNo}) expired on ${batch.expiryDate}")
                }
                val ppp = line.pcsPerPack.coerceAtLeast(1)
                val currentTotalPcs = batch.availableQty * ppp + batch.loosePieces
                val deductPcs = if (line.isPieceMode) line.qty else line.qty * ppp
                val newTotalPcs = currentTotalPcs - deductPcs
                if (newTotalPcs < 0 && !(allowNegativeOverride && role.canAllowNegativeStock)) {
                    val availLabel = if (line.isPieceMode) "$currentTotalPcs pcs" else "${batch.availableQty} packs"
                    error("Insufficient stock for ${line.medicineName} [${batch.batchNo}] (avail: $availLabel)")
                }
                val unitCost = if (line.isPieceMode) batch.purchasePrice / ppp else batch.purchasePrice
                val lineTotal = line.unitPrice * line.qty
                val lineCost = unitCost * line.qty
                subtotal += lineTotal
                totalCost += lineCost
                Triple(line, batch, Pair(newTotalPcs, unitCost))
            }

            val cleanDiscount = discountAmount.coerceIn(0.0, subtotal)
            val taxable = (subtotal - cleanDiscount).coerceAtLeast(0.0)
            val vatAmount = taxable * (vatPercent.coerceAtLeast(0.0) / 100.0)
            val netTotal = (taxable + vatAmount)
            val grossProfit = netTotal - vatAmount - totalCost // exclude VAT pass-through

            val totalPaid = (cashPaid + bkashPaid + nagadPaid).coerceAtLeast(0.0)
            val changeAmount = (totalPaid - netTotal).coerceAtLeast(0.0)
            val dueAmount = (netTotal - totalPaid).coerceAtLeast(0.0)

            // Adjust cash received for change given back so cash book stays exact
            val effectiveCashIn = (cashPaid - changeAmount).coerceAtLeast(0.0)

            val cleanName = customerName.trim()
            val cleanPhone = customerPhone.trim()
            var finalCustomerId: Long? = customerId
            var finalCustomerName = cleanName.ifBlank { "Walk-in Customer" }

            // Auto-match existing customer or auto-save new prescription customer on checkout
            val isNamedCustomer = cleanName.isNotBlank() &&
                !cleanName.equals("Walk-in Customer", ignoreCase = true) &&
                cleanName != "সাধারণ ক্রেতা"
            if (finalCustomerId == null && isNamedCustomer) {
                val matched = (if (cleanPhone.isNotBlank()) dao.findCustomerByPhone(cleanPhone) else null)
                    ?: dao.findCustomerByName(cleanName)
                if (matched != null) {
                    finalCustomerId = matched.id
                    finalCustomerName = matched.name
                    if (matched.phone.isBlank() && cleanPhone.isNotBlank()) {
                        dao.updateCustomer(matched.copy(phone = cleanPhone))
                    }
                } else {
                    val newCustId = dao.insertCustomer(
                        Customer(
                            name = cleanName,
                            phone = cleanPhone,
                            dueBalance = 0.0,
                            totalPurchased = 0.0,
                            notes = "Auto-saved from POS prescription"
                        )
                    )
                    finalCustomerId = newCustId
                    finalCustomerName = cleanName
                }
            }

            if (dueAmount > 0.01 && finalCustomerId == null) {
                error("Enter or select a customer name to record due balance (${"%.2f".format(dueAmount)})")
            }

            val nextNo = 1001 + dao.countSales()
            val invoiceNo = "INV-$nextNo"

            val sale = Sale(
                invoiceNo = invoiceNo,
                clientRequestId = clientRequestId,
                customerId = finalCustomerId,
                customerName = finalCustomerName,
                subtotal = subtotal,
                discountAmount = cleanDiscount,
                vatAmount = vatAmount,
                netTotal = netTotal,
                cashPaid = effectiveCashIn,
                bkashPaid = bkashPaid,
                nagadPaid = nagadPaid,
                dueAmount = dueAmount,
                changeAmount = changeAmount,
                totalCost = totalCost,
                grossProfit = grossProfit,
                status = "COMPLETED",
                createdBy = actor.displayName,
                note = note.trim()
            )
            val saleId = dao.insertSale(sale)
            val savedSaleItems = mutableListOf<SaleItem>()

            validated.forEach { (line, batch, calc) ->
                val (newTotalPcs, unitCost) = calc
                val ppp = line.pcsPerPack.coerceAtLeast(1)
                val newPacks = Math.floorDiv(newTotalPcs, ppp)
                val newLoose = Math.floorMod(newTotalPcs, ppp)
                dao.updateBatchStock(batch.id, newPacks, newLoose)
                val lineTotal = line.unitPrice * line.qty
                val lineCost = unitCost * line.qty
                val sItem = SaleItem(
                    saleId = saleId,
                    medicineId = line.medicineId,
                    batchId = batch.id,
                    medicineName = line.medicineName,
                    batchNo = batch.batchNo,
                    expiryDate = batch.expiryDate,
                    qty = line.qty,
                    unitPrice = line.unitPrice,
                    unitCost = unitCost,
                    lineTotal = lineTotal,
                    lineProfit = lineTotal - lineCost,
                    isPieceMode = line.isPieceMode,
                    pcsPerPack = ppp,
                    doseNote = line.doseNote
                )
                val sItemId = dao.insertSaleItem(sItem)
                savedSaleItems.add(sItem.copy(id = sItemId))

                val unitTag = if (line.isPieceMode) "pcs" else "strip/pack"
                val courseSuffix = if (line.doseNote.isNotBlank()) " • ${line.doseNote}" else ""
                dao.insertStockLedger(
                    StockLedgerEntry(
                        medicineId = line.medicineId,
                        medicineName = line.medicineName,
                        batchId = batch.id,
                        batchNo = batch.batchNo,
                        changeType = "SALE",
                        qtyChange = -line.qty,
                        balanceAfter = newPacks,
                        refNo = invoiceNo,
                        reason = (if (newTotalPcs < 0) "Sale override" else "POS Sale ($unitTag)") + courseSuffix,
                        createdBy = actor.displayName
                    )
                )
            }

            if (finalCustomerId != null) {
                val cust = dao.getCustomerById(finalCustomerId)
                if (cust != null) {
                    dao.updateCustomer(
                        cust.copy(
                            phone = if (cust.phone.isBlank() && cleanPhone.isNotBlank()) cleanPhone else cust.phone,
                            dueBalance = cust.dueBalance + dueAmount,
                            totalPurchased = cust.totalPurchased + netTotal
                        )
                    )
                }
            }

            // Record only ACTUAL received cash/digital payments (never unpaid due!)
            if (effectiveCashIn > 0.009) {
                dao.insertPayment(PaymentRecord(direction = "IN", partyType = "SALE", partyId = finalCustomerId, partyName = finalCustomerName, refNo = invoiceNo, amount = effectiveCashIn, method = "CASH", createdBy = actor.displayName))
            }
            if (bkashPaid > 0.009) {
                dao.insertPayment(PaymentRecord(direction = "IN", partyType = "SALE", partyId = finalCustomerId, partyName = finalCustomerName, refNo = invoiceNo, amount = bkashPaid, method = "BKASH", createdBy = actor.displayName))
            }
            if (nagadPaid > 0.009) {
                dao.insertPayment(PaymentRecord(direction = "IN", partyType = "SALE", partyId = finalCustomerId, partyName = finalCustomerName, refNo = invoiceNo, amount = nagadPaid, method = "NAGAD", createdBy = actor.displayName))
            }

            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "POS_SALE",
                    entityType = "SALE",
                    details = "$invoiceNo net=${"%.2f".format(netTotal)} due=${"%.2f".format(dueAmount)} items=${lines.size}"
                )
            )

            SaleReceiptData(sale.copy(id = saleId), savedSaleItems)
        }
    }

    suspend fun getSaleReceipt(saleId: Long): SaleReceiptData? {
        val sale = dao.getSaleById(saleId) ?: return null
        return SaleReceiptData(sale, dao.getSaleItems(saleId))
    }

    suspend fun processFullSaleReturn(actor: UserAccount, saleId: Long, reason: String): Result<Unit> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canProcessReturn) { "Only Manager/Super Admin can process returns" }
        db.withTransaction {
            val sale = dao.getSaleById(saleId) ?: error("Invoice not found")
            if (sale.status == "RETURNED") error("Invoice already returned")
            val items = dao.getSaleItems(saleId)
            var totalRefundCash = 0.0

            items.forEach { item ->
                val remaining = item.qty - item.returnedQty
                if (remaining > 0) {
                    val batch = dao.getBatchById(item.batchId)
                    if (batch != null) {
                        val ppp = item.pcsPerPack.coerceAtLeast(1)
                        val restorePcs = if (item.isPieceMode) remaining else remaining * ppp
                        val newTotalPcs = (batch.availableQty * ppp + batch.loosePieces) + restorePcs
                        val newPacks = Math.floorDiv(newTotalPcs, ppp)
                        val newLoose = Math.floorMod(newTotalPcs, ppp)
                        dao.updateBatchStock(batch.id, newPacks, newLoose)
                        dao.insertStockLedger(
                            StockLedgerEntry(
                                medicineId = item.medicineId,
                                medicineName = item.medicineName,
                                batchId = item.batchId,
                                batchNo = item.batchNo,
                                changeType = "RETURN",
                                qtyChange = remaining,
                                balanceAfter = newPacks,
                                refNo = sale.invoiceNo,
                                reason = reason.ifBlank { "Sales return" },
                                createdBy = actor.displayName
                            )
                        )
                    }
                    dao.updateSaleItem(item.copy(returnedQty = item.qty))
                    totalRefundCash += item.unitPrice * remaining
                }
            }

            // Reduce customer due first, then record cash refund for paid portion
            val paidAmount = sale.cashPaid + sale.bkashPaid + sale.nagadPaid
            val dueToClear = sale.dueAmount.coerceAtMost(totalRefundCash)
            val cashRefund = paidAmount.coerceAtMost(sale.netTotal - dueToClear).coerceAtLeast(0.0)

            if (sale.customerId != null && dueToClear > 0) {
                val cust = dao.getCustomerById(sale.customerId)
                if (cust != null) {
                    dao.updateCustomer(cust.copy(dueBalance = (cust.dueBalance - dueToClear).coerceAtLeast(0.0)))
                }
            }

            if (cashRefund > 0) {
                dao.insertPayment(
                    PaymentRecord(
                        direction = "OUT",
                        partyType = "REFUND",
                        partyId = sale.customerId,
                        partyName = sale.customerName,
                        refNo = sale.invoiceNo,
                        amount = cashRefund,
                        method = "CASH",
                        note = reason.ifBlank { "Sales return refund" },
                        createdBy = actor.displayName
                    )
                )
            }

            dao.updateSale(sale.copy(status = "RETURNED", grossProfit = 0.0, dueAmount = 0.0))
            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "SALE_RETURN",
                    entityType = "SALE",
                    details = "Returned ${sale.invoiceNo} refund=${"%.2f".format(cashRefund)} reason=$reason"
                )
            )
        }
    }

    suspend fun recordPurchase(
        actor: UserAccount,
        supplierId: Long,
        supplierInvoice: String,
        paidAmount: Double,
        paymentMethod: String,
        lines: List<PurchaseLineRequest>,
        note: String
    ): Result<Long> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManagePurchases) { "Permission denied" }
        require(lines.isNotEmpty()) { "Add at least one medicine" }

        db.withTransaction {
            val supplier = dao.getSupplierById(supplierId) ?: error("Supplier not found")
            val total = lines.sumOf { it.purchasePrice * it.qty }
            val cleanPaid = paidAmount.coerceIn(0.0, total)
            val due = (total - cleanPaid).coerceAtLeast(0.0)
            val poNo = supplierInvoice.trim().ifBlank { "PO-${1001 + dao.countPurchases()}" }

            val purchaseId = dao.insertPurchase(
                Purchase(
                    invoiceNo = poNo,
                    supplierId = supplierId,
                    supplierName = supplier.name,
                    totalAmount = total,
                    paidAmount = cleanPaid,
                    dueAmount = due,
                    paymentMethod = paymentMethod,
                    note = note.trim(),
                    createdBy = actor.displayName
                )
            )

            lines.forEach { line ->
                dao.insertPurchaseItem(
                    PurchaseItem(
                        purchaseId = purchaseId,
                        medicineId = line.medicineId,
                        medicineName = line.medicineName,
                        batchNo = line.batchNo.trim(),
                        mfgDate = line.mfgDate.trim(),
                        expiryDate = line.expiryDate.trim(),
                        qty = line.qty,
                        purchasePrice = line.purchasePrice,
                        sellingPrice = line.sellingPrice,
                        wholesalePrice = line.wholesalePrice,
                        lineTotal = line.purchasePrice * line.qty
                    )
                )

                val existingBatch = dao.getBatchesForMedicine(line.medicineId)
                    .firstOrNull { it.batchNo.equals(line.batchNo.trim(), ignoreCase = true) }

                val (batchId, balanceAfter) = if (existingBatch != null) {
                    val newQty = existingBatch.availableQty + line.qty
                    dao.updateBatch(
                        existingBatch.copy(
                            availableQty = newQty,
                            purchasePrice = line.purchasePrice,
                            sellingPrice = line.sellingPrice,
                            wholesalePrice = line.wholesalePrice
                        )
                    )
                    existingBatch.id to newQty
                } else {
                    val id = dao.insertBatch(
                        MedicineBatch(
                            medicineId = line.medicineId,
                            batchNo = line.batchNo.trim(),
                            mfgDate = line.mfgDate.trim(),
                            expiryDate = line.expiryDate.trim(),
                            purchasePrice = line.purchasePrice,
                            sellingPrice = line.sellingPrice,
                            wholesalePrice = line.wholesalePrice,
                            availableQty = line.qty,
                            initialQty = line.qty,
                            supplierId = supplierId
                        )
                    )
                    id to line.qty
                }

                dao.insertStockLedger(
                    StockLedgerEntry(
                        medicineId = line.medicineId,
                        medicineName = line.medicineName,
                        batchId = batchId,
                        batchNo = line.batchNo.trim(),
                        changeType = "PURCHASE",
                        qtyChange = line.qty,
                        balanceAfter = balanceAfter,
                        refNo = poNo,
                        reason = "Purchase from ${supplier.name}",
                        createdBy = actor.displayName
                    )
                )
            }

            dao.updateSupplier(
                supplier.copy(
                    payableBalance = supplier.payableBalance + due,
                    totalSupplied = supplier.totalSupplied + total
                )
            )

            if (cleanPaid > 0.009) {
                dao.insertPayment(
                    PaymentRecord(
                        direction = "OUT",
                        partyType = "PURCHASE",
                        partyId = supplierId,
                        partyName = supplier.name,
                        refNo = poNo,
                        amount = cleanPaid,
                        method = paymentMethod,
                        createdBy = actor.displayName
                    )
                )
            }

            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "PURCHASE",
                    entityType = "PURCHASE",
                    details = "$poNo from ${supplier.name} total=${"%.2f".format(total)} due=${"%.2f".format(due)}"
                )
            )
            purchaseId
        }
    }

    suspend fun saveCustomer(actor: UserAccount, customer: Customer): Result<Long> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageParties) { "Permission denied" }
        require(customer.name.isNotBlank()) { "Customer name is required" }
        dao.insertCustomer(customer.copy(name = customer.name.trim(), phone = customer.phone.trim()))
    }

    suspend fun collectCustomerDue(
        actor: UserAccount,
        customerId: Long,
        amount: Double,
        method: String,
        note: String
    ): Result<Unit> = runCatching {
        require(amount > 0) { "Amount must be positive" }
        db.withTransaction {
            val cust = dao.getCustomerById(customerId) ?: error("Customer not found")
            val applied = amount.coerceAtMost(cust.dueBalance)
            dao.updateCustomer(cust.copy(dueBalance = (cust.dueBalance - applied).coerceAtLeast(0.0)))
            dao.insertPayment(
                PaymentRecord(
                    direction = "IN",
                    partyType = "CUSTOMER",
                    partyId = customerId,
                    partyName = cust.name,
                    refNo = "DUE-${System.currentTimeMillis() % 10000}",
                    amount = applied,
                    method = method,
                    note = note.ifBlank { "Due collection" },
                    createdBy = actor.displayName
                )
            )
            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "DUE_COLLECT",
                    entityType = "CUSTOMER",
                    details = "Collected ${"%.2f".format(applied)} ($method) from ${cust.name}"
                )
            )
        }
    }

    suspend fun saveSupplier(actor: UserAccount, supplier: Supplier): Result<Long> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageParties) { "Permission denied" }
        require(supplier.name.isNotBlank()) { "Supplier name is required" }
        dao.insertSupplier(supplier.copy(name = supplier.name.trim(), company = supplier.company.trim()))
    }

    suspend fun paySupplierDue(
        actor: UserAccount,
        supplierId: Long,
        amount: Double,
        method: String,
        note: String
    ): Result<Unit> = runCatching {
        require(amount > 0) { "Amount must be positive" }
        db.withTransaction {
            val sup = dao.getSupplierById(supplierId) ?: error("Supplier not found")
            val applied = amount.coerceAtMost(sup.payableBalance)
            dao.updateSupplier(sup.copy(payableBalance = (sup.payableBalance - applied).coerceAtLeast(0.0)))
            dao.insertPayment(
                PaymentRecord(
                    direction = "OUT",
                    partyType = "SUPPLIER",
                    partyId = supplierId,
                    partyName = sup.name,
                    refNo = "PAY-${System.currentTimeMillis() % 10000}",
                    amount = applied,
                    method = method,
                    note = note.ifBlank { "Supplier payment" },
                    createdBy = actor.displayName
                )
            )
            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "SUPPLIER_PAY",
                    entityType = "SUPPLIER",
                    details = "Paid ${"%.2f".format(applied)} ($method) to ${sup.name}"
                )
            )
        }
    }

    suspend fun addExpense(
        actor: UserAccount,
        title: String,
        category: String,
        amount: Double,
        method: String,
        notes: String
    ): Result<Unit> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canManageExpenses) { "Permission denied" }
        require(title.isNotBlank() && amount > 0) { "Title and positive amount required" }
        db.withTransaction {
            val expId = dao.insertExpense(
                Expense(
                    title = title.trim(),
                    category = category.trim().ifBlank { "General" },
                    amount = amount,
                    paymentMethod = method,
                    notes = notes.trim(),
                    createdBy = actor.displayName
                )
            )
            dao.insertPayment(
                PaymentRecord(
                    direction = "OUT",
                    partyType = "EXPENSE",
                    partyName = title.trim(),
                    refNo = "EXP-$expId",
                    amount = amount,
                    method = method,
                    note = category,
                    createdBy = actor.displayName
                )
            )
            dao.insertAuditLog(
                AuditLog(
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "ADD_EXPENSE",
                    entityType = "EXPENSE",
                    details = "$title = ${"%.2f".format(amount)} ($method)"
                )
            )
        }
    }

    suspend fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("schema", "medidesk_backup_v1")
        root.put("exportedAt", System.currentTimeMillis())

        val medsArr = JSONArray()
        dao.getAllMedicinesOnce().forEach { m ->
            medsArr.put(JSONObject().apply {
                put("id", m.id); put("brandName", m.brandName); put("genericName", m.genericName)
                put("manufacturer", m.manufacturer); put("category", m.category); put("dosageForm", m.dosageForm)
                put("strength", m.strength); put("barcode", m.barcode); put("unitLabel", m.unitLabel)
                put("minStockAlert", m.minStockAlert); put("vatPercent", m.vatPercent); put("rackNo", m.rackNo)
            })
        }
        root.put("medicines", medsArr)

        val batArr = JSONArray()
        dao.getAllBatchesOnce().forEach { b ->
            batArr.put(JSONObject().apply {
                put("id", b.id); put("medicineId", b.medicineId); put("batchNo", b.batchNo)
                put("mfgDate", b.mfgDate); put("expiryDate", b.expiryDate)
                put("purchasePrice", b.purchasePrice); put("sellingPrice", b.sellingPrice)
                put("wholesalePrice", b.wholesalePrice); put("availableQty", b.availableQty)
                put("initialQty", b.initialQty); put("supplierId", b.supplierId ?: -1L)
            })
        }
        root.put("batches", batArr)

        val custArr = JSONArray()
        dao.getAllCustomersOnce().forEach { c ->
            custArr.put(JSONObject().apply {
                put("id", c.id); put("name", c.name); put("phone", c.phone)
                put("address", c.address); put("dueBalance", c.dueBalance); put("totalPurchased", c.totalPurchased)
            })
        }
        root.put("customers", custArr)

        val supArr = JSONArray()
        dao.getAllSuppliersOnce().forEach { s ->
            supArr.put(JSONObject().apply {
                put("id", s.id); put("name", s.name); put("company", s.company)
                put("phone", s.phone); put("address", s.address); put("payableBalance", s.payableBalance); put("totalSupplied", s.totalSupplied)
            })
        }
        root.put("suppliers", supArr)

        val salesArr = JSONArray()
        dao.getAllSalesOnce().forEach { s ->
            salesArr.put(JSONObject().apply {
                put("id", s.id); put("invoiceNo", s.invoiceNo); put("clientRequestId", s.clientRequestId)
                put("customerId", s.customerId ?: -1L); put("customerName", s.customerName)
                put("subtotal", s.subtotal); put("discountAmount", s.discountAmount); put("vatAmount", s.vatAmount)
                put("netTotal", s.netTotal); put("cashPaid", s.cashPaid); put("bkashPaid", s.bkashPaid)
                put("nagadPaid", s.nagadPaid); put("dueAmount", s.dueAmount); put("totalCost", s.totalCost)
                put("grossProfit", s.grossProfit); put("status", s.status); put("createdBy", s.createdBy); put("saleDate", s.saleDate)
            })
        }
        root.put("sales", salesArr)

        val expArr = JSONArray()
        dao.getAllExpensesOnce().forEach { e ->
            expArr.put(JSONObject().apply {
                put("id", e.id); put("title", e.title); put("category", e.category)
                put("amount", e.amount); put("paymentMethod", e.paymentMethod)
                put("notes", e.notes); put("createdBy", e.createdBy); put("expenseDate", e.expenseDate)
            })
        }
        root.put("expenses", expArr)

        val payArr = JSONArray()
        dao.getAllPaymentsOnce().forEach { p ->
            payArr.put(JSONObject().apply {
                put("id", p.id); put("direction", p.direction); put("partyType", p.partyType)
                put("partyName", p.partyName); put("refNo", p.refNo); put("amount", p.amount)
                put("method", p.method); put("createdBy", p.createdBy); put("paymentDate", p.paymentDate)
            })
        }
        root.put("payments", payArr)

        return root.toString(2)
    }

    suspend fun importBackupJson(actor: UserAccount, jsonStr: String): Result<Int> = runCatching {
        check(UserRole.fromNameSafe(actor.role).canBackupRestore) { "Permission denied" }
        val root = JSONObject(jsonStr)
        require(root.optString("schema") == "medidesk_backup_v1") { "Invalid MediDesk backup format" }
        var count = 0
        db.withTransaction {
            dao.clearSaleItems(); dao.clearSales(); dao.clearPurchaseItems(); dao.clearPurchases()
            dao.clearStockLedger(); dao.clearPayments(); dao.clearExpenses()
            dao.clearBatches(); dao.clearMedicines(); dao.clearCustomers(); dao.clearSuppliers()

            root.optJSONArray("customers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.insertCustomer(Customer(id = o.getLong("id"), name = o.getString("name"), phone = o.optString("phone"), address = o.optString("address"), dueBalance = o.optDouble("dueBalance"), totalPurchased = o.optDouble("totalPurchased")))
                    count++
                }
            }
            root.optJSONArray("suppliers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.insertSupplier(Supplier(id = o.getLong("id"), name = o.getString("name"), company = o.optString("company"), phone = o.optString("phone"), address = o.optString("address"), payableBalance = o.optDouble("payableBalance"), totalSupplied = o.optDouble("totalSupplied")))
                    count++
                }
            }
            root.optJSONArray("medicines")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.insertMedicine(Medicine(id = o.getLong("id"), brandName = o.getString("brandName"), genericName = o.getString("genericName"), manufacturer = o.optString("manufacturer"), category = o.optString("category"), dosageForm = o.optString("dosageForm", "Tablet"), strength = o.optString("strength"), barcode = o.optString("barcode"), unitLabel = o.optString("unitLabel", "Strip"), minStockAlert = o.optInt("minStockAlert", 15), vatPercent = o.optDouble("vatPercent", 0.0), rackNo = o.optString("rackNo", "")))
                    count++
                }
            }
            root.optJSONArray("batches")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val supId = o.optLong("supplierId", -1L).takeIf { it > 0 }
                    dao.insertBatch(MedicineBatch(id = o.getLong("id"), medicineId = o.getLong("medicineId"), batchNo = o.getString("batchNo"), mfgDate = o.optString("mfgDate"), expiryDate = o.getString("expiryDate"), purchasePrice = o.optDouble("purchasePrice"), sellingPrice = o.optDouble("sellingPrice"), wholesalePrice = o.optDouble("wholesalePrice"), availableQty = o.optInt("availableQty"), initialQty = o.optInt("initialQty"), supplierId = supId))
                    count++
                }
            }
            root.optJSONArray("sales")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cid = o.optLong("customerId", -1L).takeIf { it > 0 }
                    dao.insertSale(Sale(id = o.getLong("id"), invoiceNo = o.getString("invoiceNo"), clientRequestId = o.optString("clientRequestId", UUID.randomUUID().toString()), customerId = cid, customerName = o.optString("customerName", "Walk-in Customer"), subtotal = o.optDouble("subtotal"), discountAmount = o.optDouble("discountAmount"), vatAmount = o.optDouble("vatAmount"), netTotal = o.optDouble("netTotal"), cashPaid = o.optDouble("cashPaid"), bkashPaid = o.optDouble("bkashPaid"), nagadPaid = o.optDouble("nagadPaid"), dueAmount = o.optDouble("dueAmount"), totalCost = o.optDouble("totalCost"), grossProfit = o.optDouble("grossProfit"), status = o.optString("status", "COMPLETED"), createdBy = o.optString("createdBy"), saleDate = o.optLong("saleDate", System.currentTimeMillis())))
                    count++
                }
            }
            root.optJSONArray("expenses")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.insertExpense(Expense(id = o.getLong("id"), title = o.getString("title"), category = o.optString("category"), amount = o.optDouble("amount"), paymentMethod = o.optString("paymentMethod", "CASH"), notes = o.optString("notes"), createdBy = o.optString("createdBy"), expenseDate = o.optLong("expenseDate", System.currentTimeMillis())))
                    count++
                }
            }
            root.optJSONArray("payments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    dao.insertPayment(PaymentRecord(id = o.getLong("id"), direction = o.getString("direction"), partyType = o.getString("partyType"), partyName = o.optString("partyName"), refNo = o.optString("refNo"), amount = o.optDouble("amount"), method = o.optString("method"), createdBy = o.optString("createdBy"), paymentDate = o.optLong("paymentDate", System.currentTimeMillis())))
                    count++
                }
            }
            dao.insertAuditLog(AuditLog(actorName = actor.displayName, actorRole = actor.role, action = "RESTORE_BACKUP", entityType = "DATABASE", details = "Restored $count records from JSON backup"))
        }
        count
    }
}
