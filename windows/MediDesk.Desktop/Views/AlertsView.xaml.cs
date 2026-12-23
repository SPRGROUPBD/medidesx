using System.Windows.Controls;

namespace MediDesk.Desktop.Views;

public partial class AlertsView : UserControl
{
    public AlertsView()
    {
        InitializeComponent();
        var meds = App.Repository.GetMedicinesWithStock()
            .Where(m => m.IsLowStock || m.IsNearExpiry || m.HasExpiredBatch)
            .OrderByDescending(m => m.HasExpiredBatch)
            .ThenByDescending(m => m.IsNearExpiry)
            .ToList();
        GridAlerts.ItemsSource = meds;
    }
}
