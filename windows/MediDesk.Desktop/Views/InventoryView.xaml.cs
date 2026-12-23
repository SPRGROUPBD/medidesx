using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Models;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop.Views;

public partial class InventoryView : UserControl
{
    private List<MedicineWithStock> _allMeds = new();

    public InventoryView()
    {
        InitializeComponent();
        var role = RolePermissions.Parse(App.CurrentUser?.Role);
        BtnAddMed.IsEnabled = RolePermissions.CanManageMedicines(role);
        BtnAddBatch.IsEnabled = RolePermissions.CanManageMedicines(role);
        BtnAdjust.IsEnabled = RolePermissions.CanAdjustStock(role);
        LoadData();
    }

    private void LoadData()
    {
        _allMeds = App.Repository.GetMedicinesWithStock();
        ApplyFilter();
        GridLedger.ItemsSource = App.Repository.GetStockLedger();
    }

    private void ApplyFilter()
    {
        var q = TxtSearch.Text.Trim().ToLowerInvariant();
        GridMedicines.ItemsSource = string.IsNullOrWhiteSpace(q)
            ? _allMeds
            : _allMeds.Where(m =>
                m.BrandName.ToLowerInvariant().Contains(q) ||
                m.GenericName.ToLowerInvariant().Contains(q) ||
                m.Barcode.ToLowerInvariant().Contains(q) ||
                m.Manufacturer.ToLowerInvariant().Contains(q)).ToList();
    }

    private void TxtSearch_TextChanged(object sender, TextChangedEventArgs e) => ApplyFilter();

    private void GridMedicines_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (GridMedicines.SelectedItem is MedicineWithStock m)
            GridBatches.ItemsSource = m.Batches;
        else
            GridBatches.ItemsSource = null;
    }

    private void BtnAddMed_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new SimpleFormDialog("Add New Medicine", new[]
        {
            ("Brand Name", "e.g. Napa 500"),
            ("Generic Name", "Paracetamol"),
            ("Manufacturer", "Beximco Pharma"),
            ("Category", "Pain & Fever"),
            ("Strength", "500mg"),
            ("Barcode", ""),
            ("Unit Label", "Strip (10)"),
            ("Min Stock Alert", "15")
        }) { Owner = Window.GetWindow(this) };

        if (dlg.ShowDialog() != true || App.CurrentUser == null) return;
        if (string.IsNullOrWhiteSpace(dlg.Values[0])) return;

        App.Repository.SaveMedicine(new Medicine
        {
            BrandName = dlg.Values[0],
            GenericName = dlg.Values[1],
            Manufacturer = dlg.Values[2],
            Category = dlg.Values[3],
            Strength = dlg.Values[4],
            Barcode = dlg.Values[5],
            UnitLabel = string.IsNullOrWhiteSpace(dlg.Values[6]) ? "Strip (10)" : dlg.Values[6],
            MinStockAlert = int.TryParse(dlg.Values[7], out var ms) ? ms : 15
        }, App.CurrentUser);

        LoadData();
    }

    private void BtnAddBatch_Click(object sender, RoutedEventArgs e)
    {
        if (GridMedicines.SelectedItem is not MedicineWithStock med)
        {
            MessageBox.Show("Select a medicine row first.", "Add Batch", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var dlg = new SimpleFormDialog($"Add Batch — {med.BrandName}", new[]
        {
            ("Batch No", $"B-{DateTime.Now:yyMM}"),
            ("Mfg Date (YYYY-MM-DD)", DateTime.Today.ToString("yyyy-MM-dd")),
            ("Expiry Date (YYYY-MM-DD)", DateTime.Today.AddMonths(18).ToString("yyyy-MM-dd")),
            ("Purchase Price (Tk)", "50"),
            ("Selling Price (Tk)", "70"),
            ("Wholesale Price (Tk)", "60"),
            ("Quantity (Packs)", "20")
        }) { Owner = Window.GetWindow(this) };

        if (dlg.ShowDialog() != true || App.CurrentUser == null) return;
        App.Repository.AddBatch(
            med.Medicine.Id, med.BrandName, dlg.Values[0], dlg.Values[1], dlg.Values[2],
            double.TryParse(dlg.Values[3], out var pp) ? pp : 0,
            double.TryParse(dlg.Values[4], out var sp) ? sp : 0,
            double.TryParse(dlg.Values[5], out var wp) ? wp : 0,
            int.TryParse(dlg.Values[6], out var qty) ? qty : 0,
            App.CurrentUser);

        LoadData();
    }

    private void BtnAdjust_Click(object sender, RoutedEventArgs e)
    {
        if (GridMedicines.SelectedItem is not MedicineWithStock med || GridBatches.SelectedItem is not MedicineBatch batch)
        {
            MessageBox.Show("Select both a medicine and a batch row first.", "Adjust Stock", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var dlg = new SimpleFormDialog($"Adjust Stock — {med.BrandName} ({batch.BatchNo})", new[]
        {
            ("Pack Qty Change (+/-)", "-1"),
            ("Audit Reason", "Physical count adjustment")
        }) { Owner = Window.GetWindow(this) };

        if (dlg.ShowDialog() != true || App.CurrentUser == null) return;
        if (!int.TryParse(dlg.Values[0], out var delta)) return;

        try
        {
            App.Repository.AdjustBatchStock(batch, med.BrandName, delta, dlg.Values[1], App.CurrentUser);
            LoadData();
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Adjustment Blocked", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }
}
