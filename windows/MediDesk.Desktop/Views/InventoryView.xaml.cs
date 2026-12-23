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
                m.Manufacturer.ToLowerInvariant().Contains(q) ||
                m.RackNo.ToLowerInvariant().Contains(q)).ToList();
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
        var actor = App.CurrentUser;
        if (actor == null) return;
        var dlg = new Window
        {
            Title = "Add New Medicine",
            Width = 450,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            ResizeMode = ResizeMode.NoResize,
            Owner = Window.GetWindow(this)
        };
        dlg.SetResourceReference(Window.BackgroundProperty, "AppBackground");

        var tbStyle = (Style)Application.Current.Resources["ModernTextBox"];
        var root = new StackPanel { Margin = new Thickness(20) };
        root.Children.Add(new TextBlock { Text = "Add New Medicine", FontSize = 17, FontWeight = FontWeights.Bold, Margin = new Thickness(0, 0, 0, 12) });

        TextBox MakeField(string label, string defVal = "")
        {
            root.Children.Add(new TextBlock { Text = label, FontWeight = FontWeights.SemiBold, FontSize = 12.5, Margin = new Thickness(0, 0, 0, 4) });
            var tb = new TextBox { Text = defVal, Style = tbStyle, Height = 34, Margin = new Thickness(0, 0, 0, 8) };
            root.Children.Add(tb);
            return tb;
        }

        var txtBrand = MakeField("Brand Name");
        var txtGeneric = MakeField("Generic Name");
        var txtMfg = MakeField("Manufacturer");

        root.Children.Add(new TextBlock { Text = "Dosage Form (Tablet / Capsule / Syrup / PFS / Suspension / Pot / Vial)", FontWeight = FontWeights.SemiBold, FontSize = 12.5, Margin = new Thickness(0, 0, 0, 4) });
        var cmbForm = new ComboBox { ItemsSource = PharmacyHelpers.DosageForms, SelectedIndex = 0, Height = 34, Margin = new Thickness(0, 0, 0, 8) };
        root.Children.Add(cmbForm);

        var txtCat = MakeField("Category", "General");
        var txtStrength = MakeField("Strength", "");
        var txtBarcode = MakeField("Barcode", "");
        var txtRack = MakeField("Rack No. (e.g., R-01)", "");
        var txtUnit = MakeField("Unit Label", PharmacyHelpers.DefaultUnitForDosageForm("Tablet"));
        var txtMinStock = MakeField("Min Stock Alert", "15");

        cmbForm.SelectionChanged += (_, _) =>
        {
            var form = cmbForm.SelectedItem?.ToString() ?? "Tablet";
            txtUnit.Text = PharmacyHelpers.DefaultUnitForDosageForm(form);
        };

        var btns = new Grid { Margin = new Thickness(0, 8, 0, 0) };
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(10) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.4, GridUnitType.Star) });
        var cancel = new Button { Content = "Cancel", Style = (Style)Application.Current.Resources["OutlineButton"], Height = 38, IsCancel = true };
        var save = new Button { Content = "Save Medicine", Style = (Style)Application.Current.Resources["PrimaryButton"], Height = 38, IsDefault = true };
        save.Click += (_, _) =>
        {
            if (string.IsNullOrWhiteSpace(txtBrand.Text))
            {
                MessageBox.Show("Please enter Brand Name.", "Validation", MessageBoxButton.OK, MessageBoxImage.Warning);
                return;
            }
            var form = cmbForm.SelectedItem?.ToString() ?? "Tablet";
            App.Repository.SaveMedicine(new Medicine
            {
                BrandName = txtBrand.Text.Trim(),
                GenericName = txtGeneric.Text.Trim(),
                Manufacturer = txtMfg.Text.Trim(),
                Category = txtCat.Text.Trim(),
                DosageForm = form,
                Strength = txtStrength.Text.Trim(),
                Barcode = txtBarcode.Text.Trim(),
                RackNo = txtRack.Text.Trim(),
                UnitLabel = string.IsNullOrWhiteSpace(txtUnit.Text) ? PharmacyHelpers.DefaultUnitForDosageForm(form) : txtUnit.Text.Trim(),
                MinStockAlert = int.TryParse(txtMinStock.Text, out var ms) ? ms : 15
            }, actor);
            LoadData();
            dlg.DialogResult = true;
            dlg.Close();
        };
        Grid.SetColumn(cancel, 0);
        Grid.SetColumn(save, 2);
        btns.Children.Add(cancel);
        btns.Children.Add(save);
        root.Children.Add(btns);
        dlg.Content = new ScrollViewer { MaxHeight = 640, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = root };
        dlg.ShowDialog();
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
