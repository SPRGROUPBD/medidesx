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

        // Ensure default settings row
        using (var sc = conn.CreateCommand())
        {
            sc.CommandText = "SELECT COUNT(*) FROM settings WHERE id = 1";
            if (Convert.ToInt64(sc.ExecuteScalar()) == 0)
            {
                sc.CommandText = @"INSERT INTO settings (id, pharmacyName, pharmacyAddress, pharmacyPhone, licenseNo, receiptFooter, defaultVatPercent, thermalWidthMm, openingCashBalance, language, themeMode)
                                   VALUES (1, 'MediDesk Pharmacy', 'House 12, Road 4, Dhanmondi, Dhaka', '01711-000000', 'DC-2026-00481', 'Get well soon! Thank you for visiting.', 0, 80, 5000, 'EN', 'LIGHT')";
                sc.ExecuteNonQuery();
            }
        }

        // Seed only when empty
        using (var uc = conn.CreateCommand())
        {
            uc.CommandText = "SELECT COUNT(*) FROM users";
            if (Convert.ToInt64(uc.ExecuteScalar()) > 0) return;
        }

        using var tx = conn.BeginTransaction();
        var now = PharmacyHelpers.NowMs();
        var dayMs = 86_400_000L;
        var pinHash = SecurityHash.HashPassword("1234");

        void Exec(string sql, params (string name, object? val)[] args)
        {
            using var c = conn.CreateCommand();
            c.Transaction = tx;
            c.CommandText = sql;
            foreach (var (name, val) in args)
                c.Parameters.AddWithValue(name, val ?? DBNull.Value);
            c.ExecuteNonQuery();
        }

        long InsertId(string sql, params (string name, object? val)[] args)
        {
            using var c = conn.CreateCommand();
            c.Transaction = tx;
            c.CommandText = sql + "; SELECT last_insert_rowid();";
            foreach (var (name, val) in args)
                c.Parameters.AddWithValue(name, val ?? DBNull.Value);
            return Convert.ToInt64(c.ExecuteScalar());
        }

        Exec("INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES ($u,$d,$e,$r,$p,1,$t)",
            ("$u", "admin"), ("$d", "Dr. Sajjad Ahmed"), ("$e", "admin@medidesk.local"), ("$r", "SUPER_ADMIN"), ("$p", pinHash), ("$t", now));
        Exec("INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES ($u,$d,$e,$r,$p,1,$t)",
            ("$u", "manager"), ("$d", "Rafiq Islam"), ("$e", "manager@medidesk.local"), ("$r", "MANAGER"), ("$p", pinHash), ("$t", now));
        Exec("INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES ($u,$d,$e,$r,$p,1,$t)",
            ("$u", "pharma"), ("$d", "Nusrat Jahan"), ("$e", "pharmacist@medidesk.local"), ("$r", "PHARMACIST"), ("$p", pinHash), ("$t", now));
        Exec("INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES ($u,$d,$e,$r,$p,1,$t)",
            ("$u", "sales"), ("$d", "Kamrul Hasan"), ("$e", "sales@medidesk.local"), ("$r", "SALES_STAFF"), ("$p", pinHash), ("$t", now));

        var sup1 = InsertId("INSERT INTO suppliers (name, company, phone, address, payableBalance, totalSupplied, createdAt) VALUES ($n,$c,$p,$a,4500,28500,$t)",
            ("$n", "Beximco Depot"), ("$c", "Beximco Pharma"), ("$p", "01711-223344"), ("$a", "Tejgaon, Dhaka"), ("$t", now));
        var sup2 = InsertId("INSERT INTO suppliers (name, company, phone, address, payableBalance, totalSupplied, createdAt) VALUES ($n,$c,$p,$a,2200,34200,$t)",
            ("$n", "Square Distribution"), ("$c", "Square Pharma"), ("$p", "01819-556677"), ("$a", "Mohakhali, Dhaka"), ("$t", now));
        var sup3 = InsertId("INSERT INTO suppliers (name, company, phone, address, payableBalance, totalSupplied, createdAt) VALUES ($n,$c,$p,$a,0,16000,$t)",
            ("$n", "Incepta Regional"), ("$c", "Incepta Pharma"), ("$p", "01911-889900"), ("$a", "Savar, Dhaka"), ("$t", now));

        var cust1 = InsertId("INSERT INTO customers (name, phone, address, dueBalance, totalPurchased, notes, createdAt) VALUES ($n,$p,$a,650,3240,$nt,$t)",
            ("$n", "Tanvir Hossain"), ("$p", "01712-900112"), ("$a", "Dhanmondi 15"), ("$nt", "Regular blood pressure meds"), ("$t", now));
        var cust2 = InsertId("INSERT INTO customers (name, phone, address, dueBalance, totalPurchased, notes, createdAt) VALUES ($n,$p,$a,320,1890,'',$t)",
            ("$n", "Farhana Akter"), ("$p", "01815-445522"), ("$a", "Mirpur 10"), ("$t", now));
        Exec("INSERT INTO customers (name, phone, address, dueBalance, totalPurchased, notes, createdAt) VALUES ($n,$p,$a,0,4150,'',$t)",
            ("$n", "Mahmudul Karim"), ("$p", "01670-331199"), ("$a", "Uttara Sector 7"), ("$t", now));

        static string Months(int m) => DateTime.Today.AddMonths(m).ToString("yyyy-MM-dd");
        static string Days(int d) => DateTime.Today.AddDays(d).ToString("yyyy-MM-dd");

        var seeds = new[]
        {
            ("Napa Extra", "Paracetamol + Caffeine", "Beximco Pharma", "Pain & Fever", "Tablet", "500mg+65mg", "894110010001", "Strip (12)", 20, "NX-2601", Months(-4), Months(18), 21.0, 30.0, 26.0, 85, sup1),
            ("Seclo 20", "Omeprazole", "Square Pharma", "Gastric", "Capsule", "20mg", "894110010002", "Strip (10)", 25, "SC-2604", Months(-3), Months(20), 46.0, 60.0, 52.0, 64, sup2),
            ("Sergel 20", "Esomeprazole", "Healthcare Pharma", "Gastric", "Capsule", "20mg", "894110010003", "Strip (10)", 20, "SG-2611", Months(-2), Months(16), 54.0, 70.0, 62.0, 52, sup2),
            ("Monas 10", "Montelukast", "Acme Labs", "Respiratory", "Tablet", "10mg", "894110010004", "Strip (10)", 15, "MN-2508", Months(-10), Days(35), 115.0, 160.0, 138.0, 11, sup3),
            ("Alatrol 10", "Cetirizine", "Square Pharma", "Allergy", "Tablet", "10mg", "894110010005", "Strip (10)", 18, "AL-2602", Months(-5), Months(14), 22.0, 30.0, 25.0, 48, sup2),
            ("Maxpro 20", "Esomeprazole", "Renata Ltd", "Gastric", "Tablet", "20mg", "894110010006", "Strip (10)", 20, "MX-2609", Months(-3), Months(22), 53.0, 70.0, 60.0, 40, sup1),
            ("Fexo 120", "Fexofenadine", "Square Pharma", "Allergy", "Tablet", "120mg", "894110010007", "Strip (10)", 15, "FX-2603", Months(-6), Days(42), 62.0, 90.0, 76.0, 9, sup2),
            ("Cef-3 DS", "Cefixime", "Square Pharma", "Antibiotic", "Suspension", "200mg/5ml", "894110010008", "Bottle", 10, "CF-2512", Months(-8), Months(10), 178.0, 240.0, 210.0, 18, sup2),
            ("Azithrocin 500", "Azithromycin", "Square Pharma", "Antibiotic", "Tablet", "500mg", "894110010009", "Strip (6)", 12, "AZ-2605", Months(-2), Months(15), 145.0, 210.0, 178.0, 28, sup2),
            ("Omidon 10", "Domperidone", "Incepta Pharma", "Gastric", "Tablet", "10mg", "894110010010", "Strip (10)", 20, "OM-2401", Months(-22), Days(-14), 24.0, 35.0, 29.0, 6, sup3),
            ("Bizoran 5/20", "Amlodipine + Olmesartan", "Beximco Pharma", "Cardiology", "Tablet", "5/20mg", "894110010011", "Strip (10)", 12, "BZ-2607", Months(-3), Months(19), 92.0, 125.0, 108.0, 34, sup1),
            ("Pantonix 20", "Pantoprazole", "Incepta Pharma", "Gastric", "Tablet", "20mg", "894110010012", "Strip (10)", 15, "PT-2608", Months(-1), Months(24), 48.0, 70.0, 58.0, 56, sup3)
        };

        long omidonId = 0;
        long napaId = 0;
        long napaBatchId = 0;
        foreach (var s in seeds)
        {
            var medId = InsertId(
                "INSERT INTO medicines (brandName, genericName, manufacturer, category, dosageForm, strength, barcode, unitLabel, minStockAlert, vatPercent, createdAt) VALUES ($b,$g,$m,$c,$df,$st,$bc,$ul,$ms,0,$t)",
                ("$b", s.Item1), ("$g", s.Item2), ("$m", s.Item3), ("$c", s.Item4), ("$df", s.Item5),
                ("$st", s.Item6), ("$bc", s.Item7), ("$ul", s.Item8), ("$ms", s.Item9), ("$t", now));
            var bId = InsertId(
                "INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, supplierId, createdAt) VALUES ($m,$bn,$mf,$ex,$pp,$sp,$wp,$q,0,$iq,$sup,$t)",
                ("$m", medId), ("$bn", s.Item10), ("$mf", s.Item11), ("$ex", s.Item12),
                ("$pp", s.Item13), ("$sp", s.Item14), ("$wp", s.Item15), ("$q", s.Item16), ("$iq", s.Item16), ("$sup", s.Item17), ("$t", now));
            Exec("INSERT INTO stock_ledger (medicineId, medicineName, batchId, batchNo, changeType, qtyChange, balanceAfter, refNo, reason, createdBy, timestamp) VALUES ($m,$mn,$b,$bn,'OPENING',$q,$q,'OPEN-001','Opening pharmacy inventory','Dr. Sajjad Ahmed',$t)",
                ("$m", medId), ("$mn", s.Item1), ("$b", bId), ("$bn", s.Item10), ("$q", s.Item16), ("$t", now));

            if (s.Item1 == "Omidon 10") omidonId = medId;
            if (s.Item1 == "Napa Extra") { napaId = medId; napaBatchId = bId; }
        }

        if (omidonId > 0)
        {
            var bNew = InsertId(
                "INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, supplierId, createdAt) VALUES ($m,'OM-2615',$mf,$ex,25,35,30,45,0,45,$sup,$t)",
                ("$m", omidonId), ("$mf", Months(-1)), ("$ex", Months(22)), ("$sup", sup3), ("$t", now));
            Exec("INSERT INTO stock_ledger (medicineId, medicineName, batchId, batchNo, changeType, qtyChange, balanceAfter, refNo, reason, createdBy, timestamp) VALUES ($m,'Omidon 10',$b,'OM-2615','PURCHASE',45,45,'PO-1001','Fresh replacement stock','Rafiq Islam',$t)",
                ("$m", omidonId), ("$b", bNew), ("$t", now));
            var poId = InsertId(
                "INSERT INTO purchases (invoiceNo, supplierId, supplierName, totalAmount, paidAmount, dueAmount, paymentMethod, note, createdBy, purchaseDate) VALUES ('PO-1001',$s,'Incepta Regional',1125,1125,0,'CASH','Fresh Omidon replacement stock','Rafiq Islam',$t)",
                ("$s", sup3), ("$t", now - 2_000_000L));
            Exec("INSERT INTO purchase_items (purchaseId, medicineId, medicineName, batchNo, mfgDate, expiryDate, qty, purchasePrice, sellingPrice, wholesalePrice, lineTotal) VALUES ($p,$m,'Omidon 10','OM-2615',$mf,$ex,45,25,35,30,1125)",
                ("$p", poId), ("$m", omidonId), ("$mf", Months(-1)), ("$ex", Months(22)));
        }

        var sampleSales = new[]
        {
            (now - 3 * dayMs, 420.0, 118.0, "Walk-in Customer", (long?)null, 420.0, 0.0, 0.0, 0.0),
            (now - 2 * dayMs, 680.0, 185.0, "Walk-in Customer", (long?)null, 400.0, 0.0, 280.0, 0.0),
            (now - 1 * dayMs, 510.0, 142.0, "Farhana Akter", (long?)cust2, 510.0, 0.0, 0.0, 0.0),
            (now - 3_600_000L, 480.0, 134.0, "Tanvir Hossain", (long?)cust1, 200.0, 180.0, 0.0, 100.0)
        };
        for (var i = 0; i < sampleSales.Length; i++)
        {
            var (t, net, profit, custName, cId, cash, bkash, nagad, due) = sampleSales[i];
            var inv = $"INV-{1001 + i}";
            var sId = InsertId(
                "INSERT INTO sales (invoiceNo, clientRequestId, customerId, customerName, subtotal, discountAmount, vatAmount, netTotal, cashPaid, bkashPaid, nagadPaid, dueAmount, changeAmount, totalCost, grossProfit, status, createdBy, note, saleDate) VALUES ($inv,$req,$cid,$cn,$net,0,0,$net,$cash,$bk,$ng,$due,0,$cost,$prof,'COMPLETED','Kamrul Hasan','',$t)",
                ("$inv", inv), ("$req", $"seed_win_{i}"), ("$cid", cId), ("$cn", custName),
                ("$net", net), ("$cash", cash), ("$bk", bkash), ("$ng", nagad), ("$due", due),
                ("$cost", net - profit), ("$prof", profit), ("$t", t));
            if (cash > 0) Exec("INSERT INTO payments (direction, partyType, partyName, refNo, amount, method, note, createdBy, paymentDate) VALUES ('IN','SALE',$pn,$r,$a,'CASH','','Kamrul Hasan',$t)", ("$pn", $"Invoice {inv}"), ("$r", inv), ("$a", cash), ("$t", t));
            if (bkash > 0) Exec("INSERT INTO payments (direction, partyType, partyName, refNo, amount, method, note, createdBy, paymentDate) VALUES ('IN','SALE',$pn,$r,$a,'BKASH','','Kamrul Hasan',$t)", ("$pn", $"Invoice {inv}"), ("$r", inv), ("$a", bkash), ("$t", t));
            if (nagad > 0) Exec("INSERT INTO payments (direction, partyType, partyName, refNo, amount, method, note, createdBy, paymentDate) VALUES ('IN','SALE',$pn,$r,$a,'NAGAD','','Kamrul Hasan',$t)", ("$pn", $"Invoice {inv}"), ("$r", inv), ("$a", nagad), ("$t", t));

            if (napaId > 0)
            {
                Exec("INSERT INTO sale_items (saleId, medicineId, batchId, medicineName, batchNo, expiryDate, qty, returnedQty, unitPrice, unitCost, lineTotal, lineProfit, isPieceMode, pcsPerPack, doseNote) VALUES ($s,$m,$b,'Napa Extra','NX-2601',$ex,2,0,30,21,$net,$prof,0,12,'')",
                    ("$s", sId), ("$m", napaId), ("$b", napaBatchId), ("$ex", Months(18)), ("$net", net), ("$prof", profit));
            }
        }

        Exec("INSERT INTO expenses (title, category, amount, paymentMethod, notes, createdBy, expenseDate) VALUES ('Electricity Bill','Utility',180,'CASH','Daily allocation','Rafiq Islam',$t)", ("$t", now - 1_500_000L));
        Exec("INSERT INTO expenses (title, category, amount, paymentMethod, notes, createdBy, expenseDate) VALUES ('Thermal Paper Rolls (5)','Supplies',150,'BKASH','80mm POS rolls','Dr. Sajjad Ahmed',$t)", ("$t", now - dayMs));
        Exec("INSERT INTO payments (direction, partyType, partyName, refNo, amount, method, note, createdBy, paymentDate) VALUES ('OUT','EXPENSE','Electricity Bill','EXP-1',180,'CASH','','Rafiq Islam',$t)", ("$t", now - 1_500_000L));
        Exec("INSERT INTO audit_logs (actorName, actorRole, action, entityType, details, timestamp) VALUES ('Dr. Sajjad Ahmed','SUPER_ADMIN','SYSTEM_INIT','DATABASE','MediDesk Windows desktop database initialized',$t)", ("$t", now));

        tx.Commit();
    }
}
