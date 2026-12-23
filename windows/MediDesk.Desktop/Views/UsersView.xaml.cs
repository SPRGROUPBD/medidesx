using System.Windows;
using System.Windows.Controls;
using MediDesk.Desktop.Models;

namespace MediDesk.Desktop.Views;

public partial class UsersView : UserControl
{
    public UsersView()
    {
        InitializeComponent();
        LoadData();
    }

    private void LoadData() => GridUsers.ItemsSource = App.Repository.GetUsers();

    private void BtnAddUser_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new SimpleFormDialog("Create Staff User", new[]
        {
            ("Username", ""),
            ("Display Name", ""),
            ("Email", ""),
            ("Role (SUPER_ADMIN/MANAGER/PHARMACIST/SALES_STAFF)", "SALES_STAFF"),
            ("Login PIN / Password", "1234")
        }) { Owner = Window.GetWindow(this) };
        if (dlg.ShowDialog() != true || App.CurrentUser == null) return;
        if (string.IsNullOrWhiteSpace(dlg.Values[0]) || string.IsNullOrWhiteSpace(dlg.Values[4])) return;
        try
        {
            App.Repository.CreateUser(dlg.Values[0], dlg.Values[1], dlg.Values[2], dlg.Values[3].ToUpperInvariant(), dlg.Values[4], App.CurrentUser);
            LoadData();
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "User Error", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }

    private void BtnToggle_Click(object sender, RoutedEventArgs e)
    {
        if (GridUsers.SelectedItem is not UserAccount u || App.CurrentUser == null) return;
        if (u.Id == App.CurrentUser.Id) { MessageBox.Show("You cannot deactivate your own account."); return; }
        App.Repository.ToggleUserActive(u.Id, !u.Active, App.CurrentUser);
        LoadData();
    }
}
