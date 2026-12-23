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
    }

    private void BtnRecord_Click(object sender, RoutedEventArgs e)
    {
        if (App.CurrentUser == null || CmbSupplier.SelectedItem is not Supplier sup || CmbMedicine.SelectedItem is not Medicine med)
        {
            MessageBox.Show("Select supplier and medicine.", "Purchase", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var qty = int.TryParse(TxtQty.Text, out var q) ? q : 0;
        var buy = double.TryParse(TxtBuy.Text, out var bp) ? bp : 0;
        var sell = double.TryParse(TxtSell.Text, out var sp) ? sp : 0;
        var paid = double.TryParse(TxtPaid.Text, out var pd) ? pd : 0;
        if (qty <= 0 || buy <= 0)
        {
            MessageBox.Show("Enter valid quantity and purchase price.", "Purchase", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }

        App.Repository.RecordPurchase(sup, med, TxtBatch.Text, DateTime.Today.ToString("yyyy-MM-dd"),
            TxtExpiry.Text, qty, buy, sell, (buy + sell) / 2.0, paid, "CASH", App.CurrentUser);
        LoadData();
        MessageBox.Show("Purchase recorded and batch added to stock.", "Purchase Saved", MessageBoxButton.OK, MessageBoxImage.Information);
    }
}
