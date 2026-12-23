using System.IO;
using MediDesk.Desktop.Models;
using MediDesk.Desktop.Services;
using Microsoft.Data.Sqlite;

namespace MediDesk.Desktop.Data;

public class PharmacyDatabase
{
    public string DbPath { get; }
    public string ConnectionString { get; }

    public PharmacyDatabase()
    {
        var folder = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "MediDesk");
        Directory.CreateDirectory(folder);
        DbPath = Path.Combine(folder, "medidesk_pharmacy.db");
        ConnectionString = $"Data Source={DbPath}";
    }

    public SqliteConnection OpenConnection()
    {
        var conn = new SqliteConnection(ConnectionString);
        conn.Open();
        using var pragma = conn.CreateCommand();
        pragma.CommandText = "PRAGMA foreign_keys = ON;";
        pragma.ExecuteNonQuery();
        return conn;
    }

    public void InitializeAndSeed()
    {
        using var conn = OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT NOT NULL UNIQUE,
                displayName TEXT NOT NULL,
                email TEXT NOT NULL DEFAULT '',
                role TEXT NOT NULL,
                passwordHash TEXT NOT NULL,
                active INTEGER NOT NULL DEFAULT 1,
                createdAt INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS settings (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                pharmacyName TEXT NOT NULL,
                pharmacyAddress TEXT NOT NULL,
                pharmacyPhone TEXT NOT NULL,
                licenseNo TEXT NOT NULL,
                receiptFooter TEXT NOT NULL,
                defaultVatPercent REAL NOT NULL DEFAULT 0,
                thermalWidthMm INTEGER NOT NULL DEFAULT 80,
                openingCashBalance REAL NOT NULL DEFAULT 5000,
                language TEXT NOT NULL DEFAULT 'EN',
                themeMode TEXT NOT NULL DEFAULT 'LIGHT'
            );
            CREATE TABLE IF NOT EXISTS medicines (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                brandName TEXT NOT NULL,
                genericName TEXT NOT NULL,
                manufacturer TEXT NOT NULL,
                category TEXT NOT NULL,
                dosageForm TEXT NOT NULL DEFAULT 'Tablet',
                strength TEXT NOT NULL DEFAULT '',
                barcode TEXT NOT NULL DEFAULT '',
                unitLabel TEXT NOT NULL DEFAULT 'Strip (10)',
                minStockAlert INTEGER NOT NULL DEFAULT 15,
                vatPercent REAL NOT NULL DEFAULT 0,
                rackNo TEXT NOT NULL DEFAULT '',
                createdAt INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_med_barcode ON medicines(barcode);
            CREATE TABLE IF NOT EXISTS batches (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                medicineId INTEGER NOT NULL,
                batchNo TEXT NOT NULL,
                mfgDate TEXT NOT NULL,
                expiryDate TEXT NOT NULL,
                purchasePrice REAL NOT NULL,
                sellingPrice REAL NOT NULL,
                wholesalePrice REAL NOT NULL,
                availableQty INTEGER NOT NULL,
                loosePieces INTEGER NOT NULL DEFAULT 0,
                initialQty INTEGER NOT NULL,
                supplierId INTEGER,
                createdAt INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_batch_med ON batches(medicineId);
            CREATE TABLE IF NOT EXISTS customers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phone TEXT NOT NULL DEFAULT '',
                address TEXT NOT NULL DEFAULT '',
                dueBalance REAL NOT NULL DEFAULT 0,
                totalPurchased REAL NOT NULL DEFAULT 0,
                notes TEXT NOT NULL DEFAULT '',
                createdAt INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS suppliers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                company TEXT NOT NULL DEFAULT '',
                phone TEXT NOT NULL DEFAULT '',
                address TEXT NOT NULL DEFAULT '',
                payableBalance REAL NOT NULL DEFAULT 0,
                totalSupplied REAL NOT NULL DEFAULT 0,
                createdAt INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS sales (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                invoiceNo TEXT NOT NULL UNIQUE,
                clientRequestId TEXT NOT NULL UNIQUE,
                customerId INTEGER,
                customerName TEXT NOT NULL,
                subtotal REAL NOT NULL,
                discountAmount REAL NOT NULL,
                vatAmount REAL NOT NULL,
                netTotal REAL NOT NULL,
                cashPaid REAL NOT NULL,
                bkashPaid REAL NOT NULL,
                nagadPaid REAL NOT NULL,
                dueAmount REAL NOT NULL,
                changeAmount REAL NOT NULL DEFAULT 0,
                totalCost REAL NOT NULL,
                grossProfit REAL NOT NULL,
                status TEXT NOT NULL DEFAULT 'COMPLETED',
                createdBy TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                saleDate INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS sale_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                saleId INTEGER NOT NULL,
                medicineId INTEGER NOT NULL,
                batchId INTEGER NOT NULL,
                medicineName TEXT NOT NULL,
                batchNo TEXT NOT NULL,
                expiryDate TEXT NOT NULL,
                qty INTEGER NOT NULL,
                returnedQty INTEGER NOT NULL DEFAULT 0,
                unitPrice REAL NOT NULL,
                unitCost REAL NOT NULL,
                lineTotal REAL NOT NULL,
                lineProfit REAL NOT NULL,
                isPieceMode INTEGER NOT NULL DEFAULT 0,
                pcsPerPack INTEGER NOT NULL DEFAULT 1,
                doseNote TEXT NOT NULL DEFAULT ''
            );
            CREATE TABLE IF NOT EXISTS purchases (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                invoiceNo TEXT NOT NULL UNIQUE,
                supplierId INTEGER NOT NULL,
                supplierName TEXT NOT NULL,
                totalAmount REAL NOT NULL,
                paidAmount REAL NOT NULL,
                dueAmount REAL NOT NULL,
                paymentMethod TEXT NOT NULL DEFAULT 'CASH',
                note TEXT NOT NULL DEFAULT '',
                createdBy TEXT NOT NULL,
                purchaseDate INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS purchase_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                purchaseId INTEGER NOT NULL,
                medicineId INTEGER NOT NULL,
                medicineName TEXT NOT NULL,
                batchNo TEXT NOT NULL,
                mfgDate TEXT NOT NULL,
                expiryDate TEXT NOT NULL,
                qty INTEGER NOT NULL,
                purchasePrice REAL NOT NULL,
                sellingPrice REAL NOT NULL,
                wholesalePrice REAL NOT NULL,
                lineTotal REAL NOT NULL
            );
            CREATE TABLE IF NOT EXISTS expenses (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                category TEXT NOT NULL,
                amount REAL NOT NULL,
                paymentMethod TEXT NOT NULL DEFAULT 'CASH',
                notes TEXT NOT NULL DEFAULT '',
                createdBy TEXT NOT NULL,
                expenseDate INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS payments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                direction TEXT NOT NULL,
                partyType TEXT NOT NULL,
                partyId INTEGER,
                partyName TEXT NOT NULL,
                refNo TEXT NOT NULL DEFAULT '',
                amount REAL NOT NULL,
                method TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                createdBy TEXT NOT NULL,
                paymentDate INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS stock_ledger (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                medicineId INTEGER NOT NULL,
                medicineName TEXT NOT NULL,
                batchId INTEGER NOT NULL,
                batchNo TEXT NOT NULL,
                changeType TEXT NOT NULL,
                qtyChange INTEGER NOT NULL,
                balanceAfter INTEGER NOT NULL,
                refNo TEXT NOT NULL DEFAULT '',
                reason TEXT NOT NULL DEFAULT '',
                createdBy TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS audit_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                actorName TEXT NOT NULL,
                actorRole TEXT NOT NULL,
                action TEXT NOT NULL,
                entityType TEXT NOT NULL,
                details TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            );";
        cmd.ExecuteNonQuery();

        // Safe idempotent schema upgrades for existing local databases
        void EnsureColumn(string table, string column, string definition)
        {
            var exists = false;
            using (var pragma = conn.CreateCommand())
            {
                pragma.CommandText = $"PRAGMA table_info({table})";
                using var pr = pragma.ExecuteReader();
                while (pr.Read())
                {
                    if (string.Equals(pr.GetString(1), column, StringComparison.OrdinalIgnoreCase))
                    {
                        exists = true;
                        break;
                    }
                }
            }
            if (!exists)
            {
                using var alter = conn.CreateCommand();
                alter.CommandText = $"ALTER TABLE {table} ADD COLUMN {column} {definition}";
                alter.ExecuteNonQuery();
            }
        }

        EnsureColumn("medicines", "rackNo", "TEXT NOT NULL DEFAULT ''");
        EnsureColumn("medicines", "boxPacking", "TEXT NOT NULL DEFAULT ''");
        EnsureColumn("medicines", "unitsPerBox", "INTEGER NOT NULL DEFAULT 10");
        EnsureColumn("medicines", "stripPacking", "TEXT NOT NULL DEFAULT ''");
        EnsureColumn("medicines", "fixedSaleRate", "REAL NOT NULL DEFAULT 0");
        EnsureColumn("medicines", "status", "TEXT NOT NULL DEFAULT 'ACTIVE'");
        EnsureColumn("batches", "mrp", "REAL NOT NULL DEFAULT 0");
        EnsureColumn("sale_items", "saleUnit", "TEXT NOT NULL DEFAULT ''");
        EnsureColumn("sale_items", "rateMode", "TEXT NOT NULL DEFAULT 'BATCH'");
        EnsureColumn("purchases", "discountAmount", "REAL NOT NULL DEFAULT 0");
        EnsureColumn("purchases", "status", "TEXT NOT NULL DEFAULT 'COMPLETED'");
        EnsureColumn("purchase_items", "unitsPerBox", "INTEGER NOT NULL DEFAULT 1");
        EnsureColumn("purchase_items", "mrp", "REAL NOT NULL DEFAULT 0");
        EnsureColumn("purchase_items", "returnedQty", "INTEGER NOT NULL DEFAULT 0");

        // Ensure default settings row (clean opening cash = 0)
        using (var sc = conn.CreateCommand())
        {
            sc.CommandText = "SELECT COUNT(*) FROM settings WHERE id = 1";
            if (Convert.ToInt64(sc.ExecuteScalar()) == 0)
            {
                sc.CommandText = @"INSERT INTO settings (id, pharmacyName, pharmacyAddress, pharmacyPhone, licenseNo, receiptFooter, defaultVatPercent, thermalWidthMm, openingCashBalance, language, themeMode)
                                   VALUES (1, 'MediDesk Pharmacy', '', '', '', 'Thank you for visiting.', 0, 80, 0, 'EN', 'LIGHT')";
                sc.ExecuteNonQuery();
            }
        }

        // One-time cleanup for existing local databases that still hold demo data (user_version < 2)
        long userVersion = 0;
        using (var vc = conn.CreateCommand())
        {
            vc.CommandText = "PRAGMA user_version;";
            userVersion = Convert.ToInt64(vc.ExecuteScalar());
        }

        using var tx = conn.BeginTransaction();
        var now = PharmacyHelpers.NowMs();
        var adminHash = SecurityHash.HashPassword("admin");

        void Exec(string sql, params (string name, object? val)[] args)
        {
            using var c = conn.CreateCommand();
            c.Transaction = tx;
            c.CommandText = sql;
            foreach (var (name, val) in args)
                c.Parameters.AddWithValue(name, val ?? DBNull.Value);
            c.ExecuteNonQuery();
        }

        if (userVersion < 2)
        {
            Exec("DELETE FROM sale_items");
            Exec("DELETE FROM sales");
            Exec("DELETE FROM purchase_items");
            Exec("DELETE FROM purchases");
            Exec("DELETE FROM stock_ledger");
            Exec("DELETE FROM payments");
            Exec("DELETE FROM expenses");
            Exec("DELETE FROM batches");
            Exec("DELETE FROM medicines");
            Exec("DELETE FROM customers");
            Exec("DELETE FROM suppliers");
            Exec("DELETE FROM audit_logs");
            Exec("DELETE FROM users");
            Exec("UPDATE settings SET openingCashBalance = 0 WHERE id = 1");
            Exec("INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES ($u,$d,$e,$r,$p,1,$t)",
                ("$u", "admin"), ("$d", "Super Admin"), ("$e", ""), ("$r", "SUPER_ADMIN"), ("$p", adminHash), ("$t", now));
            Exec("PRAGMA user_version = 2;");
            tx.Commit();
            return;
        }

        // Seed only Super Admin when users table is empty
        using (var uc = conn.CreateCommand())
        {
            uc.Transaction = tx;
            uc.CommandText = "SELECT COUNT(*) FROM users";
            if (Convert.ToInt64(uc.ExecuteScalar()) == 0)
            {
                Exec("INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES ($u,$d,$e,$r,$p,1,$t)",
                    ("$u", "admin"), ("$d", "Super Admin"), ("$e", ""), ("$r", "SUPER_ADMIN"), ("$p", adminHash), ("$t", now));
            }
        }

        tx.Commit();
    }
}
