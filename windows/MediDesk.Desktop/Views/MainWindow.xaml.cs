using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop.Views;

public partial class MainWindow : Window
{
    private string _activeSection = "DASHBOARD";

    public MainWindow()
    {
        InitializeComponent();
        RefreshChrome();
        NavigateTo("DASHBOARD");
        if (App.SyncService != null)
            App.SyncService.RemoteDataApplied += OnRemoteDataApplied;
        Closed += (_, _) =>
        {
            if (App.SyncService != null)
                App.SyncService.RemoteDataApplied -= OnRemoteDataApplied;
        };
    }

    private void OnRemoteDataApplied()
    {
        Dispatcher.Invoke(() =>
        {
            RefreshChrome();
            if (_activeSection != "POS")
                NavigateTo(_activeSection);
        });
    }

    public void RefreshChrome()
    {
        var user = App.CurrentUser;
        if (user == null) return;
        var role = RolePermissions.Parse(user.Role);
        var bn = App.Settings.Language == "BN";

        Title = $"MediDesk — {App.Settings.PharmacyName}";
        TxtSidebarPharmacy.Text = App.Settings.PharmacyName;
        TxtStaffName.Text = user.DisplayName;
        TxtStaffRole.Text = RolePermissions.Label(role, bn);

        NavDashboard.Content = bn ? "ড্যাশবোর্ড" : "Dashboard";
        NavPos.Content = bn ? "POS বিলিং" : "POS Billing";
        NavInventory.Content = bn ? "ইনভেন্টরি / স্টক" : "Inventory";
        NavSales.Content = bn ? "বিক্রয় ইতিহাস" : "Sales History";
        NavPurchases.Content = bn ? "ক্রয় (Purchases)" : "Purchases";
        NavParties.Content = bn ? "ক্রেতা ও সাপ্লায়ার" : "Customers & Suppliers";
        NavAccounts.Content = bn ? "হিসাব ও খরচ" : "Accounts & Expenses";
        NavAlerts.Content = bn ? "সতর্কতা (Alerts)" : "Alerts";
        NavUsers.Content = bn ? "ইউজার ও রোল" : "Users & Roles";
        NavAudit.Content = bn ? "অডিট লগ" : "Audit Logs";
        NavSettings.Content = bn ? "সেটিংস ও ব্যাকআপ" : "Settings & Backup";
        BtnLogout.Content = bn ? "লগআউট" : "Sign Out";
        BtnTheme.Content = App.Settings.ThemeMode == "DARK" ? (bn ? "লাইট" : "Light") : (bn ? "ডার্ক" : "Dark");

        NavPurchases.Visibility = RolePermissions.CanManagePurchases(role) ? Visibility.Visible : Visibility.Collapsed;
        NavAccounts.Visibility = RolePermissions.CanAccessAccounts(role) ? Visibility.Visible : Visibility.Collapsed;
        NavUsers.Visibility = RolePermissions.CanManageUsers(role) ? Visibility.Visible : Visibility.Collapsed;
        NavAudit.Visibility = RolePermissions.CanViewAuditLogs(role) ? Visibility.Visible : Visibility.Collapsed;
        NavSettings.Visibility = RolePermissions.CanEditSettings(role) ? Visibility.Visible : Visibility.Collapsed;

        var meds = App.Repository.GetMedicinesWithStock();
        var alertCount = meds.Count(m => m.IsLowStock || m.IsNearExpiry || m.HasExpiredBatch);
        TxtAlertBadge.Text = bn ? $"{alertCount} টি সতর্কতা" : $"{alertCount} Alerts";
        AlertBadgeBorder.Visibility = alertCount > 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    public void NavigateTo(string section)
    {
        _activeSection = section;
        var bn = App.Settings.Language == "BN";

        foreach (var child in NavPanel.Children)
        {
            if (child is Button b && b.Tag is string tag)
            {
                b.Background = tag == section
                    ? (Brush)Application.Current.Resources["SidebarActive"]
                    : Brushes.Transparent;
            }
        }

        switch (section)
        {
            case "DASHBOARD":
                TxtHeaderTitle.Text = bn ? "ড্যাশবোর্ড" : "Dashboard";
                MainContent.Content = new DashboardView(NavigateTo);
                break;
            case "POS":
                TxtHeaderTitle.Text = bn ? "POS বিলিং" : "POS Billing";
                MainContent.Content = new PosView();
                break;
            case "INVENTORY":
                TxtHeaderTitle.Text = bn ? "ইনভেন্টরি ও ব্যাচ" : "Inventory & Batches";
                MainContent.Content = new InventoryView();
                break;
            case "SALES":
                TxtHeaderTitle.Text = bn ? "বিক্রয় ইতিহাস ও রিটার্ন" : "Sales History & Returns";
                MainContent.Content = new SalesHistoryView();
                break;
            case "PURCHASES":
                TxtHeaderTitle.Text = bn ? "ক্রয় ব্যবস্থাপনা" : "Purchase Management";
                MainContent.Content = new PurchasesView();
                break;
            case "PARTIES":
                TxtHeaderTitle.Text = bn ? "ক্রেতা ও সাপ্লায়ার" : "Customers & Suppliers";
                MainContent.Content = new PartiesView();
                break;
            case "ACCOUNTS":
                TxtHeaderTitle.Text = bn ? "হিসাব, খরচ ও রিপোর্ট" : "Accounts, Expenses & Reports";
                MainContent.Content = new AccountsView();
                break;
            case "ALERTS":
                TxtHeaderTitle.Text = bn ? "স্টক ও মেয়াদ সতর্কতা" : "Stock & Expiry Alerts";
                MainContent.Content = new AlertsView();
                break;
            case "USERS":
                TxtHeaderTitle.Text = bn ? "ইউজার ও রোল" : "Users & Roles";
                MainContent.Content = new UsersView();
                break;
            case "AUDIT":
                TxtHeaderTitle.Text = bn ? "অডিট লগ" : "Audit Logs";
                MainContent.Content = new AuditLogsView();
                break;
            case "SETTINGS":
                TxtHeaderTitle.Text = bn ? "সেটিংস ও ব্যাকআপ" : "Settings & Backup";
                MainContent.Content = new SettingsView(RefreshChrome);
                break;
        }
        RefreshChrome();
    }

    private void Nav_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string tag) NavigateTo(tag);
    }

    private void AlertBadge_Click(object sender, MouseButtonEventArgs e) => NavigateTo("ALERTS");

    private void BtnLang_Click(object sender, RoutedEventArgs e)
    {
        App.Settings.Language = App.Settings.Language == "BN" ? "EN" : "BN";
        App.Repository.SaveSettings(App.Settings);
        NavigateTo(_activeSection);
    }

    private void BtnTheme_Click(object sender, RoutedEventArgs e)
    {
        App.Settings.ThemeMode = App.Settings.ThemeMode == "DARK" ? "LIGHT" : "DARK";
        App.Repository.SaveSettings(App.Settings);
        App.ApplyTheme(App.Settings.ThemeMode);
        NavigateTo(_activeSection);
    }

    private void BtnLogout_Click(object sender, RoutedEventArgs e)
    {
        App.CurrentUser = null;
        var login = new LoginWindow();
        Application.Current.MainWindow = login;
        login.Show();
        Close();
    }
}
