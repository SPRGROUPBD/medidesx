package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.util.SecurityHash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Database(
    entities = [
        UserAccount::class,
        Medicine::class,
        MedicineBatch::class,
        Customer::class,
        Supplier::class,
        Sale::class,
        SaleItem::class,
        Purchase::class,
        PurchaseItem::class,
        Expense::class,
        PaymentRecord::class,
        StockLedgerEntry::class,
        AuditLog::class
    ],
    version = 2,
    exportSchema = false
)
abstract class PharmacyDatabase : RoomDatabase() {
    abstract fun pharmacyDao(): PharmacyDao

    companion object {
        @Volatile
        private var INSTANCE: PharmacyDatabase? = null

        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE batches ADD COLUMN loosePieces INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN isPieceMode INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN pcsPerPack INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN doseNote TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): PharmacyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PharmacyDatabase::class.java,
                    "medidesk_pharmacy.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        private fun isoOffsetMonths(months: Int): String {
            val cal = Calendar.getInstance()
            cal.add(Calendar.MONTH, months)
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        }

        private fun isoOffsetDays(days: Int): String {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, days)
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        }

        suspend fun seedIfEmpty(db: PharmacyDatabase) = withContext(Dispatchers.IO) {
            val dao = db.pharmacyDao()
            if (dao.countUsers() > 0) return@withContext

            val pinHash = SecurityHash.hashPassword("1234")
            dao.insertUser(
                UserAccount(
                    username = "admin",
                    displayName = "Dr. Sajjad Ahmed",
                    email = "admin@medidesk.local",
                    role = "SUPER_ADMIN",
                    passwordHash = pinHash
                )
            )
            dao.insertUser(
                UserAccount(
                    username = "manager",
                    displayName = "Rafiq Islam",
                    email = "manager@medidesk.local",
                    role = "MANAGER",
                    passwordHash = pinHash
                )
            )
            dao.insertUser(
                UserAccount(
                    username = "pharma",
                    displayName = "Nusrat Jahan",
                    email = "pharmacist@medidesk.local",
                    role = "PHARMACIST",
                    passwordHash = pinHash
                )
            )
            dao.insertUser(
                UserAccount(
                    username = "sales",
                    displayName = "Kamrul Hasan",
                    email = "sales@medidesk.local",
                    role = "SALES_STAFF",
                    passwordHash = pinHash
                )
            )

            // Seed Suppliers
            val sup1 = dao.insertSupplier(
                Supplier(name = "Beximco Depot", company = "Beximco Pharma", phone = "01711-223344", address = "Tejgaon, Dhaka", payableBalance = 4500.0, totalSupplied = 28500.0)
            )
            val sup2 = dao.insertSupplier(
                Supplier(name = "Square Distribution", company = "Square Pharma", phone = "01819-556677", address = "Mohakhali, Dhaka", payableBalance = 2200.0, totalSupplied = 34200.0)
            )
            val sup3 = dao.insertSupplier(
                Supplier(name = "Incepta Regional", company = "Incepta Pharma", phone = "01911-889900", address = "Savar, Dhaka", payableBalance = 0.0, totalSupplied = 16000.0)
            )

            // Seed Customers
            val cust1 = dao.insertCustomer(
                Customer(name = "Tanvir Hossain", phone = "01712-900112", address = "Dhanmondi 15", dueBalance = 650.0, totalPurchased = 3240.0, notes = "Regular blood pressure meds")
            )
            val cust2 = dao.insertCustomer(
                Customer(name = "Farhana Akter", phone = "01815-445522", address = "Mirpur 10", dueBalance = 320.0, totalPurchased = 1890.0)
            )
            dao.insertCustomer(
                Customer(name = "Mahmudul Karim", phone = "01670-331199", address = "Uttara Sector 7", dueBalance = 0.0, totalPurchased = 4150.0)
            )

            // Seed realistic pharmacy medicines + batches
            data class SeedMed(
                val brand: String, val generic: String, val mfg: String, val cat: String,
                val form: String, val strength: String, val barcode: String, val unit: String,
                val minStock: Int, val batchNo: String, val mfgDate: String, val expDate: String,
                val buy: Double, val sell: Double, val whole: Double, val qty: Int, val supId: Long
            )

            val seeds = listOf(
                SeedMed("Napa Extra", "Paracetamol + Caffeine", "Beximco Pharma", "Pain & Fever", "Tablet", "500mg+65mg", "894110010001", "Strip (12)", 20, "NX-2601", isoOffsetMonths(-4), isoOffsetMonths(18), 21.0, 30.0, 26.0, 85, sup1),
                SeedMed("Seclo 20", "Omeprazole", "Square Pharma", "Gastric", "Capsule", "20mg", "894110010002", "Strip (10)", 25, "SC-2604", isoOffsetMonths(-3), isoOffsetMonths(20), 46.0, 60.0, 52.0, 64, sup2),
                SeedMed("Sergel 20", "Esomeprazole", "Healthcare Pharma", "Gastric", "Capsule", "20mg", "894110010003", "Strip (10)", 20, "SG-2611", isoOffsetMonths(-2), isoOffsetMonths(16), 54.0, 70.0, 62.0, 52, sup2),
                SeedMed("Monas 10", "Montelukast", "Acme Labs", "Respiratory", "Tablet", "10mg", "894110010004", "Strip (10)", 15, "MN-2508", isoOffsetMonths(-10), isoOffsetDays(35), 115.0, 160.0, 138.0, 11, sup3),
                SeedMed("Alatrol 10", "Cetirizine", "Square Pharma", "Allergy", "Tablet", "10mg", "894110010005", "Strip (10)", 18, "AL-2602", isoOffsetMonths(-5), isoOffsetMonths(14), 22.0, 30.0, 25.0, 48, sup2),
                SeedMed("Maxpro 20", "Esomeprazole", "Renata Ltd", "Gastric", "Tablet", "20mg", "894110010006", "Strip (10)", 20, "MX-2609", isoOffsetMonths(-3), isoOffsetMonths(22), 53.0, 70.0, 60.0, 40, sup1),
                SeedMed("Fexo 120", "Fexofenadine", "Square Pharma", "Allergy", "Tablet", "120mg", "894110010007", "Strip (10)", 15, "FX-2603", isoOffsetMonths(-6), isoOffsetDays(42), 62.0, 90.0, 76.0, 9, sup2),
                SeedMed("Cef-3 DS", "Cefixime", "Square Pharma", "Antibiotic", "Suspension", "200mg/5ml", "894110010008", "Bottle", 10, "CF-2512", isoOffsetMonths(-8), isoOffsetMonths(10), 178.0, 240.0, 210.0, 18, sup2),
                SeedMed("Azithrocin 500", "Azithromycin", "Square Pharma", "Antibiotic", "Tablet", "500mg", "894110010009", "Strip (6)", 12, "AZ-2605", isoOffsetMonths(-2), isoOffsetMonths(15), 145.0, 210.0, 178.0, 28, sup2),
                SeedMed("Omidon 10", "Domperidone", "Incepta Pharma", "Gastric", "Tablet", "10mg", "894110010010", "Strip (10)", 20, "OM-2401", isoOffsetMonths(-22), isoOffsetDays(-14), 24.0, 35.0, 29.0, 6, sup3),
                SeedMed("Bizoran 5/20", "Amlodipine + Olmesartan", "Beximco Pharma", "Cardiology", "Tablet", "5/20mg", "894110010011", "Strip (10)", 12, "BZ-2607", isoOffsetMonths(-3), isoOffsetMonths(19), 92.0, 125.0, 108.0, 34, sup1),
                SeedMed("Pantonix 20", "Pantoprazole", "Incepta Pharma", "Gastric", "Tablet", "20mg", "894110010012", "Strip (10)", 15, "PT-2608", isoOffsetMonths(-1), isoOffsetMonths(24), 48.0, 70.0, 58.0, 56, sup3)
            )

            seeds.forEach { s ->
                val medId = dao.insertMedicine(
                    Medicine(
                        brandName = s.brand,
                        genericName = s.generic,
                        manufacturer = s.mfg,
                        category = s.cat,
                        dosageForm = s.form,
                        strength = s.strength,
                        barcode = s.barcode,
                        unitLabel = s.unit,
                        minStockAlert = s.minStock
                    )
                )
                val bId = dao.insertBatch(
                    MedicineBatch(
                        medicineId = medId,
                        batchNo = s.batchNo,
                        mfgDate = s.mfgDate,
                        expiryDate = s.expDate,
                        purchasePrice = s.buy,
                        sellingPrice = s.sell,
                        wholesalePrice = s.whole,
                        availableQty = s.qty,
                        initialQty = s.qty,
                        supplierId = s.supId
                    )
                )
                dao.insertStockLedger(
                    StockLedgerEntry(
                        medicineId = medId,
                        medicineName = s.brand,
                        batchId = bId,
                        batchNo = s.batchNo,
                        changeType = "OPENING",
                        qtyChange = s.qty,
                        balanceAfter = s.qty,
                        refNo = "OPEN-001",
                        reason = "Opening pharmacy inventory",
                        createdBy = "Dr. Sajjad Ahmed"
                    )
                )
            }

            // Add a fresh non-expired second batch for Omidon 10 so POS works for it too
            val omidon = dao.getMedicineByBarcode("894110010010")
            if (omidon != null) {
                val bNew = dao.insertBatch(
                    MedicineBatch(
                        medicineId = omidon.id,
                        batchNo = "OM-2615",
                        mfgDate = isoOffsetMonths(-1),
                        expiryDate = isoOffsetMonths(22),
                        purchasePrice = 25.0,
                        sellingPrice = 35.0,
                        wholesalePrice = 30.0,
                        availableQty = 45,
                        initialQty = 45,
                        supplierId = sup3
                    )
                )
                dao.insertStockLedger(
                    StockLedgerEntry(
                        medicineId = omidon.id,
                        medicineName = omidon.brandName,
                        batchId = bNew,
                        batchNo = "OM-2615",
                        changeType = "PURCHASE",
                        qtyChange = 45,
                        balanceAfter = 45,
                        refNo = "PO-1001",
                        reason = "Fresh replacement stock",
                        createdBy = "Rafiq Islam"
                    )
                )
            }

            // Seed a couple of recent sales for live dashboard charts
            val now = System.currentTimeMillis()
            val dayMs = 86_400_000L
            val napa = dao.getMedicineByBarcode("894110010001")
            val seclo = dao.getMedicineByBarcode("894110010002")
            val monas = dao.getMedicineByBarcode("894110010004")

            if (napa != null && seclo != null && monas != null) {
                val saleSamples = listOf(
                    Triple(now - 3 * dayMs, 420.0, 118.0),
                    Triple(now - 2 * dayMs, 680.0, 185.0),
                    Triple(now - 1 * dayMs, 510.0, 142.0),
                    Triple(now - 3_600_000L, 480.0, 134.0)
                )
                saleSamples.forEachIndexed { idx, (time, net, profit) ->
                    val inv = "INV-${1001 + idx}"
                    val isToday = idx == saleSamples.lastIndex
                    val cash = if (idx == 1) 400.0 else if (isToday) 200.0 else net
                    val bkash = if (isToday) 180.0 else 0.0
                    val nagad = if (idx == 1) 280.0 else 0.0
                    val due = if (isToday) 100.0 else 0.0
                    val saleId = dao.insertSale(
                        Sale(
                            invoiceNo = inv,
                            clientRequestId = "seed_req_$idx",
                            customerId = if (isToday) cust1 else if (idx == 2) cust2 else null,
                            customerName = if (isToday) "Tanvir Hossain" else if (idx == 2) "Farhana Akter" else "Walk-in Customer",
                            subtotal = net,
                            discountAmount = 0.0,
                            vatAmount = 0.0,
                            netTotal = net,
                            cashPaid = cash,
                            bkashPaid = bkash,
                            nagadPaid = nagad,
                            dueAmount = due,
                            totalCost = net - profit,
                            grossProfit = profit,
                            createdBy = "Kamrul Hasan",
                            saleDate = time
                        )
                    )
                    if (cash > 0) dao.insertPayment(PaymentRecord(direction = "IN", partyType = "SALE", partyName = "Invoice $inv", refNo = inv, amount = cash, method = "CASH", createdBy = "Kamrul Hasan", paymentDate = time))
                    if (bkash > 0) dao.insertPayment(PaymentRecord(direction = "IN", partyType = "SALE", partyName = "Invoice $inv", refNo = inv, amount = bkash, method = "BKASH", createdBy = "Kamrul Hasan", paymentDate = time))
                    if (nagad > 0) dao.insertPayment(PaymentRecord(direction = "IN", partyType = "SALE", partyName = "Invoice $inv", refNo = inv, amount = nagad, method = "NAGAD", createdBy = "Kamrul Hasan", paymentDate = time))

                    val bNapa = dao.getBatchesForMedicine(napa.id).firstOrNull()
                    if (bNapa != null) {
                        dao.insertSaleItem(
                            SaleItem(
                                saleId = saleId,
                                medicineId = napa.id,
                                batchId = bNapa.id,
                                medicineName = napa.brandName,
                                batchNo = bNapa.batchNo,
                                expiryDate = bNapa.expiryDate,
                                qty = 2,
                                unitPrice = bNapa.sellingPrice,
                                unitCost = bNapa.purchasePrice,
                                lineTotal = net,
                                lineProfit = profit
                            )
                        )
                    }
                }
            }

            // Seed 1 purchase and 2 expenses
            val poId = dao.insertPurchase(
                Purchase(
                    invoiceNo = "PO-1001",
                    supplierId = sup3,
                    supplierName = "Incepta Regional",
                    totalAmount = 1125.0,
                    paidAmount = 1125.0,
                    dueAmount = 0.0,
                    paymentMethod = "CASH",
                    note = "Fresh Omidon replacement stock",
                    createdBy = "Rafiq Islam",
                    purchaseDate = now - 2_000_000L
                )
            )
            if (omidon != null) {
                dao.insertPurchaseItem(
                    PurchaseItem(
                        purchaseId = poId,
                        medicineId = omidon.id,
                        medicineName = omidon.brandName,
                        batchNo = "OM-2615",
                        mfgDate = isoOffsetMonths(-1),
                        expiryDate = isoOffsetMonths(22),
                        qty = 45,
                        purchasePrice = 25.0,
                        sellingPrice = 35.0,
                        wholesalePrice = 30.0,
                        lineTotal = 1125.0
                    )
                )
            }

            dao.insertExpense(
                Expense(title = "Electricity Bill", category = "Utility", amount = 180.0, paymentMethod = "CASH", notes = "Daily allocation", createdBy = "Rafiq Islam", expenseDate = now - 1_500_000L)
            )
            dao.insertExpense(
                Expense(title = "Thermal Paper Rolls (5)", category = "Supplies", amount = 150.0, paymentMethod = "BKASH", notes = "80mm POS rolls", createdBy = "Dr. Sajjad Ahmed", expenseDate = now - 1 * dayMs)
            )
            dao.insertPayment(
                PaymentRecord(direction = "OUT", partyType = "EXPENSE", partyName = "Electricity Bill", refNo = "EXP-1", amount = 180.0, method = "CASH", createdBy = "Rafiq Islam", paymentDate = now - 1_500_000L)
            )
            dao.insertAuditLog(
                AuditLog(
                    actorName = "Dr. Sajjad Ahmed",
                    actorRole = "SUPER_ADMIN",
                    action = "SYSTEM_INIT",
                    entityType = "DATABASE",
                    details = "MediDesk single-pharmacy local database initialized with starter inventory"
                )
            )
        }
    }
}
