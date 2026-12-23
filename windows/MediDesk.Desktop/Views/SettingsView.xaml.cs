using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop.Views;

public partial class SettingsView : UserControl
{
    private readonly Action _onSaved;

    public SettingsView(Action onSaved)
    {
        _onSaved = onSaved;
        InitializeComponent();
        Load();
        RefreshSyncUi();
        if (App.SyncService != null)
            App.SyncService.StatusChanged += OnSyncStatusChanged;
        Unloaded += (_, _) =>
        {
            if (App.SyncService != null)
                App.SyncService.StatusChanged -= OnSyncStatusChanged;
        };
    }

    private void OnSyncStatusChanged() => Dispatcher.Invoke(RefreshSyncUi);

    private void RefreshSyncUi()
    {
        if (App.SyncService == null) return;
        TxtSyncStatus.Text = $"Status: {App.SyncService.State} — {App.SyncService.StatusMessage}";
        TxtSyncMeta.Text = $"Project: chat-881cc (/medidesk) • Last sync: {App.SyncService.LastSyncedText}";
    }

    private void Load()
    {
        var s = App.Settings;
        TxtName.Text = s.PharmacyName;
        TxtAddress.Text = s.PharmacyAddress;
        TxtPhone.Text = s.PharmacyPhone;
        TxtLicense.Text = s.LicenseNo;
        TxtFooter.Text = s.ReceiptFooter;
        TxtVat.Text = s.DefaultVatPercent.ToString("0.##");
        CmbWidth.SelectedIndex = s.ThermalWidthMm == 58 ? 0 : 1;
    }

    private void BtnSave_Click(object sender, RoutedEventArgs e)
    {
        var s = App.Settings;
        s.PharmacyName = TxtName.Text.Trim();
        s.PharmacyAddress = TxtAddress.Text.Trim();
        s.PharmacyPhone = TxtPhone.Text.Trim();
        s.LicenseNo = TxtLicense.Text.Trim();
        s.ReceiptFooter = TxtFooter.Text.Trim();
        s.DefaultVatPercent = double.TryParse(TxtVat.Text, out var v) && v >= 0 ? v : 0;
        s.ThermalWidthMm = CmbWidth.SelectedIndex == 0 ? 58 : 80;

        App.Repository.SaveSettings(s);
        if (App.CurrentUser != null)
            App.Repository.InsertAudit(App.CurrentUser, "UPDATE_SETTINGS", "SETTINGS", $"Updated pharmacy profile ({s.PharmacyName}, {s.ThermalWidthMm}mm)");
        _onSaved();
        MessageBox.Show("Pharmacy settings saved.", "Saved", MessageBoxButton.OK, MessageBoxImage.Information);
    }

    private async void BtnPushCloud_Click(object sender, RoutedEventArgs e)
    {
        BtnPushCloud.IsEnabled = false;
        BtnPullCloud.IsEnabled = false;
        try
        {
            var (ok, msg) = await App.SyncService.PushAllNowAsync();
            RefreshSyncUi();
            MessageBox.Show(msg, ok ? "Cloud Sync" : "Sync Failed", MessageBoxButton.OK, ok ? MessageBoxImage.Information : MessageBoxImage.Warning);
        }
        finally
        {
            BtnPushCloud.IsEnabled = true;
            BtnPullCloud.IsEnabled = true;
        }
    }

    private async void BtnPullCloud_Click(object sender, RoutedEventArgs e)
    {
        BtnPushCloud.IsEnabled = false;
        BtnPullCloud.IsEnabled = false;
        try
        {
            var (ok, msg) = await App.SyncService.PullNowAsync();
            Load();
            RefreshSyncUi();
            _onSaved();
            MessageBox.Show(msg, ok ? "Cloud Sync" : "Sync Failed", MessageBoxButton.OK, ok ? MessageBoxImage.Information : MessageBoxImage.Warning);
        }
        finally
        {
            BtnPushCloud.IsEnabled = true;
            BtnPullCloud.IsEnabled = true;
        }
    }

    private void BtnBackup_Click(object sender, RoutedEventArgs e)
    {
        var json = App.Repository.ExportBackupJson();
        ExportAndPrintService.ExportJsonBackup(json);
    }

    private void BtnCsv_Click(object sender, RoutedEventArgs e)
    {
        ExportAndPrintService.ExportSalesCsv(App.Repository.GetSales(), "Backup");
    }
}
