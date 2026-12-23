using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;

namespace MediDesk.Desktop.Views;

public partial class LoginWindow : Window
{
    public LoginWindow()
    {
        InitializeComponent();
        TxtPharmacyName.Text = App.Settings.PharmacyName;
        TxtPassword.Password = "1234";
        ApplyLanguage();
    }

    private void ApplyLanguage()
    {
        var bn = App.Settings.Language == "BN";
        TxtWelcome.Text = bn ? "মেডিডেস্কে লগইন করুন" : "Sign in to MediDesk";
        TxtSubtitle.Text = bn ? "চালিয়ে যেতে ইউজারনেম ও পিন লিখুন।" : "Enter your staff username and PIN to continue.";
        LblUsername.Text = bn ? "ইউজারনেম" : "Username";
        LblPassword.Text = bn ? "পাসওয়ার্ড / পিন" : "Password / PIN";
        BtnSignIn.Content = bn ? "লগইন করুন" : "Sign In";
    }

    private void BtnLangToggle_Click(object sender, RoutedEventArgs e)
    {
        App.Settings.Language = App.Settings.Language == "BN" ? "EN" : "BN";
        App.Repository.SaveSettings(App.Settings);
        ApplyLanguage();
    }

    private void BtnThemeToggle_Click(object sender, RoutedEventArgs e)
    {
        App.Settings.ThemeMode = App.Settings.ThemeMode == "DARK" ? "LIGHT" : "DARK";
        App.Repository.SaveSettings(App.Settings);
        App.ApplyTheme(App.Settings.ThemeMode);
    }

    private void QuickFill_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string username)
        {
            TxtUsername.Text = username;
            TxtPassword.Password = "1234";
            TxtError.Visibility = Visibility.Collapsed;
        }
    }

    private void Input_KeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) AttemptLogin();
    }

    private void BtnSignIn_Click(object sender, RoutedEventArgs e) => AttemptLogin();

    private void AttemptLogin()
    {
        var username = TxtUsername.Text.Trim();
        var password = TxtPassword.Password;
        var user = App.Repository.SignIn(username, password);
        if (user == null)
        {
            TxtError.Text = App.Settings.Language == "BN"
                ? "ভুল ইউজারনেম বা পাসওয়ার্ড।"
                : "Invalid username or password (or inactive account).";
            TxtError.Visibility = Visibility.Visible;
            return;
        }

        App.CurrentUser = user;
        App.Repository.InsertAudit(user, "SIGN_IN", "AUTH", $"User {user.Username} logged in on Windows Desktop");

        var main = new MainWindow();
        Application.Current.MainWindow = main;
        main.Show();
        Close();
    }
}
