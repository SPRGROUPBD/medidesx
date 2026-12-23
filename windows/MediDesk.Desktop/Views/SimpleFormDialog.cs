using System.Windows;
using System.Windows.Controls;

namespace MediDesk.Desktop.Views;

/// <summary>
/// Reusable lightweight WPF modal form dialog for quick CRUD entries.
/// </summary>
public class SimpleFormDialog : Window
{
    private readonly List<TextBox> _inputs = new();
    public string[] Values => _inputs.Select(tb => tb.Text.Trim()).ToArray();

    public SimpleFormDialog(string title, (string Label, string DefaultValue)[] fields)
    {
        Title = title;
        Width = 430;
        SizeToContent = SizeToContent.Height;
        WindowStartupLocation = WindowStartupLocation.CenterOwner;
        ResizeMode = ResizeMode.NoResize;
        SetResourceReference(BackgroundProperty, "AppBackground");

        var root = new StackPanel { Margin = new Thickness(20) };
        root.Children.Add(new TextBlock
        {
            Text = title,
            FontSize = 17,
            FontWeight = FontWeights.Bold,
            Margin = new Thickness(0, 0, 0, 14)
        });

        var tbStyle = (Style)Application.Current.Resources["ModernTextBox"];
        foreach (var (label, defVal) in fields)
        {
            root.Children.Add(new TextBlock
            {
                Text = label,
                FontWeight = FontWeights.SemiBold,
                FontSize = 12.5,
                Margin = new Thickness(0, 0, 0, 4)
            });
            var tb = new TextBox
            {
                Text = defVal,
                Style = tbStyle,
                Height = 36,
                Margin = new Thickness(0, 0, 0, 10)
            };
            _inputs.Add(tb);
            root.Children.Add(tb);
        }

        var btnGrid = new Grid { Margin = new Thickness(0, 8, 0, 0) };
        btnGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        btnGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(10) });
        btnGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.4, GridUnitType.Star) });

        var cancel = new Button
        {
            Content = "Cancel",
            Style = (Style)Application.Current.Resources["OutlineButton"],
            Height = 38,
            IsCancel = true
        };
        var save = new Button
        {
            Content = "Save",
            Style = (Style)Application.Current.Resources["PrimaryButton"],
            Height = 38,
            IsDefault = true
        };
        save.Click += (_, _) => { DialogResult = true; Close(); };

        Grid.SetColumn(cancel, 0);
        Grid.SetColumn(save, 2);
        btnGrid.Children.Add(cancel);
        btnGrid.Children.Add(save);
        root.Children.Add(btnGrid);

        Content = new ScrollViewer { MaxHeight = 620, VerticalScrollBarVisibility = ScrollBarVisibility.Auto, Content = root };
    }
}
