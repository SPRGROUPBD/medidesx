package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.util.SecurityHash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        PurchaseReturn::class,
        PurchaseReturnItem::class,
        PurchaseAuditLog::class,
        Expense::class,
        PaymentRecord::class,
        StockLedgerEntry::class,
        AuditLog::class
    ],
    version = 6,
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

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medicines ADD COLUMN rackNo TEXT NOT NULL DEFAULT ''")
            }
        }

        // One-time cleanup removing all demo data and resetting Super Admin credentials to admin / admin
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM sale_items")
                db.execSQL("DELETE FROM sales")
                db.execSQL("DELETE FROM purchase_items")
                db.execSQL("DELETE FROM purchases")
                db.execSQL("DELETE FROM stock_ledger")
                db.execSQL("DELETE FROM payments")
                db.execSQL("DELETE FROM expenses")
                db.execSQL("DELETE FROM batches")
                db.execSQL("DELETE FROM medicines")
                db.execSQL("DELETE FROM customers")
                db.execSQL("DELETE FROM suppliers")
                db.execSQL("DELETE FROM audit_logs")
                db.execSQL("DELETE FROM users")
                val adminHash = SecurityHash.hashPassword("admin")
                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>("admin", "Super Admin", "", "SUPER_ADMIN", adminHash, 1, now)
                )
            }
        }

        private val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medicines ADD COLUMN boxPacking TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medicines ADD COLUMN unitsPerBox INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE medicines ADD COLUMN stripPacking TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE medicines ADD COLUMN fixedSaleRate REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE medicines ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'")
                db.execSQL("ALTER TABLE batches ADD COLUMN mrp REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN saleUnit TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN rateMode TEXT NOT NULL DEFAULT 'BATCH'")
                db.execSQL("ALTER TABLE purchases ADD COLUMN discountAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE purchases ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETED'")
                db.execSQL("ALTER TABLE purchase_items ADD COLUMN unitsPerBox INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE purchase_items ADD COLUMN mrp REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE purchase_items ADD COLUMN returnedQty INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE purchases ADD COLUMN clientRequestId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE purchases SET clientRequestId = invoiceNo WHERE clientRequestId = ''")
                db.execSQL("ALTER TABLE purchases ADD COLUMN totalQuantity INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE purchases ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE purchases ADD COLUMN updatedBy TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_purchases_clientRequestId ON purchases(clientRequestId)")
                db.execSQL("ALTER TABLE purchase_items ADD COLUMN batchId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE purchase_items ADD COLUMN purchaseRatePerUnit REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE purchase_items ADD COLUMN salePricePerUnit REAL NOT NULL DEFAULT 0.0")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS purchase_returns (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        originalPurchaseId INTEGER NOT NULL,
                        originalInvoiceNo TEXT NOT NULL,
                        returnInvoiceNo TEXT NOT NULL,
                        returnDate INTEGER NOT NULL,
                        returnAmount REAL NOT NULL,
                        totalQty INTEGER NOT NULL,
                        reason TEXT NOT NULL,
                        status TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        createdBy TEXT NOT NULL
                    )"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_returns_originalPurchaseId ON purchase_returns(originalPurchaseId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_purchase_returns_returnInvoiceNo ON purchase_returns(returnInvoiceNo)")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS purchase_return_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        returnId INTEGER NOT NULL,
                        purchaseItemId INTEGER NOT NULL,
                        medicineId INTEGER NOT NULL,
                        medicineName TEXT NOT NULL,
                        batchId INTEGER NOT NULL,
                        batchNo TEXT NOT NULL,
                        quantity INTEGER NOT NULL,
                        returnRate REAL NOT NULL,
                        lineTotal REAL NOT NULL
                    )"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_items_returnId ON purchase_return_items(returnId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_items_medicineId ON purchase_return_items(medicineId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_items_batchId ON purchase_return_items(batchId)")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS purchase_audit_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        purchaseId INTEGER NOT NULL,
                        invoiceNo TEXT NOT NULL,
                        action TEXT NOT NULL,
                        oldData TEXT NOT NULL,
                        newData TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        createdBy TEXT NOT NULL
                    )"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_audit_logs_purchaseId ON purchase_audit_logs(purchaseId)")
            }
        }

        fun getInstance(context: Context): PharmacyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PharmacyDatabase::class.java,
                    "medidesk_pharmacy.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        suspend fun seedIfEmpty(db: PharmacyDatabase) = withContext(Dispatchers.IO) {
            val dao = db.pharmacyDao()
            if (dao.countUsers() > 0) return@withContext

            // Clean production start: only Super Admin account (ID: admin, password: admin)
            dao.insertUser(
                UserAccount(
                    username = "admin",
                    displayName = "Super Admin",
                    email = "",
                    role = "SUPER_ADMIN",
                    passwordHash = SecurityHash.hashPassword("admin")
                )
            )
        }
    }
}
