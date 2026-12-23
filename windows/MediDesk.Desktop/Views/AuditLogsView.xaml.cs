using System.Windows.Controls;

namespace MediDesk.Desktop.Views;

public partial class AuditLogsView : UserControl
{
    public AuditLogsView()
    {
        InitializeComponent();
        GridLogs.ItemsSource = App.Repository.GetAuditLogs();
    }
}
