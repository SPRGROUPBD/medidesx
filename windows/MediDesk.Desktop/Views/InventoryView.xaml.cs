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
        BtnEditMed.IsEnabled = RolePermissions.CanManageMedicines(role);
        BtnAddBatch.IsEnabled = RolePermissions.CanManageMedicines(role);
        BtnEditBatchRate.IsEnabled = RolePermissions.CanManageMedicines(role);
        BtnAdjust.IsEnabled = RolePermissions.CanAdjustStock(role);
        LoadData();
    }

    private void LoadData(long? keepMedId = null)
    {
        var selectedId = keepMedId ?? (GridMedicines.SelectedItem as MedicineWithStock)?.Medicine.Id;
        _allMeds = App.Repository.GetMedicinesWithStock();
        ApplyFilter();
        if (selectedId.HasValue && GridMedicines.ItemsSource is IEnumerable<MedicineWithStock> rows)
        {
            var match = rows.FirstOrDefault(r => r.Medicine.Id == selectedId.Value);
            if (match != null)
            {
                GridMedicines.SelectedItem = match;
                GridBatches.ItemsSource = match.Batches;
            }
        }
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

    private void BtnAddMed_Click(object sender, RoutedEventArgs e) => ShowAddEditMedicineDialog(null);

    private void BtnEditMed_Click(object sender, RoutedEventArgs e)
    {
        if (GridMedicines.SelectedItem is not MedicineWithStock med)
        {
            MessageBox.Show("Select a medicine row first.", "Edit Medicine", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        ShowAddEditMedicineDialog(med);
    }

    private static string FormatNumTrim(double v)
    {
        if (v <= 0) return "";
        var s = v.ToString("0.00");
        return s.EndsWith(".00") ? s[..^3] : s.TrimEnd('0').TrimEnd('.');
    }

    private static string ComputeUnitLabel(string form, int pcs)
    {
        if (pcs <= 1) return PharmacyHelpers.DefaultUnitForDosageForm(form);
        var fl = (form ?? "").ToLowerInvariant();
        if (fl is "tablet" or "capsule")
            return pcs <= 20 ? $"Strip ({pcs})" : $"Box ({pcs})";
        return $"Box ({pcs})";
    }

    private static Grid TwoColGrid(UIElement left, UIElement right, double gap = 10)
    {
        var g = new Grid { Margin = new Thickness(0, 0, 0, 8) };
        g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(gap) });
        g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        Grid.SetColumn(left, 0);
        Grid.SetColumn(right, 2);
        g.Children.Add(left);
        g.Children.Add(right);
        return g;
    }

    private void ShowAddEditMedicineDialog(MedicineWithStock? existing)
    {
        var actor = App.CurrentUser;
        if (actor == null) return;
        var isEdit = existing != null;
        var refBatch = existing?.Batches.Where(b => !b.IsExpired).OrderBy(b => b.ExpiryDate).FirstOrDefault()
                       ?? existing?.Batches.FirstOrDefault();

        var dlg = new Window
        {
            Title = isEdit ? $"Edit Medicine — {existing!.BrandName}" : "Add New Medicine",
            Width = 500,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            ResizeMode = ResizeMode.NoResize,
            Owner = Window.GetWindow(this)
        };
        dlg.SetResourceReference(Window.BackgroundProperty, "AppBackground");

        var tbStyle = (Style)Application.Current.Resources["ModernTextBox"];
        var root = new StackPanel { Margin = new Thickness(20) };
        root.Children.Add(new TextBlock
        {
            Text = isEdit ? $"Edit Medicine — {existing!.BrandName}" : "Add New Medicine",
            FontSize = 17,
            FontWeight = FontWeights.Bold,
            Margin = new Thickness(0, 0, 0, 12)
        });

        StackPanel LabeledField(string label, string defVal, out TextBox tb)
        {
            var sp = new StackPanel();
            sp.Children.Add(new TextBlock { Text = label, FontWeight = FontWeights.SemiBold, FontSize = 12, Margin = new Thickness(0, 0, 0, 3) });
            tb = new TextBox { Text = defVal, Style = tbStyle, Height = 33 };
            sp.Children.Add(tb);
            return sp;
        }

        var brandPanel = LabeledField("Brand Name *", existing?.BrandName ?? "", out var txtBrand);
        var genericPanel = LabeledField("Generic Name", existing?.GenericName ?? "", out var txtGeneric);
        root.Children.Add(TwoColGrid(brandPanel, genericPanel));

        var mfgPanel = LabeledField("Manufacturer", existing?.Manufacturer ?? "", out var txtMfg);
        var catPanel = LabeledField("Category", existing?.Category ?? "General", out var txtCat);
        root.Children.Add(TwoColGrid(mfgPanel, catPanel));

        var formSp = new StackPanel();
        formSp.Children.Add(new TextBlock { Text = "Dosage Form", FontWeight = FontWeights.SemiBold, FontSize = 12, Margin = new Thickness(0, 0, 0, 3) });
        var cmbForm = new ComboBox { ItemsSource = PharmacyHelpers.DosageForms, Height = 33 };
        var existingFormIdx = Array.FindIndex(PharmacyHelpers.DosageForms, f => f.Equals(existing?.DosageForm, StringComparison.OrdinalIgnoreCase));
        cmbForm.SelectedIndex = existingFormIdx >= 0 ? existingFormIdx : 0;
        formSp.Children.Add(cmbForm);
        var strengthPanel = LabeledField("Strength (e.g., 500mg)", existing?.Strength ?? "", out var txtStrength);
        root.Children.Add(TwoColGrid(formSp, strengthPanel));

        var barcodePanel = LabeledField("Barcode", existing?.Barcode ?? "", out var txtBarcode);
        var rackPanel = LabeledField("Rack No. (e.g., R-01)", existing?.RackNo ?? "", out var txtRack);
        root.Children.Add(TwoColGrid(barcodePanel, rackPanel));

        // ─── Box & Per-Unit Rate Card ───────────────────────────
        var initPcs = existing?.PcsPerPack ?? PharmacyHelpers.ParsePcsPerPack(PharmacyHelpers.DefaultUnitForDosageForm("Tablet"));
        var initSellBox = refBatch?.SellingPrice ?? 0;
        var initBuyBox = refBatch?.PurchasePrice ?? 0;
        var initWhole = refBatch?.WholesalePrice ?? 0;
        var initFixedUnit = existing != null && existing.FixedSaleRate > 0
            ? existing.FixedSaleRate
            : (initPcs > 0 && initSellBox > 0 ? initSellBox / initPcs : 0);

        var rateCard = new Border
        {
            CornerRadius = new CornerRadius(8),
            Padding = new Thickness(12),
            Margin = new Thickness(0, 4, 0, 10)
        };
        rateCard.SetResourceReference(Border.BackgroundProperty, "BrandContainer");
        var rateStack = new StackPanel();
        var rateHeader = new TextBlock
        {
            Text = "Box / Pack & Per-Unit Rate (POS charges per unit)",
            FontWeight = FontWeights.Bold,
            FontSize = 12.5,
            Margin = new Thickness(0, 0, 0, 8)
        };
        rateHeader.SetResourceReference(TextBlock.ForegroundProperty, "OnBrandContainer");
        rateStack.Children.Add(rateHeader);

        var pcsPanel = LabeledField("Units per Box (e.g. 100)", initPcs.ToString(), out var txtPcs);
        var boxPackPanel = LabeledField("Box Packing (e.g. 10x10)", existing?.Medicine.BoxPacking ?? "", out var txtBoxPacking);
        rateStack.Children.Add(TwoColGrid(pcsPanel, boxPackPanel));

        var stripPackPanel = LabeledField("Strip Packing (Optional, e.g. 10)", existing?.Medicine.StripPacking ?? "", out var txtStripPacking);
        var unitPanel = LabeledField("Unit Label", existing?.UnitLabel ?? ComputeUnitLabel("Tablet", initPcs), out var txtUnit);
        rateStack.Children.Add(TwoColGrid(stripPackPanel, unitPanel));

        var boxMrpPanel = LabeledField("Box MRP / Sell (Tk)", FormatNumTrim(initSellBox), out var txtBoxMrp);
        var unitMrpPanel = LabeledField("Fixed Sale Rate / Unit (Tk)", FormatNumTrim(initFixedUnit), out var txtUnitMrp);
        rateStack.Children.Add(TwoColGrid(boxMrpPanel, unitMrpPanel));

        var boxBuyPanel = LabeledField("Box Buy / Purchase (Tk)", FormatNumTrim(initBuyBox), out var txtBoxBuy);
        var wholePanel = LabeledField("Wholesale Box (Optional)", FormatNumTrim(initWhole), out var txtWhole);
        rateStack.Children.Add(TwoColGrid(boxBuyPanel, wholePanel));

        var statusSp = new StackPanel { Margin = new Thickness(0, 0, 0, 6) };
        statusSp.Children.Add(new TextBlock { Text = "Medicine Status", FontWeight = FontWeights.SemiBold, FontSize = 12, Margin = new Thickness(0, 0, 0, 3) });
        var cmbStatus = new ComboBox { ItemsSource = new[] { "ACTIVE", "INACTIVE" }, Height = 33 };
        cmbStatus.SelectedIndex = existing != null && !existing.IsActive ? 1 : 0;
        statusSp.Children.Add(cmbStatus);
        rateStack.Children.Add(statusSp);

        var txtPreview = new TextBlock
        {
            FontSize = 12,
            FontWeight = FontWeights.SemiBold,
            Margin = new Thickness(0, 2, 0, 0)
        };
        txtPreview.SetResourceReference(TextBlock.ForegroundProperty, "OnBrandContainer");
        rateStack.Children.Add(txtPreview);

        var chkAllBatches = new CheckBox
        {
            Content = $"Update rate for all batches ({existing?.Batches.Count ?? 0})",
            IsChecked = true,
            Margin = new Thickness(0, 6, 0, 0),
            Visibility = isEdit && (existing?.Batches.Count ?? 0) > 1 ? Visibility.Visible : Visibility.Collapsed
        };
        rateStack.Children.Add(chkAllBatches);

        rateCard.Child = rateStack;
        root.Children.Add(rateCard);

        bool syncing = false;
        void RefreshPreview()
        {
            var pcs = Math.Max(1, int.TryParse(txtPcs.Text.Trim(), out var pv) ? pv : 1);
            var boxSell = double.TryParse(txtBoxMrp.Text.Trim(), out var bs) ? bs : 0;
            var boxBuy = double.TryParse(txtBoxBuy.Text.Trim(), out var bb) ? bb : 0;
            var uSell = boxSell / pcs;
            var uBuy = boxBuy / pcs;
            var uProf = uSell - uBuy;
            txtPreview.Text = (boxSell > 0 || boxBuy > 0)
                ? $"Per Unit: Sell Tk {uSell:0.00}  •  Buy Tk {uBuy:0.00}  •  Profit Tk {uProf:0.00}"
                : "Example: 100 pcs/box, Box MRP 500 -> Tk 5.00/pc, Box Buy 440 -> Tk 4.40/pc";
        }

        cmbForm.SelectionChanged += (_, _) =>
        {
            if (syncing) return;
            syncing = true;
            var form = cmbForm.SelectedItem?.ToString() ?? "Tablet";
            var defLabel = PharmacyHelpers.DefaultUnitForDosageForm(form);
            var defPcs = PharmacyHelpers.ParsePcsPerPack(defLabel);
            txtUnit.Text = defLabel;
            txtPcs.Text = defPcs.ToString();
            if (double.TryParse(txtBoxMrp.Text.Trim(), out var bs) && bs > 0)
                txtUnitMrp.Text = FormatNumTrim(bs / Math.Max(1, defPcs));
            syncing = false;
            RefreshPreview();
        };

        txtPcs.TextChanged += (_, _) =>
        {
            if (syncing) return;
            syncing = true;
            var form = cmbForm.SelectedItem?.ToString() ?? "Tablet";
            if (int.TryParse(txtPcs.Text.Trim(), out var pcs) && pcs > 0)
            {
                txtUnit.Text = ComputeUnitLabel(form, pcs);
                if (double.TryParse(txtBoxMrp.Text.Trim(), out var bs) && bs > 0)
                    txtUnitMrp.Text = FormatNumTrim(bs / pcs);
                else if (double.TryParse(txtUnitMrp.Text.Trim(), out var us) && us > 0)
                    txtBoxMrp.Text = FormatNumTrim(us * pcs);
            }
            syncing = false;
            RefreshPreview();
        };

        txtBoxMrp.TextChanged += (_, _) =>
        {
            if (syncing) return;
            syncing = true;
            var pcs = Math.Max(1, int.TryParse(txtPcs.Text.Trim(), out var pv) ? pv : 1);
            txtUnitMrp.Text = double.TryParse(txtBoxMrp.Text.Trim(), out var bs) && bs > 0
                ? FormatNumTrim(bs / pcs)
                : "";
            syncing = false;
            RefreshPreview();
        };

        txtUnitMrp.TextChanged += (_, _) =>
        {
            if (syncing) return;
            syncing = true;
            var pcs = Math.Max(1, int.TryParse(txtPcs.Text.Trim(), out var pv) ? pv : 1);
            txtBoxMrp.Text = double.TryParse(txtUnitMrp.Text.Trim(), out var us) && us > 0
                ? FormatNumTrim(us * pcs)
                : "";
            syncing = false;
            RefreshPreview();
        };

        txtBoxBuy.TextChanged += (_, _) => RefreshPreview();
        RefreshPreview();

        // Optional opening stock when adding a new medicine or editing a medicine with no batches yet
        TextBox? txtOpenQty = null, txtBatchNo = null, txtExpiry = null;
        if (!isEdit || existing!.Batches.Count == 0)
        {
            var openPanel = LabeledField("Opening Boxes (Optional)", "0", out txtOpenQty);
            var batchPanel = LabeledField("Batch No", $"B-{DateTime.Now:yyMM}", out txtBatchNo);
            root.Children.Add(TwoColGrid(openPanel, batchPanel));
            var expPanel = LabeledField("Expiry Date (YYYY-MM-DD)", DateTime.Today.AddMonths(18).ToString("yyyy-MM-dd"), out txtExpiry);
            var minPanel = LabeledField("Min Stock Alert", (existing?.Medicine.MinStockAlert ?? 15).ToString(), out var txtMinEdit);
            root.Children.Add(TwoColGrid(expPanel, minPanel));
            txtMinEdit.Tag = "MIN_STOCK";
        }
        else
        {
            var minSp = LabeledField("Min Stock Alert", existing!.Medicine.MinStockAlert.ToString(), out var txtMinOnly);
            minSp.Margin = new Thickness(0, 0, 0, 8);
            txtMinOnly.Tag = "MIN_STOCK";
            root.Children.Add(minSp);
        }

        int ReadMinStock()
        {
            foreach (var child in root.Children)
            {
                if (child is Panel p)
                {
                    foreach (var tb in FindTextBoxes(p))
                        if ((tb.Tag as string) == "MIN_STOCK" && int.TryParse(tb.Text.Trim(), out var ms))
                            return ms;
                }
            }
            return existing?.Medicine.MinStockAlert ?? 15;
        }

        var btns = new Grid { Margin = new Thickness(0, 10, 0, 0) };
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(10) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.4, GridUnitType.Star) });
        var cancel = new Button { Content = "Cancel", Style = (Style)Application.Current.Resources["OutlineButton"], Height = 38, IsCancel = true };
        var save = new Button { Content = isEdit ? "Update Medicine & Rate" : "Save Medicine", Style = (Style)Application.Current.Resources["PrimaryButton"], Height = 38, IsDefault = true };
        save.Click += (_, _) =>
        {
            if (string.IsNullOrWhiteSpace(txtBrand.Text))
            {
                MessageBox.Show("Please enter Brand Name.", "Validation", MessageBoxButton.OK, MessageBoxImage.Warning);
                return;
            }
            var form = cmbForm.SelectedItem?.ToString() ?? "Tablet";
            var pcs = Math.Max(1, int.TryParse(txtPcs.Text.Trim(), out var pv) ? pv : 1);
            var finalUnit = string.IsNullOrWhiteSpace(txtUnit.Text) ? ComputeUnitLabel(form, pcs) : txtUnit.Text.Trim();
            double? boxSell = double.TryParse(txtBoxMrp.Text.Trim(), out var bs) && bs >= 0 && !string.IsNullOrWhiteSpace(txtBoxMrp.Text) ? bs : null;
            double? boxBuy = double.TryParse(txtBoxBuy.Text.Trim(), out var bb) && bb >= 0 && !string.IsNullOrWhiteSpace(txtBoxBuy.Text) ? bb : null;
            double? whole = double.TryParse(txtWhole.Text.Trim(), out var wp) && wp >= 0 && !string.IsNullOrWhiteSpace(txtWhole.Text) ? wp : null;
            var openQty = txtOpenQty != null && int.TryParse(txtOpenQty.Text.Trim(), out var oq) ? Math.Max(0, oq) : 0;

            double? fixedUnitRate = double.TryParse(txtUnitMrp.Text.Trim(), out var fu) && fu >= 0 && !string.IsNullOrWhiteSpace(txtUnitMrp.Text) ? fu : null;
            var fixedRate = fixedUnitRate ?? (boxSell.HasValue && pcs > 0 ? boxSell.Value / pcs : 0);

            var medObj = new Medicine
            {
                Id = existing?.Medicine.Id ?? 0,
                BrandName = txtBrand.Text.Trim(),
                GenericName = txtGeneric.Text.Trim(),
                Manufacturer = txtMfg.Text.Trim(),
                Category = txtCat.Text.Trim(),
                DosageForm = form,
                Strength = txtStrength.Text.Trim(),
                Barcode = txtBarcode.Text.Trim(),
                RackNo = txtRack.Text.Trim(),
                UnitLabel = finalUnit,
                BoxPacking = txtBoxPacking.Text.Trim(),
                UnitsPerBox = pcs,
                StripPacking = txtStripPacking.Text.Trim(),
                FixedSaleRate = Math.Max(0, fixedRate),
                Status = cmbStatus.SelectedItem?.ToString() ?? "ACTIVE",
                MinStockAlert = ReadMinStock(),
                VatPercent = existing?.Medicine.VatPercent ?? 0,
                CreatedAt = existing?.Medicine.CreatedAt ?? PharmacyHelpers.NowMs()
            };

            var savedId = App.Repository.SaveMedicineWithRate(
                medObj, boxBuy, boxSell, whole, openQty,
                txtBatchNo?.Text.Trim() ?? "", txtExpiry?.Text.Trim() ?? "",
                chkAllBatches.IsChecked == true, actor);
            LoadData(savedId);
            dlg.DialogResult = true;
            dlg.Close();
        };
        Grid.SetColumn(cancel, 0);
        Grid.SetColumn(save, 2);
        btns.Children.Add(cancel);
        btns.Children.Add(save);
        root.Children.Add(btns);
        dlg.Content = new ScrollViewer { MaxHeight = 680, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = root };
        dlg.ShowDialog();
    }

    private static IEnumerable<TextBox> FindTextBoxes(DependencyObject parent)
    {
        for (var i = 0; i < System.Windows.Media.VisualTreeHelper.GetChildrenCount(parent); i++)
        {
            var c = System.Windows.Media.VisualTreeHelper.GetChild(parent, i);
            if (c is TextBox tb) yield return tb;
            foreach (var inner in FindTextBoxes(c)) yield return inner;
        }
    }

    private void BtnAddBatch_Click(object sender, RoutedEventArgs e)
    {
        if (GridMedicines.SelectedItem is not MedicineWithStock med)
        {
            MessageBox.Show("Select a medicine row first.", "Add Batch", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        ShowBatchPriceDialog(med, null);
    }

    private void BtnEditBatchRate_Click(object sender, RoutedEventArgs e)
    {
        if (GridMedicines.SelectedItem is not MedicineWithStock med || GridBatches.SelectedItem is not MedicineBatch batch)
        {
            MessageBox.Show("Select both a medicine and a batch row first.", "Edit Batch Rate", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        ShowBatchPriceDialog(med, batch);
    }

    private void ShowBatchPriceDialog(MedicineWithStock med, MedicineBatch? existingBatch)
    {
        var actor = App.CurrentUser;
        if (actor == null) return;
        var isEdit = existingBatch != null;
        var ppp = Math.Max(1, med.PcsPerPack);
        var refBatch = existingBatch ?? med.Batches.Where(b => !b.IsExpired).OrderBy(b => b.ExpiryDate).FirstOrDefault() ?? med.Batches.FirstOrDefault();

        var dlg = new Window
        {
            Title = isEdit ? $"Edit Rate — {med.BrandName} ({existingBatch!.BatchNo})" : $"Add Batch — {med.BrandName}",
            Width = 440,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            ResizeMode = ResizeMode.NoResize,
            Owner = Window.GetWindow(this)
        };
        dlg.SetResourceReference(Window.BackgroundProperty, "AppBackground");

        var tbStyle = (Style)Application.Current.Resources["ModernTextBox"];
        var root = new StackPanel { Margin = new Thickness(20) };
        root.Children.Add(new TextBlock
        {
            Text = isEdit ? $"Edit Rate — {existingBatch!.BatchNo}" : $"Add Batch — {med.BrandName}",
            FontSize = 16,
            FontWeight = FontWeights.Bold,
            Margin = new Thickness(0, 0, 0, 4)
        });
        root.Children.Add(new TextBlock
        {
            Text = $"{med.UnitLabel}  ({ppp} pcs per box/pack)",
            FontSize = 12,
            Margin = new Thickness(0, 0, 0, 12)
        });

        StackPanel LabeledField(string label, string defVal, out TextBox tb)
        {
            var sp = new StackPanel { Margin = new Thickness(0, 0, 0, 8) };
            sp.Children.Add(new TextBlock { Text = label, FontWeight = FontWeights.SemiBold, FontSize = 12, Margin = new Thickness(0, 0, 0, 3) });
            tb = new TextBox { Text = defVal, Style = tbStyle, Height = 33 };
            sp.Children.Add(tb);
            return sp;
        }

        TextBox? txtBatch = null, txtMfg = null, txtQty = null;
        if (!isEdit)
        {
            var bPanel = LabeledField("Batch No", $"B-{DateTime.Now:yyMM}", out txtBatch);
            var mPanel = LabeledField("Mfg Date (YYYY-MM-DD)", DateTime.Today.ToString("yyyy-MM-dd"), out txtMfg);
            root.Children.Add(TwoColGrid(bPanel, mPanel));
        }

        var expPanel = LabeledField("Expiry Date (YYYY-MM-DD)", existingBatch?.ExpiryDate ?? DateTime.Today.AddMonths(18).ToString("yyyy-MM-dd"), out var txtExp);
        if (!isEdit)
        {
            var qPanel = LabeledField("Quantity (Boxes/Packs)", "10", out txtQty);
            root.Children.Add(TwoColGrid(expPanel, qPanel));
        }
        else
        {
            root.Children.Add(expPanel);
        }

        var initSell = refBatch?.SellingPrice ?? 0;
        var initBuy = refBatch?.PurchasePrice ?? 0;
        var initWhole = refBatch?.WholesalePrice ?? initSell;

        var boxMrpPanel = LabeledField("Box MRP / Sell (Tk)", FormatNumTrim(initSell), out var txtBoxMrp);
        var unitMrpPanel = LabeledField("Per Unit Sell (Tk)", FormatNumTrim(initSell > 0 ? initSell / ppp : 0), out var txtUnitMrp);
        root.Children.Add(TwoColGrid(boxMrpPanel, unitMrpPanel));

        var boxBuyPanel = LabeledField("Box Buy / Purchase (Tk)", FormatNumTrim(initBuy), out var txtBoxBuy);
        var wholePanel = LabeledField("Wholesale Box (Tk)", FormatNumTrim(initWhole), out var txtWhole);
        root.Children.Add(TwoColGrid(boxBuyPanel, wholePanel));

        var txtPreview = new TextBlock { FontSize = 12, FontWeight = FontWeights.SemiBold, Margin = new Thickness(0, 2, 0, 12) };
        root.Children.Add(txtPreview);

        bool syncing = false;
        void RefreshPreview()
        {
            var bs = double.TryParse(txtBoxMrp.Text.Trim(), out var v1) ? v1 : 0;
            var bb = double.TryParse(txtBoxBuy.Text.Trim(), out var v2) ? v2 : 0;
            txtPreview.Text = $"Per Unit: Sell Tk {bs / ppp:0.00}  •  Buy Tk {bb / ppp:0.00}  •  Profit Tk {(bs - bb) / ppp:0.00}";
        }
        txtBoxMrp.TextChanged += (_, _) =>
        {
            if (syncing) return;
            syncing = true;
            txtUnitMrp.Text = double.TryParse(txtBoxMrp.Text.Trim(), out var bs) && bs > 0 ? FormatNumTrim(bs / ppp) : "";
            syncing = false;
            RefreshPreview();
        };
        txtUnitMrp.TextChanged += (_, _) =>
        {
            if (syncing) return;
            syncing = true;
            txtBoxMrp.Text = double.TryParse(txtUnitMrp.Text.Trim(), out var us) && us > 0 ? FormatNumTrim(us * ppp) : "";
            syncing = false;
            RefreshPreview();
        };
        txtBoxBuy.TextChanged += (_, _) => RefreshPreview();
        RefreshPreview();

        var btns = new Grid();
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(10) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.4, GridUnitType.Star) });
        var cancel = new Button { Content = "Cancel", Style = (Style)Application.Current.Resources["OutlineButton"], Height = 36, IsCancel = true };
        var save = new Button { Content = isEdit ? "Update Rate" : "Save Batch", Style = (Style)Application.Current.Resources["PrimaryButton"], Height = 36, IsDefault = true };
        save.Click += (_, _) =>
        {
            var pp = double.TryParse(txtBoxBuy.Text.Trim(), out var bVal) ? Math.Max(0, bVal) : 0;
            var sp = double.TryParse(txtBoxMrp.Text.Trim(), out var sVal) ? Math.Max(0, sVal) : 0;
            var wp = double.TryParse(txtWhole.Text.Trim(), out var wVal) ? Math.Max(0, wVal) : sp;
            var exp = txtExp.Text.Trim();
            if (isEdit)
            {
                App.Repository.UpdateBatchPrices(existingBatch!.Id, med.BrandName, existingBatch.BatchNo, pp, sp, wp, exp, actor);
            }
            else
            {
                var qty = txtQty != null && int.TryParse(txtQty.Text.Trim(), out var qVal) ? Math.Max(0, qVal) : 0;
                App.Repository.AddBatch(med.Medicine.Id, med.BrandName, txtBatch?.Text.Trim() ?? $"B-{DateTime.Now:yyMM}",
                    txtMfg?.Text.Trim() ?? DateTime.Today.ToString("yyyy-MM-dd"), exp, pp, sp, wp, qty, actor);
            }
            LoadData(med.Medicine.Id);
            dlg.DialogResult = true;
            dlg.Close();
        };
        Grid.SetColumn(cancel, 0);
        Grid.SetColumn(save, 2);
        btns.Children.Add(cancel);
        btns.Children.Add(save);
        root.Children.Add(btns);
        dlg.Content = root;
        dlg.ShowDialog();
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
            LoadData(med.Medicine.Id);
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Adjustment Blocked", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }
}
