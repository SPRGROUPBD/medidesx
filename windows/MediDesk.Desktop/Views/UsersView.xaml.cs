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
        var actor = App.CurrentUser;
        if (actor == null) return;
        var dlg = new Window
        {
            Title = "Create Employee Account",
            Width = 430,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            ResizeMode = ResizeMode.NoResize,
            Owner = Window.GetWindow(this)
        };
        dlg.SetResourceReference(Window.BackgroundProperty, "AppBackground");

        var tbStyle = (Style)Application.Current.Resources["ModernTextBox"];
        var pbStyle = (Style)Application.Current.Resources["ModernPasswordBox"];
        var root = new StackPanel { Margin = new Thickness(20) };
        root.Children.Add(new TextBlock { Text = "Create Employee (All Roles)", FontSize = 17, FontWeight = FontWeights.Bold, Margin = new Thickness(0, 0, 0, 12) });

        TextBox MakeTextField(string label)
        {
            root.Children.Add(new TextBlock { Text = label, FontWeight = FontWeights.SemiBold, FontSize = 12.5, Margin = new Thickness(0, 0, 0, 4) });
            var tb = new TextBox { Style = tbStyle, Height = 36, Margin = new Thickness(0, 0, 0, 10) };
            root.Children.Add(tb);
            return tb;
        }

        var txtName = MakeTextField("Full Name");
        var txtUser = MakeTextField("Username");
        var txtEmail = MakeTextField("Email");

        root.Children.Add(new TextBlock { Text = "Employee Role", FontWeight = FontWeights.SemiBold, FontSize = 12.5, Margin = new Thickness(0, 0, 0, 4) });
        var cmbRole = new ComboBox { Height = 36, Margin = new Thickness(0, 0, 0, 10) };
        var roleOptions = new[]
        {
            new KeyValuePair<string, string>("SUPER_ADMIN", "Super Admin (সুপার অ্যাডমিন)"),
            new KeyValuePair<string, string>("MANAGER", "Manager (ম্যানেজার)"),
            new KeyValuePair<string, string>("PHARMACIST", "Pharmacist (ফার্মাসিস্ট)"),
            new KeyValuePair<string, string>("SALES_STAFF", "Sales Staff (সেলস স্টাফ)")
        };
        cmbRole.ItemsSource = roleOptions;
        cmbRole.DisplayMemberPath = "Value";
        cmbRole.SelectedValuePath = "Key";
        cmbRole.SelectedValue = "SALES_STAFF";
        root.Children.Add(cmbRole);

        root.Children.Add(new TextBlock { Text = "Login Password / PIN (min 4 chars)", FontWeight = FontWeights.SemiBold, FontSize = 12.5, Margin = new Thickness(0, 0, 0, 4) });
        var txtPin = new PasswordBox { Style = pbStyle, Height = 36, Margin = new Thickness(0, 0, 0, 14) };
        root.Children.Add(txtPin);

        var btns = new Grid();
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(10) });
        btns.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.4, GridUnitType.Star) });
        var cancel = new Button { Content = "Cancel", Style = (Style)Application.Current.Resources["OutlineButton"], Height = 38, IsCancel = true };
        var save = new Button { Content = "Create Employee", Style = (Style)Application.Current.Resources["PrimaryButton"], Height = 38, IsDefault = true };
        save.Click += (_, _) =>
        {
            var roleKey = cmbRole.SelectedValue?.ToString() ?? "SALES_STAFF";
            if (string.IsNullOrWhiteSpace(txtName.Text) || string.IsNullOrWhiteSpace(txtUser.Text) || txtPin.Password.Length < 4)
            {
                MessageBox.Show("Enter Full Name, Username, and a Password/PIN of at least 4 characters.", "Validation", MessageBoxButton.OK, MessageBoxImage.Warning);
                return;
            }
            try
            {
                App.Repository.CreateUser(txtUser.Text.Trim(), txtName.Text.Trim(), txtEmail.Text.Trim(), roleKey, txtPin.Password, actor);
                LoadData();
                dlg.DialogResult = true;
                dlg.Close();
            }
            catch (Exception ex)
            {
                MessageBox.Show(ex.Message, "User Error", MessageBoxButton.OK, MessageBoxImage.Warning);
            }
        };
        Grid.SetColumn(cancel, 0);
        Grid.SetColumn(save, 2);
        btns.Children.Add(cancel);
        btns.Children.Add(save);
        root.Children.Add(btns);
        dlg.Content = root;
        dlg.ShowDialog();
    }

    private void BtnToggle_Click(object sender, RoutedEventArgs e)
    {
        if (GridUsers.SelectedItem is not UserAccount u || App.CurrentUser == null) return;
        if (u.Id == App.CurrentUser.Id) { MessageBox.Show("You cannot deactivate your own account."); return; }
        App.Repository.ToggleUserActive(u.Id, !u.Active, App.CurrentUser);
        LoadData();
    }
}
