using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Models;

namespace MediDesk.Desktop.Views;

public partial class QuantityCourseDialog : Window
{
    private readonly MedicineWithStock _med;
    private readonly List<MedicineBatch> _validBatches;
    private bool _isPieceMode;
    private int _selectedDays;
    private int _selectedDose = 1;
    private bool _suppressTextEvent;

    public MedicineBatch? SelectedBatch { get; private set; }
    public int SelectedQty { get; private set; } = 1;
    public bool IsPieceMode => _isPieceMode;
    public string DoseNote { get; private set; } = "";

    private sealed class BatchOption
    {
        public MedicineBatch Batch { get; init; } = new();
        public int PcsPerPack { get; init; }
        public override string ToString()
        {
            var priceText = PcsPerPack > 1
                ? $"Tk {Batch.SellingPrice / PcsPerPack:0.00}/pc (Box Tk {Batch.SellingPrice:0.00})"
                : $"Tk {Batch.SellingPrice:0.00}";
            return $"{Batch.BatchNo}  •  Exp: {Batch.ExpiryDate}  •  Stock: {Batch.FormatStock(PcsPerPack)}  •  {priceText}";
        }
    }

    public QuantityCourseDialog(MedicineWithStock med)
    {
        _med = med;
        _validBatches = med.Batches.Where(b => !b.IsExpired).OrderBy(b => b.ExpiryDate).ToList();
        _isPieceMode = med.PcsPerPack > 1;

        InitializeComponent();

        TxtMedTitle.Text = med.BrandName;
        TxtMedSubtitle.Text = $"{med.GenericName}  •  {med.Strength}  •  {med.UnitLabel}";

        var options = _validBatches.Select(b => new BatchOption { Batch = b, PcsPerPack = med.PcsPerPack }).ToList();
        CmbBatch.ItemsSource = options;
        if (options.Count > 0) CmbBatch.SelectedIndex = 0;

        if (med.PcsPerPack <= 1)
        {
            BtnPieceMode.IsEnabled = false;
            CoursePanel.Visibility = Visibility.Collapsed;
        }

        UpdateModeButtons();
        Recalc();
    }

    private void UpdateModeButtons()
    {
        var primary = (Style)Application.Current.Resources["PrimaryButton"];
        var outline = (Style)Application.Current.Resources["OutlineButton"];
        BtnPieceMode.Style = _isPieceMode ? primary : outline;
        BtnPackMode.Style = _isPieceMode ? outline : primary;
        CoursePanel.Visibility = _isPieceMode && _med.PcsPerPack > 1 ? Visibility.Visible : Visibility.Collapsed;
    }

    private void CmbBatch_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (CmbBatch.SelectedItem is BatchOption opt) SelectedBatch = opt.Batch;
        Recalc();
    }

    private void BtnPieceMode_Click(object sender, RoutedEventArgs e)
    {
        _isPieceMode = true;
        UpdateModeButtons();
        Recalc();
    }

    private void BtnPackMode_Click(object sender, RoutedEventArgs e)
    {
        _isPieceMode = false;
        _selectedDays = 0;
        DoseNote = "";
        UpdateModeButtons();
        Recalc();
    }

    private void SetQty(int qty)
    {
        _suppressTextEvent = true;
        TxtQty.Text = Math.Max(1, qty).ToString();
        _suppressTextEvent = false;
        Recalc();
    }

    private void BtnMinus_Click(object sender, RoutedEventArgs e)
    {
        var q = int.TryParse(TxtQty.Text, out var v) ? v : 1;
        _selectedDays = 0;
        DoseNote = "";
        SetQty(Math.Max(1, q - 1));
    }

    private void BtnPlus_Click(object sender, RoutedEventArgs e)
    {
        var q = int.TryParse(TxtQty.Text, out var v) ? v : 1;
        _selectedDays = 0;
        DoseNote = "";
        SetQty(q + 1);
    }

    private void QuickQty_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && int.TryParse(b.Tag?.ToString(), out var q))
        {
            _selectedDays = 0;
            DoseNote = "";
            SetQty(q);
        }
    }

    private void CourseDay_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && int.TryParse(b.Tag?.ToString(), out var days))
        {
            _isPieceMode = true;
            _selectedDays = days;
            UpdateModeButtons();
            ApplyCourseQty();
        }
    }

    private void Dose_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && int.TryParse(b.Tag?.ToString(), out var dose))
        {
            _selectedDose = dose;
            if (_selectedDays > 0) ApplyCourseQty();
        }
    }

    private void ApplyCourseQty()
    {
        var doseLabel = _selectedDose switch
        {
            1 => "1+0+0",
            2 => "1+0+1",
            3 => "1+1+1",
            _ => "4x"
        };
        var dayLabel = _selectedDays == 30 ? "1mo" : $"{_selectedDays}d";
        DoseNote = $"{doseLabel} × {dayLabel}";
        SetQty(_selectedDays * _selectedDose);
    }

    private void TxtQty_TextChanged(object sender, TextChangedEventArgs e)
    {
        if (_suppressTextEvent) return;
        _selectedDays = 0;
        DoseNote = "";
        Recalc();
    }

    private void Recalc()
    {
        if (TxtUnitRate == null || TxtLineTotal == null || TxtAvailStock == null || TxtStockWarn == null || BtnAdd == null)
            return;

        if (SelectedBatch == null)
        {
            TxtUnitRate.Text = "No valid non-expired batch available";
            TxtLineTotal.Text = "Tk 0.00";
            BtnAdd.IsEnabled = false;
            return;
        }

        var qty = int.TryParse(TxtQty.Text.Trim(), out var v) ? v : 0;
        var ppp = Math.Max(1, _med.PcsPerPack);
        var unitPrice = _isPieceMode ? SelectedBatch.SellingPrice / ppp : SelectedBatch.SellingPrice;
        var unitTag = _isPieceMode ? "pc" : "strip";

        var availPcs = SelectedBatch.TotalPieces(ppp);
        var neededPcs = _isPieceMode ? qty : qty * ppp;

        TxtUnitRate.Text = $"Rate: Tk {unitPrice:0.00} / {unitTag}" + (string.IsNullOrWhiteSpace(DoseNote) ? "" : $"  •  {DoseNote}");
        TxtLineTotal.Text = $"Tk {(unitPrice * Math.Max(0, qty)):0.00}";
        TxtAvailStock.Text = $"Available: {SelectedBatch.FormatStock(ppp)} ({availPcs} total pcs)";

        if (qty <= 0)
        {
            TxtStockWarn.Text = "Enter quantity greater than 0.";
            TxtStockWarn.Visibility = Visibility.Visible;
            BtnAdd.IsEnabled = false;
        }
        else if (neededPcs > availPcs)
        {
            TxtStockWarn.Text = "Exceeds available stock in this batch!";
            TxtStockWarn.Visibility = Visibility.Visible;
            BtnAdd.IsEnabled = false;
        }
        else
        {
            TxtStockWarn.Visibility = Visibility.Collapsed;
            BtnAdd.IsEnabled = true;
        }
        SelectedQty = qty;
    }

    private void BtnAdd_Click(object sender, RoutedEventArgs e)
    {
        if (SelectedBatch == null || SelectedQty <= 0) return;
        DialogResult = true;
        Close();
    }
}
