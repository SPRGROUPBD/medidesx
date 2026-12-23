using System.IO;
using System.Net.Http;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using MediDesk.Desktop.Data;
using MediDesk.Desktop.Models;

namespace MediDesk.Desktop.Services;

public enum SyncStateKind
{
    Idle,
    Syncing,
    Synced,
    Offline,
    Error
}

public class CloudSyncSnapshot
{
    [JsonPropertyName("settings")] public PharmacySettingsDto? Settings { get; set; }
    [JsonPropertyName("users")] public Dictionary<string, UserAccountDto>? Users { get; set; }
    [JsonPropertyName("medicines")] public Dictionary<string, MedicineDto>? Medicines { get; set; }
    [JsonPropertyName("batches")] public Dictionary<string, BatchDto>? Batches { get; set; }
    [JsonPropertyName("customers")] public Dictionary<string, CustomerDto>? Customers { get; set; }
    [JsonPropertyName("suppliers")] public Dictionary<string, SupplierDto>? Suppliers { get; set; }
    [JsonPropertyName("sales")] public Dictionary<string, SaleDto>? Sales { get; set; }
    [JsonPropertyName("saleItems")] public Dictionary<string, SaleItemDto>? SaleItems { get; set; }
    [JsonPropertyName("purchases")] public Dictionary<string, PurchaseDto>? Purchases { get; set; }
    [JsonPropertyName("purchaseItems")] public Dictionary<string, PurchaseItemDto>? PurchaseItems { get; set; }
    [JsonPropertyName("expenses")] public Dictionary<string, ExpenseDto>? Expenses { get; set; }
    [JsonPropertyName("payments")] public Dictionary<string, PaymentDto>? Payments { get; set; }
    [JsonPropertyName("stockLedger")] public Dictionary<string, StockLedgerDto>? StockLedger { get; set; }
    [JsonPropertyName("auditLogs")] public Dictionary<string, AuditLogDto>? AuditLogs { get; set; }
    [JsonPropertyName("syncMeta")] public SyncMetaDto? SyncMeta { get; set; }
}

public class SyncMetaDto
{
    [JsonPropertyName("lastUpdatedAt")] public long LastUpdatedAt { get; set; }
    [JsonPropertyName("lastUpdatedBy")] public string LastUpdatedBy { get; set; } = "";
    [JsonPropertyName("platform")] public string Platform { get; set; } = "";
}

public class PharmacySettingsDto
{
    [JsonPropertyName("pharmacyName")] public string PharmacyName { get; set; } = "MediDesk Pharmacy";
    [JsonPropertyName("pharmacyAddress")] public string PharmacyAddress { get; set; } = "";
    [JsonPropertyName("pharmacyPhone")] public string PharmacyPhone { get; set; } = "";
    [JsonPropertyName("licenseNo")] public string LicenseNo { get; set; } = "";
    [JsonPropertyName("receiptFooter")] public string ReceiptFooter { get; set; } = "Thank you for visiting.";
    [JsonPropertyName("defaultVatPercent")] public double DefaultVatPercent { get; set; }
    [JsonPropertyName("thermalWidthMm")] public int ThermalWidthMm { get; set; } = 80;
    [JsonPropertyName("openingCashBalance")] public double OpeningCashBalance { get; set; }
    [JsonPropertyName("language")] public string Language { get; set; } = "EN";
    [JsonPropertyName("themeMode")] public string ThemeMode { get; set; } = "LIGHT";
}

public class UserAccountDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("username")] public string Username { get; set; } = "";
    [JsonPropertyName("displayName")] public string DisplayName { get; set; } = "";
    [JsonPropertyName("email")] public string Email { get; set; } = "";
    [JsonPropertyName("role")] public string Role { get; set; } = "SALES_STAFF";
    [JsonPropertyName("passwordHash")] public string PasswordHash { get; set; } = "";
    [JsonPropertyName("active")] public bool Active { get; set; } = true;
    [JsonPropertyName("createdAt")] public long CreatedAt { get; set; }
}

public class MedicineDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("brandName")] public string BrandName { get; set; } = "";
    [JsonPropertyName("genericName")] public string GenericName { get; set; } = "";
    [JsonPropertyName("manufacturer")] public string Manufacturer { get; set; } = "";
    [JsonPropertyName("category")] public string Category { get; set; } = "";
    [JsonPropertyName("dosageForm")] public string DosageForm { get; set; } = "Tablet";
    [JsonPropertyName("strength")] public string Strength { get; set; } = "";
    [JsonPropertyName("barcode")] public string Barcode { get; set; } = "";
    [JsonPropertyName("unitLabel")] public string UnitLabel { get; set; } = "Strip (10)";
    [JsonPropertyName("minStockAlert")] public int MinStockAlert { get; set; } = 15;
    [JsonPropertyName("vatPercent")] public double VatPercent { get; set; }
    [JsonPropertyName("rackNo")] public string RackNo { get; set; } = "";
    [JsonPropertyName("boxPacking")] public string BoxPacking { get; set; } = "";
    [JsonPropertyName("unitsPerBox")] public int UnitsPerBox { get; set; } = 10;
    [JsonPropertyName("stripPacking")] public string StripPacking { get; set; } = "";
    [JsonPropertyName("fixedSaleRate")] public double FixedSaleRate { get; set; }
    [JsonPropertyName("status")] public string Status { get; set; } = "ACTIVE";
    [JsonPropertyName("createdAt")] public long CreatedAt { get; set; }
}

public class BatchDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("medicineId")] public long MedicineId { get; set; }
    [JsonPropertyName("batchNo")] public string BatchNo { get; set; } = "";
    [JsonPropertyName("mfgDate")] public string MfgDate { get; set; } = "";
    [JsonPropertyName("expiryDate")] public string ExpiryDate { get; set; } = "";
    [JsonPropertyName("purchasePrice")] public double PurchasePrice { get; set; }
    [JsonPropertyName("sellingPrice")] public double SellingPrice { get; set; }
    [JsonPropertyName("wholesalePrice")] public double WholesalePrice { get; set; }
    [JsonPropertyName("availableQty")] public int AvailableQty { get; set; }
    [JsonPropertyName("loosePieces")] public int LoosePieces { get; set; }
    [JsonPropertyName("initialQty")] public int InitialQty { get; set; }
    [JsonPropertyName("supplierId")] public long? SupplierId { get; set; }
    [JsonPropertyName("mrp")] public double Mrp { get; set; }
    [JsonPropertyName("createdAt")] public long CreatedAt { get; set; }
}

public class CustomerDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("name")] public string Name { get; set; } = "";
    [JsonPropertyName("phone")] public string Phone { get; set; } = "";
    [JsonPropertyName("address")] public string Address { get; set; } = "";
    [JsonPropertyName("dueBalance")] public double DueBalance { get; set; }
    [JsonPropertyName("totalPurchased")] public double TotalPurchased { get; set; }
    [JsonPropertyName("notes")] public string Notes { get; set; } = "";
    [JsonPropertyName("createdAt")] public long CreatedAt { get; set; }
}

public class SupplierDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("name")] public string Name { get; set; } = "";
    [JsonPropertyName("company")] public string Company { get; set; } = "";
    [JsonPropertyName("phone")] public string Phone { get; set; } = "";
    [JsonPropertyName("address")] public string Address { get; set; } = "";
    [JsonPropertyName("payableBalance")] public double PayableBalance { get; set; }
    [JsonPropertyName("totalSupplied")] public double TotalSupplied { get; set; }
    [JsonPropertyName("createdAt")] public long CreatedAt { get; set; }
}

public class SaleDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("invoiceNo")] public string InvoiceNo { get; set; } = "";
    [JsonPropertyName("clientRequestId")] public string ClientRequestId { get; set; } = "";
    [JsonPropertyName("customerId")] public long? CustomerId { get; set; }
    [JsonPropertyName("customerName")] public string CustomerName { get; set; } = "Walk-in Customer";
    [JsonPropertyName("subtotal")] public double Subtotal { get; set; }
    [JsonPropertyName("discountAmount")] public double DiscountAmount { get; set; }
    [JsonPropertyName("vatAmount")] public double VatAmount { get; set; }
    [JsonPropertyName("netTotal")] public double NetTotal { get; set; }
    [JsonPropertyName("cashPaid")] public double CashPaid { get; set; }
    [JsonPropertyName("bkashPaid")] public double BkashPaid { get; set; }
    [JsonPropertyName("nagadPaid")] public double NagadPaid { get; set; }
    [JsonPropertyName("dueAmount")] public double DueAmount { get; set; }
    [JsonPropertyName("changeAmount")] public double ChangeAmount { get; set; }
    [JsonPropertyName("totalCost")] public double TotalCost { get; set; }
    [JsonPropertyName("grossProfit")] public double GrossProfit { get; set; }
    [JsonPropertyName("status")] public string Status { get; set; } = "COMPLETED";
    [JsonPropertyName("createdBy")] public string CreatedBy { get; set; } = "";
    [JsonPropertyName("note")] public string Note { get; set; } = "";
    [JsonPropertyName("saleDate")] public long SaleDate { get; set; }
}

public class SaleItemDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("saleId")] public long SaleId { get; set; }
    [JsonPropertyName("medicineId")] public long MedicineId { get; set; }
    [JsonPropertyName("batchId")] public long BatchId { get; set; }
    [JsonPropertyName("medicineName")] public string MedicineName { get; set; } = "";
    [JsonPropertyName("batchNo")] public string BatchNo { get; set; } = "";
    [JsonPropertyName("expiryDate")] public string ExpiryDate { get; set; } = "";
    [JsonPropertyName("qty")] public int Qty { get; set; }
    [JsonPropertyName("returnedQty")] public int ReturnedQty { get; set; }
    [JsonPropertyName("unitPrice")] public double UnitPrice { get; set; }
    [JsonPropertyName("unitCost")] public double UnitCost { get; set; }
    [JsonPropertyName("lineTotal")] public double LineTotal { get; set; }
    [JsonPropertyName("lineProfit")] public double LineProfit { get; set; }
    [JsonPropertyName("isPieceMode")] public bool IsPieceMode { get; set; }
    [JsonPropertyName("pcsPerPack")] public int PcsPerPack { get; set; } = 1;
    [JsonPropertyName("doseNote")] public string DoseNote { get; set; } = "";
    [JsonPropertyName("saleUnit")] public string SaleUnit { get; set; } = "";
    [JsonPropertyName("rateMode")] public string RateMode { get; set; } = "BATCH";
}

public class PurchaseDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("invoiceNo")] public string InvoiceNo { get; set; } = "";
    [JsonPropertyName("supplierId")] public long SupplierId { get; set; }
    [JsonPropertyName("supplierName")] public string SupplierName { get; set; } = "";
    [JsonPropertyName("totalAmount")] public double TotalAmount { get; set; }
    [JsonPropertyName("paidAmount")] public double PaidAmount { get; set; }
    [JsonPropertyName("dueAmount")] public double DueAmount { get; set; }
    [JsonPropertyName("paymentMethod")] public string PaymentMethod { get; set; } = "CASH";
    [JsonPropertyName("note")] public string Note { get; set; } = "";
    [JsonPropertyName("discountAmount")] public double DiscountAmount { get; set; }
    [JsonPropertyName("status")] public string Status { get; set; } = "COMPLETED";
    [JsonPropertyName("createdBy")] public string CreatedBy { get; set; } = "";
    [JsonPropertyName("purchaseDate")] public long PurchaseDate { get; set; }
}

public class PurchaseItemDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("purchaseId")] public long PurchaseId { get; set; }
    [JsonPropertyName("medicineId")] public long MedicineId { get; set; }
    [JsonPropertyName("medicineName")] public string MedicineName { get; set; } = "";
    [JsonPropertyName("batchNo")] public string BatchNo { get; set; } = "";
    [JsonPropertyName("mfgDate")] public string MfgDate { get; set; } = "";
    [JsonPropertyName("expiryDate")] public string ExpiryDate { get; set; } = "";
    [JsonPropertyName("qty")] public int Qty { get; set; }
    [JsonPropertyName("purchasePrice")] public double PurchasePrice { get; set; }
    [JsonPropertyName("sellingPrice")] public double SellingPrice { get; set; }
    [JsonPropertyName("wholesalePrice")] public double WholesalePrice { get; set; }
    [JsonPropertyName("lineTotal")] public double LineTotal { get; set; }
    [JsonPropertyName("unitsPerBox")] public int UnitsPerBox { get; set; } = 1;
    [JsonPropertyName("mrp")] public double Mrp { get; set; }
    [JsonPropertyName("returnedQty")] public int ReturnedQty { get; set; }
}

public class ExpenseDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("title")] public string Title { get; set; } = "";
    [JsonPropertyName("category")] public string Category { get; set; } = "General";
    [JsonPropertyName("amount")] public double Amount { get; set; }
    [JsonPropertyName("paymentMethod")] public string PaymentMethod { get; set; } = "CASH";
    [JsonPropertyName("notes")] public string Notes { get; set; } = "";
    [JsonPropertyName("createdBy")] public string CreatedBy { get; set; } = "";
    [JsonPropertyName("expenseDate")] public long ExpenseDate { get; set; }
}

public class PaymentDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("direction")] public string Direction { get; set; } = "IN";
    [JsonPropertyName("partyType")] public string PartyType { get; set; } = "SALE";
    [JsonPropertyName("partyId")] public long? PartyId { get; set; }
    [JsonPropertyName("partyName")] public string PartyName { get; set; } = "";
    [JsonPropertyName("refNo")] public string RefNo { get; set; } = "";
    [JsonPropertyName("amount")] public double Amount { get; set; }
    [JsonPropertyName("method")] public string Method { get; set; } = "CASH";
    [JsonPropertyName("note")] public string Note { get; set; } = "";
    [JsonPropertyName("createdBy")] public string CreatedBy { get; set; } = "";
    [JsonPropertyName("paymentDate")] public long PaymentDate { get; set; }
}

public class StockLedgerDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("medicineId")] public long MedicineId { get; set; }
    [JsonPropertyName("medicineName")] public string MedicineName { get; set; } = "";
    [JsonPropertyName("batchId")] public long BatchId { get; set; }
    [JsonPropertyName("batchNo")] public string BatchNo { get; set; } = "";
    [JsonPropertyName("changeType")] public string ChangeType { get; set; } = "";
    [JsonPropertyName("qtyChange")] public int QtyChange { get; set; }
    [JsonPropertyName("balanceAfter")] public int BalanceAfter { get; set; }
    [JsonPropertyName("refNo")] public string RefNo { get; set; } = "";
    [JsonPropertyName("reason")] public string Reason { get; set; } = "";
    [JsonPropertyName("createdBy")] public string CreatedBy { get; set; } = "";
    [JsonPropertyName("timestamp")] public long Timestamp { get; set; }
}

public class AuditLogDto
{
    [JsonPropertyName("id")] public long Id { get; set; }
    [JsonPropertyName("actorName")] public string ActorName { get; set; } = "";
    [JsonPropertyName("actorRole")] public string ActorRole { get; set; } = "";
    [JsonPropertyName("action")] public string Action { get; set; } = "";
    [JsonPropertyName("entityType")] public string EntityType { get; set; } = "";
    [JsonPropertyName("details")] public string Details { get; set; } = "";
    [JsonPropertyName("timestamp")] public long Timestamp { get; set; }
}

public class SyncStateFile
{
    public string DeviceId { get; set; } = "";
    public long LastAppliedAt { get; set; }
    public bool HasPendingLocalChanges { get; set; }
}

public sealed class SafeDoubleConverter : JsonConverter<double>
{
    public override double Read(ref Utf8JsonReader reader, Type typeToConvert, JsonSerializerOptions options)
    {
        if (reader.TokenType == JsonTokenType.Number && reader.TryGetDouble(out var n))
            return double.IsFinite(n) ? n : 0;
        if (reader.TokenType == JsonTokenType.String && double.TryParse(reader.GetString(), System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out var s))
            return double.IsFinite(s) ? s : 0;
        return 0;
    }

    public override void Write(Utf8JsonWriter writer, double value, JsonSerializerOptions options)
        => writer.WriteNumberValue(double.IsFinite(value) ? value : 0);
}

public class FirebaseSyncService : IDisposable
{
    public const string RtdbUrl = "https://chat-881cc-default-rtdb.europe-west1.firebasedatabase.app";
    public const string RootPath = "medidesk";

    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(20) };
    private static readonly JsonSerializerOptions JsonOpts = new()
    {
        PropertyNameCaseInsensitive = true,
        DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull,
        NumberHandling = JsonNumberHandling.AllowReadingFromString,
        Converters = { new SafeDoubleConverter() }
    };

    private readonly PharmacyRepository _repo;
    private readonly string _statePath;
    private readonly object _pushLock = new();
    private readonly SemaphoreSlim _syncLock = new(1, 1);
    private CancellationTokenSource? _loopCts;
    private CancellationTokenSource? _pushCts;
    private string _deviceId = "";
    private long _lastAppliedAt;
    private string _lastRemoteEtag = "";
    private volatile bool _isApplyingRemote;
    private volatile bool _isPushing;
    private volatile bool _hasPendingLocalChanges;
    private long _permissionBlockedUntilMs;

    private bool IsPermissionBackoffActive() => PharmacyHelpers.NowMs() < Interlocked.Read(ref _permissionBlockedUntilMs);
    private void MarkPermissionDenied() => Interlocked.Exchange(ref _permissionBlockedUntilMs, PharmacyHelpers.NowMs() + 30_000L);
    private void ClearPermissionBackoff() => Interlocked.Exchange(ref _permissionBlockedUntilMs, 0L);

    private bool HasLocalData() =>
        _repo.GetMedicinesWithStock().Count > 0 ||
        _repo.GetSales().Count > 0 ||
        _repo.GetPurchases().Count > 0 ||
        _repo.GetCustomers().Count > 0 ||
        _repo.GetSuppliers().Count > 0 ||
        _repo.GetUsers().Count > 1;

    public SyncStateKind State { get; private set; } = SyncStateKind.Idle;
    public string StatusMessage { get; private set; } = "Ready";
    public long LastSyncedAt => _lastAppliedAt;
    public string LastSyncedText => _lastAppliedAt <= 0
        ? "Never"
        : DateTimeOffset.FromUnixTimeMilliseconds(_lastAppliedAt).ToLocalTime().ToString("dd MMM yyyy, hh:mm:ss tt");

    public event Action? StatusChanged;
    public event Action? RemoteDataApplied;

    public FirebaseSyncService(PharmacyRepository repo)
    {
        _repo = repo;
        var folder = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "MediDesk");
        Directory.CreateDirectory(folder);
        _statePath = Path.Combine(folder, "sync_state.json");
        LoadState();
    }

    private void LoadState()
    {
        try
        {
            if (File.Exists(_statePath))
            {
                var st = JsonSerializer.Deserialize<SyncStateFile>(File.ReadAllText(_statePath));
                if (st != null)
                {
                    _deviceId = st.DeviceId;
                    _lastAppliedAt = st.LastAppliedAt;
                    _hasPendingLocalChanges = st.HasPendingLocalChanges;
                }
            }
        }
        catch { }

        if (string.IsNullOrWhiteSpace(_deviceId))
        {
            _deviceId = "win_" + Guid.NewGuid().ToString("N")[..12];
            SaveState();
        }
    }

    private void SaveState()
    {
        try
        {
            File.WriteAllText(_statePath, JsonSerializer.Serialize(new SyncStateFile
            {
                DeviceId = _deviceId,
                LastAppliedAt = _lastAppliedAt,
                HasPendingLocalChanges = _hasPendingLocalChanges
            }));
        }
        catch { }
    }

    public void StartRealtimeLoop()
    {
        if (_loopCts != null) return;
        _loopCts = new CancellationTokenSource();
        var ct = _loopCts.Token;

        _ = Task.Run(async () =>
        {
            await InitialHandshakeAsync(ct);
            using var timer = new PeriodicTimer(TimeSpan.FromSeconds(5));
            while (!ct.IsCancellationRequested)
            {
                try
                {
                    if (!await timer.WaitForNextTickAsync(ct)) break;
                    await CheckRemoteMetaAsync(ct);
                }
                catch (OperationCanceledException) { break; }
                catch { }
            }
        }, ct);
    }

    public void SchedulePush()
    {
        if (_isApplyingRemote) return;
        _hasPendingLocalChanges = true;
        SaveState();
        if (IsPermissionBackoffActive()) return;
        lock (_pushLock)
        {
            _pushCts?.Cancel();
            _pushCts = new CancellationTokenSource();
            var ct = _pushCts.Token;
            _ = Task.Run(async () =>
            {
                try
                {
                    await Task.Delay(1200, ct);
                    await PushAllNowAsync(ct, isManual: false);
                }
                catch (OperationCanceledException) { }
            }, ct);
        }
    }

    private async Task InitialHandshakeAsync(CancellationToken ct)
    {
        try
        {
            if (_hasPendingLocalChanges)
            {
                await PushAllNowAsync(ct, isManual: false);
                return;
            }
            // Always reconcile with Firebase on launch so Console deletes are reflected immediately
            await CheckRemoteChangesAsync(ct, forceIgnoreEtag: true);
        }
        catch (HttpRequestException)
        {
            SetStatus(SyncStateKind.Offline, "Offline — using local database");
        }
        catch (Exception ex)
        {
            if (ex.Message.Contains("Permission", StringComparison.OrdinalIgnoreCase)) MarkPermissionDenied();
            SetStatus(SyncStateKind.Error, FriendlyError(ex.Message));
        }
    }

    private Task CheckRemoteMetaAsync(CancellationToken ct) => CheckRemoteChangesAsync(ct, forceIgnoreEtag: false);

    private async Task CheckRemoteChangesAsync(CancellationToken ct, bool forceIgnoreEtag)
    {
        if (IsPermissionBackoffActive() || _isPushing || _isApplyingRemote || _hasPendingLocalChanges) return;
        try
        {
            await _syncLock.WaitAsync(ct);
            try
            {
                if (_isPushing || _isApplyingRemote || _hasPendingLocalChanges) return;
                using var req = new HttpRequestMessage(HttpMethod.Get, $"{RtdbUrl}/{RootPath}.json");
                req.Headers.TryAddWithoutValidation("X-Firebase-ETag", "true");
                if (!forceIgnoreEtag && !string.IsNullOrEmpty(_lastRemoteEtag))
                    req.Headers.TryAddWithoutValidation("If-None-Match", _lastRemoteEtag);

                using var resp = await Http.SendAsync(req, ct);
                if (resp.StatusCode == System.Net.HttpStatusCode.NotModified)
                {
                    if (State != SyncStateKind.Synced)
                        SetStatus(SyncStateKind.Synced, "Up to date");
                    return;
                }
                if (!resp.IsSuccessStatusCode)
                {
                    var err = await ReadFirebaseErrorAsync(resp, ct);
                    if (err.Contains("Permission", StringComparison.OrdinalIgnoreCase)) MarkPermissionDenied();
                    SetStatus(SyncStateKind.Error, err);
                    return;
                }

                var newEtag = resp.Headers.ETag?.Tag ?? "";
                if (string.IsNullOrEmpty(newEtag) && resp.Headers.TryGetValues("ETag", out var vals))
                    newEtag = vals.FirstOrDefault() ?? "";
                var body = await resp.Content.ReadAsStringAsync(ct);

                if (string.IsNullOrWhiteSpace(body) || body == "null")
                {
                    _lastRemoteEtag = newEtag;
                    if (_lastAppliedAt > 0)
                    {
                        _isApplyingRemote = true;
                        try
                        {
                            _repo.ClearLocalBusinessData();
                            _lastAppliedAt = 0;
                            _hasPendingLocalChanges = false;
                            SaveState();
                        }
                        finally { _isApplyingRemote = false; }
                        SetStatus(SyncStateKind.Synced, "Cloud cleared — local data cleared");
                        RemoteDataApplied?.Invoke();
                    }
                    else
                    {
                        SetStatus(SyncStateKind.Synced, "Connected to Firebase");
                    }
                    return;
                }

                var snapshot = ParseSnapshotFlexible(body);
                _isApplyingRemote = true;
                try
                {
                    _repo.ApplyCloudSnapshot(snapshot, reconcileDeletes: true);
                    if (snapshot.Settings != null)
                        App.Settings = _repo.LoadSettings();
                    _lastAppliedAt = snapshot.SyncMeta?.LastUpdatedAt > 0
                        ? snapshot.SyncMeta.LastUpdatedAt
                        : PharmacyHelpers.NowMs();
                    _lastRemoteEtag = newEtag;
                    ClearPermissionBackoff();
                    SaveState();
                }
                finally { _isApplyingRemote = false; }

                SetStatus(SyncStateKind.Synced, "Synced from cloud");
                RemoteDataApplied?.Invoke();
            }
            finally
            {
                _syncLock.Release();
            }
        }
        catch (HttpRequestException)
        {
            SetStatus(SyncStateKind.Offline, "Offline — using local database");
        }
        catch (Exception ex)
        {
            if (ex.Message.Contains("Permission", StringComparison.OrdinalIgnoreCase)) MarkPermissionDenied();
            SetStatus(SyncStateKind.Error, FriendlyError(ex.Message));
        }
    }

    private static async Task<string> ReadFirebaseErrorAsync(HttpResponseMessage resp, CancellationToken ct)
    {
        if (resp.StatusCode == System.Net.HttpStatusCode.Unauthorized || resp.StatusCode == System.Net.HttpStatusCode.Forbidden)
            return "Permission denied — update Firebase RTDB Rules for /medidesk";
        try
        {
            var body = await resp.Content.ReadAsStringAsync(ct);
            if (!string.IsNullOrWhiteSpace(body))
            {
                if (body.Contains("Permission denied", StringComparison.OrdinalIgnoreCase))
                    return "Permission denied — update Firebase RTDB Rules for /medidesk";
                using var doc = JsonDocument.Parse(body);
                if (doc.RootElement.TryGetProperty("error", out var errEl))
                    return errEl.GetString() ?? $"HTTP {(int)resp.StatusCode}";
            }
        }
        catch { }
        return $"HTTP {(int)resp.StatusCode} ({resp.ReasonPhrase})";
    }

    private static async Task<SyncMetaDto?> FetchMetaAsync(CancellationToken ct)
    {
        var resp = await Http.GetAsync($"{RtdbUrl}/{RootPath}/syncMeta.json", ct);
        if (!resp.IsSuccessStatusCode)
            throw new InvalidOperationException(await ReadFirebaseErrorAsync(resp, ct));
        var body = await resp.Content.ReadAsStringAsync(ct);
        if (string.IsNullOrWhiteSpace(body) || body == "null") return null;
        return JsonSerializer.Deserialize<SyncMetaDto>(body, JsonOpts);
    }

    public async Task<(bool ok, string message)> PushAllNowAsync(CancellationToken ct = default, bool isManual = false)
    {
        if (isManual) ClearPermissionBackoff();
        else if (IsPermissionBackoffActive()) return (false, "Permission backoff active — retrying shortly");

        // Guard against a fresh/empty install overwriting existing cloud data on automatic push
        if (!isManual && !HasLocalData())
        {
            try
            {
                var meta = await FetchMetaAsync(ct);
                if (meta != null && meta.LastUpdatedAt > 0)
                    return await PullNowAsync(ct);
            }
            catch { /* proceed with normal error handling below */ }
        }

        await _syncLock.WaitAsync(ct);
        try
        {
            SetStatus(SyncStateKind.Syncing, "Pushing to cloud...");
            var now = PharmacyHelpers.NowMs();
            var snapshot = _repo.BuildCloudSnapshot(_deviceId, now);

            var patch = new Dictionary<string, object?>
            {
                ["settings"] = snapshot.Settings,
                ["syncMeta"] = snapshot.SyncMeta
            };
            void AddRecords<T>(string key, Dictionary<string, T>? map)
            {
                if (map == null || map.Count == 0) return;
                foreach (var (id, val) in map)
                    patch[$"{key}/{id}"] = val;
            }
            AddRecords("users", snapshot.Users);
            AddRecords("medicines", snapshot.Medicines);
            AddRecords("batches", snapshot.Batches);
            AddRecords("customers", snapshot.Customers);
            AddRecords("suppliers", snapshot.Suppliers);
            AddRecords("sales", snapshot.Sales);
            AddRecords("saleItems", snapshot.SaleItems);
            AddRecords("purchases", snapshot.Purchases);
            AddRecords("purchaseItems", snapshot.PurchaseItems);
            AddRecords("expenses", snapshot.Expenses);
            AddRecords("payments", snapshot.Payments);
            AddRecords("stockLedger", snapshot.StockLedger);
            AddRecords("auditLogs", snapshot.AuditLogs);

            var json = JsonSerializer.Serialize(patch, JsonOpts);
            using var content = new StringContent(json, Encoding.UTF8, "application/json");
            using var req = new HttpRequestMessage(HttpMethod.Patch, $"{RtdbUrl}/{RootPath}.json") { Content = content };
            _isPushing = true;
            HttpResponseMessage resp;
            try
            {
                resp = await Http.SendAsync(req, ct);
            }
            finally
            {
                _isPushing = false;
            }
            if (!resp.IsSuccessStatusCode)
            {
                var err = await ReadFirebaseErrorAsync(resp, ct);
                if (err.Contains("Permission", StringComparison.OrdinalIgnoreCase)) MarkPermissionDenied();
                SetStatus(SyncStateKind.Error, err);
                return (false, err);
            }
            _lastAppliedAt = now;
            _hasPendingLocalChanges = false;
            _lastRemoteEtag = "";
            ClearPermissionBackoff();
            SaveState();
            SetStatus(SyncStateKind.Synced, "Synced with Firebase");
            return (true, "Cloud backup synced to Firebase.");
        }
        catch (HttpRequestException)
        {
            var err = "Offline — changes saved locally";
            SetStatus(SyncStateKind.Offline, err);
            return (false, err);
        }
        catch (TaskCanceledException) when (!ct.IsCancellationRequested)
        {
            var err = "Connection timed out — check internet";
            SetStatus(SyncStateKind.Offline, err);
            return (false, err);
        }
        catch (Exception ex)
        {
            var err = FriendlyError(ex.Message);
            SetStatus(SyncStateKind.Error, err);
            return (false, err);
        }
        finally
        {
            _syncLock.Release();
        }
    }

    public async Task<(bool ok, string message)> PullNowAsync(CancellationToken ct = default)
    {
        ClearPermissionBackoff();
        await _syncLock.WaitAsync(ct);
        try
        {
            SetStatus(SyncStateKind.Syncing, "Syncing from cloud...");
            using var req = new HttpRequestMessage(HttpMethod.Get, $"{RtdbUrl}/{RootPath}.json");
            req.Headers.TryAddWithoutValidation("X-Firebase-ETag", "true");
            var resp = await Http.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode)
            {
                var err = await ReadFirebaseErrorAsync(resp, ct);
                if (err.Contains("Permission", StringComparison.OrdinalIgnoreCase)) MarkPermissionDenied();
                SetStatus(SyncStateKind.Error, err);
                return (false, err);
            }
            var newEtag = resp.Headers.ETag?.Tag ?? "";
            if (string.IsNullOrEmpty(newEtag) && resp.Headers.TryGetValues("ETag", out var vals))
                newEtag = vals.FirstOrDefault() ?? "";
            var body = await resp.Content.ReadAsStringAsync(ct);
            if (string.IsNullOrWhiteSpace(body) || body == "null")
            {
                _isApplyingRemote = true;
                try
                {
                    _repo.ClearLocalBusinessData();
                    _lastAppliedAt = 0;
                    _hasPendingLocalChanges = false;
                    _lastRemoteEtag = newEtag;
                    SaveState();
                }
                finally { _isApplyingRemote = false; }
                SetStatus(SyncStateKind.Synced, "Cloud cleared — local data cleared");
                RemoteDataApplied?.Invoke();
                return (true, "Cloud database is empty — local data cleared.");
            }

            var snapshot = ParseSnapshotFlexible(body);
            _isApplyingRemote = true;
            try
            {
                _repo.ApplyCloudSnapshot(snapshot, reconcileDeletes: true);
                if (snapshot.Settings != null)
                {
                    App.Settings = _repo.LoadSettings();
                }
                _lastAppliedAt = snapshot.SyncMeta?.LastUpdatedAt > 0
                    ? snapshot.SyncMeta.LastUpdatedAt
                    : PharmacyHelpers.NowMs();
                _hasPendingLocalChanges = false;
                _lastRemoteEtag = newEtag;
                SaveState();
            }
            finally
            {
                _isApplyingRemote = false;
            }

            SetStatus(SyncStateKind.Synced, "Synced from cloud");
            RemoteDataApplied?.Invoke();
            return (true, "Latest data pulled from Firebase.");
        }
        catch (HttpRequestException)
        {
            var err = "Offline — using local database";
            SetStatus(SyncStateKind.Offline, err);
            return (false, err);
        }
        catch (TaskCanceledException) when (!ct.IsCancellationRequested)
        {
            var err = "Connection timed out — check internet";
            SetStatus(SyncStateKind.Offline, err);
            return (false, err);
        }
        catch (Exception ex)
        {
            var err = FriendlyError(ex.Message);
            SetStatus(SyncStateKind.Error, err);
            return (false, err);
        }
        finally
        {
            _syncLock.Release();
        }
    }

    /// <summary>
    /// Firebase RTDB returns either JSON objects {"1": {...}} or JSON arrays [null, {...}] when keys are sequential integers.
    /// This helper normalizes both shapes into Dictionary&lt;string, T&gt;.
    /// </summary>
    private static CloudSyncSnapshot ParseSnapshotFlexible(string rawJson)
    {
        var result = new CloudSyncSnapshot();
        using var doc = JsonDocument.Parse(rawJson);
        var root = doc.RootElement;
        if (root.ValueKind != JsonValueKind.Object) return result;

        if (root.TryGetProperty("settings", out var st) && st.ValueKind == JsonValueKind.Object)
            result.Settings = JsonSerializer.Deserialize<PharmacySettingsDto>(st.GetRawText(), JsonOpts);
        if (root.TryGetProperty("syncMeta", out var meta) && meta.ValueKind == JsonValueKind.Object)
            result.SyncMeta = JsonSerializer.Deserialize<SyncMetaDto>(meta.GetRawText(), JsonOpts);

        result.Users = ReadMapOrArray<UserAccountDto>(root, "users");
        result.Medicines = ReadMapOrArray<MedicineDto>(root, "medicines");
        result.Batches = ReadMapOrArray<BatchDto>(root, "batches");
        result.Customers = ReadMapOrArray<CustomerDto>(root, "customers");
        result.Suppliers = ReadMapOrArray<SupplierDto>(root, "suppliers");
        result.Sales = ReadMapOrArray<SaleDto>(root, "sales");
        result.SaleItems = ReadMapOrArray<SaleItemDto>(root, "saleItems");
        result.Purchases = ReadMapOrArray<PurchaseDto>(root, "purchases");
        result.PurchaseItems = ReadMapOrArray<PurchaseItemDto>(root, "purchaseItems");
        result.Expenses = ReadMapOrArray<ExpenseDto>(root, "expenses");
        result.Payments = ReadMapOrArray<PaymentDto>(root, "payments");
        result.StockLedger = ReadMapOrArray<StockLedgerDto>(root, "stockLedger");
        result.AuditLogs = ReadMapOrArray<AuditLogDto>(root, "auditLogs");
        return result;
    }

    private static Dictionary<string, T> ReadMapOrArray<T>(JsonElement root, string name) where T : class
    {
        var dict = new Dictionary<string, T>();
        if (!root.TryGetProperty(name, out var el)) return dict;

        if (el.ValueKind == JsonValueKind.Object)
        {
            foreach (var prop in el.EnumerateObject())
            {
                if (prop.Value.ValueKind != JsonValueKind.Object) continue;
                try
                {
                    var item = JsonSerializer.Deserialize<T>(prop.Value.GetRawText(), JsonOpts);
                    if (item != null) dict[prop.Name] = item;
                }
                catch { /* skip malformed record instead of failing entire sync */ }
            }
        }
        else if (el.ValueKind == JsonValueKind.Array)
        {
            var idx = 0;
            foreach (var elem in el.EnumerateArray())
            {
                if (elem.ValueKind == JsonValueKind.Object)
                {
                    try
                    {
                        var item = JsonSerializer.Deserialize<T>(elem.GetRawText(), JsonOpts);
                        if (item != null) dict[idx.ToString()] = item;
                    }
                    catch { /* skip malformed record */ }
                }
                idx++;
            }
        }
        return dict;
    }

    private void SetStatus(SyncStateKind state, string message)
    {
        State = state;
        StatusMessage = message;
        StatusChanged?.Invoke();
    }

    private static string FriendlyError(string raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return "Sync failed";
        if (raw.Contains("permission", StringComparison.OrdinalIgnoreCase) || raw.Contains("401", StringComparison.OrdinalIgnoreCase))
            return "Permission denied — update Firebase RTDB Rules for /medidesk";
        if (raw.Contains("timed out", StringComparison.OrdinalIgnoreCase))
            return "Connection timed out — check internet";
        return raw.Length > 80 ? raw[..80] : raw;
    }

    public void Dispose()
    {
        _loopCts?.Cancel();
        _pushCts?.Cancel();
        _loopCts?.Dispose();
        _pushCts?.Dispose();
        _syncLock.Dispose();
    }
}
