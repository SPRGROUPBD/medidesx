using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Models;

namespace MediDesk.Desktop.Views;

public partial class PartiesView : UserControl
{
    public PartiesView()
    {
        InitializeComponent();
        LoadData();
    }

    private void LoadData()
    {
        GridCustomers.ItemsSource = App.Repository.GetCustomers();
        GridSuppliers.ItemsSource = App.Repository.GetSuppliers();
    }

    private void BtnAddCustomer_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new SimpleFormDialog("Add Customer", new[] { ("Name", ""), ("Phone", ""), ("Address", "") }) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true || App.CurrentUser == null || string.IsNullOrWhiteSpace(dlg.Values[0])) return;
        App.Repository.SaveCustomer(dlg.Values[0], dlg.Values[1], dlg.Values[2], App.CurrentUser);
        LoadData();
    }

    private void BtnCollectDue_Click(object sender, RoutedEventArgs e)
    {
        if (GridCustomers.SelectedItem is not Customer c || App.CurrentUser == null) return;
        if (c.DueBalance <= 0) { MessageBox.Show("This customer has no due balance."); return; }
        var dlg = new SimpleFormDialog($"Collect Due — {c.Name}", new[]
        {
            ("Amount (Tk)", c.DueBalance.ToString("0.00")),
            ("Method (CASH/BKASH/NAGAD)", "CASH")
        }) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true) return;
        if (double.TryParse(dlg.Values[0], out var amt) && amt > 0)
        {
            App.Repository.CollectCustomerDue(c, amt, dlg.Values[1].ToUpperInvariant(), App.CurrentUser);
            LoadData();
        }
    }

    private void BtnAddSupplier_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new SimpleFormDialog("Add Supplier", new[] { ("Name", ""), ("Company", ""), ("Phone", ""), ("Address", "") }) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true || App.CurrentUser == null || string.IsNullOrWhiteSpace(dlg.Values[0])) return;
        App.Repository.SaveSupplier(dlg.Values[0], dlg.Values[1], dlg.Values[2], dlg.Values[3], App.CurrentUser);
        LoadData();
    }

    private void BtnPaySupplier_Click(object sender, RoutedEventArgs e)
    {
        if (GridSuppliers.SelectedItem is not Supplier s || App.CurrentUser == null) return;
        if (s.PayableBalance <= 0) { MessageBox.Show("No payable balance due for this supplier."); return; }
        var dlg = new SimpleFormDialog($"Pay Supplier — {s.Name}", new[]
        {
            ("Amount (Tk)", s.PayableBalance.ToString("0.00")),
            ("Method (CASH/BKASH/NAGAD/BANK)", "CASH")
        }) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true) return;
        if (double.TryParse(dlg.Values[0], out var amt) && amt > 0)
        {
            App.Repository.PaySupplierDue(s, amt, dlg.Values[1].ToUpperInvariant(), App.CurrentUser);
            LoadData();
        }
    }
}
