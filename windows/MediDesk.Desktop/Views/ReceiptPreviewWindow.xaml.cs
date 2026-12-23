using System.Text;
using System.Windows;
using MediDesk.Desktop.Models;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop.Views;

public partial class ReceiptPreviewWindow : Window
{
    private readonly SaleReceiptData _receipt;

    public ReceiptPreviewWindow(SaleReceiptData receipt)
    {
        _receipt = receipt;
        InitializeComponent();
        BuildPreview();
    }

    private void BuildPreview()
    {
        var s = _receipt.Sale;
        var st = App.Settings;
        var line = new string('-', 38);
        var sb = new StringBuilder();

        sb.AppendLine(st.PharmacyName.ToUpperInvariant());
        sb.AppendLine(st.PharmacyAddress);
        sb.AppendLine($"Tel: {st.PharmacyPhone} | Lic: {st.LicenseNo}");
        sb.AppendLine(line);
        sb.AppendLine($"INV: {s.InvoiceNo}  ({st.ThermalWidthMm}mm)");
        sb.AppendLine($"Date: {s.SaleDateText}");
        sb.AppendLine($"Customer: {s.CustomerName}");
        sb.AppendLine($"Staff: {s.CreatedBy}");
        sb.AppendLine(line);

        foreach (var item in _receipt.Items)
        {
            var tag = item.IsPieceMode ? "pc" : "pack";
            var dose = string.IsNullOrWhiteSpace(item.DoseNote) ? "" : $" ({item.DoseNote})";
            sb.AppendLine($"{item.MedicineName,-24} Tk {item.LineTotal,8:0.00}");
            sb.AppendLine($"  B:{item.BatchNo} {item.Qty}{tag} x {item.UnitPrice:0.00}{dose}");
        }

        sb.AppendLine(line);
        sb.AppendLine($"{"Subtotal",-24} Tk {s.Subtotal,8:0.00}");
        if (s.DiscountAmount > 0) sb.AppendLine($"{"Discount",-24}-Tk {s.DiscountAmount,8:0.00}");
        if (s.VatAmount > 0) sb.AppendLine($"{"VAT",-24} Tk {s.VatAmount,8:0.00}");
        sb.AppendLine($"{"NET TOTAL",-24} Tk {s.NetTotal,8:0.00}");
        if (s.CashPaid > 0) sb.AppendLine($"{"Cash Paid",-24} Tk {s.CashPaid,8:0.00}");
        if (s.BkashPaid > 0) sb.AppendLine($"{"bKash Paid",-24} Tk {s.BkashPaid,8:0.00}");
        if (s.NagadPaid > 0) sb.AppendLine($"{"Nagad Paid",-24} Tk {s.NagadPaid,8:0.00}");
        if (s.DueAmount > 0) sb.AppendLine($"{"DUE",-24} Tk {s.DueAmount,8:0.00}");
        if (s.ChangeAmount > 0) sb.AppendLine($"{"Change",-24} Tk {s.ChangeAmount,8:0.00}");
        sb.AppendLine(line);
        sb.AppendLine(st.ReceiptFooter);
        sb.AppendLine("Powered by MediDesk");

        TxtReceipt.Text = sb.ToString();
    }

    private void BtnPrint_Click(object sender, RoutedEventArgs e)
    {
        ExportAndPrintService.PrintThermalReceipt(_receipt, App.Settings);
    }
}
