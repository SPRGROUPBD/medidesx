using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Models;

namespace MediDesk.Desktop.Views;

public partial class PurchasesView : UserControl
{
    public PurchasesView()
    {
        InitializeComponent();
        TxtBatch.Text = $"PO-{DateTime.Now:yyMM}";
        TxtExpiry.Text = DateTime.Today.AddMonths(18).ToString("yyyy-MM-dd");
        LoadData();
    }

    private void LoadData()
    {
        CmbSupplier.ItemsSource = App.Repository.GetSuppliers();
        if (CmbSupplier.Items.Count > 0) CmbSupplier.SelectedIndex = 0;

        var meds = App.Repository.GetMedicinesWithStock().Select(m => m.Medicine).ToList();
        CmbMedicine.ItemsSource = meds;
        if (meds.Count > 0) CmbMedicine.SelectedIndex = 0;

        GridPurchases.ItemsSource = App.Repository.GetPurchases();
        UpdateCalcPreview();
    }

    private void CmbMedicine_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (CmbMedicine.SelectedItem is Medicine med && TxtUnitsPerBox != null)
        {
            TxtUnitsPerBox.Text = Math.Max(1, med.PcsPerPack).ToString();
            UpdateCalcPreview();
        }
    }

    private void PurchaseField_Changed(object sender, TextChangedEventArgs e) => UpdateCalcPreview();

    private void UpdateCalcPreview()
    {
        if (TxtCalcSummary == null || TxtQty == null || TxtUnitsPerBox == null || TxtBuy == null || TxtDiscount == null) return;
        var qty = int.TryParse(TxtQty.Text.Trim(), out var q) ? Math.Max(0, q) : 0;
        var upb = int.TryParse(TxtUnitsPerBox.Text.Trim(), out var u) ? Math.Max(1, u) : 1;
        var buy = double.TryParse(TxtBuy.Text.Trim(), out var b) ? Math.Max(0, b) : 0;
        var disc = double.TryParse(TxtDiscount.Text.Trim(), out var d) ? Math.Max(0, d) : 0;
        var unitBuy = buy / upb;
        var net = Math.Max(0, qty * buy - disc);
        TxtCalcSummary.Text = $"Auto Per-Unit Buy: Tk {unitBuy:0.00}  •  Total Units: {qty * upb}  •  Net Total: Tk {net:0.00}";
    }

    private void BtnRecord_Click(object sender, RoutedEventArgs e)
    {
        if (App.CurrentUser == null || CmbSupplier.SelectedItem is not Supplier sup || CmbMedicine.SelectedItem is not Medicine med)
        {
            MessageBox.Show("Select supplier and medicine.", "Purchase", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var qty = int.TryParse(TxtQty.Text.Trim(), out var q) ? q : 0;
        var upb = int.TryParse(TxtUnitsPerBox.Text.Trim(), out var u) ? Math.Max(1, u) : Math.Max(1, med.PcsPerPack);
        var buy = double.TryParse(TxtBuy.Text.Trim(), out var bp) ? bp : 0;
        var mrp = double.TryParse(TxtMrp.Text.Trim(), out var mp) ? mp : 0;
        var sell = double.TryParse(TxtSell.Text.Trim(), out var sp) ? sp : mrp;
        var disc = double.TryParse(TxtDiscount.Text.Trim(), out var dp) ? Math.Max(0, dp) : 0;
        var paid = double.TryParse(TxtPaid.Text.Trim(), out var pd) ? Math.Max(0, pd) : 0;
        if (qty <= 0 || buy <= 0)
        {
            MessageBox.Show("Enter valid box quantity and purchase price.", "Purchase", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }
        if (sell <= 0 && mrp > 0) sell = mrp;
        if (mrp <= 0 && sell > 0) mrp = sell;

        App.Repository.RecordPurchase(sup, med, TxtBatch.Text.Trim(), DateTime.Today.ToString("yyyy-MM-dd"),
            TxtExpiry.Text.Trim(), qty, upb, buy, mrp, sell, (buy + sell) / 2.0, disc, paid, "CASH", App.CurrentUser);
        LoadData();
        MessageBox.Show("Purchase invoice saved and batch stock updated automatically.", "Purchase Saved", MessageBoxButton.OK, MessageBoxImage.Information);
    }

    private void BtnReturnPurchase_Click(object sender, RoutedEventArgs e)
    {
        if (App.CurrentUser == null || GridPurchases.SelectedItem is not Purchase po)
        {
            MessageBox.Show("Select a purchase invoice row first.", "Purchase Return", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        if (po.Status.Equals("RETURNED", StringComparison.OrdinalIgnoreCase))
        {
            MessageBox.Show("This purchase invoice is already returned.", "Purchase Return", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var confirm = MessageBox.Show(
            $"Return purchase invoice {po.InvoiceNo} ({po.SupplierName})?\nBatch stock and supplier balance will be adjusted automatically.",
            "Confirm Purchase Return", MessageBoxButton.YesNo, MessageBoxImage.Question);
        if (confirm != MessageBoxResult.Yes) return;

        try
        {
            App.Repository.ProcessPurchaseReturn(po, "Returned from desktop purchase register", App.CurrentUser);
            LoadData();
            MessageBox.Show($"Purchase {po.InvoiceNo} returned successfully.", "Purchase Returned", MessageBoxButton.OK, MessageBoxImage.Information);
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Return Error", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }
}
