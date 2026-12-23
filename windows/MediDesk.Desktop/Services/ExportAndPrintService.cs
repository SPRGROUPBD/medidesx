using System.IO;
using System.Text;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Documents;
using System.Windows.Media;
using MediDesk.Desktop.Models;
using Microsoft.Win32;

namespace MediDesk.Desktop.Services;

public static class ExportAndPrintService
{
    public static void PrintThermalReceipt(SaleReceiptData receipt, PharmacySettings settings)
    {
        var widthPx = settings.ThermalWidthMm == 58 ? 218.0 : 300.0;
        var fontSize = settings.ThermalWidthMm == 58 ? 10.5 : 12.0;

        var panel = new StackPanel
        {
            Width = widthPx,
            Background = Brushes.White,
            Margin = new Thickness(8, 10, 8, 12)
        };

        var mono = new FontFamily("Consolas, Courier New, Nirmala UI");

        void AddCenter(string text, double size, bool bold = false)
        {
            panel.Children.Add(new TextBlock
            {
                Text = text,
                FontFamily = mono,
                FontSize = size,
                FontWeight = bold ? FontWeights.Bold : FontWeights.Normal,
                Foreground = Brushes.Black,
                TextAlignment = TextAlignment.Center,
                TextWrapping = TextWrapping.Wrap,
                Margin = new Thickness(0, 1, 0, 1)
            });
        }

        void AddDivider()
        {
            panel.Children.Add(new Border
            {
                Height = 1,
                Background = Brushes.Black,
                Margin = new Thickness(0, 5, 0, 5)
            });
        }

        void AddRow(string left, string right, bool bold = false)
        {
            var grid = new Grid { Margin = new Thickness(0, 1, 0, 1) };
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            var l = new TextBlock
            {
                Text = left,
                FontFamily = mono,
                FontSize = fontSize,
                FontWeight = bold ? FontWeights.Bold : FontWeights.Normal,
                Foreground = Brushes.Black,
                TextWrapping = TextWrapping.Wrap
            };
            var r = new TextBlock
            {
                Text = right,
                FontFamily = mono,
                FontSize = fontSize,
                FontWeight = bold ? FontWeights.Bold : FontWeights.Normal,
                Foreground = Brushes.Black,
                HorizontalAlignment = HorizontalAlignment.Right,
                Margin = new Thickness(8, 0, 0, 0)
            };
            Grid.SetColumn(l, 0);
            Grid.SetColumn(r, 1);
            grid.Children.Add(l);
            grid.Children.Add(r);
            panel.Children.Add(grid);
        }

        var s = receipt.Sale;
        AddCenter(settings.PharmacyName, fontSize + 3, true);
        AddCenter(settings.PharmacyAddress, fontSize - 1.5);
        AddCenter($"Tel: {settings.PharmacyPhone} | Lic: {settings.LicenseNo}", fontSize - 1.5);
        AddDivider();

        AddRow($"INV: {s.InvoiceNo}", s.SaleDateText, true);
        AddRow($"Customer: {s.CustomerName}", "");
        AddRow($"Staff: {s.CreatedBy}", "");
        AddDivider();

        AddRow("Item / Batch", "Total", true);
        AddDivider();

        foreach (var item in receipt.Items)
        {
            var unitTag = item.IsPieceMode ? "pc" : "pack";
            var dose = string.IsNullOrWhiteSpace(item.DoseNote) ? "" : $" ({item.DoseNote})";
            AddRow(item.MedicineName, $"Tk {item.LineTotal:0.00}", true);
            panel.Children.Add(new TextBlock
            {
                Text = $"B:{item.BatchNo}  {item.Qty}{unitTag} x {item.UnitPrice:0.00}{dose}",
                FontFamily = mono,
                FontSize = fontSize - 1.5,
                Foreground = Brushes.DimGray,
                TextWrapping = TextWrapping.Wrap,
                Margin = new Thickness(0, 0, 0, 3)
            });
        }

        AddDivider();
        AddRow("Subtotal", $"Tk {s.Subtotal:0.00}");
        if (s.DiscountAmount > 0) AddRow("Discount", $"-Tk {s.DiscountAmount:0.00}");
        if (s.VatAmount > 0) AddRow("VAT", $"Tk {s.VatAmount:0.00}");
        AddRow("NET TOTAL", $"Tk {s.NetTotal:0.00}", true);

        if (s.CashPaid > 0) AddRow("Cash", $"Tk {s.CashPaid:0.00}");
        if (s.BkashPaid > 0) AddRow("bKash", $"Tk {s.BkashPaid:0.00}");
        if (s.NagadPaid > 0) AddRow("Nagad", $"Tk {s.NagadPaid:0.00}");
        if (s.DueAmount > 0) AddRow("DUE", $"Tk {s.DueAmount:0.00}", true);
        if (s.ChangeAmount > 0) AddRow("Change", $"Tk {s.ChangeAmount:0.00}");

        AddDivider();
        AddCenter(settings.ReceiptFooter, fontSize - 1);
        AddCenter("Powered by MediDesk", fontSize - 2);

        panel.Measure(new Size(widthPx, double.PositiveInfinity));
        panel.Arrange(new Rect(new Point(0, 0), panel.DesiredSize));
        panel.UpdateLayout();

        var printDialog = new PrintDialog();
        if (printDialog.ShowDialog() == true)
        {
            printDialog.PrintVisual(panel, $"MediDesk_{s.InvoiceNo}");
        }
    }

    public static void ExportSalesCsv(List<Sale> sales, string periodLabel)
    {
        var dialog = new SaveFileDialog
        {
            Filter = "CSV files (*.csv)|*.csv",
            FileName = $"MediDesk_Sales_{periodLabel.Replace(' ', '_')}_{DateTime.Now:yyyyMMdd}.csv"
        };
        if (dialog.ShowDialog() != true) return;

        var sb = new StringBuilder();
        sb.AppendLine("InvoiceNo,Date,Customer,Subtotal,Discount,VAT,NetTotal,CashPaid,bKashPaid,NagadPaid,DueAmount,Cost,GrossProfit,Status,Staff");
        foreach (var s in sales)
        {
            var cust = s.CustomerName.Replace(',', ' ');
            var dt = s.SaleDateText.Replace(',', ' ');
            sb.AppendLine($"{s.InvoiceNo},{dt},{cust},{s.Subtotal:0.00},{s.DiscountAmount:0.00},{s.VatAmount:0.00},{s.NetTotal:0.00},{s.CashPaid:0.00},{s.BkashPaid:0.00},{s.NagadPaid:0.00},{s.DueAmount:0.00},{s.TotalCost:0.00},{s.GrossProfit:0.00},{s.Status},{s.CreatedBy}");
        }
        File.WriteAllText(dialog.FileName, sb.ToString(), Encoding.UTF8);
        MessageBox.Show($"Sales report exported to:\n{dialog.FileName}", "Export Complete", MessageBoxButton.OK, MessageBoxImage.Information);
    }

    public static void ExportJsonBackup(string json)
    {
        var dialog = new SaveFileDialog
        {
            Filter = "JSON backup (*.json)|*.json",
            FileName = $"MediDesk_Backup_{DateTime.Now:yyyyMMdd_HHmm}.json"
        };
        if (dialog.ShowDialog() != true) return;
        File.WriteAllText(dialog.FileName, json, Encoding.UTF8);
        MessageBox.Show($"Backup saved to:\n{dialog.FileName}", "Backup Complete", MessageBoxButton.OK, MessageBoxImage.Information);
    }

    public static string? PickJsonBackupToRestore()
    {
        var dialog = new OpenFileDialog
        {
            Filter = "JSON backup (*.json)|*.json"
        };
        return dialog.ShowDialog() == true ? File.ReadAllText(dialog.FileName, Encoding.UTF8) : null;
    }
}
