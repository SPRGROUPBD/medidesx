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
        Expense::class,
        PaymentRecord::class,
        StockLedgerEntry::class,
        AuditLog::class
    ],
    version = 4,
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

        fun getInstance(context: Context): PharmacyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PharmacyDatabase::class.java,
                    "medidesk_pharmacy.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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
