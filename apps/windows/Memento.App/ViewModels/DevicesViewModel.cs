using System.Collections.ObjectModel;
using CommunityToolkit.Mvvm.ComponentModel;
using Memento.App.Models;

namespace Memento.App.ViewModels;

public sealed partial class DevicesViewModel : ObservableObject
{
    public ObservableCollection<WatchRootSummary> WatchRoots { get; } = [];
    public ObservableCollection<ConnectedDeviceRow> ConnectedDevices { get; } = [];

    [ObservableProperty] private bool isAgentRunning;
    [ObservableProperty] private int pendingOutboxCount;
    [ObservableProperty] private int rejectedOutboxCount;
    [ObservableProperty] private int inboxEventCount;
    [ObservableProperty] private string? lastSyncError;
    [ObservableProperty] private WatchRootSummary? selectedWatchRoot;
    [ObservableProperty] private bool includeSubfolders = true;
    [ObservableProperty] private string? statusFeedback;
    [ObservableProperty] private string advertisedCapabilities = "detection";
    [ObservableProperty] private string nativeCleanupStatus = "Disabled (Phase 6 fail-closed)";
    [ObservableProperty] private string localPlatformVersion = Environment.OSVersion.Version.ToString();

    public string AgentStatusHeadline => IsAgentRunning ? "Detection agent running" : "Detection agent stopped";
    public bool HasWatchRoots => WatchRoots.Count > 0;
    public bool HasConnectedDevices => ConnectedDevices.Count > 0;

    partial void OnIsAgentRunningChanged(bool value) => OnPropertyChanged(nameof(AgentStatusHeadline));

    public void UpdateSnapshot(
        bool running,
        int pending,
        int rejected,
        int inbox,
        string? syncError,
        IReadOnlyList<WatchRootSummary> roots)
    {
        IsAgentRunning = running;
        PendingOutboxCount = pending;
        RejectedOutboxCount = rejected;
        InboxEventCount = inbox;
        LastSyncError = syncError;

        var selectedId = SelectedWatchRoot?.Id;
        WatchRoots.Clear();
        foreach (var root in roots)
            WatchRoots.Add(root);
        SelectedWatchRoot = WatchRoots.FirstOrDefault(r => r.Id == selectedId);

        OnPropertyChanged(nameof(HasWatchRoots));
    }

    public void UpdateConnectedDevices(IReadOnlyList<ConnectedDeviceRow> devices)
    {
        ConnectedDevices.Clear();
        foreach (var d in devices)
            ConnectedDevices.Add(d);
        OnPropertyChanged(nameof(HasConnectedDevices));
    }
}
