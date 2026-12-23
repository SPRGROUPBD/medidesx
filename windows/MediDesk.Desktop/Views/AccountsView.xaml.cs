using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop.Views;

public partial class AccountsView : UserControl
{
    public AccountsView()
    {
        InitializeComponent();
        LoadData();
    }

    private void LoadData()
    {
        var today = App.Repository.GetFinancialSummary(DateTime.Today);
        var monthStart = new DateTime(DateTime.Today.Year, DateTime.Today.Month, 1);
        var yearStart = new DateTime(DateTime.Today.Year, 1, 1);
        var monthly = App.Repository.GetFinancialSummary(monthStart);
        var yearly = App.Repository.GetFinancialSummary(yearStart);

        var open = App.Settings.OpeningCashBalance;
        var close = App.Repository.GetClosingCashBalance(open);

        TxtCashClosing.Text = $"Tk {close:0.00}";
        TxtCashOpening.Text = $"Opening: Tk {open:0.00}";
        TxtTodayProfit.Text = $"Tk {today.NetProfit:0.00}";
        TxtTodaySales.Text = $"Sales: Tk {today.GrossSales:0} | Due: Tk {today.CreditDueIssued:0}";
        TxtMonthProfit.Text = $"Tk {monthly.NetProfit:0.00}";
        TxtMonthSales.Text = $"Sales: Tk {monthly.GrossSales:0} | Exp: Tk {monthly.ExpensesTotal:0}";
        TxtYearProfit.Text = $"Tk {yearly.NetProfit:0.00}";
        TxtYearSales.Text = $"Sales: Tk {yearly.GrossSales:0}";

        GridExpenses.ItemsSource = App.Repository.GetExpenses();
        GridPayments.ItemsSource = App.Repository.GetPayments();
    }

    private void BtnOpeningCash_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new SimpleFormDialog("Set Opening Cash Balance", new[]
        {
            ("Opening Cash (Tk)", App.Settings.OpeningCashBalance.ToString("0.00"))
        }) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true) return;
        if (double.TryParse(dlg.Values[0], out var val) && val >= 0)
        {
            App.Settings.OpeningCashBalance = val;
            App.Repository.SaveSettings(App.Settings);
            LoadData();
        }
    }

    private void BtnAddExpense_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new SimpleFormDialog("Add Expense", new[]
        {
            ("Title", ""),
            ("Category (Rent/Utility/Salary/Supplies)", "Utility"),
            ("Amount (Tk)", ""),
            ("Payment Method (CASH/BKASH/NAGAD)", "CASH"),
            ("Notes", "")
        }) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true || App.CurrentUser == null) return;
        if (string.IsNullOrWhiteSpace(dlg.Values[0]) || !double.TryParse(dlg.Values[2], out var amt) || amt <= 0) return;
        App.Repository.AddExpense(dlg.Values[0], dlg.Values[1], amt, dlg.Values[3].ToUpperInvariant(), dlg.Values[4], App.CurrentUser);
        LoadData();
    }

    private void BtnExportCsv_Click(object sender, RoutedEventArgs e)
    {
        ExportAndPrintService.ExportSalesCsv(App.Repository.GetSales(), "AllTime");
    }
}
