using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using MediDesk.Desktop.Models;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop.Views;

public partial class PosView : UserControl
{
    private List<MedicineWithStock> _allMedicines = new();
    private readonly List<CartItem> _cart = new();
    private string _rateMode = "FIXED"; // FIXED or BATCH

    public PosView()
    {
        InitializeComponent();

        var role = RolePermissions.Parse(App.CurrentUser?.Role);
        if (RolePermissions.CanAllowNegativeStock(role))
            ChkNegativeOverride.Visibility = Visibility.Visible;

        var formItems = new List<string> { "All Forms" };
        formItems.AddRange(PharmacyHelpers.DosageForms);
        CmbFormFilter.ItemsSource = formItems;
        CmbFormFilter.SelectedIndex = 0;

        if (TxtVatPct != null && App.Settings.DefaultVatPercent > 0)
            TxtVatPct.Text = App.Settings.DefaultVatPercent.ToString("0.##");

        UpdateRateModeButtons();
        LoadData();
    }

    private void UpdateRateModeButtons()
    {
        if (BtnRateFixed == null || BtnRateBatch == null || TxtRateHint == null) return;
        var primary = (Style)Application.Current.Resources["PrimaryButton"];
        var outline = (Style)Application.Current.Resources["OutlineButton"];
        var isFixed = _rateMode == "FIXED";
        BtnRateFixed.Style = isFixed ? primary : outline;
        BtnRateBatch.Style = isFixed ? outline : primary;
        TxtRateHint.Text = isFixed
            ? "Fixed Rate: uses medicine's fixed per-unit sale price"
            : "Batch Wise: uses selected batch's sale price";
    }

    private void BtnRateFixed_Click(object sender, RoutedEventArgs e)
    {
        _rateMode = "FIXED";
        UpdateRateModeButtons();
    }

    private void BtnRateBatch_Click(object sender, RoutedEventArgs e)
    {
        _rateMode = "BATCH";
        UpdateRateModeButtons();
    }

    private void LoadData()
    {
        _allMedicines = App.Repository.GetMedicinesWithStock();
        ApplySearch();

        var customers = new List<Customer> { new() { Id = 0, Name = "Walk-in Customer" } };
        customers.AddRange(App.Repository.GetCustomers());
        CmbCustomer.ItemsSource = customers;
        CmbCustomer.SelectedIndex = 0;

        RefreshCart();
    }

    private void ApplySearch()
    {
        var q = TxtSearch.Text.Trim().ToLowerInvariant();
        var form = CmbFormFilter?.SelectedItem?.ToString() ?? "All Forms";
        GridMedicines.ItemsSource = _allMedicines.Where(m =>
        {
            var matchForm = form == "All Forms" || m.DosageForm.Equals(form, StringComparison.OrdinalIgnoreCase);
            var matchQ = string.IsNullOrWhiteSpace(q) ||
                m.BrandName.ToLowerInvariant().Contains(q) ||
                m.GenericName.ToLowerInvariant().Contains(q) ||
                m.Barcode.ToLowerInvariant().Contains(q) ||
                m.DosageForm.ToLowerInvariant().Contains(q) ||
                m.RackNo.ToLowerInvariant().Contains(q);
            return matchForm && matchQ;
        }).ToList();
    }

    private void TxtSearch_TextChanged(object sender, TextChangedEventArgs e) => ApplySearch();

    private void CmbFormFilter_SelectionChanged(object sender, SelectionChangedEventArgs e) => ApplySearch();

    private void CmbCustomer_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (TxtCustomerName == null || TxtCustomerPhone == null) return;
        if (CmbCustomer.SelectedItem is Customer c && c.Id > 0)
        {
            TxtCustomerName.Text = c.Name;
            TxtCustomerPhone.Text = c.Phone;
        }
        else
        {
            TxtCustomerName.Text = "";
            TxtCustomerPhone.Text = "";
        }
    }

    private void TxtBarcode_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key != Key.Enter) return;
        var code = TxtBarcode.Text.Trim();
        TxtBarcode.Clear();
        if (string.IsNullOrEmpty(code)) return;

        var med = _allMedicines.FirstOrDefault(m => m.Barcode.Equals(code, StringComparison.OrdinalIgnoreCase));
        if (med == null)
        {
            MessageBox.Show($"No medicine found for barcode: {code}", "Barcode Scan", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        OpenQtyDialog(med);
    }

    private void GridMedicines_Select(object sender, MouseButtonEventArgs e)
    {
        if (GridMedicines.SelectedItem is MedicineWithStock med)
            OpenQtyDialog(med);
    }

    private void BtnRowAdd_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.DataContext is MedicineWithStock med)
            OpenQtyDialog(med);
    }

    private void OpenQtyDialog(MedicineWithStock med)
    {
        if (!med.IsActive)
        {
            MessageBox.Show($"'{med.BrandName}' is marked INACTIVE and cannot be sold.", "Medicine Inactive", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }
        var validBatches = med.Batches.Where(b => !b.IsExpired && b.TotalPieces(med.PcsPerPack) > 0).ToList();
        if (validBatches.Count == 0)
        {
            MessageBox.Show($"'{med.BrandName}' has no non-expired stock available.", "Stock Blocked", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }

        var dlg = new QuantityCourseDialog(med, _rateMode) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true || dlg.SelectedBatch == null) return;

        var newItem = new CartItem
        {
            Medicine = med.Medicine,
            Batch = dlg.SelectedBatch,
            Qty = dlg.SelectedQty,
            IsPieceMode = dlg.SelectedSaleUnit == "UNIT",
            SaleUnit = dlg.SelectedSaleUnit,
            RateMode = dlg.SelectedRateMode,
            CustomUnitPrice = dlg.SelectedUnitPrice,
            PcsPerPack = med.PcsPerPack,
            DoseNote = dlg.DoseNote
        };

        var existing = _cart.FirstOrDefault(c => c.CartKey == newItem.CartKey);
        if (existing != null)
        {
            existing.Qty += newItem.Qty;
            existing.CustomUnitPrice = newItem.CustomUnitPrice;
            if (!string.IsNullOrWhiteSpace(newItem.DoseNote)) existing.DoseNote = newItem.DoseNote;
        }
        else
        {
            _cart.Add(newItem);
        }

        RefreshCart();
    }

    private void BtnRemoveItem_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.DataContext is CartItem item)
        {
            _cart.Remove(item);
            RefreshCart();
        }
    }

    private void BtnClearCart_Click(object sender, RoutedEventArgs e)
    {
        _cart.Clear();
        RefreshCart();
    }

    private void RefreshCart()
    {
        GridCart.ItemsSource = null;
        GridCart.ItemsSource = _cart;
        RecalcTotals();
    }

    private static double ParseDouble(TextBox tb) =>
        double.TryParse(tb.Text.Trim(), out var v) && v >= 0 ? v : 0;

    private double GetTotalDiscount(double subtotal)
    {
        if (TxtDiscountPct == null || TxtFlatDiscount == null) return 0;
        var pct = Math.Min(100, ParseDouble(TxtDiscountPct));
        var flat = ParseDouble(TxtFlatDiscount);
        var total = subtotal * (pct / 100.0) + flat;
        return Math.Round(Math.Max(0, Math.Min(total, subtotal)), 2);
    }

    private double GetVatPercent() => TxtVatPct == null ? 0 : Math.Min(100, ParseDouble(TxtVatPct));

    private double GetNetTotal()
    {
        var subtotal = _cart.Sum(c => c.LineTotal);
        var totalDiscount = GetTotalDiscount(subtotal);
        var taxable = Math.Max(0, subtotal - totalDiscount);
        var vat = Math.Round(taxable * GetVatPercent() / 100.0, 2);
        return Math.Round(taxable + vat, 2);
    }

    private void PaymentField_Changed(object sender, TextChangedEventArgs e) => RecalcTotals();

    private void RecalcTotals()
    {
        if (TxtSubtotal == null || TxtNetTotal == null || TxtDueChange == null) return;
        var subtotal = _cart.Sum(c => c.LineTotal);
        var totalDiscount = GetTotalDiscount(subtotal);
        var taxable = Math.Max(0, subtotal - totalDiscount);
        var vatPct = GetVatPercent();
        var vatAmt = Math.Round(taxable * vatPct / 100.0, 2);
        var net = Math.Round(taxable + vatAmt, 2);
        var paid = ParseDouble(TxtCash) + ParseDouble(TxtBkash) + ParseDouble(TxtNagad);
        var due = paid < net ? net - paid : 0;
        var change = paid > net ? paid - net : 0;

        var summary = $"Subtotal: Tk {subtotal:0.00}";
        if (totalDiscount > 0) summary += $" (-{totalDiscount:0.00})";
        if (vatAmt > 0) summary += $" (+VAT {vatAmt:0.00})";
        TxtSubtotal.Text = summary;
        TxtNetTotal.Text = $"NET: Tk {net:0.00}";
        TxtDueChange.Text = $"Due: Tk {due:0.00}  |  Change: Tk {change:0.00}";
    }

    private void BtnFillCash_Click(object sender, RoutedEventArgs e)
    {
        var net = GetNetTotal();
        TxtCash.Text = net.ToString("0.00");
        TxtBkash.Text = "0";
        TxtNagad.Text = "0";
        RecalcTotals();
    }

    private void BtnCompleteSale_Click(object sender, RoutedEventArgs e)
    {
        if (_cart.Count == 0)
        {
            MessageBox.Show("Cart is empty. Click a medicine to add items.", "POS Billing", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var actor = App.CurrentUser;
        if (actor == null) return;

        var selectedCust = CmbCustomer.SelectedItem as Customer;
        var customer = selectedCust != null && selectedCust.Id > 0 ? selectedCust : null;
        var subtotal = _cart.Sum(c => c.LineTotal);
        var totalDiscount = GetTotalDiscount(subtotal);

        try
        {
            var receipt = App.Repository.CompleteSale(
                clientRequestId: $"win_{Guid.NewGuid():N}",
                items: _cart.ToList(),
                customer: customer,
                customerNameInput: TxtCustomerName.Text,
                customerPhoneInput: TxtCustomerPhone.Text,
                discountAmount: totalDiscount,
                vatPercent: GetVatPercent(),
                cashPaid: ParseDouble(TxtCash),
                bkashPaid: ParseDouble(TxtBkash),
                nagadPaid: ParseDouble(TxtNagad),
                allowNegativeStock: ChkNegativeOverride.IsChecked == true,
                note: "",
                actor: actor);

            _cart.Clear();
            TxtDiscountPct.Text = "0";
            TxtFlatDiscount.Text = "0";
            TxtVatPct.Text = App.Settings.DefaultVatPercent > 0 ? App.Settings.DefaultVatPercent.ToString("0.##") : "0";
            TxtCustomerName.Text = "";
            TxtCustomerPhone.Text = "";
            TxtCash.Text = "0";
            TxtBkash.Text = "0";
            TxtNagad.Text = "0";
            LoadData();

            if (Window.GetWindow(this) is MainWindow mw) mw.RefreshChrome();

            var preview = new ReceiptPreviewWindow(receipt) { Owner = Window.GetWindow(this) };
            preview.ShowDialog();
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Checkout Error", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }
}
