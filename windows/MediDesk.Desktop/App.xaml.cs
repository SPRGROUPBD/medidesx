using System.Windows;
using MediDesk.Desktop.Data;
using MediDesk.Desktop.Models;
using MediDesk.Desktop.Services;

namespace MediDesk.Desktop;

public partial class App : Application
{
    public static PharmacyRepository Repository { get; private set; } = null!;
    public static FirebaseSyncService SyncService { get; private set; } = null!;
    public static UserAccount? CurrentUser { get; set; }
    public static PharmacySettings Settings { get; set; } = new();

    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);

        DispatcherUnhandledException += (_, args) =>
        {
            MessageBox.Show(
                $"Unexpected error:\n{args.Exception.Message}",
                "MediDesk Error",
                MessageBoxButton.OK,
                MessageBoxImage.Error);
            args.Handled = true;
        };

        var db = new PharmacyDatabase();
        db.InitializeAndSeed();
        Repository = new PharmacyRepository(db);
        Settings = Repository.LoadSettings();
        SyncService = new FirebaseSyncService(Repository);
        SyncService.StartRealtimeLoop();

        ApplyTheme(Settings.ThemeMode);
    }

    protected override void OnExit(ExitEventArgs e)
    {
        SyncService?.Dispose();
        base.OnExit(e);
    }

    public static void ApplyTheme(string themeMode)
    {
        var merged = Current.Resources.MergedDictionaries;
        var isDark = string.Equals(themeMode, "DARK", StringComparison.OrdinalIgnoreCase);
        var targetSource = new Uri(isDark ? "Themes/DarkColors.xaml" : "Themes/LightColors.xaml", UriKind.Relative);

        for (var i = 0; i < merged.Count; i++)
        {
            var src = merged[i].Source?.OriginalString ?? "";
            if (src.Contains("LightColors.xaml", StringComparison.OrdinalIgnoreCase) ||
                src.Contains("DarkColors.xaml", StringComparison.OrdinalIgnoreCase))
            {
                merged[i] = new ResourceDictionary { Source = targetSource };
                return;
            }
        }

        merged.Insert(0, new ResourceDictionary { Source = targetSource });
    }
}
