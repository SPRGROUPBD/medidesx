using System.Text.Json;
using MediDesk.Desktop.Models;
using MediDesk.Desktop.Services;
using Microsoft.Data.Sqlite;

namespace MediDesk.Desktop.Data;

public class PharmacyRepository
{
    private readonly PharmacyDatabase _db;

    public PharmacyRepository(PharmacyDatabase db) => _db = db;

    // ─── Auth & Users ─────────────────────────────────────────────
    public UserAccount? SignIn(string username, string password)
    {
        var hash = SecurityHash.HashPassword(password);
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, username, displayName, email, role, passwordHash, active, createdAt FROM users WHERE lower(username)=lower($u) AND passwordHash=$p AND active=1 LIMIT 1";
        cmd.Parameters.AddWithValue("$u", username.Trim());
        cmd.Parameters.AddWithValue("$p", hash);
        using var r = cmd.ExecuteReader();
        if (!r.Read()) return null;
        return ReadUser(r);
    }

    public List<UserAccount> GetUsers()
    {
        var list = new List<UserAccount>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, username, displayName, email, role, passwordHash, active, createdAt FROM users ORDER BY id";
        using var r = cmd.ExecuteReader();
        while (r.Read()) list.Add(ReadUser(r));
        return list;
    }

    public void CreateUser(string username, string displayName, string email, string role, string pin, UserAccount actor)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "INSERT INTO users (username, displayName, email, role, passwordHash, active, createdAt) VALUES ($u,$d,$e,$r,$p,1,$t)";
        cmd.Parameters.AddWithValue("$u", username.Trim().ToLowerInvariant());
        cmd.Parameters.AddWithValue("$d", displayName.Trim());
        cmd.Parameters.AddWithValue("$e", email.Trim());
        cmd.Parameters.AddWithValue("$r", role);
        cmd.Parameters.AddWithValue("$p", SecurityHash.HashPassword(pin));
        cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
        cmd.ExecuteNonQuery();
        InsertAudit(actor, "CREATE_USER", "USER", $"Created staff account '{username}' ({role})");
    }

    public void ToggleUserActive(long userId, bool active, UserAccount actor)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "UPDATE users SET active=$a WHERE id=$id";
        cmd.Parameters.AddWithValue("$a", active ? 1 : 0);
        cmd.Parameters.AddWithValue("$id", userId);
        cmd.ExecuteNonQuery();
        InsertAudit(actor, "UPDATE_USER", "USER", $"Set user #{userId} active={active}");
    }

    private static UserAccount ReadUser(SqliteDataReader r) => new()
    {
        Id = r.GetInt64(0),
        Username = r.GetString(1),
        DisplayName = r.GetString(2),
        Email = r.GetString(3),
        Role = r.GetString(4),
        PasswordHash = r.GetString(5),
        Active = r.GetInt32(6) == 1,
        CreatedAt = r.GetInt64(7)
    };

    // ─── Settings ─────────────────────────────────────────────────
    public PharmacySettings LoadSettings()
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT pharmacyName, pharmacyAddress, pharmacyPhone, licenseNo, receiptFooter, defaultVatPercent, thermalWidthMm, openingCashBalance, language, themeMode FROM settings WHERE id=1";
        using var r = cmd.ExecuteReader();
        if (!r.Read()) return new PharmacySettings();
        return new PharmacySettings
        {
            PharmacyName = r.GetString(0),
            PharmacyAddress = r.GetString(1),
            PharmacyPhone = r.GetString(2),
            LicenseNo = r.GetString(3),
            ReceiptFooter = r.GetString(4),
            DefaultVatPercent = r.GetDouble(5),
            ThermalWidthMm = r.GetInt32(6),
            OpeningCashBalance = r.GetDouble(7),
            Language = r.GetString(8),
            ThemeMode = r.GetString(9)
        };
    }

    public void SaveSettings(PharmacySettings s)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"UPDATE settings SET pharmacyName=$n, pharmacyAddress=$a, pharmacyPhone=$p, licenseNo=$l, receiptFooter=$f,
                            defaultVatPercent=$v, thermalWidthMm=$w, openingCashBalance=$o, language=$lg, themeMode=$th WHERE id=1";
        cmd.Parameters.AddWithValue("$n", s.PharmacyName);
        cmd.Parameters.AddWithValue("$a", s.PharmacyAddress);
        cmd.Parameters.AddWithValue("$p", s.PharmacyPhone);
        cmd.Parameters.AddWithValue("$l", s.LicenseNo);
        cmd.Parameters.AddWithValue("$f", s.ReceiptFooter);
        cmd.Parameters.AddWithValue("$v", s.DefaultVatPercent);
        cmd.Parameters.AddWithValue("$w", s.ThermalWidthMm);
        cmd.Parameters.AddWithValue("$o", s.OpeningCashBalance);
        cmd.Parameters.AddWithValue("$lg", s.Language);
        cmd.Parameters.AddWithValue("$th", s.ThemeMode);
        cmd.ExecuteNonQuery();
        App.SyncService?.SchedulePush();
    }

    // ─── Medicines & Batches ──────────────────────────────────────
    public List<MedicineWithStock> GetMedicinesWithStock()
    {
        var meds = new List<Medicine>();
        var batches = new List<MedicineBatch>();
        using var conn = _db.OpenConnection();

        using (var cmd = conn.CreateCommand())
        {
            cmd.CommandText = "SELECT id, brandName, genericName, manufacturer, category, dosageForm, strength, barcode, unitLabel, minStockAlert, vatPercent, rackNo, boxPacking, unitsPerBox, stripPacking, fixedSaleRate, status, createdAt FROM medicines ORDER BY brandName COLLATE NOCASE";
            using var r = cmd.ExecuteReader();
            while (r.Read())
            {
                var unitLabel = r.GetString(8);
                var upb = r.IsDBNull(13) ? 0 : r.GetInt32(13);
                if (upb <= 0) upb = PharmacyHelpers.ParsePcsPerPack(unitLabel);
                var status = r.IsDBNull(16) || string.IsNullOrWhiteSpace(r.GetString(16)) ? "ACTIVE" : r.GetString(16);
                meds.Add(new Medicine
                {
                    Id = r.GetInt64(0),
                    BrandName = r.GetString(1),
                    GenericName = r.GetString(2),
                    Manufacturer = r.GetString(3),
                    Category = r.GetString(4),
                    DosageForm = r.GetString(5),
                    Strength = r.GetString(6),
                    Barcode = r.GetString(7),
                    UnitLabel = unitLabel,
                    MinStockAlert = r.GetInt32(9),
                    VatPercent = r.GetDouble(10),
                    RackNo = r.IsDBNull(11) ? "" : r.GetString(11),
                    BoxPacking = r.IsDBNull(12) ? "" : r.GetString(12),
                    UnitsPerBox = Math.Max(1, upb),
                    StripPacking = r.IsDBNull(14) ? "" : r.GetString(14),
                    FixedSaleRate = r.IsDBNull(15) ? 0.0 : r.GetDouble(15),
                    Status = status,
                    CreatedAt = r.GetInt64(17)
                });
            }
        }

        using (var cmd = conn.CreateCommand())
        {
            cmd.CommandText = "SELECT id, medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, supplierId, mrp, createdAt FROM batches ORDER BY expiryDate";
            using var r = cmd.ExecuteReader();
            while (r.Read())
            {
                var sell = r.GetDouble(6);
                var mrp = r.IsDBNull(12) ? 0.0 : r.GetDouble(12);
                batches.Add(new MedicineBatch
                {
                    Id = r.GetInt64(0),
                    MedicineId = r.GetInt64(1),
                    BatchNo = r.GetString(2),
                    MfgDate = r.GetString(3),
                    ExpiryDate = r.GetString(4),
                    PurchasePrice = r.GetDouble(5),
                    SellingPrice = sell,
                    WholesalePrice = r.GetDouble(7),
                    AvailableQty = r.GetInt32(8),
                    LoosePieces = r.GetInt32(9),
                    InitialQty = r.GetInt32(10),
                    SupplierId = r.IsDBNull(11) ? null : r.GetInt64(11),
                    Mrp = mrp > 0 ? mrp : sell,
                    CreatedAt = r.GetInt64(13)
                });
            }
        }

        var lookup = batches.GroupBy(b => b.MedicineId).ToDictionary(g => g.Key, g => g.ToList());
        return meds.Select(m =>
        {
            var bl = lookup.TryGetValue(m.Id, out var found) ? found : new List<MedicineBatch>();
            var ppp = m.PcsPerPack;
            foreach (var b in bl) b.DisplayPcsPerPack = ppp;
            return new MedicineWithStock
            {
                Medicine = m,
                Batches = bl
            };
        }).ToList();
    }

    public long SaveMedicine(Medicine med, UserAccount actor)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        if (med.Id == 0)
        {
            cmd.CommandText = @"INSERT INTO medicines (brandName, genericName, manufacturer, category, dosageForm, strength, barcode, unitLabel, minStockAlert, vatPercent, rackNo, boxPacking, unitsPerBox, stripPacking, fixedSaleRate, status, createdAt)
                                VALUES ($b,$g,$m,$c,$df,$st,$bc,$ul,$ms,$vp,$rk,$bp,$upb,$sp,$fsr,$stat,$t); SELECT last_insert_rowid();";
            cmd.Parameters.AddWithValue("$b", med.BrandName.Trim());
            cmd.Parameters.AddWithValue("$g", med.GenericName.Trim());
            cmd.Parameters.AddWithValue("$m", med.Manufacturer.Trim());
            cmd.Parameters.AddWithValue("$c", med.Category.Trim());
            cmd.Parameters.AddWithValue("$df", med.DosageForm.Trim());
            cmd.Parameters.AddWithValue("$st", med.Strength.Trim());
            cmd.Parameters.AddWithValue("$bc", med.Barcode.Trim());
            cmd.Parameters.AddWithValue("$ul", med.UnitLabel.Trim());
            cmd.Parameters.AddWithValue("$ms", med.MinStockAlert);
            cmd.Parameters.AddWithValue("$vp", med.VatPercent);
            cmd.Parameters.AddWithValue("$rk", med.RackNo.Trim());
            cmd.Parameters.AddWithValue("$bp", med.BoxPacking.Trim());
            cmd.Parameters.AddWithValue("$upb", Math.Max(1, med.UnitsPerBox));
            cmd.Parameters.AddWithValue("$sp", med.StripPacking.Trim());
            cmd.Parameters.AddWithValue("$fsr", Math.Max(0, med.FixedSaleRate));
            cmd.Parameters.AddWithValue("$stat", string.IsNullOrWhiteSpace(med.Status) ? "ACTIVE" : med.Status.Trim().ToUpperInvariant());
            cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
            var id = Convert.ToInt64(cmd.ExecuteScalar());
            InsertAudit(actor, "ADD_MEDICINE", "MEDICINE", $"Added {med.BrandName} ({med.GenericName}) Rack: {med.RackNo}");
            return id;
        }
        else
        {
            cmd.CommandText = @"UPDATE medicines SET brandName=$b, genericName=$g, manufacturer=$m, category=$c, dosageForm=$df, strength=$st,
                                barcode=$bc, unitLabel=$ul, minStockAlert=$ms, vatPercent=$vp, rackNo=$rk,
                                boxPacking=$bp, unitsPerBox=$upb, stripPacking=$sp, fixedSaleRate=$fsr, status=$stat WHERE id=$id";
            cmd.Parameters.AddWithValue("$b", med.BrandName.Trim());
            cmd.Parameters.AddWithValue("$g", med.GenericName.Trim());
            cmd.Parameters.AddWithValue("$m", med.Manufacturer.Trim());
            cmd.Parameters.AddWithValue("$c", med.Category.Trim());
            cmd.Parameters.AddWithValue("$df", med.DosageForm.Trim());
            cmd.Parameters.AddWithValue("$st", med.Strength.Trim());
            cmd.Parameters.AddWithValue("$bc", med.Barcode.Trim());
            cmd.Parameters.AddWithValue("$ul", med.UnitLabel.Trim());
            cmd.Parameters.AddWithValue("$ms", med.MinStockAlert);
            cmd.Parameters.AddWithValue("$vp", med.VatPercent);
            cmd.Parameters.AddWithValue("$rk", med.RackNo.Trim());
            cmd.Parameters.AddWithValue("$bp", med.BoxPacking.Trim());
            cmd.Parameters.AddWithValue("$upb", Math.Max(1, med.UnitsPerBox));
            cmd.Parameters.AddWithValue("$sp", med.StripPacking.Trim());
            cmd.Parameters.AddWithValue("$fsr", Math.Max(0, med.FixedSaleRate));
            cmd.Parameters.AddWithValue("$stat", string.IsNullOrWhiteSpace(med.Status) ? "ACTIVE" : med.Status.Trim().ToUpperInvariant());
            cmd.Parameters.AddWithValue("$id", med.Id);
            cmd.ExecuteNonQuery();
            InsertAudit(actor, "UPDATE_MEDICINE", "MEDICINE", $"Updated {med.BrandName}");
            return med.Id;
        }
    }

    public long SaveMedicineWithRate(
        Medicine med,
        double? purchasePrice,
        double? sellingPrice,
        double? wholesalePrice,
        int openingQty,
        string batchNo,
        string expiryDate,
        bool applyPriceToAllBatches,
        UserAccount actor)
    {
        var now = PharmacyHelpers.NowMs();
        var isNew = med.Id == 0;
        long medId;
        string auditMsg;

        using (var conn = _db.OpenConnection())
        using (var tx = conn.BeginTransaction())
        {
            if (isNew)
            {
                using var cmd = conn.CreateCommand();
                cmd.Transaction = tx;
                cmd.CommandText = @"INSERT INTO medicines (brandName, genericName, manufacturer, category, dosageForm, strength, barcode, unitLabel, minStockAlert, vatPercent, rackNo, boxPacking, unitsPerBox, stripPacking, fixedSaleRate, status, createdAt)
                                    VALUES ($b,$g,$m,$c,$df,$st,$bc,$ul,$ms,$vp,$rk,$bp,$upb,$sp,$fsr,$stat,$t); SELECT last_insert_rowid();";
                cmd.Parameters.AddWithValue("$b", med.BrandName.Trim());
                cmd.Parameters.AddWithValue("$g", med.GenericName.Trim());
                cmd.Parameters.AddWithValue("$m", med.Manufacturer.Trim());
                cmd.Parameters.AddWithValue("$c", med.Category.Trim());
                cmd.Parameters.AddWithValue("$df", med.DosageForm.Trim());
                cmd.Parameters.AddWithValue("$st", med.Strength.Trim());
                cmd.Parameters.AddWithValue("$bc", med.Barcode.Trim());
                cmd.Parameters.AddWithValue("$ul", med.UnitLabel.Trim());
                cmd.Parameters.AddWithValue("$ms", med.MinStockAlert);
                cmd.Parameters.AddWithValue("$vp", med.VatPercent);
                cmd.Parameters.AddWithValue("$rk", med.RackNo.Trim());
                cmd.Parameters.AddWithValue("$bp", med.BoxPacking.Trim());
                cmd.Parameters.AddWithValue("$upb", Math.Max(1, med.UnitsPerBox));
                cmd.Parameters.AddWithValue("$sp", med.StripPacking.Trim());
                cmd.Parameters.AddWithValue("$fsr", Math.Max(0, med.FixedSaleRate));
                cmd.Parameters.AddWithValue("$stat", string.IsNullOrWhiteSpace(med.Status) ? "ACTIVE" : med.Status.Trim().ToUpperInvariant());
                cmd.Parameters.AddWithValue("$t", now);
                medId = Convert.ToInt64(cmd.ExecuteScalar());

                var buy = Math.Max(0, purchasePrice ?? 0);
                var sell = Math.Max(0, sellingPrice ?? 0);
                var whole = Math.Max(0, wholesalePrice ?? (sell > 0 ? sell : buy));
                var qty = Math.Max(0, openingQty);

                if (sell > 0 || buy > 0 || qty > 0)
                {
                    var bn = string.IsNullOrWhiteSpace(batchNo) ? $"B-{DateTime.Now:yyMM}" : batchNo.Trim();
                    var mfg = DateTime.Today.ToString("yyyy-MM-dd");
                    var exp = string.IsNullOrWhiteSpace(expiryDate) ? DateTime.Today.AddMonths(18).ToString("yyyy-MM-dd") : expiryDate.Trim();

                    long batchId;
                    using (var bc = conn.CreateCommand())
                    {
                        bc.Transaction = tx;
                        bc.CommandText = @"INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, mrp, createdAt)
                                           VALUES ($m,$bn,$mf,$ex,$pp,$sp,$wp,$q,0,$iq,$mrp,$t); SELECT last_insert_rowid();";
                        bc.Parameters.AddWithValue("$m", medId);
                        bc.Parameters.AddWithValue("$bn", bn);
                        bc.Parameters.AddWithValue("$mf", mfg);
                        bc.Parameters.AddWithValue("$ex", exp);
                        bc.Parameters.AddWithValue("$pp", buy);
                        bc.Parameters.AddWithValue("$sp", sell);
                        bc.Parameters.AddWithValue("$wp", whole);
                        bc.Parameters.AddWithValue("$q", qty);
                        bc.Parameters.AddWithValue("$iq", qty);
                        bc.Parameters.AddWithValue("$mrp", sell);
                        bc.Parameters.AddWithValue("$t", now);
                        batchId = Convert.ToInt64(bc.ExecuteScalar());
                    }
                    if (qty > 0)
                    {
                        InsertLedgerTx(conn, tx, medId, med.BrandName.Trim(), batchId, bn, "OPENING", qty, qty, "NEW-MED", "Opening stock with medicine", actor.DisplayName);
                    }
                }
                auditMsg = $"Added {med.BrandName} ({med.UnitLabel}) MRP Tk {sellingPrice ?? 0:0.00} Buy Tk {purchasePrice ?? 0:0.00}";
            }
            else
            {
                medId = med.Id;
                using (var cmd = conn.CreateCommand())
                {
                    cmd.Transaction = tx;
                    cmd.CommandText = @"UPDATE medicines SET brandName=$b, genericName=$g, manufacturer=$m, category=$c, dosageForm=$df, strength=$st,
                                        barcode=$bc, unitLabel=$ul, minStockAlert=$ms, vatPercent=$vp, rackNo=$rk,
                                        boxPacking=$bp, unitsPerBox=$upb, stripPacking=$sp, fixedSaleRate=$fsr, status=$stat WHERE id=$id";
                    cmd.Parameters.AddWithValue("$b", med.BrandName.Trim());
                    cmd.Parameters.AddWithValue("$g", med.GenericName.Trim());
                    cmd.Parameters.AddWithValue("$m", med.Manufacturer.Trim());
                    cmd.Parameters.AddWithValue("$c", med.Category.Trim());
                    cmd.Parameters.AddWithValue("$df", med.DosageForm.Trim());
                    cmd.Parameters.AddWithValue("$st", med.Strength.Trim());
                    cmd.Parameters.AddWithValue("$bc", med.Barcode.Trim());
                    cmd.Parameters.AddWithValue("$ul", med.UnitLabel.Trim());
                    cmd.Parameters.AddWithValue("$ms", med.MinStockAlert);
                    cmd.Parameters.AddWithValue("$vp", med.VatPercent);
                    cmd.Parameters.AddWithValue("$rk", med.RackNo.Trim());
                    cmd.Parameters.AddWithValue("$bp", med.BoxPacking.Trim());
                    cmd.Parameters.AddWithValue("$upb", Math.Max(1, med.UnitsPerBox));
                    cmd.Parameters.AddWithValue("$sp", med.StripPacking.Trim());
                    cmd.Parameters.AddWithValue("$fsr", Math.Max(0, med.FixedSaleRate));
                    cmd.Parameters.AddWithValue("$stat", string.IsNullOrWhiteSpace(med.Status) ? "ACTIVE" : med.Status.Trim().ToUpperInvariant());
                    cmd.Parameters.AddWithValue("$id", medId);
                    cmd.ExecuteNonQuery();
                }

                if (purchasePrice.HasValue || sellingPrice.HasValue || wholesalePrice.HasValue)
                {
                    var existingIds = new List<(long id, double buy, double sell, double whole, string exp)>();
                    using (var lc = conn.CreateCommand())
                    {
                        lc.Transaction = tx;
                        lc.CommandText = "SELECT id, purchasePrice, sellingPrice, wholesalePrice, expiryDate FROM batches WHERE medicineId=$m ORDER BY expiryDate";
                        lc.Parameters.AddWithValue("$m", medId);
                        using var r = lc.ExecuteReader();
                        while (r.Read())
                            existingIds.Add((r.GetInt64(0), r.GetDouble(1), r.GetDouble(2), r.GetDouble(3), r.GetString(4)));
                    }

                    if (existingIds.Count == 0)
                    {
                        var buy = Math.Max(0, purchasePrice ?? 0);
                        var sell = Math.Max(0, sellingPrice ?? 0);
                        var whole = Math.Max(0, wholesalePrice ?? (sell > 0 ? sell : buy));
                        if (buy > 0 || sell > 0)
                        {
                            var bn = string.IsNullOrWhiteSpace(batchNo) ? $"B-{DateTime.Now:yyMM}" : batchNo.Trim();
                            var mfg = DateTime.Today.ToString("yyyy-MM-dd");
                            var exp = string.IsNullOrWhiteSpace(expiryDate) ? DateTime.Today.AddMonths(18).ToString("yyyy-MM-dd") : expiryDate.Trim();
                            var qty = Math.Max(0, openingQty);
                            long batchId;
                            using (var bc = conn.CreateCommand())
                            {
                                bc.Transaction = tx;
                        bc.CommandText = @"INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, mrp, createdAt)
                                           VALUES ($m,$bn,$mf,$ex,$pp,$sp,$wp,$q,0,$iq,$mrp,$t); SELECT last_insert_rowid();";
                        bc.Parameters.AddWithValue("$m", medId);
                        bc.Parameters.AddWithValue("$bn", bn);
                        bc.Parameters.AddWithValue("$mf", mfg);
                        bc.Parameters.AddWithValue("$ex", exp);
                        bc.Parameters.AddWithValue("$pp", buy);
                        bc.Parameters.AddWithValue("$sp", sell);
                        bc.Parameters.AddWithValue("$wp", whole);
                        bc.Parameters.AddWithValue("$q", qty);
                        bc.Parameters.AddWithValue("$iq", qty);
                        bc.Parameters.AddWithValue("$mrp", sell);
                        bc.Parameters.AddWithValue("$t", now);
                        batchId = Convert.ToInt64(bc.ExecuteScalar());
                    }
                    if (qty > 0)
                    {
                        InsertLedgerTx(conn, tx, medId, med.BrandName.Trim(), batchId, bn, "OPENING", qty, qty, "EDIT-MED", "Opening batch added during edit", actor.DisplayName);
                    }
                }
            }
            else
            {
                var targetRows = applyPriceToAllBatches
                    ? existingIds
                    : new List<(long id, double buy, double sell, double whole, string exp)>
                    {
                        existingIds.FirstOrDefault(b => !PharmacyHelpers.IsExpired(b.exp)).id != 0
                            ? existingIds.First(b => !PharmacyHelpers.IsExpired(b.exp))
                            : existingIds[0]
                    };

                foreach (var row in targetRows)
                {
                    var newBuy = purchasePrice.HasValue ? Math.Max(0, purchasePrice.Value) : row.buy;
                    var newSell = sellingPrice.HasValue ? Math.Max(0, sellingPrice.Value) : row.sell;
                    var newWhole = wholesalePrice.HasValue ? Math.Max(0, wholesalePrice.Value) : row.whole;
                    using var ub = conn.CreateCommand();
                    ub.Transaction = tx;
                    ub.CommandText = "UPDATE batches SET purchasePrice=$pp, sellingPrice=$sp, wholesalePrice=$wp, mrp=CASE WHEN mrp<=0 THEN $sp ELSE mrp END WHERE id=$id";
                    ub.Parameters.AddWithValue("$pp", newBuy);
                    ub.Parameters.AddWithValue("$sp", newSell);
                    ub.Parameters.AddWithValue("$wp", newWhole);
                    ub.Parameters.AddWithValue("$id", row.id);
                    ub.ExecuteNonQuery();
                }
            }
        }
        auditMsg = $"Updated {med.BrandName} ({med.UnitLabel}) MRP Tk {sellingPrice ?? 0:0.00} Buy Tk {purchasePrice ?? 0:0.00}";
    }

    tx.Commit();
}

InsertAudit(actor, isNew ? "ADD_MEDICINE" : "UPDATE_MEDICINE", "MEDICINE", auditMsg);
return medId;
}

public void UpdateBatchPrices(long batchId, string medicineName, string batchNo, double purchasePrice,
    double sellingPrice, double wholesalePrice, string expiryDate, UserAccount actor)
{
    using (var conn = _db.OpenConnection())
    using (var cmd = conn.CreateCommand())
    {
        cmd.CommandText = "UPDATE batches SET purchasePrice=$pp, sellingPrice=$sp, wholesalePrice=$wp, mrp=$sp, expiryDate=$ex WHERE id=$id";
        cmd.Parameters.AddWithValue("$pp", Math.Max(0, purchasePrice));
        cmd.Parameters.AddWithValue("$sp", Math.Max(0, sellingPrice));
        cmd.Parameters.AddWithValue("$wp", Math.Max(0, wholesalePrice));
        cmd.Parameters.AddWithValue("$ex", expiryDate.Trim());
        cmd.Parameters.AddWithValue("$id", batchId);
        cmd.ExecuteNonQuery();
    }
    InsertAudit(actor, "UPDATE_BATCH_PRICE", "BATCH", $"Updated rate for {medicineName} ({batchNo}): Buy Tk {purchasePrice:0.00}, MRP Tk {sellingPrice:0.00}");
}

    public void AddBatch(long medicineId, string medicineName, string batchNo, string mfgDate, string expiryDate,
        double buyPrice, double sellPrice, double wholesalePrice, int qty, UserAccount actor)
    {
        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        long batchId;
        using (var cmd = conn.CreateCommand())
        {
            cmd.Transaction = tx;
            cmd.CommandText = @"INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, mrp, createdAt)
                                VALUES ($m,$bn,$mf,$ex,$pp,$sp,$wp,$q,0,$iq,$mrp,$t); SELECT last_insert_rowid();";
            cmd.Parameters.AddWithValue("$m", medicineId);
            cmd.Parameters.AddWithValue("$bn", batchNo.Trim());
            cmd.Parameters.AddWithValue("$mf", mfgDate.Trim());
            cmd.Parameters.AddWithValue("$ex", expiryDate.Trim());
            cmd.Parameters.AddWithValue("$pp", buyPrice);
            cmd.Parameters.AddWithValue("$sp", sellPrice);
            cmd.Parameters.AddWithValue("$wp", wholesalePrice);
            cmd.Parameters.AddWithValue("$q", qty);
            cmd.Parameters.AddWithValue("$iq", qty);
            cmd.Parameters.AddWithValue("$mrp", sellPrice);
            cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
            batchId = Convert.ToInt64(cmd.ExecuteScalar());
        }
        InsertLedgerTx(conn, tx, medicineId, medicineName, batchId, batchNo, "OPENING", qty, qty, "MANUAL", "Batch added manually", actor.DisplayName);
        tx.Commit();
        InsertAudit(actor, "ADD_BATCH", "BATCH", $"Added batch {batchNo} ({qty} packs) for {medicineName}");
    }

    public void AdjustBatchStock(MedicineBatch batch, string medicineName, int deltaPacks, string reason, UserAccount actor)
    {
        var newQty = batch.AvailableQty + deltaPacks;
        if (newQty < 0 && !RolePermissions.CanAllowNegativeStock(RolePermissions.Parse(actor.Role)))
            throw new InvalidOperationException("Negative stock is blocked. Super Admin permission required.");

        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        using (var cmd = conn.CreateCommand())
        {
            cmd.Transaction = tx;
            cmd.CommandText = "UPDATE batches SET availableQty=$q WHERE id=$id";
            cmd.Parameters.AddWithValue("$q", newQty);
            cmd.Parameters.AddWithValue("$id", batch.Id);
            cmd.ExecuteNonQuery();
        }
        InsertLedgerTx(conn, tx, batch.MedicineId, medicineName, batch.Id, batch.BatchNo, "ADJUSTMENT", deltaPacks, newQty, "ADJ", reason, actor.DisplayName);
        tx.Commit();
        InsertAudit(actor, "ADJUST_STOCK", "BATCH", $"{medicineName} ({batch.BatchNo}): {deltaPacks:+#;-#;0} packs. {reason}");
    }

    // ─── POS Sales (Atomic, Piece/Pack Safe) ──────────────────────
    public SaleReceiptData CompleteSale(
        string clientRequestId,
        List<CartItem> items,
        Customer? customer,
        string? customerNameInput,
        string? customerPhoneInput,
        double discountAmount,
        double vatPercent,
        double cashPaid,
        double bkashPaid,
        double nagadPaid,
        bool allowNegativeStock,
        string note,
        UserAccount actor)
    {
        if (items.Count == 0) throw new InvalidOperationException("Cart is empty.");

        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();

        // Prevent duplicate invoice submissions
        using (var dupCmd = conn.CreateCommand())
        {
            dupCmd.Transaction = tx;
            dupCmd.CommandText = "SELECT id FROM sales WHERE clientRequestId=$req LIMIT 1";
            dupCmd.Parameters.AddWithValue("$req", clientRequestId);
            var existingId = dupCmd.ExecuteScalar();
            if (existingId != null)
            {
                tx.Rollback();
                return GetReceiptForSale(Convert.ToInt64(existingId));
            }
        }

        double subtotal = 0, totalCost = 0;
        var resolvedLines = new List<(CartItem line, double unitPrice, double unitCost, double lineTotal, double lineProfit, int newPacks, int newLoose, string unitTag)>();

        foreach (var line in items)
        {
            if (line.Qty <= 0) throw new InvalidOperationException($"Invalid quantity for {line.Medicine.BrandName}");

            int curPacks, curLoose;
            double purchasePrice, sellingPrice;
            string expiryDate, batchNo;

            using (var bc = conn.CreateCommand())
            {
                bc.Transaction = tx;
                bc.CommandText = "SELECT availableQty, loosePieces, purchasePrice, sellingPrice, expiryDate, batchNo FROM batches WHERE id=$id LIMIT 1";
                bc.Parameters.AddWithValue("$id", line.Batch.Id);
                using var r = bc.ExecuteReader();
                if (!r.Read()) throw new InvalidOperationException($"Batch not found for {line.Medicine.BrandName}");
                curPacks = r.GetInt32(0);
                curLoose = r.GetInt32(1);
                purchasePrice = r.GetDouble(2);
                sellingPrice = r.GetDouble(3);
                expiryDate = r.GetString(4);
                batchNo = r.GetString(5);
            }

            if (!line.Medicine.IsActive)
                throw new InvalidOperationException($"Medicine '{line.Medicine.BrandName}' is INACTIVE and blocked from sale.");

            if (PharmacyHelpers.IsExpired(expiryDate))
                throw new InvalidOperationException($"Batch {batchNo} ({line.Medicine.BrandName}) is EXPIRED and blocked from sale.");

            var ppp = Math.Max(1, line.PcsPerPack);
            var saleUnit = string.IsNullOrWhiteSpace(line.SaleUnit) ? (line.IsPieceMode ? "UNIT" : "BOX") : line.SaleUnit.ToUpperInvariant();
            var rateMode = string.IsNullOrWhiteSpace(line.RateMode) ? "BATCH" : line.RateMode.ToUpperInvariant();
            var mult = PharmacyHelpers.SaleUnitMultiplier(saleUnit, line.IsPieceMode, ppp, line.Medicine.StripPacking);
            var availTotalPcs = curPacks * ppp + curLoose;
            var deductPcs = line.Qty * mult;

            if (deductPcs > availTotalPcs && !(allowNegativeStock && RolePermissions.CanAllowNegativeStock(RolePermissions.Parse(actor.Role))))
                throw new InvalidOperationException($"Insufficient stock for {line.Medicine.BrandName} ({batchNo}). Available: {PharmacyHelpers.FormatStockSummary(curPacks, curLoose, ppp)}");

            var newTotalPcs = availTotalPcs - deductPcs;
            var newPacks = PharmacyHelpers.FloorDiv(newTotalPcs, ppp);
            var newLoose = PharmacyHelpers.FloorMod(newTotalPcs, ppp);

            var basePerUnitSell = rateMode == "FIXED" && line.Medicine.FixedSaleRate > 0
                ? line.Medicine.FixedSaleRate
                : sellingPrice / ppp;
            var unitPrice = line.CustomUnitPrice > 0 ? line.CustomUnitPrice : basePerUnitSell * mult;
            var unitCost = (purchasePrice / ppp) * mult;
            var lineTotal = unitPrice * line.Qty;
            var lineProfit = (unitPrice - unitCost) * line.Qty;
            var unitTag = saleUnit switch { "UNIT" => "unit", "STRIP" => "strip", "BOX" => "box", _ => line.IsPieceMode ? "pc" : "pack" };

            subtotal += lineTotal;
            totalCost += unitCost * line.Qty;
            resolvedLines.Add((line, unitPrice, unitCost, lineTotal, lineProfit, newPacks, newLoose, $"{unitTag} • {rateMode}"));
        }

        var safeDiscount = Math.Max(0, Math.Min(discountAmount, subtotal));
        var taxable = Math.Max(0, subtotal - safeDiscount);
        var vatAmount = Math.Round(taxable * Math.Max(0, vatPercent) / 100.0, 2);
        var netTotal = Math.Round(taxable + vatAmount, 2);

        var totalPaid = Math.Max(0, cashPaid) + Math.Max(0, bkashPaid) + Math.Max(0, nagadPaid);
        var dueAmount = totalPaid < netTotal ? Math.Round(netTotal - totalPaid, 2) : 0.0;
        var changeAmount = totalPaid > netTotal ? Math.Round(totalPaid - netTotal, 2) : 0.0;
        var netCashReceived = Math.Max(0, cashPaid - changeAmount);

        var cleanName = (customerNameInput ?? "").Trim();
        var cleanPhone = (customerPhoneInput ?? "").Trim();
        long? finalCustId = customer != null && (string.IsNullOrEmpty(cleanName) || customer.Name.Equals(cleanName, StringComparison.OrdinalIgnoreCase))
            ? customer.Id
            : null;
        string finalCustName = !string.IsNullOrEmpty(cleanName)
            ? cleanName
            : (customer?.Name ?? "Walk-in Customer");
        var now = PharmacyHelpers.NowMs();

        var isNamedCustomer = !string.IsNullOrWhiteSpace(cleanName) &&
            !cleanName.Equals("Walk-in Customer", StringComparison.OrdinalIgnoreCase);
        if (finalCustId == null && isNamedCustomer)
        {
            long? matchedId = null;
            string? matchedName = null;
            string matchedPhone = "";

            if (!string.IsNullOrWhiteSpace(cleanPhone))
            {
                using var fp = conn.CreateCommand();
                fp.Transaction = tx;
                fp.CommandText = "SELECT id, name, phone FROM customers WHERE trim(phone) != '' AND trim(phone) = trim($p) LIMIT 1";
                fp.Parameters.AddWithValue("$p", cleanPhone);
                using var pr = fp.ExecuteReader();
                if (pr.Read()) { matchedId = pr.GetInt64(0); matchedName = pr.GetString(1); matchedPhone = pr.GetString(2); }
            }
            if (matchedId == null)
            {
                using var fn = conn.CreateCommand();
                fn.Transaction = tx;
                fn.CommandText = "SELECT id, name, phone FROM customers WHERE lower(trim(name)) = lower(trim($n)) LIMIT 1";
                fn.Parameters.AddWithValue("$n", cleanName);
                using var nr = fn.ExecuteReader();
                if (nr.Read()) { matchedId = nr.GetInt64(0); matchedName = nr.GetString(1); matchedPhone = nr.GetString(2); }
            }

            if (matchedId.HasValue)
            {
                finalCustId = matchedId.Value;
                finalCustName = matchedName ?? cleanName;
                if (string.IsNullOrWhiteSpace(matchedPhone) && !string.IsNullOrWhiteSpace(cleanPhone))
                {
                    using var up = conn.CreateCommand();
                    up.Transaction = tx;
                    up.CommandText = "UPDATE customers SET phone=$p WHERE id=$id";
                    up.Parameters.AddWithValue("$p", cleanPhone);
                    up.Parameters.AddWithValue("$id", finalCustId.Value);
                    up.ExecuteNonQuery();
                }
            }
            else
            {
                using var ic = conn.CreateCommand();
                ic.Transaction = tx;
                ic.CommandText = "INSERT INTO customers (name, phone, address, dueBalance, totalPurchased, notes, createdAt) VALUES ($n,$p,'',0,0,'Auto-saved from POS prescription',$t); SELECT last_insert_rowid();";
                ic.Parameters.AddWithValue("$n", cleanName);
                ic.Parameters.AddWithValue("$p", cleanPhone);
                ic.Parameters.AddWithValue("$t", now);
                finalCustId = Convert.ToInt64(ic.ExecuteScalar());
                finalCustName = cleanName;
            }
        }

        if (dueAmount > 0 && finalCustId == null)
            throw new InvalidOperationException("Please enter or select a customer name to record credit/due amount.");

        var invoiceNo = GenerateInvoiceNo(conn, tx, "INV");
        var grossProfit = Math.Round(taxable - totalCost, 2);

        long saleId;
        using (var sc = conn.CreateCommand())
        {
            sc.Transaction = tx;
            sc.CommandText = @"INSERT INTO sales (invoiceNo, clientRequestId, customerId, customerName, subtotal, discountAmount, vatAmount, netTotal,
                               cashPaid, bkashPaid, nagadPaid, dueAmount, changeAmount, totalCost, grossProfit, status, createdBy, note, saleDate)
                               VALUES ($inv,$req,$cid,$cn,$sub,$dis,$vat,$net,$cash,$bk,$ng,$due,$chg,$cost,$prof,'COMPLETED',$by,$note,$dt);
                               SELECT last_insert_rowid();";
            sc.Parameters.AddWithValue("$inv", invoiceNo);
            sc.Parameters.AddWithValue("$req", clientRequestId);
            sc.Parameters.AddWithValue("$cid", (object?)finalCustId ?? DBNull.Value);
            sc.Parameters.AddWithValue("$cn", finalCustName);
            sc.Parameters.AddWithValue("$sub", Math.Round(subtotal, 2));
            sc.Parameters.AddWithValue("$dis", Math.Round(safeDiscount, 2));
            sc.Parameters.AddWithValue("$vat", vatAmount);
            sc.Parameters.AddWithValue("$net", netTotal);
            sc.Parameters.AddWithValue("$cash", Math.Round(netCashReceived, 2));
            sc.Parameters.AddWithValue("$bk", Math.Round(bkashPaid, 2));
            sc.Parameters.AddWithValue("$ng", Math.Round(nagadPaid, 2));
            sc.Parameters.AddWithValue("$due", dueAmount);
            sc.Parameters.AddWithValue("$chg", changeAmount);
            sc.Parameters.AddWithValue("$cost", Math.Round(totalCost, 2));
            sc.Parameters.AddWithValue("$prof", grossProfit);
            sc.Parameters.AddWithValue("$by", actor.DisplayName);
            sc.Parameters.AddWithValue("$note", note);
            sc.Parameters.AddWithValue("$dt", now);
            saleId = Convert.ToInt64(sc.ExecuteScalar());
        }

        var receiptItems = new List<SaleItem>();
        foreach (var (line, unitPrice, unitCost, lineTotal, lineProfit, newPacks, newLoose, unitTag) in resolvedLines)
        {
            using (var ub = conn.CreateCommand())
            {
                ub.Transaction = tx;
                ub.CommandText = "UPDATE batches SET availableQty=$p, loosePieces=$l WHERE id=$id";
                ub.Parameters.AddWithValue("$p", newPacks);
                ub.Parameters.AddWithValue("$l", newLoose);
                ub.Parameters.AddWithValue("$id", line.Batch.Id);
                ub.ExecuteNonQuery();
            }
            var saleUnit = string.IsNullOrWhiteSpace(line.SaleUnit) ? (line.IsPieceMode ? "UNIT" : "BOX") : line.SaleUnit.ToUpperInvariant();
            var rateMode = string.IsNullOrWhiteSpace(line.RateMode) ? "BATCH" : line.RateMode.ToUpperInvariant();
            using (var ic = conn.CreateCommand())
            {
                ic.Transaction = tx;
                ic.CommandText = @"INSERT INTO sale_items (saleId, medicineId, batchId, medicineName, batchNo, expiryDate, qty, returnedQty, unitPrice, unitCost, lineTotal, lineProfit, isPieceMode, pcsPerPack, doseNote, saleUnit, rateMode)
                                   VALUES ($sid,$mid,$bid,$mn,$bn,$ex,$q,0,$up,$uc,$lt,$lp,$pm,$ppp,$dn,$su,$rm)";
                ic.Parameters.AddWithValue("$sid", saleId);
                ic.Parameters.AddWithValue("$mid", line.Medicine.Id);
                ic.Parameters.AddWithValue("$bid", line.Batch.Id);
                ic.Parameters.AddWithValue("$mn", line.Medicine.BrandName);
                ic.Parameters.AddWithValue("$bn", line.Batch.BatchNo);
                ic.Parameters.AddWithValue("$ex", line.Batch.ExpiryDate);
                ic.Parameters.AddWithValue("$q", line.Qty);
                ic.Parameters.AddWithValue("$up", unitPrice);
                ic.Parameters.AddWithValue("$uc", unitCost);
                ic.Parameters.AddWithValue("$lt", lineTotal);
                ic.Parameters.AddWithValue("$lp", lineProfit);
                ic.Parameters.AddWithValue("$pm", saleUnit == "UNIT" ? 1 : 0);
                ic.Parameters.AddWithValue("$ppp", Math.Max(1, line.PcsPerPack));
                ic.Parameters.AddWithValue("$dn", line.DoseNote);
                ic.Parameters.AddWithValue("$su", saleUnit);
                ic.Parameters.AddWithValue("$rm", rateMode);
                ic.ExecuteNonQuery();
            }

            var reason = string.IsNullOrWhiteSpace(line.DoseNote)
                ? $"POS Sale {line.Qty} ({unitTag})"
                : $"POS Sale {line.Qty} ({unitTag}, {line.DoseNote})";
            InsertLedgerTx(conn, tx, line.Medicine.Id, line.Medicine.BrandName, line.Batch.Id, line.Batch.BatchNo,
                "SALE", -line.Qty, newPacks, invoiceNo, reason, actor.DisplayName);

            receiptItems.Add(new SaleItem
            {
                SaleId = saleId,
                MedicineId = line.Medicine.Id,
                BatchId = line.Batch.Id,
                MedicineName = line.Medicine.BrandName,
                BatchNo = line.Batch.BatchNo,
                ExpiryDate = line.Batch.ExpiryDate,
                Qty = line.Qty,
                UnitPrice = unitPrice,
                UnitCost = unitCost,
                LineTotal = lineTotal,
                LineProfit = lineProfit,
                IsPieceMode = saleUnit == "UNIT",
                PcsPerPack = Math.Max(1, line.PcsPerPack),
                DoseNote = line.DoseNote,
                SaleUnit = saleUnit,
                RateMode = rateMode
            });
        }

        if (finalCustId.HasValue)
        {
            using var cc = conn.CreateCommand();
            cc.Transaction = tx;
            cc.CommandText = "UPDATE customers SET phone = CASE WHEN trim(phone)='' AND trim($p)!='' THEN $p ELSE phone END, dueBalance = dueBalance + $d, totalPurchased = totalPurchased + $n WHERE id=$id";
            cc.Parameters.AddWithValue("$p", cleanPhone);
            cc.Parameters.AddWithValue("$d", dueAmount);
            cc.Parameters.AddWithValue("$n", netTotal);
            cc.Parameters.AddWithValue("$id", finalCustId.Value);
            cc.ExecuteNonQuery();
        }

        if (netCashReceived > 0) InsertPaymentTx(conn, tx, "IN", "SALE", finalCustId, finalCustName, invoiceNo, netCashReceived, "CASH", "", actor.DisplayName, now);
        if (bkashPaid > 0) InsertPaymentTx(conn, tx, "IN", "SALE", finalCustId, finalCustName, invoiceNo, bkashPaid, "BKASH", "", actor.DisplayName, now);
        if (nagadPaid > 0) InsertPaymentTx(conn, tx, "IN", "SALE", finalCustId, finalCustName, invoiceNo, nagadPaid, "NAGAD", "", actor.DisplayName, now);

        tx.Commit();
        InsertAudit(actor, "POS_SALE", "SALE", $"Invoice {invoiceNo} • Net Tk {netTotal:0.00} • Due Tk {dueAmount:0.00}");

        return new SaleReceiptData
        {
            Sale = new Sale
            {
                Id = saleId,
                InvoiceNo = invoiceNo,
                ClientRequestId = clientRequestId,
                CustomerId = finalCustId,
                CustomerName = finalCustName,
                Subtotal = Math.Round(subtotal, 2),
                DiscountAmount = Math.Round(safeDiscount, 2),
                VatAmount = vatAmount,
                NetTotal = netTotal,
                CashPaid = Math.Round(netCashReceived, 2),
                BkashPaid = Math.Round(bkashPaid, 2),
                NagadPaid = Math.Round(nagadPaid, 2),
                DueAmount = dueAmount,
                ChangeAmount = changeAmount,
                TotalCost = Math.Round(totalCost, 2),
                GrossProfit = grossProfit,
                Status = "COMPLETED",
                CreatedBy = actor.DisplayName,
                Note = note,
                SaleDate = now
            },
            Items = receiptItems
        };
    }

    public List<Sale> GetSales()
    {
        var list = new List<Sale>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"SELECT id, invoiceNo, clientRequestId, customerId, customerName, subtotal, discountAmount, vatAmount, netTotal,
                            cashPaid, bkashPaid, nagadPaid, dueAmount, changeAmount, totalCost, grossProfit, status, createdBy, note, saleDate
                            FROM sales ORDER BY saleDate DESC";
        using var r = cmd.ExecuteReader();
        while (r.Read()) list.Add(ReadSale(r));
        return list;
    }

    public SaleReceiptData GetReceiptForSale(long saleId)
    {
        using var conn = _db.OpenConnection();
        Sale sale;
        using (var cmd = conn.CreateCommand())
        {
            cmd.CommandText = @"SELECT id, invoiceNo, clientRequestId, customerId, customerName, subtotal, discountAmount, vatAmount, netTotal,
                                cashPaid, bkashPaid, nagadPaid, dueAmount, changeAmount, totalCost, grossProfit, status, createdBy, note, saleDate
                                FROM sales WHERE id=$id LIMIT 1";
            cmd.Parameters.AddWithValue("$id", saleId);
            using var r = cmd.ExecuteReader();
            if (!r.Read()) throw new InvalidOperationException("Sale not found.");
            sale = ReadSale(r);
        }

        var items = new List<SaleItem>();
        using (var cmd = conn.CreateCommand())
        {
            cmd.CommandText = @"SELECT id, saleId, medicineId, batchId, medicineName, batchNo, expiryDate, qty, returnedQty, unitPrice, unitCost, lineTotal, lineProfit, isPieceMode, pcsPerPack, doseNote, saleUnit, rateMode
                                FROM sale_items WHERE saleId=$id";
            cmd.Parameters.AddWithValue("$id", saleId);
            using var r = cmd.ExecuteReader();
            while (r.Read())
            {
                items.Add(new SaleItem
                {
                    Id = r.GetInt64(0),
                    SaleId = r.GetInt64(1),
                    MedicineId = r.GetInt64(2),
                    BatchId = r.GetInt64(3),
                    MedicineName = r.GetString(4),
                    BatchNo = r.GetString(5),
                    ExpiryDate = r.GetString(6),
                    Qty = r.GetInt32(7),
                    ReturnedQty = r.GetInt32(8),
                    UnitPrice = r.GetDouble(9),
                    UnitCost = r.GetDouble(10),
                    LineTotal = r.GetDouble(11),
                    LineProfit = r.GetDouble(12),
                    IsPieceMode = r.GetInt32(13) == 1,
                    PcsPerPack = r.GetInt32(14),
                    DoseNote = r.GetString(15),
                    SaleUnit = r.IsDBNull(16) ? "" : r.GetString(16),
                    RateMode = r.IsDBNull(17) || string.IsNullOrWhiteSpace(r.GetString(17)) ? "BATCH" : r.GetString(17)
                });
            }
        }
        return new SaleReceiptData { Sale = sale, Items = items };
    }

    public void ProcessFullReturn(Sale sale, UserAccount actor)
    {
        if (sale.Status == "RETURNED") throw new InvalidOperationException("Invoice is already returned.");
        var receipt = GetReceiptForSale(sale.Id);

        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        foreach (var item in receipt.Items)
        {
            var rem = item.Qty - item.ReturnedQty;
            if (rem <= 0) continue;

            int curPacks, curLoose;
            using (var bc = conn.CreateCommand())
            {
                bc.Transaction = tx;
                bc.CommandText = "SELECT availableQty, loosePieces FROM batches WHERE id=$id LIMIT 1";
                bc.Parameters.AddWithValue("$id", item.BatchId);
                using var r = bc.ExecuteReader();
                if (!r.Read()) continue;
                curPacks = r.GetInt32(0);
                curLoose = r.GetInt32(1);
            }

            var ppp = Math.Max(1, item.PcsPerPack);
            string stripPacking = "";
            using (var mc = conn.CreateCommand())
            {
                mc.Transaction = tx;
                mc.CommandText = "SELECT stripPacking FROM medicines WHERE id=$id LIMIT 1";
                mc.Parameters.AddWithValue("$id", item.MedicineId);
                stripPacking = mc.ExecuteScalar()?.ToString() ?? "";
            }
            var mult = PharmacyHelpers.SaleUnitMultiplier(item.SaleUnit, item.IsPieceMode, ppp, stripPacking);
            var addPcs = rem * mult;
            var newTotalPcs = curPacks * ppp + curLoose + addPcs;
            var newPacks = PharmacyHelpers.FloorDiv(newTotalPcs, ppp);
            var newLoose = PharmacyHelpers.FloorMod(newTotalPcs, ppp);

            using (var ub = conn.CreateCommand())
            {
                ub.Transaction = tx;
                ub.CommandText = "UPDATE batches SET availableQty=$p, loosePieces=$l WHERE id=$id";
                ub.Parameters.AddWithValue("$p", newPacks);
                ub.Parameters.AddWithValue("$l", newLoose);
                ub.Parameters.AddWithValue("$id", item.BatchId);
                ub.ExecuteNonQuery();
            }
            using (var ui = conn.CreateCommand())
            {
                ui.Transaction = tx;
                ui.CommandText = "UPDATE sale_items SET returnedQty=qty WHERE id=$id";
                ui.Parameters.AddWithValue("$id", item.Id);
                ui.ExecuteNonQuery();
            }
            var tag = string.IsNullOrWhiteSpace(item.SaleUnit) ? (item.IsPieceMode ? "pc" : "pack") : item.SaleUnit.ToLowerInvariant();
            InsertLedgerTx(conn, tx, item.MedicineId, item.MedicineName, item.BatchId, item.BatchNo, "RETURN",
                rem, newPacks, sale.InvoiceNo, $"Sales return ({tag})", actor.DisplayName);
        }

        using (var us = conn.CreateCommand())
        {
            us.Transaction = tx;
            us.CommandText = "UPDATE sales SET status='RETURNED' WHERE id=$id";
            us.Parameters.AddWithValue("$id", sale.Id);
            us.ExecuteNonQuery();
        }
        if (sale.CustomerId.HasValue && sale.DueAmount > 0)
        {
            using var uc = conn.CreateCommand();
            uc.Transaction = tx;
            uc.CommandText = "UPDATE customers SET dueBalance = MAX(0, dueBalance - $d) WHERE id=$id";
            uc.Parameters.AddWithValue("$d", sale.DueAmount);
            uc.Parameters.AddWithValue("$id", sale.CustomerId.Value);
            uc.ExecuteNonQuery();
        }

        var refunded = sale.CashPaid + sale.BkashPaid + sale.NagadPaid;
        if (refunded > 0)
            InsertPaymentTx(conn, tx, "OUT", "REFUND", sale.CustomerId, $"Return {sale.InvoiceNo}", sale.InvoiceNo, refunded, "CASH", "Full invoice return", actor.DisplayName, PharmacyHelpers.NowMs());

        tx.Commit();
        InsertAudit(actor, "SALES_RETURN", "SALE", $"Returned invoice {sale.InvoiceNo} (Refund Tk {refunded:0.00})");
    }

    private static Sale ReadSale(SqliteDataReader r) => new()
    {
        Id = r.GetInt64(0),
        InvoiceNo = r.GetString(1),
        ClientRequestId = r.GetString(2),
        CustomerId = r.IsDBNull(3) ? null : r.GetInt64(3),
        CustomerName = r.GetString(4),
        Subtotal = r.GetDouble(5),
        DiscountAmount = r.GetDouble(6),
        VatAmount = r.GetDouble(7),
        NetTotal = r.GetDouble(8),
        CashPaid = r.GetDouble(9),
        BkashPaid = r.GetDouble(10),
        NagadPaid = r.GetDouble(11),
        DueAmount = r.GetDouble(12),
        ChangeAmount = r.GetDouble(13),
        TotalCost = r.GetDouble(14),
        GrossProfit = r.GetDouble(15),
        Status = r.GetString(16),
        CreatedBy = r.GetString(17),
        Note = r.GetString(18),
        SaleDate = r.GetInt64(19)
    };

    // ─── Purchases ────────────────────────────────────────────────
    public List<Purchase> GetPurchases()
    {
        var list = new List<Purchase>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, invoiceNo, supplierId, supplierName, totalAmount, paidAmount, dueAmount, paymentMethod, note, discountAmount, status, createdBy, purchaseDate FROM purchases ORDER BY purchaseDate DESC";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new Purchase
            {
                Id = r.GetInt64(0),
                InvoiceNo = r.GetString(1),
                SupplierId = r.GetInt64(2),
                SupplierName = r.GetString(3),
                TotalAmount = r.GetDouble(4),
                PaidAmount = r.GetDouble(5),
                DueAmount = r.GetDouble(6),
                PaymentMethod = r.GetString(7),
                Note = r.GetString(8),
                DiscountAmount = r.IsDBNull(9) ? 0.0 : r.GetDouble(9),
                Status = r.IsDBNull(10) || string.IsNullOrWhiteSpace(r.GetString(10)) ? "COMPLETED" : r.GetString(10),
                CreatedBy = r.GetString(11),
                PurchaseDate = r.GetInt64(12)
            });
        }
        return list;
    }

    public void RecordPurchase(Supplier supplier, Medicine med, string batchNo, string mfgDate, string expiryDate,
        int qty, int unitsPerBox, double buyPrice, double mrp, double sellPrice, double wholesalePrice,
        double discountAmount, double paidAmount, string method, UserAccount actor)
    {
        var safeUpb = Math.Max(1, unitsPerBox);
        var safeDiscount = Math.Max(0, discountAmount);
        var gross = buyPrice * qty;
        var total = Math.Max(0, Math.Round(gross - safeDiscount, 2));
        var paid = Math.Max(0, Math.Min(paidAmount, total));
        var due = Math.Round(total - paid, 2);
        var effectiveMrp = mrp > 0 ? mrp : sellPrice;
        var now = PharmacyHelpers.NowMs();

        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        var poNo = GenerateInvoiceNo(conn, tx, "PO");

        long poId;
        using (var pc = conn.CreateCommand())
        {
            pc.Transaction = tx;
            pc.CommandText = @"INSERT INTO purchases (invoiceNo, supplierId, supplierName, totalAmount, paidAmount, dueAmount, paymentMethod, note, discountAmount, status, createdBy, purchaseDate)
                               VALUES ($inv,$sid,$sn,$tot,$pd,$due,$m,'',$disc,'COMPLETED',$by,$dt); SELECT last_insert_rowid();";
            pc.Parameters.AddWithValue("$inv", poNo);
            pc.Parameters.AddWithValue("$sid", supplier.Id);
            pc.Parameters.AddWithValue("$sn", supplier.Name);
            pc.Parameters.AddWithValue("$tot", total);
            pc.Parameters.AddWithValue("$pd", paid);
            pc.Parameters.AddWithValue("$due", due);
            pc.Parameters.AddWithValue("$m", method);
            pc.Parameters.AddWithValue("$disc", safeDiscount);
            pc.Parameters.AddWithValue("$by", actor.DisplayName);
            pc.Parameters.AddWithValue("$dt", now);
            poId = Convert.ToInt64(pc.ExecuteScalar());
        }

        using (var pi = conn.CreateCommand())
        {
            pi.Transaction = tx;
            pi.CommandText = @"INSERT INTO purchase_items (purchaseId, medicineId, medicineName, batchNo, mfgDate, expiryDate, qty, purchasePrice, sellingPrice, wholesalePrice, lineTotal, unitsPerBox, mrp, returnedQty)
                               VALUES ($pid,$mid,$mn,$bn,$mf,$ex,$q,$pp,$sp,$wp,$lt,$upb,$mrp,0)";
            pi.Parameters.AddWithValue("$pid", poId);
            pi.Parameters.AddWithValue("$mid", med.Id);
            pi.Parameters.AddWithValue("$mn", med.BrandName);
            pi.Parameters.AddWithValue("$bn", batchNo.Trim());
            pi.Parameters.AddWithValue("$mf", mfgDate.Trim());
            pi.Parameters.AddWithValue("$ex", expiryDate.Trim());
            pi.Parameters.AddWithValue("$q", qty);
            pi.Parameters.AddWithValue("$pp", buyPrice);
            pi.Parameters.AddWithValue("$sp", sellPrice);
            pi.Parameters.AddWithValue("$wp", wholesalePrice);
            pi.Parameters.AddWithValue("$lt", gross);
            pi.Parameters.AddWithValue("$upb", safeUpb);
            pi.Parameters.AddWithValue("$mrp", effectiveMrp);
            pi.ExecuteNonQuery();
        }

        long batchId;
        using (var bc = conn.CreateCommand())
        {
            bc.Transaction = tx;
            bc.CommandText = @"INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, supplierId, mrp, createdAt)
                               VALUES ($m,$bn,$mf,$ex,$pp,$sp,$wp,$q,0,$iq,$sup,$mrp,$t); SELECT last_insert_rowid();";
            bc.Parameters.AddWithValue("$m", med.Id);
            bc.Parameters.AddWithValue("$bn", batchNo.Trim());
            bc.Parameters.AddWithValue("$mf", mfgDate.Trim());
            bc.Parameters.AddWithValue("$ex", expiryDate.Trim());
            bc.Parameters.AddWithValue("$pp", buyPrice);
            bc.Parameters.AddWithValue("$sp", sellPrice);
            bc.Parameters.AddWithValue("$wp", wholesalePrice);
            bc.Parameters.AddWithValue("$q", qty);
            bc.Parameters.AddWithValue("$iq", qty);
            bc.Parameters.AddWithValue("$sup", supplier.Id);
            bc.Parameters.AddWithValue("$mrp", effectiveMrp);
            bc.Parameters.AddWithValue("$t", now);
            batchId = Convert.ToInt64(bc.ExecuteScalar());
        }

        using (var us = conn.CreateCommand())
        {
            us.Transaction = tx;
            us.CommandText = "UPDATE suppliers SET payableBalance = payableBalance + $d, totalSupplied = totalSupplied + $tot WHERE id=$id";
            us.Parameters.AddWithValue("$d", due);
            us.Parameters.AddWithValue("$tot", total);
            us.Parameters.AddWithValue("$id", supplier.Id);
            us.ExecuteNonQuery();
        }

        if (paid > 0) InsertPaymentTx(conn, tx, "OUT", "PURCHASE", supplier.Id, supplier.Name, poNo, paid, method, "Purchase payment", actor.DisplayName, now);
        InsertLedgerTx(conn, tx, med.Id, med.BrandName, batchId, batchNo, "PURCHASE", qty, qty, poNo, $"Purchase from {supplier.Name} ({safeUpb}/box)", actor.DisplayName);

        tx.Commit();
        InsertAudit(actor, "RECORD_PURCHASE", "PURCHASE", $"{poNo} • {med.BrandName} x{qty} box ({safeUpb}/box) • Net Tk {total:0.00}");
    }

    public void ProcessPurchaseReturn(Purchase purchase, string reason, UserAccount actor)
    {
        if (purchase.Status.Equals("RETURNED", StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Purchase invoice is already returned.");

        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();

        var items = new List<(long id, long medId, string medName, string batchNo, int qty, int returnedQty)>();
        using (var ic = conn.CreateCommand())
        {
            ic.Transaction = tx;
            ic.CommandText = "SELECT id, medicineId, medicineName, batchNo, qty, returnedQty FROM purchase_items WHERE purchaseId=$pid";
            ic.Parameters.AddWithValue("$pid", purchase.Id);
            using var r = ic.ExecuteReader();
            while (r.Read())
                items.Add((r.GetInt64(0), r.GetInt64(1), r.GetString(2), r.GetString(3), r.GetInt32(4), r.IsDBNull(5) ? 0 : r.GetInt32(5)));
        }

        foreach (var item in items)
        {
            var rem = item.qty - item.returnedQty;
            if (rem <= 0) continue;

            long batchId = 0;
            int availQty = 0;
            using (var bc = conn.CreateCommand())
            {
                bc.Transaction = tx;
                bc.CommandText = "SELECT id, availableQty FROM batches WHERE medicineId=$m AND batchNo=$bn LIMIT 1";
                bc.Parameters.AddWithValue("$m", item.medId);
                bc.Parameters.AddWithValue("$bn", item.batchNo);
                using var r = bc.ExecuteReader();
                if (r.Read()) { batchId = r.GetInt64(0); availQty = r.GetInt32(1); }
            }

            if (batchId > 0)
            {
                var newQty = Math.Max(0, availQty - rem);
                using (var ub = conn.CreateCommand())
                {
                    ub.Transaction = tx;
                    ub.CommandText = "UPDATE batches SET availableQty=$q WHERE id=$id";
                    ub.Parameters.AddWithValue("$q", newQty);
                    ub.Parameters.AddWithValue("$id", batchId);
                    ub.ExecuteNonQuery();
                }
                var ledgerReason = string.IsNullOrWhiteSpace(reason) ? "Purchase return to supplier" : $"Purchase return: {reason}";
                InsertLedgerTx(conn, tx, item.medId, item.medName, batchId, item.batchNo, "PURCHASE_RETURN",
                    -rem, newQty, purchase.InvoiceNo, ledgerReason, actor.DisplayName);
            }

            using (var ui = conn.CreateCommand())
            {
                ui.Transaction = tx;
                ui.CommandText = "UPDATE purchase_items SET returnedQty=qty WHERE id=$id";
                ui.Parameters.AddWithValue("$id", item.id);
                ui.ExecuteNonQuery();
            }
        }

        using (var up = conn.CreateCommand())
        {
            up.Transaction = tx;
            up.CommandText = "UPDATE purchases SET status='RETURNED' WHERE id=$id";
            up.Parameters.AddWithValue("$id", purchase.Id);
            up.ExecuteNonQuery();
        }

        using (var us = conn.CreateCommand())
        {
            us.Transaction = tx;
            us.CommandText = "UPDATE suppliers SET payableBalance = MAX(0, payableBalance - $d), totalSupplied = MAX(0, totalSupplied - $t) WHERE id=$id";
            us.Parameters.AddWithValue("$d", purchase.DueAmount);
            us.Parameters.AddWithValue("$t", purchase.TotalAmount);
            us.Parameters.AddWithValue("$id", purchase.SupplierId);
            us.ExecuteNonQuery();
        }

        if (purchase.PaidAmount > 0)
        {
            InsertPaymentTx(conn, tx, "IN", "SUPPLIER", purchase.SupplierId, purchase.SupplierName,
                purchase.InvoiceNo, purchase.PaidAmount, purchase.PaymentMethod,
                string.IsNullOrWhiteSpace(reason) ? "Purchase return refund" : reason,
                actor.DisplayName, PharmacyHelpers.NowMs());
        }

        tx.Commit();
        InsertAudit(actor, "PURCHASE_RETURN", "PURCHASE", $"Returned purchase {purchase.InvoiceNo} • Refund Tk {purchase.PaidAmount:0.00}");
    }

    // ─── Customers & Suppliers ────────────────────────────────────
    public List<Customer> GetCustomers()
    {
        var list = new List<Customer>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, name, phone, address, dueBalance, totalPurchased, notes, createdAt FROM customers ORDER BY name COLLATE NOCASE";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new Customer
            {
                Id = r.GetInt64(0),
                Name = r.GetString(1),
                Phone = r.GetString(2),
                Address = r.GetString(3),
                DueBalance = r.GetDouble(4),
                TotalPurchased = r.GetDouble(5),
                Notes = r.GetString(6),
                CreatedAt = r.GetInt64(7)
            });
        }
        return list;
    }

    public void SaveCustomer(string name, string phone, string address, UserAccount actor)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "INSERT INTO customers (name, phone, address, dueBalance, totalPurchased, notes, createdAt) VALUES ($n,$p,$a,0,0,'',$t)";
        cmd.Parameters.AddWithValue("$n", name.Trim());
        cmd.Parameters.AddWithValue("$p", phone.Trim());
        cmd.Parameters.AddWithValue("$a", address.Trim());
        cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
        cmd.ExecuteNonQuery();
        InsertAudit(actor, "ADD_CUSTOMER", "CUSTOMER", $"Added customer {name}");
    }

    public void CollectCustomerDue(Customer c, double amount, string method, UserAccount actor)
    {
        if (amount <= 0) return;
        var applied = Math.Min(amount, c.DueBalance);
        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        using (var cmd = conn.CreateCommand())
        {
            cmd.Transaction = tx;
            cmd.CommandText = "UPDATE customers SET dueBalance = MAX(0, dueBalance - $a) WHERE id=$id";
            cmd.Parameters.AddWithValue("$a", applied);
            cmd.Parameters.AddWithValue("$id", c.Id);
            cmd.ExecuteNonQuery();
        }
        InsertPaymentTx(conn, tx, "IN", "CUSTOMER", c.Id, c.Name, "DUE-RCV", applied, method, "Due collection", actor.DisplayName, PharmacyHelpers.NowMs());
        tx.Commit();
        InsertAudit(actor, "COLLECT_DUE", "CUSTOMER", $"Collected Tk {applied:0.00} from {c.Name} via {method}");
    }

    public List<Supplier> GetSuppliers()
    {
        var list = new List<Supplier>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, name, company, phone, address, payableBalance, totalSupplied, createdAt FROM suppliers ORDER BY name COLLATE NOCASE";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new Supplier
            {
                Id = r.GetInt64(0),
                Name = r.GetString(1),
                Company = r.GetString(2),
                Phone = r.GetString(3),
                Address = r.GetString(4),
                PayableBalance = r.GetDouble(5),
                TotalSupplied = r.GetDouble(6),
                CreatedAt = r.GetInt64(7)
            });
        }
        return list;
    }

    public void SaveSupplier(string name, string company, string phone, string address, UserAccount actor)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "INSERT INTO suppliers (name, company, phone, address, payableBalance, totalSupplied, createdAt) VALUES ($n,$c,$p,$a,0,0,$t)";
        cmd.Parameters.AddWithValue("$n", name.Trim());
        cmd.Parameters.AddWithValue("$c", company.Trim());
        cmd.Parameters.AddWithValue("$p", phone.Trim());
        cmd.Parameters.AddWithValue("$a", address.Trim());
        cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
        cmd.ExecuteNonQuery();
        InsertAudit(actor, "ADD_SUPPLIER", "SUPPLIER", $"Added supplier {name}");
    }

    public void PaySupplierDue(Supplier s, double amount, string method, UserAccount actor)
    {
        if (amount <= 0) return;
        var applied = Math.Min(amount, s.PayableBalance);
        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        using (var cmd = conn.CreateCommand())
        {
            cmd.Transaction = tx;
            cmd.CommandText = "UPDATE suppliers SET payableBalance = MAX(0, payableBalance - $a) WHERE id=$id";
            cmd.Parameters.AddWithValue("$a", applied);
            cmd.Parameters.AddWithValue("$id", s.Id);
            cmd.ExecuteNonQuery();
        }
        InsertPaymentTx(conn, tx, "OUT", "SUPPLIER", s.Id, s.Name, "SUP-PAY", applied, method, "Supplier payment", actor.DisplayName, PharmacyHelpers.NowMs());
        tx.Commit();
        InsertAudit(actor, "PAY_SUPPLIER", "SUPPLIER", $"Paid Tk {applied:0.00} to {s.Name} via {method}");
    }

    // ─── Expenses, Payments, Ledger, Audit ────────────────────────
    public List<Expense> GetExpenses()
    {
        var list = new List<Expense>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, title, category, amount, paymentMethod, notes, createdBy, expenseDate FROM expenses ORDER BY expenseDate DESC";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new Expense
            {
                Id = r.GetInt64(0),
                Title = r.GetString(1),
                Category = r.GetString(2),
                Amount = r.GetDouble(3),
                PaymentMethod = r.GetString(4),
                Notes = r.GetString(5),
                CreatedBy = r.GetString(6),
                ExpenseDate = r.GetInt64(7)
            });
        }
        return list;
    }

    public void AddExpense(string title, string category, double amount, string method, string notes, UserAccount actor)
    {
        var now = PharmacyHelpers.NowMs();
        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        using (var cmd = conn.CreateCommand())
        {
            cmd.Transaction = tx;
            cmd.CommandText = "INSERT INTO expenses (title, category, amount, paymentMethod, notes, createdBy, expenseDate) VALUES ($t,$c,$a,$m,$n,$by,$dt)";
            cmd.Parameters.AddWithValue("$t", title.Trim());
            cmd.Parameters.AddWithValue("$c", category.Trim());
            cmd.Parameters.AddWithValue("$a", amount);
            cmd.Parameters.AddWithValue("$m", method);
            cmd.Parameters.AddWithValue("$n", notes.Trim());
            cmd.Parameters.AddWithValue("$by", actor.DisplayName);
            cmd.Parameters.AddWithValue("$dt", now);
            cmd.ExecuteNonQuery();
        }
        InsertPaymentTx(conn, tx, "OUT", "EXPENSE", null, title, "EXP", amount, method, notes, actor.DisplayName, now);
        tx.Commit();
        InsertAudit(actor, "ADD_EXPENSE", "EXPENSE", $"{title} ({category}) Tk {amount:0.00}");
    }

    public List<PaymentRecord> GetPayments()
    {
        var list = new List<PaymentRecord>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, direction, partyType, partyId, partyName, refNo, amount, method, note, createdBy, paymentDate FROM payments ORDER BY paymentDate DESC LIMIT 200";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new PaymentRecord
            {
                Id = r.GetInt64(0),
                Direction = r.GetString(1),
                PartyType = r.GetString(2),
                PartyId = r.IsDBNull(3) ? null : r.GetInt64(3),
                PartyName = r.GetString(4),
                RefNo = r.GetString(5),
                Amount = r.GetDouble(6),
                Method = r.GetString(7),
                Note = r.GetString(8),
                CreatedBy = r.GetString(9),
                PaymentDate = r.GetInt64(10)
            });
        }
        return list;
    }

    public List<StockLedgerEntry> GetStockLedger()
    {
        var list = new List<StockLedgerEntry>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, medicineId, medicineName, batchId, batchNo, changeType, qtyChange, balanceAfter, refNo, reason, createdBy, timestamp FROM stock_ledger ORDER BY timestamp DESC LIMIT 200";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new StockLedgerEntry
            {
                Id = r.GetInt64(0),
                MedicineId = r.GetInt64(1),
                MedicineName = r.GetString(2),
                BatchId = r.GetInt64(3),
                BatchNo = r.GetString(4),
                ChangeType = r.GetString(5),
                QtyChange = r.GetInt32(6),
                BalanceAfter = r.GetInt32(7),
                RefNo = r.GetString(8),
                Reason = r.GetString(9),
                CreatedBy = r.GetString(10),
                Timestamp = r.GetInt64(11)
            });
        }
        return list;
    }

    public List<AuditLog> GetAuditLogs()
    {
        var list = new List<AuditLog>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, actorName, actorRole, action, entityType, details, timestamp FROM audit_logs ORDER BY timestamp DESC LIMIT 250";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new AuditLog
            {
                Id = r.GetInt64(0),
                ActorName = r.GetString(1),
                ActorRole = r.GetString(2),
                Action = r.GetString(3),
                EntityType = r.GetString(4),
                Details = r.GetString(5),
                Timestamp = r.GetInt64(6)
            });
        }
        return list;
    }

    // ─── Financials & Reports ─────────────────────────────────────
    public FinancialSummary GetFinancialSummary(DateTime fromLocal)
    {
        var fromMs = new DateTimeOffset(fromLocal).ToUnixTimeMilliseconds();
        var sales = GetSales().Where(s => s.SaleDate >= fromMs && s.Status != "RETURNED").ToList();
        var purchases = GetPurchases().Where(p => p.PurchaseDate >= fromMs && !p.Status.Equals("RETURNED", StringComparison.OrdinalIgnoreCase)).ToList();
        var expenses = GetExpenses().Where(e => e.ExpenseDate >= fromMs).ToList();

        var grossProfit = sales.Sum(s => s.GrossProfit);
        var expTotal = expenses.Sum(e => e.Amount);
        return new FinancialSummary
        {
            GrossSales = sales.Sum(s => s.NetTotal),
            PurchasesTotal = purchases.Sum(p => p.TotalAmount),
            ExpensesTotal = expTotal,
            GrossProfit = grossProfit,
            NetProfit = grossProfit - expTotal,
            CashCollected = sales.Sum(s => s.CashPaid),
            BkashCollected = sales.Sum(s => s.BkashPaid),
            NagadCollected = sales.Sum(s => s.NagadPaid),
            CreditDueIssued = sales.Sum(s => s.DueAmount)
        };
    }

    public double GetClosingCashBalance(double openingCash)
    {
        var todayMs = new DateTimeOffset(DateTime.Today).ToUnixTimeMilliseconds();
        var payments = GetPayments().Where(p => p.PaymentDate >= todayMs && p.Method == "CASH");
        var cashIn = payments.Where(p => p.Direction == "IN").Sum(p => p.Amount);
        var cashOut = payments.Where(p => p.Direction == "OUT").Sum(p => p.Amount);
        return openingCash + cashIn - cashOut;
    }

    public double GetTotalStockValue()
    {
        double sum = 0;
        foreach (var m in GetMedicinesWithStock())
        {
            var ppp = Math.Max(1, m.PcsPerPack);
            foreach (var b in m.Batches.Where(b => !b.IsExpired))
                sum += b.PurchasePrice * (b.AvailableQty + (double)b.LoosePieces / ppp);
        }
        return sum;
    }

    // ─── JSON Backup ──────────────────────────────────────────────
    public string ExportBackupJson()
    {
        var payload = new
        {
            exportedAt = DateTime.UtcNow.ToString("O"),
            settings = LoadSettings(),
            medicines = GetMedicinesWithStock().Select(m => m.Medicine).ToList(),
            batches = GetMedicinesWithStock().SelectMany(m => m.Batches).ToList(),
            customers = GetCustomers(),
            suppliers = GetSuppliers(),
            sales = GetSales(),
            purchases = GetPurchases(),
            expenses = GetExpenses()
        };
        return JsonSerializer.Serialize(payload, new JsonSerializerOptions { WriteIndented = true });
    }

    public void InsertAudit(UserAccount actor, string action, string entityType, string details, bool syncToCloud = true)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = "INSERT INTO audit_logs (actorName, actorRole, action, entityType, details, timestamp) VALUES ($an,$ar,$ac,$et,$d,$t)";
        cmd.Parameters.AddWithValue("$an", actor.DisplayName);
        cmd.Parameters.AddWithValue("$ar", actor.Role);
        cmd.Parameters.AddWithValue("$ac", action);
        cmd.Parameters.AddWithValue("$et", entityType);
        cmd.Parameters.AddWithValue("$d", details);
        cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
        cmd.ExecuteNonQuery();
        if (syncToCloud && !action.Equals("SIGN_IN", StringComparison.OrdinalIgnoreCase) && !action.Equals("SIGN_OUT", StringComparison.OrdinalIgnoreCase))
            App.SyncService?.SchedulePush();
    }

    // ─── Firebase Realtime Database Sync Snapshot ─────────────────
    public CloudSyncSnapshot BuildCloudSnapshot(string deviceId, long nowMs)
    {
        var medsWithStock = GetMedicinesWithStock();
        var s = LoadSettings();
        var snap = new CloudSyncSnapshot
        {
            Settings = new PharmacySettingsDto
            {
                PharmacyName = s.PharmacyName,
                PharmacyAddress = s.PharmacyAddress,
                PharmacyPhone = s.PharmacyPhone,
                LicenseNo = s.LicenseNo,
                ReceiptFooter = s.ReceiptFooter,
                DefaultVatPercent = s.DefaultVatPercent,
                ThermalWidthMm = s.ThermalWidthMm,
                OpeningCashBalance = s.OpeningCashBalance,
                Language = s.Language,
                ThemeMode = s.ThemeMode
            },
            Users = GetUsers().ToDictionary(u => u.Id.ToString(), u => new UserAccountDto
            {
                Id = u.Id, Username = u.Username, DisplayName = u.DisplayName, Email = u.Email,
                Role = u.Role, PasswordHash = u.PasswordHash, Active = u.Active, CreatedAt = u.CreatedAt
            }),
            Medicines = medsWithStock.Select(m => m.Medicine).ToDictionary(m => m.Id.ToString(), m => new MedicineDto
            {
                Id = m.Id, BrandName = m.BrandName, GenericName = m.GenericName, Manufacturer = m.Manufacturer,
                Category = m.Category, DosageForm = m.DosageForm, Strength = m.Strength, Barcode = m.Barcode,
                UnitLabel = m.UnitLabel, MinStockAlert = m.MinStockAlert, VatPercent = m.VatPercent,
                RackNo = m.RackNo, BoxPacking = m.BoxPacking, UnitsPerBox = m.UnitsPerBox,
                StripPacking = m.StripPacking, FixedSaleRate = m.FixedSaleRate, Status = m.Status,
                CreatedAt = m.CreatedAt
            }),
            Batches = medsWithStock.SelectMany(m => m.Batches).ToDictionary(b => b.Id.ToString(), b => new BatchDto
            {
                Id = b.Id, MedicineId = b.MedicineId, BatchNo = b.BatchNo, MfgDate = b.MfgDate,
                ExpiryDate = b.ExpiryDate, PurchasePrice = b.PurchasePrice, SellingPrice = b.SellingPrice,
                WholesalePrice = b.WholesalePrice, AvailableQty = b.AvailableQty, LoosePieces = b.LoosePieces,
                InitialQty = b.InitialQty, SupplierId = b.SupplierId, Mrp = b.Mrp, CreatedAt = b.CreatedAt
            }),
            Customers = GetCustomers().ToDictionary(c => c.Id.ToString(), c => new CustomerDto
            {
                Id = c.Id, Name = c.Name, Phone = c.Phone, Address = c.Address,
                DueBalance = c.DueBalance, TotalPurchased = c.TotalPurchased, Notes = c.Notes, CreatedAt = c.CreatedAt
            }),
            Suppliers = GetSuppliers().ToDictionary(x => x.Id.ToString(), x => new SupplierDto
            {
                Id = x.Id, Name = x.Name, Company = x.Company, Phone = x.Phone, Address = x.Address,
                PayableBalance = x.PayableBalance, TotalSupplied = x.TotalSupplied, CreatedAt = x.CreatedAt
            }),
            Sales = GetSales().ToDictionary(x => x.Id.ToString(), x => new SaleDto
            {
                Id = x.Id, InvoiceNo = x.InvoiceNo, ClientRequestId = x.ClientRequestId, CustomerId = x.CustomerId,
                CustomerName = x.CustomerName, Subtotal = x.Subtotal, DiscountAmount = x.DiscountAmount,
                VatAmount = x.VatAmount, NetTotal = x.NetTotal, CashPaid = x.CashPaid, BkashPaid = x.BkashPaid,
                NagadPaid = x.NagadPaid, DueAmount = x.DueAmount, ChangeAmount = x.ChangeAmount,
                TotalCost = x.TotalCost, GrossProfit = x.GrossProfit, Status = x.Status, CreatedBy = x.CreatedBy,
                Note = x.Note, SaleDate = x.SaleDate
            }),
            SaleItems = GetAllSaleItems().ToDictionary(x => x.Id.ToString(), x => new SaleItemDto
            {
                Id = x.Id, SaleId = x.SaleId, MedicineId = x.MedicineId, BatchId = x.BatchId,
                MedicineName = x.MedicineName, BatchNo = x.BatchNo, ExpiryDate = x.ExpiryDate,
                Qty = x.Qty, ReturnedQty = x.ReturnedQty, UnitPrice = x.UnitPrice, UnitCost = x.UnitCost,
                LineTotal = x.LineTotal, LineProfit = x.LineProfit, IsPieceMode = x.IsPieceMode,
                PcsPerPack = x.PcsPerPack, DoseNote = x.DoseNote, SaleUnit = x.SaleUnit, RateMode = x.RateMode
            }),
            Purchases = GetPurchases().ToDictionary(x => x.Id.ToString(), x => new PurchaseDto
            {
                Id = x.Id, InvoiceNo = x.InvoiceNo, SupplierId = x.SupplierId, SupplierName = x.SupplierName,
                TotalAmount = x.TotalAmount, PaidAmount = x.PaidAmount, DueAmount = x.DueAmount,
                PaymentMethod = x.PaymentMethod, Note = x.Note, DiscountAmount = x.DiscountAmount,
                Status = x.Status, CreatedBy = x.CreatedBy, PurchaseDate = x.PurchaseDate
            }),
            PurchaseItems = GetAllPurchaseItems().ToDictionary(x => x.Id.ToString(), x => x),
            Expenses = GetExpenses().ToDictionary(x => x.Id.ToString(), x => new ExpenseDto
            {
                Id = x.Id, Title = x.Title, Category = x.Category, Amount = x.Amount,
                PaymentMethod = x.PaymentMethod, Notes = x.Notes, CreatedBy = x.CreatedBy, ExpenseDate = x.ExpenseDate
            }),
            Payments = GetPayments().ToDictionary(x => x.Id.ToString(), x => new PaymentDto
            {
                Id = x.Id, Direction = x.Direction, PartyType = x.PartyType, PartyId = x.PartyId,
                PartyName = x.PartyName, RefNo = x.RefNo, Amount = x.Amount, Method = x.Method,
                Note = x.Note, CreatedBy = x.CreatedBy, PaymentDate = x.PaymentDate
            }),
            StockLedger = GetStockLedger().ToDictionary(x => x.Id.ToString(), x => new StockLedgerDto
            {
                Id = x.Id, MedicineId = x.MedicineId, MedicineName = x.MedicineName, BatchId = x.BatchId,
                BatchNo = x.BatchNo, ChangeType = x.ChangeType, QtyChange = x.QtyChange,
                BalanceAfter = x.BalanceAfter, RefNo = x.RefNo, Reason = x.Reason, CreatedBy = x.CreatedBy,
                Timestamp = x.Timestamp
            }),
            AuditLogs = GetAuditLogs().ToDictionary(x => x.Id.ToString(), x => new AuditLogDto
            {
                Id = x.Id, ActorName = x.ActorName, ActorRole = x.ActorRole, Action = x.Action,
                EntityType = x.EntityType, Details = x.Details, Timestamp = x.Timestamp
            }),
            SyncMeta = new SyncMetaDto
            {
                LastUpdatedAt = nowMs,
                LastUpdatedBy = deviceId,
                Platform = "WINDOWS"
            }
        };
        return snap;
    }

    private List<SaleItem> GetAllSaleItems()
    {
        var list = new List<SaleItem>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"SELECT id, saleId, medicineId, batchId, medicineName, batchNo, expiryDate, qty, returnedQty, unitPrice, unitCost, lineTotal, lineProfit, isPieceMode, pcsPerPack, doseNote, saleUnit, rateMode FROM sale_items";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new SaleItem
            {
                Id = r.GetInt64(0), SaleId = r.GetInt64(1), MedicineId = r.GetInt64(2), BatchId = r.GetInt64(3),
                MedicineName = r.GetString(4), BatchNo = r.GetString(5), ExpiryDate = r.GetString(6),
                Qty = r.GetInt32(7), ReturnedQty = r.GetInt32(8), UnitPrice = r.GetDouble(9),
                UnitCost = r.GetDouble(10), LineTotal = r.GetDouble(11), LineProfit = r.GetDouble(12),
                IsPieceMode = r.GetInt32(13) == 1, PcsPerPack = r.GetInt32(14), DoseNote = r.GetString(15),
                SaleUnit = r.IsDBNull(16) ? "" : r.GetString(16),
                RateMode = r.IsDBNull(17) || string.IsNullOrWhiteSpace(r.GetString(17)) ? "BATCH" : r.GetString(17)
            });
        }
        return list;
    }

    private List<PurchaseItemDto> GetAllPurchaseItems()
    {
        var list = new List<PurchaseItemDto>();
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = @"SELECT id, purchaseId, medicineId, medicineName, batchNo, mfgDate, expiryDate, qty, purchasePrice, sellingPrice, wholesalePrice, lineTotal, unitsPerBox, mrp, returnedQty FROM purchase_items";
        using var r = cmd.ExecuteReader();
        while (r.Read())
        {
            list.Add(new PurchaseItemDto
            {
                Id = r.GetInt64(0), PurchaseId = r.GetInt64(1), MedicineId = r.GetInt64(2),
                MedicineName = r.GetString(3), BatchNo = r.GetString(4), MfgDate = r.GetString(5),
                ExpiryDate = r.GetString(6), Qty = r.GetInt32(7), PurchasePrice = r.GetDouble(8),
                SellingPrice = r.GetDouble(9), WholesalePrice = r.GetDouble(10), LineTotal = r.GetDouble(11),
                UnitsPerBox = r.IsDBNull(12) ? 1 : Math.Max(1, r.GetInt32(12)),
                Mrp = r.IsDBNull(13) ? 0.0 : r.GetDouble(13),
                ReturnedQty = r.IsDBNull(14) ? 0 : r.GetInt32(14)
            });
        }
        return list;
    }

    public void ClearLocalBusinessData()
    {
        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        void Exec(string sql)
        {
            using var c = conn.CreateCommand();
            c.Transaction = tx;
            c.CommandText = sql;
            c.ExecuteNonQuery();
        }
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
        tx.Commit();
    }

    public void ApplyCloudSnapshot(CloudSyncSnapshot snap, bool reconcileDeletes = true)
    {
        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();

        void Exec(string sql, params (string name, object? val)[] args)
        {
            using var c = conn.CreateCommand();
            c.Transaction = tx;
            c.CommandText = sql;
            foreach (var (name, val) in args)
                c.Parameters.AddWithValue(name, val ?? DBNull.Value);
            c.ExecuteNonQuery();
        }

        if (reconcileDeletes)
        {
            // Atomic mirror of Firebase RTDB: removes records/collections deleted in Firebase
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
        }

        // Never wipe users if remote node is empty (prevents locking out Super Admin)
        if (snap.Users is { Count: > 0 })
        {
            var validUsers = snap.Users.Values
                .Where(u => u.Id > 0 && !string.IsNullOrWhiteSpace(u.Username))
                .GroupBy(u => u.Username.Trim().ToLowerInvariant())
                .Select(g => g.First())
                .ToList();
            if (validUsers.Count > 0)
            {
                if (reconcileDeletes) Exec("DELETE FROM users");
                foreach (var u in validUsers)
                    Exec(@"INSERT OR REPLACE INTO users (id, username, displayName, email, role, passwordHash, active, createdAt)
                           VALUES ($id,$u,$d,$e,$r,$p,$a,$t)",
                        ("$id", u.Id), ("$u", u.Username.Trim()), ("$d", u.DisplayName ?? u.Username), ("$e", u.Email ?? ""),
                        ("$r", u.Role ?? "SALES_STAFF"), ("$p", u.PasswordHash ?? ""), ("$a", u.Active ? 1 : 0), ("$t", u.CreatedAt));
            }
        }

        if (snap.Customers != null)
            foreach (var c in snap.Customers.Values.Where(x => x.Id > 0 && !string.IsNullOrWhiteSpace(x.Name)))
                Exec(@"INSERT OR REPLACE INTO customers (id, name, phone, address, dueBalance, totalPurchased, notes, createdAt)
                       VALUES ($id,$n,$p,$a,$d,$tp,$nt,$t)",
                    ("$id", c.Id), ("$n", c.Name), ("$p", c.Phone ?? ""), ("$a", c.Address ?? ""),
                    ("$d", c.DueBalance), ("$tp", c.TotalPurchased), ("$nt", c.Notes ?? ""), ("$t", c.CreatedAt));

        if (snap.Suppliers != null)
            foreach (var s in snap.Suppliers.Values.Where(x => x.Id > 0 && !string.IsNullOrWhiteSpace(x.Name)))
                Exec(@"INSERT OR REPLACE INTO suppliers (id, name, company, phone, address, payableBalance, totalSupplied, createdAt)
                       VALUES ($id,$n,$c,$p,$a,$pb,$ts,$t)",
                    ("$id", s.Id), ("$n", s.Name), ("$c", s.Company ?? ""), ("$p", s.Phone ?? ""),
                    ("$a", s.Address ?? ""), ("$pb", s.PayableBalance), ("$ts", s.TotalSupplied), ("$t", s.CreatedAt));

        if (snap.Medicines != null)
            foreach (var m in snap.Medicines.Values.Where(x => x.Id > 0 && !string.IsNullOrWhiteSpace(x.BrandName)))
                Exec(@"INSERT OR REPLACE INTO medicines (id, brandName, genericName, manufacturer, category, dosageForm, strength, barcode, unitLabel, minStockAlert, vatPercent, rackNo, boxPacking, unitsPerBox, stripPacking, fixedSaleRate, status, createdAt)
                       VALUES ($id,$b,$g,$mf,$c,$df,$st,$bc,$ul,$ms,$vp,$rk,$bp,$upb,$sp,$fsr,$stat,$t)",
                    ("$id", m.Id), ("$b", m.BrandName), ("$g", m.GenericName ?? ""), ("$mf", m.Manufacturer ?? ""),
                    ("$c", m.Category ?? ""), ("$df", m.DosageForm ?? "Tablet"), ("$st", m.Strength ?? ""), ("$bc", m.Barcode ?? ""),
                    ("$ul", m.UnitLabel ?? "Strip (10)"), ("$ms", m.MinStockAlert), ("$vp", m.VatPercent), ("$rk", m.RackNo ?? ""),
                    ("$bp", m.BoxPacking ?? ""), ("$upb", m.UnitsPerBox > 0 ? m.UnitsPerBox : PharmacyHelpers.ParsePcsPerPack(m.UnitLabel ?? "Strip (10)")),
                    ("$sp", m.StripPacking ?? ""), ("$fsr", m.FixedSaleRate),
                    ("$stat", string.IsNullOrWhiteSpace(m.Status) ? "ACTIVE" : m.Status), ("$t", m.CreatedAt));

        if (snap.Batches != null)
            foreach (var b in snap.Batches.Values.Where(x => x.Id > 0))
                Exec(@"INSERT OR REPLACE INTO batches (id, medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, supplierId, mrp, createdAt)
                       VALUES ($id,$m,$bn,$mf,$ex,$pp,$sp,$wp,$aq,$lp,$iq,$sid,$mrp,$t)",
                    ("$id", b.Id), ("$m", b.MedicineId), ("$bn", b.BatchNo ?? ""), ("$mf", b.MfgDate ?? ""),
                    ("$ex", b.ExpiryDate ?? ""), ("$pp", b.PurchasePrice), ("$sp", b.SellingPrice), ("$wp", b.WholesalePrice),
                    ("$aq", b.AvailableQty), ("$lp", b.LoosePieces), ("$iq", b.InitialQty), ("$sid", b.SupplierId),
                    ("$mrp", b.Mrp > 0 ? b.Mrp : b.SellingPrice), ("$t", b.CreatedAt));

        if (snap.Sales != null)
        {
            var uniqueSales = snap.Sales.Values
                .Where(x => x.Id > 0 && !string.IsNullOrWhiteSpace(x.InvoiceNo))
                .GroupBy(x => x.InvoiceNo.Trim())
                .Select(g => g.First())
                .GroupBy(x => string.IsNullOrWhiteSpace(x.ClientRequestId) ? x.InvoiceNo.Trim() : x.ClientRequestId.Trim())
                .Select(g => g.First());
            foreach (var x in uniqueSales)
                Exec(@"INSERT OR REPLACE INTO sales (id, invoiceNo, clientRequestId, customerId, customerName, subtotal, discountAmount, vatAmount, netTotal, cashPaid, bkashPaid, nagadPaid, dueAmount, changeAmount, totalCost, grossProfit, status, createdBy, note, saleDate)
                       VALUES ($id,$inv,$req,$cid,$cn,$sub,$dis,$vat,$net,$cash,$bk,$ng,$due,$chg,$cost,$prof,$st,$by,$nt,$dt)",
                    ("$id", x.Id), ("$inv", x.InvoiceNo.Trim()),
                    ("$req", string.IsNullOrWhiteSpace(x.ClientRequestId) ? x.InvoiceNo.Trim() : x.ClientRequestId.Trim()),
                    ("$cid", x.CustomerId), ("$cn", x.CustomerName ?? "Walk-in Customer"), ("$sub", x.Subtotal),
                    ("$dis", x.DiscountAmount), ("$vat", x.VatAmount), ("$net", x.NetTotal),
                    ("$cash", x.CashPaid), ("$bk", x.BkashPaid), ("$ng", x.NagadPaid),
                    ("$due", x.DueAmount), ("$chg", x.ChangeAmount), ("$cost", x.TotalCost), ("$prof", x.GrossProfit),
                    ("$st", string.IsNullOrWhiteSpace(x.Status) ? "COMPLETED" : x.Status), ("$by", x.CreatedBy ?? ""), ("$nt", x.Note ?? ""), ("$dt", x.SaleDate));
        }

        if (snap.SaleItems != null)
            foreach (var x in snap.SaleItems.Values.Where(x => x.Id > 0))
                Exec(@"INSERT OR REPLACE INTO sale_items (id, saleId, medicineId, batchId, medicineName, batchNo, expiryDate, qty, returnedQty, unitPrice, unitCost, lineTotal, lineProfit, isPieceMode, pcsPerPack, doseNote, saleUnit, rateMode)
                       VALUES ($id,$sid,$mid,$bid,$mn,$bn,$ex,$q,$rq,$up,$uc,$lt,$lp,$pm,$ppp,$dn,$su,$rm)",
                    ("$id", x.Id), ("$sid", x.SaleId), ("$mid", x.MedicineId), ("$bid", x.BatchId),
                    ("$mn", x.MedicineName ?? ""), ("$bn", x.BatchNo ?? ""), ("$ex", x.ExpiryDate ?? ""), ("$q", x.Qty),
                    ("$rq", x.ReturnedQty), ("$up", x.UnitPrice), ("$uc", x.UnitCost), ("$lt", x.LineTotal),
                    ("$lp", x.LineProfit), ("$pm", x.IsPieceMode ? 1 : 0), ("$ppp", Math.Max(1, x.PcsPerPack)),
                    ("$dn", x.DoseNote ?? ""), ("$su", x.SaleUnit ?? ""), ("$rm", string.IsNullOrWhiteSpace(x.RateMode) ? "BATCH" : x.RateMode));

        if (snap.Purchases != null)
        {
            var uniquePurchases = snap.Purchases.Values
                .Where(x => x.Id > 0 && !string.IsNullOrWhiteSpace(x.InvoiceNo))
                .GroupBy(x => x.InvoiceNo.Trim())
                .Select(g => g.First());
            foreach (var x in uniquePurchases)
                Exec(@"INSERT OR REPLACE INTO purchases (id, invoiceNo, supplierId, supplierName, totalAmount, paidAmount, dueAmount, paymentMethod, note, discountAmount, status, createdBy, purchaseDate)
                       VALUES ($id,$inv,$sid,$sn,$tot,$pd,$due,$pm,$nt,$disc,$stat,$by,$dt)",
                    ("$id", x.Id), ("$inv", x.InvoiceNo.Trim()), ("$sid", x.SupplierId), ("$sn", x.SupplierName ?? ""),
                    ("$tot", x.TotalAmount), ("$pd", x.PaidAmount), ("$due", x.DueAmount),
                    ("$pm", x.PaymentMethod ?? "CASH"), ("$nt", x.Note ?? ""), ("$disc", x.DiscountAmount),
                    ("$stat", string.IsNullOrWhiteSpace(x.Status) ? "COMPLETED" : x.Status), ("$by", x.CreatedBy ?? ""), ("$dt", x.PurchaseDate));
        }

        if (snap.PurchaseItems != null)
            foreach (var x in snap.PurchaseItems.Values.Where(x => x.Id > 0))
                Exec(@"INSERT OR REPLACE INTO purchase_items (id, purchaseId, medicineId, medicineName, batchNo, mfgDate, expiryDate, qty, purchasePrice, sellingPrice, wholesalePrice, lineTotal, unitsPerBox, mrp, returnedQty)
                       VALUES ($id,$pid,$mid,$mn,$bn,$mf,$ex,$q,$pp,$sp,$wp,$lt,$upb,$mrp,$rq)",
                    ("$id", x.Id), ("$pid", x.PurchaseId), ("$mid", x.MedicineId), ("$mn", x.MedicineName ?? ""),
                    ("$bn", x.BatchNo ?? ""), ("$mf", x.MfgDate ?? ""), ("$ex", x.ExpiryDate ?? ""), ("$q", x.Qty),
                    ("$pp", x.PurchasePrice), ("$sp", x.SellingPrice), ("$wp", x.WholesalePrice), ("$lt", x.LineTotal),
                    ("$upb", Math.Max(1, x.UnitsPerBox)), ("$mrp", x.Mrp > 0 ? x.Mrp : x.SellingPrice), ("$rq", x.ReturnedQty));

        if (snap.Expenses != null)
            foreach (var x in snap.Expenses.Values.Where(x => x.Id > 0))
                Exec(@"INSERT OR REPLACE INTO expenses (id, title, category, amount, paymentMethod, notes, createdBy, expenseDate)
                       VALUES ($id,$ti,$c,$a,$pm,$nt,$by,$dt)",
                    ("$id", x.Id), ("$ti", x.Title ?? ""), ("$c", x.Category ?? "General"), ("$a", x.Amount),
                    ("$pm", x.PaymentMethod ?? "CASH"), ("$nt", x.Notes ?? ""), ("$by", x.CreatedBy ?? ""), ("$dt", x.ExpenseDate));

        if (snap.Payments != null)
            foreach (var x in snap.Payments.Values.Where(x => x.Id > 0))
                Exec(@"INSERT OR REPLACE INTO payments (id, direction, partyType, partyId, partyName, refNo, amount, method, note, createdBy, paymentDate)
                       VALUES ($id,$d,$pt,$pid,$pn,$rn,$a,$m,$nt,$by,$dt)",
                    ("$id", x.Id), ("$d", x.Direction ?? "IN"), ("$pt", x.PartyType ?? "SALE"), ("$pid", x.PartyId),
                    ("$pn", x.PartyName ?? ""), ("$rn", x.RefNo ?? ""), ("$a", x.Amount), ("$m", x.Method ?? "CASH"),
                    ("$nt", x.Note ?? ""), ("$by", x.CreatedBy ?? ""), ("$dt", x.PaymentDate));

        if (snap.StockLedger != null)
            foreach (var x in snap.StockLedger.Values.Where(x => x.Id > 0))
                Exec(@"INSERT OR REPLACE INTO stock_ledger (id, medicineId, medicineName, batchId, batchNo, changeType, qtyChange, balanceAfter, refNo, reason, createdBy, timestamp)
                       VALUES ($id,$mid,$mn,$bid,$bn,$ct,$qc,$ba,$rn,$rs,$by,$t)",
                    ("$id", x.Id), ("$mid", x.MedicineId), ("$mn", x.MedicineName ?? ""), ("$bid", x.BatchId),
                    ("$bn", x.BatchNo ?? ""), ("$ct", x.ChangeType ?? ""), ("$qc", x.QtyChange), ("$ba", x.BalanceAfter),
                    ("$rn", x.RefNo ?? ""), ("$rs", x.Reason ?? ""), ("$by", x.CreatedBy ?? ""), ("$t", x.Timestamp));

        if (snap.AuditLogs != null)
            foreach (var x in snap.AuditLogs.Values.Where(x => x.Id > 0))
                Exec(@"INSERT OR REPLACE INTO audit_logs (id, actorName, actorRole, action, entityType, details, timestamp)
                       VALUES ($id,$an,$ar,$ac,$et,$d,$t)",
                    ("$id", x.Id), ("$an", x.ActorName ?? ""), ("$ar", x.ActorRole ?? ""), ("$ac", x.Action ?? ""),
                    ("$et", x.EntityType ?? ""), ("$d", x.Details ?? ""), ("$t", x.Timestamp));

        if (snap.Settings != null)
            Exec(@"UPDATE settings SET pharmacyName=$n, pharmacyAddress=$a, pharmacyPhone=$p, licenseNo=$l, receiptFooter=$f,
                   defaultVatPercent=$v, thermalWidthMm=$w, openingCashBalance=$o WHERE id=1",
                ("$n", snap.Settings.PharmacyName ?? "MediDesk Pharmacy"), ("$a", snap.Settings.PharmacyAddress ?? ""),
                ("$p", snap.Settings.PharmacyPhone ?? ""), ("$l", snap.Settings.LicenseNo ?? ""),
                ("$f", snap.Settings.ReceiptFooter ?? "Thank you for visiting."), ("$v", snap.Settings.DefaultVatPercent),
                ("$w", snap.Settings.ThermalWidthMm == 58 ? 58 : 80), ("$o", snap.Settings.OpeningCashBalance));

        tx.Commit();
    }

    private static void InsertLedgerTx(SqliteConnection conn, SqliteTransaction tx, long medId, string medName,
        long batchId, string batchNo, string changeType, int qtyChange, int balanceAfter, string refNo, string reason, string createdBy)
    {
        using var cmd = conn.CreateCommand();
        cmd.Transaction = tx;
        cmd.CommandText = @"INSERT INTO stock_ledger (medicineId, medicineName, batchId, batchNo, changeType, qtyChange, balanceAfter, refNo, reason, createdBy, timestamp)
                            VALUES ($m,$mn,$b,$bn,$ct,$qc,$ba,$rn,$rs,$cb,$t)";
        cmd.Parameters.AddWithValue("$m", medId);
        cmd.Parameters.AddWithValue("$mn", medName);
        cmd.Parameters.AddWithValue("$b", batchId);
        cmd.Parameters.AddWithValue("$bn", batchNo);
        cmd.Parameters.AddWithValue("$ct", changeType);
        cmd.Parameters.AddWithValue("$qc", qtyChange);
        cmd.Parameters.AddWithValue("$ba", balanceAfter);
        cmd.Parameters.AddWithValue("$rn", refNo);
        cmd.Parameters.AddWithValue("$rs", reason);
        cmd.Parameters.AddWithValue("$cb", createdBy);
        cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
        cmd.ExecuteNonQuery();
    }

    private static void InsertPaymentTx(SqliteConnection conn, SqliteTransaction tx, string direction, string partyType,
        long? partyId, string partyName, string refNo, double amount, string method, string note, string createdBy, long ts)
    {
        using var cmd = conn.CreateCommand();
        cmd.Transaction = tx;
        cmd.CommandText = @"INSERT INTO payments (direction, partyType, partyId, partyName, refNo, amount, method, note, createdBy, paymentDate)
                            VALUES ($d,$pt,$pid,$pn,$rn,$a,$m,$n,$cb,$t)";
        cmd.Parameters.AddWithValue("$d", direction);
        cmd.Parameters.AddWithValue("$pt", partyType);
        cmd.Parameters.AddWithValue("$pid", (object?)partyId ?? DBNull.Value);
        cmd.Parameters.AddWithValue("$pn", partyName);
        cmd.Parameters.AddWithValue("$rn", refNo);
        cmd.Parameters.AddWithValue("$a", amount);
        cmd.Parameters.AddWithValue("$m", method);
        cmd.Parameters.AddWithValue("$n", note);
        cmd.Parameters.AddWithValue("$cb", createdBy);
        cmd.Parameters.AddWithValue("$t", ts);
        cmd.ExecuteNonQuery();
    }

    private static string GenerateInvoiceNo(SqliteConnection conn, SqliteTransaction tx, string prefix)
    {
        var table = prefix == "PO" ? "purchases" : "sales";
        using var cmd = conn.CreateCommand();
        cmd.Transaction = tx;
        cmd.CommandText = $"SELECT COUNT(*) FROM {table}";
        var next = Convert.ToInt64(cmd.ExecuteScalar()) + 1001;
        return $"{prefix}-{next}";
    }
}
