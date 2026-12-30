using System.Windows;
using System.Windows.Controls;
using Memento.App.Models;
using Memento.App.ViewModels;

namespace Memento.App.Views;

public partial class DevicesView : UserControl
{
    public DevicesView()
    {
        InitializeComponent();
    }

    private MainViewModel? Root => DataContext as MainViewModel;

    private async void OnAddFolder(object sender, RoutedEventArgs e)
    {
        if (Memento.Agent.SyntheticSession.Active || Root is not { } root) return;
        var picker = new Microsoft.Win32.OpenFolderDialog { Title = "Choose a folder to watch" };
        if (picker.ShowDialog(Window.GetWindow(this)) == true)
            await root.AddWatchRootAsync(picker.FolderName);
    }

    private async void OnToggleRoot(object sender, RoutedEventArgs e)
    {
        if (Root is { } root && sender is FrameworkElement { Tag: WatchRootSummary item })
        {
            root.Devices.SelectedWatchRoot = item;
            await root.ConfigureSelectedRootAsync(!item.Enabled, remove: false);
        }
    }

    private async void OnRemoveRoot(object sender, RoutedEventArgs e)
    {
        if (Root is { } root && sender is FrameworkElement { Tag: WatchRootSummary item })
        {
            root.Devices.SelectedWatchRoot = item;
            await root.ConfigureSelectedRootAsync(false, remove: true);
        }
    }

    private void OnStartAgent(object sender, RoutedEventArgs e) => Root?.StartAgentCommand.Execute(null);
    private void OnStopAgent(object sender, RoutedEventArgs e) => Root?.StopAgentCommand.Execute(null);
    private void OnEnableStartup(object sender, RoutedEventArgs e) => Root?.EnableStartAtSignInCommand.Execute(null);
    private void OnDisableStartup(object sender, RoutedEventArgs e) => Root?.DisableStartAtSignInCommand.Execute(null);
}
