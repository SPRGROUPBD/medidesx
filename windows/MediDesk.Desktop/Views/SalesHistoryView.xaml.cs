using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Models;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop.Views;

public partial class SalesHistoryView : UserControl
{
    private List<Sale> _sales = new();

    public SalesHistoryView()
    {
        InitializeComponent();
        BtnReturn.IsEnabled = RolePermissions.CanProcessReturn(RolePermissions.Parse(App.CurrentUser?.Role));
        LoadData();
    }

    private void LoadData()
    {
        _sales = App.Repository.GetSales();
        ApplySearch();
    }

    private void ApplySearch()
    {
        var q = TxtSearch.Text.Trim().ToLowerInvariant();
        GridSales.ItemsSource = string.IsNullOrWhiteSpace(q)
            ? _sales
            : _sales.Where(s => s.InvoiceNo.ToLowerInvariant().Contains(q) || s.CustomerName.ToLowerInvariant().Contains(q)).ToList();
    }

    private void TxtSearch_TextChanged(object sender, TextChangedEventArgs e) => ApplySearch();

    private void BtnReprint_Click(object sender, RoutedEventArgs e)
    {
        if (GridSales.SelectedItem is not Sale sale)
        {
            MessageBox.Show("Select an invoice to reprint.", "Reprint", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var receipt = App.Repository.GetReceiptForSale(sale.Id);
        new ReceiptPreviewWindow(receipt) { Owner = Window.GetWindow(this) }.ShowDialog();
    }

    private void BtnReturn_Click(object sender, RoutedEventArgs e)
    {
        if (GridSales.SelectedItem is not Sale sale || App.CurrentUser == null)
        {
            MessageBox.Show("Select an invoice to return.", "Sales Return", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var confirm = MessageBox.Show(
            $"Process FULL return for invoice {sale.InvoiceNo} (Tk {sale.NetTotal:0.00})?\nStock (strips & loose pcs) will be restored.",
            "Confirm Return", MessageBoxButton.YesNo, MessageBoxImage.Warning);
        if (confirm != MessageBoxResult.Yes) return;

        try
        {
            App.Repository.ProcessFullReturn(sale, App.CurrentUser);
            LoadData();
            MessageBox.Show("Sales return completed.", "Returned", MessageBoxButton.OK, MessageBoxImage.Information);
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Return Error", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }
}
