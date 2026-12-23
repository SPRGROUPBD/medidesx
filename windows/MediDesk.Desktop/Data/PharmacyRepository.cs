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
    }

    // ─── Medicines & Batches ──────────────────────────────────────
    public List<MedicineWithStock> GetMedicinesWithStock()
    {
        var meds = new List<Medicine>();
        var batches = new List<MedicineBatch>();
        using var conn = _db.OpenConnection();

        using (var cmd = conn.CreateCommand())
        {
            cmd.CommandText = "SELECT id, brandName, genericName, manufacturer, category, dosageForm, strength, barcode, unitLabel, minStockAlert, vatPercent, createdAt FROM medicines ORDER BY brandName COLLATE NOCASE";
            using var r = cmd.ExecuteReader();
            while (r.Read())
            {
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
                    UnitLabel = r.GetString(8),
                    MinStockAlert = r.GetInt32(9),
                    VatPercent = r.GetDouble(10),
                    CreatedAt = r.GetInt64(11)
                });
            }
        }

        using (var cmd = conn.CreateCommand())
        {
            cmd.CommandText = "SELECT id, medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, supplierId, createdAt FROM batches ORDER BY expiryDate";
            using var r = cmd.ExecuteReader();
            while (r.Read())
            {
                batches.Add(new MedicineBatch
                {
                    Id = r.GetInt64(0),
                    MedicineId = r.GetInt64(1),
                    BatchNo = r.GetString(2),
                    MfgDate = r.GetString(3),
                    ExpiryDate = r.GetString(4),
                    PurchasePrice = r.GetDouble(5),
                    SellingPrice = r.GetDouble(6),
                    WholesalePrice = r.GetDouble(7),
                    AvailableQty = r.GetInt32(8),
                    LoosePieces = r.GetInt32(9),
                    InitialQty = r.GetInt32(10),
                    SupplierId = r.IsDBNull(11) ? null : r.GetInt64(11),
                    CreatedAt = r.GetInt64(12)
                });
            }
        }

        var lookup = batches.GroupBy(b => b.MedicineId).ToDictionary(g => g.Key, g => g.ToList());
        return meds.Select(m => new MedicineWithStock
        {
            Medicine = m,
            Batches = lookup.TryGetValue(m.Id, out var bl) ? bl : new List<MedicineBatch>()
        }).ToList();
    }

    public long SaveMedicine(Medicine med, UserAccount actor)
    {
        using var conn = _db.OpenConnection();
        using var cmd = conn.CreateCommand();
        if (med.Id == 0)
        {
            cmd.CommandText = @"INSERT INTO medicines (brandName, genericName, manufacturer, category, dosageForm, strength, barcode, unitLabel, minStockAlert, vatPercent, createdAt)
                                VALUES ($b,$g,$m,$c,$df,$st,$bc,$ul,$ms,$vp,$t); SELECT last_insert_rowid();";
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
            cmd.Parameters.AddWithValue("$t", PharmacyHelpers.NowMs());
            var id = Convert.ToInt64(cmd.ExecuteScalar());
            InsertAudit(actor, "ADD_MEDICINE", "MEDICINE", $"Added {med.BrandName} ({med.GenericName})");
            return id;
        }
        else
        {
            cmd.CommandText = @"UPDATE medicines SET brandName=$b, genericName=$g, manufacturer=$m, category=$c, dosageForm=$df, strength=$st,
                                barcode=$bc, unitLabel=$ul, minStockAlert=$ms, vatPercent=$vp WHERE id=$id";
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
            cmd.Parameters.AddWithValue("$id", med.Id);
            cmd.ExecuteNonQuery();
            InsertAudit(actor, "UPDATE_MEDICINE", "MEDICINE", $"Updated {med.BrandName}");
            return med.Id;
        }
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
            cmd.CommandText = @"INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, createdAt)
                                VALUES ($m,$bn,$mf,$ex,$pp,$sp,$wp,$q,0,$iq,$t); SELECT last_insert_rowid();";
            cmd.Parameters.AddWithValue("$m", medicineId);
            cmd.Parameters.AddWithValue("$bn", batchNo.Trim());
            cmd.Parameters.AddWithValue("$mf", mfgDate.Trim());
            cmd.Parameters.AddWithValue("$ex", expiryDate.Trim());
            cmd.Parameters.AddWithValue("$pp", buyPrice);
            cmd.Parameters.AddWithValue("$sp", sellPrice);
            cmd.Parameters.AddWithValue("$wp", wholesalePrice);
            cmd.Parameters.AddWithValue("$q", qty);
            cmd.Parameters.AddWithValue("$iq", qty);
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

            if (PharmacyHelpers.IsExpired(expiryDate))
                throw new InvalidOperationException($"Batch {batchNo} ({line.Medicine.BrandName}) is EXPIRED and blocked from sale.");

            var ppp = Math.Max(1, line.PcsPerPack);
            var availTotalPcs = curPacks * ppp + curLoose;
            var deductPcs = line.IsPieceMode ? line.Qty : line.Qty * ppp;

            if (deductPcs > availTotalPcs && !(allowNegativeStock && RolePermissions.CanAllowNegativeStock(RolePermissions.Parse(actor.Role))))
                throw new InvalidOperationException($"Insufficient stock for {line.Medicine.BrandName} ({batchNo}). Available: {PharmacyHelpers.FormatStockSummary(curPacks, curLoose, ppp)}");

            var newTotalPcs = availTotalPcs - deductPcs;
            var newPacks = PharmacyHelpers.FloorDiv(newTotalPcs, ppp);
            var newLoose = PharmacyHelpers.FloorMod(newTotalPcs, ppp);

            var unitPrice = line.IsPieceMode ? sellingPrice / ppp : sellingPrice;
            var unitCost = line.IsPieceMode ? purchasePrice / ppp : purchasePrice;
            var lineTotal = unitPrice * line.Qty;
            var lineProfit = (unitPrice - unitCost) * line.Qty;

            subtotal += lineTotal;
            totalCost += unitCost * line.Qty;
            resolvedLines.Add((line, unitPrice, unitCost, lineTotal, lineProfit, newPacks, newLoose, line.IsPieceMode ? "pc" : "pack"));
        }

        var safeDiscount = Math.Max(0, Math.Min(discountAmount, subtotal));
        var taxable = Math.Max(0, subtotal - safeDiscount);
        var vatAmount = Math.Round(taxable * Math.Max(0, vatPercent) / 100.0, 2);
        var netTotal = Math.Round(taxable + vatAmount, 2);

        var totalPaid = Math.Max(0, cashPaid) + Math.Max(0, bkashPaid) + Math.Max(0, nagadPaid);
        var dueAmount = totalPaid < netTotal ? Math.Round(netTotal - totalPaid, 2) : 0.0;
        var changeAmount = totalPaid > netTotal ? Math.Round(totalPaid - netTotal, 2) : 0.0;
        var netCashReceived = Math.Max(0, cashPaid - changeAmount);

        if (dueAmount > 0 && customer == null)
            throw new InvalidOperationException("Please select a customer to record credit/due amount.");

        var invoiceNo = GenerateInvoiceNo(conn, tx, "INV");
        var now = PharmacyHelpers.NowMs();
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
            sc.Parameters.AddWithValue("$cid", (object?)customer?.Id ?? DBNull.Value);
            sc.Parameters.AddWithValue("$cn", customer?.Name ?? "Walk-in Customer");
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
            using (var ic = conn.CreateCommand())
            {
                ic.Transaction = tx;
                ic.CommandText = @"INSERT INTO sale_items (saleId, medicineId, batchId, medicineName, batchNo, expiryDate, qty, returnedQty, unitPrice, unitCost, lineTotal, lineProfit, isPieceMode, pcsPerPack, doseNote)
                                   VALUES ($sid,$mid,$bid,$mn,$bn,$ex,$q,0,$up,$uc,$lt,$lp,$pm,$ppp,$dn)";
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
                ic.Parameters.AddWithValue("$pm", line.IsPieceMode ? 1 : 0);
                ic.Parameters.AddWithValue("$ppp", Math.Max(1, line.PcsPerPack));
                ic.Parameters.AddWithValue("$dn", line.DoseNote);
                ic.ExecuteNonQuery();
            }

            var reason = string.IsNullOrWhiteSpace(line.DoseNote)
                ? $"POS Sale {line.Qty} {unitTag}"
                : $"POS Sale {line.Qty} {unitTag} ({line.DoseNote})";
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
                IsPieceMode = line.IsPieceMode,
                PcsPerPack = Math.Max(1, line.PcsPerPack),
                DoseNote = line.DoseNote
            });
        }

        if (customer != null)
        {
            using var cc = conn.CreateCommand();
            cc.Transaction = tx;
            cc.CommandText = "UPDATE customers SET dueBalance = dueBalance + $d, totalPurchased = totalPurchased + $n WHERE id=$id";
            cc.Parameters.AddWithValue("$d", dueAmount);
            cc.Parameters.AddWithValue("$n", netTotal);
            cc.Parameters.AddWithValue("$id", customer.Id);
            cc.ExecuteNonQuery();
        }

        if (netCashReceived > 0) InsertPaymentTx(conn, tx, "IN", "SALE", customer?.Id, $"Invoice {invoiceNo}", invoiceNo, netCashReceived, "CASH", "", actor.DisplayName, now);
        if (bkashPaid > 0) InsertPaymentTx(conn, tx, "IN", "SALE", customer?.Id, $"Invoice {invoiceNo}", invoiceNo, bkashPaid, "BKASH", "", actor.DisplayName, now);
        if (nagadPaid > 0) InsertPaymentTx(conn, tx, "IN", "SALE", customer?.Id, $"Invoice {invoiceNo}", invoiceNo, nagadPaid, "NAGAD", "", actor.DisplayName, now);

        tx.Commit();
        InsertAudit(actor, "POS_SALE", "SALE", $"Invoice {invoiceNo} • Net Tk {netTotal:0.00} • Due Tk {dueAmount:0.00}");

        return new SaleReceiptData
        {
            Sale = new Sale
            {
                Id = saleId,
                InvoiceNo = invoiceNo,
                ClientRequestId = clientRequestId,
                CustomerId = customer?.Id,
                CustomerName = customer?.Name ?? "Walk-in Customer",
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
            cmd.CommandText = @"SELECT id, saleId, medicineId, batchId, medicineName, batchNo, expiryDate, qty, returnedQty, unitPrice, unitCost, lineTotal, lineProfit, isPieceMode, pcsPerPack, doseNote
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
                    DoseNote = r.GetString(15)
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
            var addPcs = item.IsPieceMode ? rem : rem * ppp;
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
            InsertLedgerTx(conn, tx, item.MedicineId, item.MedicineName, item.BatchId, item.BatchNo, "RETURN",
                rem, newPacks, sale.InvoiceNo, $"Sales return ({(item.IsPieceMode ? "pc" : "pack")})", actor.DisplayName);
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
        cmd.CommandText = "SELECT id, invoiceNo, supplierId, supplierName, totalAmount, paidAmount, dueAmount, paymentMethod, note, createdBy, purchaseDate FROM purchases ORDER BY purchaseDate DESC";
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
                CreatedBy = r.GetString(9),
                PurchaseDate = r.GetInt64(10)
            });
        }
        return list;
    }

    public void RecordPurchase(Supplier supplier, Medicine med, string batchNo, string mfgDate, string expiryDate,
        int qty, double buyPrice, double sellPrice, double wholesalePrice, double paidAmount, string method, UserAccount actor)
    {
        var total = buyPrice * qty;
        var paid = Math.Max(0, Math.Min(paidAmount, total));
        var due = Math.Round(total - paid, 2);
        var now = PharmacyHelpers.NowMs();

        using var conn = _db.OpenConnection();
        using var tx = conn.BeginTransaction();
        var poNo = GenerateInvoiceNo(conn, tx, "PO");

        long poId;
        using (var pc = conn.CreateCommand())
        {
            pc.Transaction = tx;
            pc.CommandText = @"INSERT INTO purchases (invoiceNo, supplierId, supplierName, totalAmount, paidAmount, dueAmount, paymentMethod, note, createdBy, purchaseDate)
                               VALUES ($inv,$sid,$sn,$tot,$pd,$due,$m,'',$by,$dt); SELECT last_insert_rowid();";
            pc.Parameters.AddWithValue("$inv", poNo);
            pc.Parameters.AddWithValue("$sid", supplier.Id);
            pc.Parameters.AddWithValue("$sn", supplier.Name);
            pc.Parameters.AddWithValue("$tot", total);
            pc.Parameters.AddWithValue("$pd", paid);
            pc.Parameters.AddWithValue("$due", due);
            pc.Parameters.AddWithValue("$m", method);
            pc.Parameters.AddWithValue("$by", actor.DisplayName);
            pc.Parameters.AddWithValue("$dt", now);
            poId = Convert.ToInt64(pc.ExecuteScalar());
        }

        using (var pi = conn.CreateCommand())
        {
            pi.Transaction = tx;
            pi.CommandText = @"INSERT INTO purchase_items (purchaseId, medicineId, medicineName, batchNo, mfgDate, expiryDate, qty, purchasePrice, sellingPrice, wholesalePrice, lineTotal)
                               VALUES ($pid,$mid,$mn,$bn,$mf,$ex,$q,$pp,$sp,$wp,$lt)";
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
            pi.Parameters.AddWithValue("$lt", total);
            pi.ExecuteNonQuery();
        }

        long batchId;
        using (var bc = conn.CreateCommand())
        {
            bc.Transaction = tx;
            bc.CommandText = @"INSERT INTO batches (medicineId, batchNo, mfgDate, expiryDate, purchasePrice, sellingPrice, wholesalePrice, availableQty, loosePieces, initialQty, supplierId, createdAt)
                               VALUES ($m,$bn,$mf,$ex,$pp,$sp,$wp,$q,0,$iq,$sup,$t); SELECT last_insert_rowid();";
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
        InsertLedgerTx(conn, tx, med.Id, med.BrandName, batchId, batchNo, "PURCHASE", qty, qty, poNo, $"Purchase from {supplier.Name}", actor.DisplayName);

        tx.Commit();
        InsertAudit(actor, "RECORD_PURCHASE", "PURCHASE", $"{poNo} • {med.BrandName} x{qty} • Total Tk {total:0.00}");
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
        var purchases = GetPurchases().Where(p => p.PurchaseDate >= fromMs).ToList();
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

    public void InsertAudit(UserAccount actor, string action, string entityType, string details)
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
