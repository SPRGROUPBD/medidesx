using System.Text.RegularExpressions;

namespace MediDesk.Desktop.Models;

public class UserAccount
{
    public long Id { get; set; }
    public string Username { get; set; } = "";
    public string DisplayName { get; set; } = "";
    public string Email { get; set; } = "";
    public string Role { get; set; } = "SALES_STAFF";
    public string PasswordHash { get; set; } = "";
    public bool Active { get; set; } = true;
    public long CreatedAt { get; set; }
}

public class PharmacySettings
{
    public string PharmacyName { get; set; } = "MediDesk Pharmacy";
    public string PharmacyAddress { get; set; } = "House 12, Road 4, Dhanmondi, Dhaka";
    public string PharmacyPhone { get; set; } = "01711-000000";
    public string LicenseNo { get; set; } = "DC-2026-00481";
    public string ReceiptFooter { get; set; } = "Get well soon! Thank you for visiting.";
    public double DefaultVatPercent { get; set; } = 0.0;
    public int ThermalWidthMm { get; set; } = 80;
    public double OpeningCashBalance { get; set; } = 0.0;
    public string Language { get; set; } = "EN"; // EN, BN
    public string ThemeMode { get; set; } = "LIGHT"; // LIGHT, DARK
}

public class Medicine
{
    public long Id { get; set; }
    public string BrandName { get; set; } = "";
    public string GenericName { get; set; } = "";
    public string Manufacturer { get; set; } = "";
    public string Category { get; set; } = "";
    public string DosageForm { get; set; } = "Tablet";
    public string Strength { get; set; } = "";
    public string Barcode { get; set; } = "";
    public string UnitLabel { get; set; } = "Strip (10)";
    public int MinStockAlert { get; set; } = 15;
    public double VatPercent { get; set; }
    public string RackNo { get; set; } = "";
    public string BoxPacking { get; set; } = "";
    public int UnitsPerBox { get; set; } = 10;
    public string StripPacking { get; set; } = "";
    public double FixedSaleRate { get; set; }
    public string Status { get; set; } = "ACTIVE"; // ACTIVE, INACTIVE
    public long CreatedAt { get; set; }

    public int PcsPerPack => UnitsPerBox > 0 ? UnitsPerBox : PharmacyHelpers.ParsePcsPerPack(UnitLabel);
    public int StripSize => PharmacyHelpers.ParseStripSize(StripPacking);
    public bool IsActive => !Status.Equals("INACTIVE", StringComparison.OrdinalIgnoreCase);
    public double EffectiveFixedUnitRate(double fallbackBatchBoxPrice = 0)
    {
        if (FixedSaleRate > 0) return FixedSaleRate;
        var upb = Math.Max(1, PcsPerPack);
        return fallbackBatchBoxPrice > 0 ? fallbackBatchBoxPrice / upb : 0;
    }
    public override string ToString() => $"{BrandName} ({Strength})";
}

public class MedicineBatch
{
    public long Id { get; set; }
    public long MedicineId { get; set; }
    public string BatchNo { get; set; } = "";
    public string MfgDate { get; set; } = "";
    public string ExpiryDate { get; set; } = "";
    public double PurchasePrice { get; set; }
    public double SellingPrice { get; set; }
    public double WholesalePrice { get; set; }
    public int AvailableQty { get; set; }
    public int LoosePieces { get; set; }
    public int InitialQty { get; set; }
    public long? SupplierId { get; set; }
    public double Mrp { get; set; }
    public long CreatedAt { get; set; }

    public bool IsExpired => PharmacyHelpers.IsExpired(ExpiryDate);
    public bool IsNearExpiry => !IsExpired && PharmacyHelpers.IsNearExpiry(ExpiryDate);

    public int DisplayPcsPerPack { get; set; } = 1;
    public int TotalPieces(int pcsPerPack) => AvailableQty * Math.Max(1, pcsPerPack) + LoosePieces;
    public string FormatStock(int pcsPerPack) => PharmacyHelpers.FormatStockSummary(AvailableQty, LoosePieces, pcsPerPack);
    public double PerUnitBuyPrice => DisplayPcsPerPack > 1 ? PurchasePrice / DisplayPcsPerPack : PurchasePrice;
    public double PerUnitSellPrice => DisplayPcsPerPack > 1 ? SellingPrice / DisplayPcsPerPack : SellingPrice;
    public string UnitBuyDisplay => DisplayPcsPerPack > 1 ? $"Tk {PerUnitBuyPrice:0.00}/u" : $"Tk {PurchasePrice:0.00}";
    public string UnitSellDisplay => DisplayPcsPerPack > 1 ? $"Tk {PerUnitSellPrice:0.00}/u" : $"Tk {SellingPrice:0.00}";
}

public class MedicineWithStock
{
    public Medicine Medicine { get; set; } = new();
    public List<MedicineBatch> Batches { get; set; } = new();

    public string BrandName => Medicine.BrandName;
    public string GenericName => Medicine.GenericName;
    public string Manufacturer => Medicine.Manufacturer;
    public string Category => Medicine.Category;
    public string DosageForm => Medicine.DosageForm;
    public string Strength => Medicine.Strength;
    public string Barcode => Medicine.Barcode;
    public string UnitLabel => Medicine.UnitLabel;
    public string RackNo => Medicine.RackNo;
    public string BoxPacking => string.IsNullOrWhiteSpace(Medicine.BoxPacking) ? Medicine.UnitLabel : Medicine.BoxPacking;
    public int UnitsPerBox => Medicine.PcsPerPack;
    public string StripPacking => Medicine.StripPacking;
    public int PcsPerPack => Medicine.PcsPerPack;
    public string MedStatus => Medicine.Status;
    public bool IsActive => Medicine.IsActive;
    public double FixedSaleRate => Medicine.FixedSaleRate;

    public int TotalAvailablePacks => Batches.Where(b => !b.IsExpired).Sum(b => b.AvailableQty);
    public int TotalLoosePieces => Batches.Where(b => !b.IsExpired).Sum(b => b.LoosePieces);
    public int TotalAvailablePieces => Batches.Where(b => !b.IsExpired).Sum(b => b.TotalPieces(PcsPerPack));

    public string StockSummary => PharmacyHelpers.FormatStockSummary(TotalAvailablePacks, TotalLoosePieces, PcsPerPack);
    public string NearestExpiry => Batches.Where(b => !b.IsExpired && b.TotalPieces(PcsPerPack) > 0)
        .OrderBy(b => b.ExpiryDate).FirstOrDefault()?.ExpiryDate ?? "-";

    public double DefaultSellPrice => Batches.Where(b => !b.IsExpired)
        .OrderBy(b => b.ExpiryDate).FirstOrDefault()?.SellingPrice ?? Batches.FirstOrDefault()?.SellingPrice ?? 0;

    public double DefaultBuyPrice => Batches.Where(b => !b.IsExpired)
        .OrderBy(b => b.ExpiryDate).FirstOrDefault()?.PurchasePrice ?? Batches.FirstOrDefault()?.PurchasePrice ?? 0;

    public double PerUnitSellPrice => PcsPerPack > 1 ? DefaultSellPrice / PcsPerPack : DefaultSellPrice;
    public double EffectiveFixedUnitPrice => Medicine.EffectiveFixedUnitRate(DefaultSellPrice);
    public double PerUnitBuyPrice => PcsPerPack > 1 ? DefaultBuyPrice / PcsPerPack : DefaultBuyPrice;
    public string UnitRateDisplay => PcsPerPack > 1 ? $"Tk {PerUnitSellPrice:0.00}/u" : $"Tk {DefaultSellPrice:0.00}";
    public string FixedRateDisplay => EffectiveFixedUnitPrice > 0 ? $"Tk {EffectiveFixedUnitPrice:0.00}/u" : "-";
    public string BoxPriceDisplay => $"Tk {DefaultSellPrice:0.00}";

    public bool IsLowStock => TotalAvailablePacks < Medicine.MinStockAlert;
    public bool IsNearExpiry => Batches.Any(b => b.TotalPieces(PcsPerPack) > 0 && b.IsNearExpiry);
    public bool HasExpiredBatch => Batches.Any(b => b.TotalPieces(PcsPerPack) > 0 && b.IsExpired);

    public string StatusLabel
    {
        get
        {
            if (HasExpiredBatch) return "EXPIRED";
            if (IsNearExpiry) return "NEAR EXP";
            if (IsLowStock) return "LOW STOCK";
            return "OK";
        }
    }
}

public class Customer
{
    public long Id { get; set; }
    public string Name { get; set; } = "";
    public string Phone { get; set; } = "";
    public string Address { get; set; } = "";
    public double DueBalance { get; set; }
    public double TotalPurchased { get; set; }
    public string Notes { get; set; } = "";
    public long CreatedAt { get; set; }
    public override string ToString() => DueBalance > 0 ? $"{Name} (Due: Tk {DueBalance:0})" : Name;
}

public class Supplier
{
    public long Id { get; set; }
    public string Name { get; set; } = "";
    public string Company { get; set; } = "";
    public string Phone { get; set; } = "";
    public string Address { get; set; } = "";
    public double PayableBalance { get; set; }
    public double TotalSupplied { get; set; }
    public long CreatedAt { get; set; }
    public override string ToString() => $"{Name} ({Company})";
}

public class Sale
{
    public long Id { get; set; }
    public string InvoiceNo { get; set; } = "";
    public string ClientRequestId { get; set; } = "";
    public long? CustomerId { get; set; }
    public string CustomerName { get; set; } = "Walk-in Customer";
    public double Subtotal { get; set; }
    public double DiscountAmount { get; set; }
    public double VatAmount { get; set; }
    public double NetTotal { get; set; }
    public double CashPaid { get; set; }
    public double BkashPaid { get; set; }
    public double NagadPaid { get; set; }
    public double DueAmount { get; set; }
    public double ChangeAmount { get; set; }
    public double TotalCost { get; set; }
    public double GrossProfit { get; set; }
    public string Status { get; set; } = "COMPLETED";
    public string CreatedBy { get; set; } = "";
    public string Note { get; set; } = "";
    public long SaleDate { get; set; }

    public string SaleDateText => PharmacyHelpers.FormatDateTime(SaleDate);
}

public class SaleItem
{
    public long Id { get; set; }
    public long SaleId { get; set; }
    public long MedicineId { get; set; }
    public long BatchId { get; set; }
    public string MedicineName { get; set; } = "";
    public string BatchNo { get; set; } = "";
    public string ExpiryDate { get; set; } = "";
    public int Qty { get; set; }
    public int ReturnedQty { get; set; }
    public double UnitPrice { get; set; }
    public double UnitCost { get; set; }
    public double LineTotal { get; set; }
    public double LineProfit { get; set; }
    public bool IsPieceMode { get; set; }
    public int PcsPerPack { get; set; } = 1;
    public string DoseNote { get; set; } = "";
    public string SaleUnit { get; set; } = ""; // UNIT, STRIP, BOX
    public string RateMode { get; set; } = "BATCH"; // FIXED, BATCH
}

public class SaleReceiptData
{
    public Sale Sale { get; set; } = new();
    public List<SaleItem> Items { get; set; } = new();
}

public class CartItem
{
    public Medicine Medicine { get; set; } = new();
    public MedicineBatch Batch { get; set; } = new();
    public int Qty { get; set; }
    public bool IsPieceMode { get; set; }
    public int PcsPerPack { get; set; } = 1;
    public string DoseNote { get; set; } = "";
    public string SaleUnit { get; set; } = "UNIT"; // UNIT, STRIP, BOX
    public string RateMode { get; set; } = "BATCH"; // FIXED, BATCH
    public double CustomUnitPrice { get; set; }

    public int UnitMultiplier => PharmacyHelpers.SaleUnitMultiplier(SaleUnit, IsPieceMode, PcsPerPack, Medicine.StripPacking);
    public string CartKey => $"{Batch.Id}_{SaleUnit}_{RateMode}";
    public string DisplayName => $"{Medicine.BrandName} ({Batch.BatchNo}) [{RateMode}]";
    public string UnitTag => SaleUnit.ToUpperInvariant() switch
    {
        "UNIT" => "unit",
        "STRIP" => "strip",
        "BOX" => "box",
        _ => IsPieceMode ? "pc" : "box"
    };
    public double UnitPrice
    {
        get
        {
            if (CustomUnitPrice > 0) return CustomUnitPrice;
            var upb = Math.Max(1, PcsPerPack);
            var basePerUnit = RateMode.Equals("FIXED", StringComparison.OrdinalIgnoreCase) && Medicine.FixedSaleRate > 0
                ? Medicine.FixedSaleRate
                : Batch.SellingPrice / upb;
            return basePerUnit * UnitMultiplier;
        }
    }
    public double LineTotal => UnitPrice * Qty;
    public string QtyDisplay => string.IsNullOrWhiteSpace(DoseNote) ? $"{Qty} {UnitTag}" : $"{Qty} {UnitTag} ({DoseNote})";
}

public class Purchase
{
    public long Id { get; set; }
    public string InvoiceNo { get; set; } = "";
    public long SupplierId { get; set; }
    public string SupplierName { get; set; } = "";
    public double TotalAmount { get; set; }
    public double PaidAmount { get; set; }
    public double DueAmount { get; set; }
    public string PaymentMethod { get; set; } = "CASH";
    public string Note { get; set; } = "";
    public double DiscountAmount { get; set; }
    public string Status { get; set; } = "COMPLETED";
    public string CreatedBy { get; set; } = "";
    public long PurchaseDate { get; set; }

    public string DateText => PharmacyHelpers.FormatDateTime(PurchaseDate);
}

public class Expense
{
    public long Id { get; set; }
    public string Title { get; set; } = "";
    public string Category { get; set; } = "General";
    public double Amount { get; set; }
    public string PaymentMethod { get; set; } = "CASH";
    public string Notes { get; set; } = "";
    public string CreatedBy { get; set; } = "";
    public long ExpenseDate { get; set; }

    public string DateText => PharmacyHelpers.FormatDateTime(ExpenseDate);
}

public class PaymentRecord
{
    public long Id { get; set; }
    public string Direction { get; set; } = "IN";
    public string PartyType { get; set; } = "SALE";
    public long? PartyId { get; set; }
    public string PartyName { get; set; } = "";
    public string RefNo { get; set; } = "";
    public double Amount { get; set; }
    public string Method { get; set; } = "CASH";
    public string Note { get; set; } = "";
    public string CreatedBy { get; set; } = "";
    public long PaymentDate { get; set; }

    public string DateText => PharmacyHelpers.FormatDateTime(PaymentDate);
}

public class StockLedgerEntry
{
    public long Id { get; set; }
    public long MedicineId { get; set; }
    public string MedicineName { get; set; } = "";
    public long BatchId { get; set; }
    public string BatchNo { get; set; } = "";
    public string ChangeType { get; set; } = "";
    public int QtyChange { get; set; }
    public int BalanceAfter { get; set; }
    public string RefNo { get; set; } = "";
    public string Reason { get; set; } = "";
    public string CreatedBy { get; set; } = "";
    public long Timestamp { get; set; }

    public string DateText => PharmacyHelpers.FormatDateTime(Timestamp);
}

public class AuditLog
{
    public long Id { get; set; }
    public string ActorName { get; set; } = "";
    public string ActorRole { get; set; } = "";
    public string Action { get; set; } = "";
    public string EntityType { get; set; } = "";
    public string Details { get; set; } = "";
    public long Timestamp { get; set; }

    public string DateText => PharmacyHelpers.FormatDateTime(Timestamp);
}

public class FinancialSummary
{
    public double GrossSales { get; set; }
    public double PurchasesTotal { get; set; }
    public double ExpensesTotal { get; set; }
    public double GrossProfit { get; set; }
    public double NetProfit { get; set; }
    public double CashCollected { get; set; }
    public double BkashCollected { get; set; }
    public double NagadCollected { get; set; }
    public double CreditDueIssued { get; set; }
}

public static class PharmacyHelpers
{
    public static readonly string[] DosageForms = { "Tablet", "Capsule", "Syrup", "PFS", "Suspension", "Pot", "Vial" };

    public static string DefaultUnitForDosageForm(string form) => (form ?? "").ToLowerInvariant() switch
    {
        "tablet" or "capsule" => "Strip (10)",
        "syrup" or "suspension" => "Bottle",
        "pfs" => "PFS",
        "pot" => "Pot",
        "vial" => "Vial",
        _ => "Unit"
    };

    public static int ParsePcsPerPack(string unitLabel)
    {
        var match = Regex.Match(unitLabel ?? "", @"\((\d+)\)");
        if (match.Success && int.TryParse(match.Groups[1].Value, out var count) && count > 0)
            return count;
        var lower = (unitLabel ?? "").ToLowerInvariant();
        if (lower.Contains("strip") || lower.Contains("sheet") || lower.Contains("box"))
            return 10;
        if (lower.Contains("bottle") || lower.Contains("pfs") || lower.Contains("pot") ||
            lower.Contains("vial") || lower.Contains("syrup") || lower.Contains("suspension"))
            return 1;
        return 1;
    }

    public static int ParseStripSize(string stripPacking)
    {
        var match = Regex.Match(stripPacking ?? "", @"(\d+)");
        return match.Success && int.TryParse(match.Groups[1].Value, out var n) && n > 0 ? n : 0;
    }

    public static int SaleUnitMultiplier(string saleUnit, bool isPieceMode, int unitsPerBox, string stripPacking)
    {
        var upb = Math.Max(1, unitsPerBox);
        return (saleUnit ?? "").ToUpperInvariant() switch
        {
            "UNIT" => 1,
            "STRIP" => ParseStripSize(stripPacking) > 0 ? ParseStripSize(stripPacking) : Math.Min(10, upb),
            "BOX" => upb,
            _ => isPieceMode ? 1 : upb
        };
    }

    public static string FormatStockSummary(int packs, int loose, int pcsPerPack)
    {
        if (pcsPerPack <= 1 || loose == 0) return packs.ToString();
        return $"{packs}b + {loose}u";
    }

    public static bool IsExpired(string isoDate)
    {
        if (!DateTime.TryParse(isoDate, out var dt)) return false;
        return dt.Date < DateTime.Today;
    }

    public static bool IsNearExpiry(string isoDate, int withinDays = 60)
    {
        if (!DateTime.TryParse(isoDate, out var dt)) return false;
        var diff = (dt.Date - DateTime.Today).TotalDays;
        return diff >= 0 && diff <= withinDays;
    }

    public static long NowMs() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    public static string FormatDateTime(long unixMs)
    {
        if (unixMs <= 0) return "-";
        var local = DateTimeOffset.FromUnixTimeMilliseconds(unixMs).ToLocalTime();
        return local.ToString("dd MMM yyyy hh:mm tt");
    }

    public static int FloorDiv(int a, int b)
    {
        var q = a / b;
        var r = a % b;
        if (r != 0 && ((a < 0) ^ (b < 0))) q--;
        return q;
    }

    public static int FloorMod(int a, int b) => a - FloorDiv(a, b) * b;
}
