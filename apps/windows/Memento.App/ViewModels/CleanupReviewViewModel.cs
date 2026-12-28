using System.Collections.ObjectModel;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Memento.App.Models;
using Memento.App.Services;

namespace Memento.App.ViewModels;

public sealed partial class CleanupReviewViewModel : ObservableObject
{
    public const bool IsNativeCleanupExecutionEnabled = false;
    public const string DisabledExecutionReason =
        "Windows native cleanup execution is intentionally disabled (Phase 6 fail-closed gate). " +
        "Review batches and local operation history are read-only until separate owner activation.";

    public ObservableCollection<ReviewBatchRow> ReviewBatches { get; } = [];
    public ObservableCollection<MediaItemViewModel> EligibleLocalItems { get; } = [];
    public ObservableCollection<MediaItemViewModel> TrashedItems { get; } = [];
    public ObservableCollection<LocalOperationHistoryRow> OperationHistory { get; } = [];

    [ObservableProperty] private ReviewSubTab activeTab = ReviewSubTab.Queue;
    [ObservableProperty] private bool isLoading;
    [ObservableProperty] private string? statusMessage;
    [ObservableProperty] private bool isPermanentDeletePromptOpen;
    [ObservableProperty] private string permanentDeleteConfirmationText = "";
    [ObservableProperty] private bool isRecentAuthVerified;

    public bool IsExecutionEnabled => IsNativeCleanupExecutionEnabled;
    public bool CanExecutePermanentDelete =>
        IsNativeCleanupExecutionEnabled
        && IsRecentAuthVerified
        && string.Equals(PermanentDeleteConfirmationText.Trim(), "PERMANENTLY_DELETE", StringComparison.Ordinal);

    public string DisabledNotice => DisabledExecutionReason;
    public int EligibleCount => EligibleLocalItems.Count;
    public string EligibleTotalSizeDisplay => ByteSizeFormatter.Format(EligibleLocalItems.Sum(i => Math.Max(0, i.SizeBytes)));
    public bool HasReviewBatches => ReviewBatches.Count > 0;
    public bool HasEligibleItems => EligibleLocalItems.Count > 0;
    public bool HasTrashedItems => TrashedItems.Count > 0;
    public bool HasOperationHistory => OperationHistory.Count > 0;

    partial void OnPermanentDeleteConfirmationTextChanged(string value) =>
        OnPropertyChanged(nameof(CanExecutePermanentDelete));

    partial void OnIsRecentAuthVerifiedChanged(bool value) =>
        OnPropertyChanged(nameof(CanExecutePermanentDelete));

    [RelayCommand]
    public void SwitchTab(ReviewSubTab tab) => ActiveTab = tab;

    [RelayCommand]
    public void OpenPermanentDeleteAuthorization()
    {
        PermanentDeleteConfirmationText = "";
        IsRecentAuthVerified = false;
        IsPermanentDeletePromptOpen = true;
    }

    [RelayCommand]
    public void ClosePermanentDeleteAuthorization()
    {
        PermanentDeleteConfirmationText = "";
        IsPermanentDeletePromptOpen = false;
    }

    public void UpdateLocalData(
        IReadOnlyList<MediaItemViewModel> allMedia,
        IReadOnlyList<LocalOperationHistoryRow> history)
    {
        EligibleLocalItems.Clear();
        TrashedItems.Clear();
        foreach (var item in allMedia)
        {
            if (item.IsReviewEligible)
                EligibleLocalItems.Add(item);
            if (item.Lifecycle == Memento.Core.Domain.LifecycleState.Trashed)
                TrashedItems.Add(item);
        }

        OperationHistory.Clear();
        foreach (var row in history)
            OperationHistory.Add(row);

        OnPropertyChanged(nameof(EligibleCount));
        OnPropertyChanged(nameof(EligibleTotalSizeDisplay));
        OnPropertyChanged(nameof(HasEligibleItems));
        OnPropertyChanged(nameof(HasTrashedItems));
        OnPropertyChanged(nameof(HasOperationHistory));
    }

    public void UpdateRemoteBatches(IReadOnlyList<ReviewBatchRow> batches)
    {
        ReviewBatches.Clear();
        foreach (var batch in batches)
            ReviewBatches.Add(batch);
        OnPropertyChanged(nameof(HasReviewBatches));
    }
}
