using System.Windows;
using System.Windows.Controls;

namespace MediDesk.Desktop.Views;

public partial class DashboardView : UserControl
{
    private readonly Action<string> _navigate;

    public DashboardView(Action<string> navigate)
    {
        _navigate = navigate;
        InitializeComponent();
        LoadData();
    }

    private void LoadData()
    {
        var user = App.CurrentUser;
        var bn = App.Settings.Language == "BN";
        TxtGreeting.Text = bn
            ? $"স্বাগতম, {user?.DisplayName ?? "User"}"
            : $"Welcome back, {user?.DisplayName ?? "User"}";
        TxtDateInfo.Text = $"{App.Settings.PharmacyName}  •  {DateTime.Now:dddd, dd MMMM yyyy}";

        var today = App.Repository.GetFinancialSummary(DateTime.Today);
        var meds = App.Repository.GetMedicinesWithStock();
        var low = meds.Count(m => m.IsLowStock);
        var near = meds.Count(m => m.IsNearExpiry);
        var exp = meds.Count(m => m.HasExpiredBatch);

        KpiSales.Text = $"Tk {today.GrossSales:0.00}";
        KpiCollected.Text = $"Collected: Tk {today.CashCollected + today.BkashCollected + today.NagadCollected:0}";
        KpiProfit.Text = $"Tk {today.NetProfit:0.00}";
        KpiGross.Text = $"Gross: Tk {today.GrossProfit:0.00}";
        KpiExpenses.Text = $"Tk {today.ExpensesTotal:0.00}";
        KpiPurchases.Text = $"Purchases: Tk {today.PurchasesTotal:0.00}";
        KpiStockValue.Text = $"Tk {App.Repository.GetTotalStockValue():0}";
        KpiAlerts.Text = $"{low + near + exp} active alerts";
        KpiReceivables.Text = $"Tk {App.Repository.GetCustomers().Sum(c => c.DueBalance):0.00}";
        KpiPayables.Text = $"Tk {App.Repository.GetSuppliers().Sum(s => s.PayableBalance):0.00}";
        KpiAlertDetail.Text = $"Low Stock: {low}  •  Near Exp: {near}  •  Expired: {exp}";

        GridRecentSales.ItemsSource = App.Repository.GetSales().Take(15).ToList();
    }

    private void OpenPos_Click(object sender, RoutedEventArgs e) => _navigate("POS");
    private void OpenInventory_Click(object sender, RoutedEventArgs e) => _navigate("INVENTORY");
    private void OpenSales_Click(object sender, RoutedEventArgs e) => _navigate("SALES");
}
