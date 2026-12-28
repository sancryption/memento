using System.Collections.ObjectModel;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Memento.App.Models;
using Memento.App.Services;
using Memento.Core.Abstractions;
using Memento.Core.Domain;

namespace Memento.App.ViewModels;

public sealed partial class CollectionIndexRowViewModel : ObservableObject
{
    public CollectionIndexRowViewModel(LibraryCollectionFilter filter, string label)
    {
        Filter = filter;
        Label = label;
    }

    public LibraryCollectionFilter Filter { get; }
    public string Label { get; }

    [ObservableProperty] private int count;
    [ObservableProperty] private bool isActive;
    [ObservableProperty] private object? previewThumbnail;
}

public sealed partial class LibraryViewModel : ObservableObject
{
    private readonly List<MediaItemViewModel> allItems = [];
    private readonly ThumbnailCacheService thumbnailCache;

    public LibraryViewModel(ThumbnailCacheService thumbnailCache)
    {
        this.thumbnailCache = thumbnailCache;
        CollectionRows =
        [
            new(LibraryCollectionFilter.All, "All") { IsActive = true },
            new(LibraryCollectionFilter.ReviewQueue, "Review Queue"),
            new(LibraryCollectionFilter.ExpiringSoon, "Expiring Soon"),
            new(LibraryCollectionFilter.Temporary, "Temporary"),
            new(LibraryCollectionFilter.KeptForever, "Kept Forever"),
        ];
    }

    public ObservableCollection<CollectionIndexRowViewModel> CollectionRows { get; }
    public ObservableCollection<MediaItemViewModel> VisibleItems { get; } = [];

    [ObservableProperty] private LibraryCollectionFilter activeFilter = LibraryCollectionFilter.All;
    [ObservableProperty] private LibrarySortMode sortMode = LibrarySortMode.NewestObserved;
    [ObservableProperty] private string searchQuery = "";
    [ObservableProperty] private bool isGridView = true;
    [ObservableProperty] private bool isLoading;
    [ObservableProperty] private string? errorMessage;
    [ObservableProperty] private int selectedCount;
    [ObservableProperty] private string selectedSizeDisplay = "0 B";
    [ObservableProperty] private int reviewEligibleCount;
    [ObservableProperty] private int totalCount;
    [ObservableProperty] private MediaItemViewModel? previewItem;
    [ObservableProperty] private bool isPrivacyBlurAll;

    public bool HasVisibleItems => VisibleItems.Count > 0;
    public bool HasSelection => SelectedCount > 0;
    public bool IsPreviewOpen => PreviewItem is not null;
    public bool CanNavigatePreview => PreviewItem is not null && VisibleItems.Count > 1;
    public bool IsEmptyLibrary => !IsLoading && allItems.Count == 0;
    public bool IsFilteredEmpty => !IsLoading && allItems.Count > 0 && VisibleItems.Count == 0;
    public string ResultSummary => $"{VisibleItems.Count} {(VisibleItems.Count == 1 ? "item" : "items")}";
    public string ReviewBandHeadline => ReviewEligibleCount > 0
        ? $"{ReviewEligibleCount} {(ReviewEligibleCount == 1 ? "item is" : "items are")} ready for review."
        : "Your review queue is quiet.";

    public IReadOnlyList<MediaItemViewModel> AllItems => allItems;

    partial void OnSearchQueryChanged(string value) => ApplyFilterAndSort();
    partial void OnSortModeChanged(LibrarySortMode value) => ApplyFilterAndSort();
    partial void OnActiveFilterChanged(LibraryCollectionFilter value)
    {
        foreach (var row in CollectionRows)
            row.IsActive = row.Filter == value;
        ApplyFilterAndSort();
    }

    partial void OnPreviewItemChanged(MediaItemViewModel? value)
    {
        OnPropertyChanged(nameof(IsPreviewOpen));
        OnPropertyChanged(nameof(CanNavigatePreview));
    }

    partial void OnIsPrivacyBlurAllChanged(bool value)
    {
        foreach (var item in allItems)
            item.IsPrivacyBlurred = value;
    }

    public void ReplaceItems(IEnumerable<MediaItemViewModel> items)
    {
        var selectedIds = allItems.Where(i => i.IsSelected).Select(i => i.Id).ToHashSet();
        var prevPreviewId = PreviewItem?.Id;

        allItems.Clear();
        foreach (var item in items)
        {
            item.IsSelected = selectedIds.Contains(item.Id);
            item.IsPrivacyBlurred = IsPrivacyBlurAll;
            allItems.Add(item);
        }

        TotalCount = allItems.Count;
        UpdateCollectionCounts();
        ApplyFilterAndSort();

        if (prevPreviewId.HasValue)
            PreviewItem = allItems.FirstOrDefault(i => i.Id == prevPreviewId.Value);

        OnPropertyChanged(nameof(IsEmptyLibrary));
        OnPropertyChanged(nameof(ReviewBandHeadline));
    }

    [RelayCommand]
    public void SelectCollection(LibraryCollectionFilter filter)
    {
        ActiveFilter = filter;
    }

    [RelayCommand]
    public void ToggleGridView(bool grid)
    {
        IsGridView = grid;
    }

    [RelayCommand]
    public void ToggleSelectItem(MediaItemViewModel? item)
    {
        if (item is null) return;
        item.IsSelected = !item.IsSelected;
        UpdateSelectionSummary();
    }

    [RelayCommand]
    public void ClearSelection()
    {
        foreach (var item in allItems)
            item.IsSelected = false;
        UpdateSelectionSummary();
    }

    [RelayCommand]
    public void SelectAllVisible()
    {
        foreach (var item in VisibleItems)
            item.IsSelected = true;
        UpdateSelectionSummary();
    }

    [RelayCommand]
    public void OpenPreview(MediaItemViewModel? item)
    {
        if (item is null) return;
        PreviewItem = item;
        _ = item.EnsureThumbnailAsync(thumbnailCache, decodeWidth: 1200);
    }

    [RelayCommand]
    public void ClosePreview()
    {
        PreviewItem = null;
    }

    [RelayCommand]
    public void NavigatePreview(int delta)
    {
        if (PreviewItem is null || VisibleItems.Count == 0) return;
        int idx = VisibleItems.IndexOf(PreviewItem);
        if (idx < 0) return;
        int next = (idx + delta + VisibleItems.Count) % VisibleItems.Count;
        OpenPreview(VisibleItems[next]);
    }

    [RelayCommand]
    public void ToggleItemPrivacyBlur(MediaItemViewModel? item)
    {
        if (item is null) return;
        item.IsPrivacyBlurred = !item.IsPrivacyBlurred;
    }

    public IReadOnlyList<MediaItemViewModel> GetSelectedItems() =>
        allItems.Where(i => i.IsSelected).ToArray();

    public void UpdateCollectionCounts()
    {
        foreach (var row in CollectionRows)
        {
            var matching = allItems.Where(item => MatchesCollection(item, row.Filter)).ToList();
            row.Count = matching.Count;
            row.PreviewThumbnail = matching.FirstOrDefault(m => m.Thumbnail is not null)?.Thumbnail;
        }
        ReviewEligibleCount = allItems.Count(i => i.IsReviewEligible);
        OnPropertyChanged(nameof(ReviewBandHeadline));
    }

    private void ApplyFilterAndSort()
    {
        IEnumerable<MediaItemViewModel> query = allItems
            .Where(item => MatchesCollection(item, ActiveFilter));

        var term = SearchQuery?.Trim();
        if (!string.IsNullOrEmpty(term))
        {
            query = query.Where(item =>
                item.FileName.Contains(term, StringComparison.OrdinalIgnoreCase)
                || item.TypeLabel.Contains(term, StringComparison.OrdinalIgnoreCase)
                || item.StatusLabel.Contains(term, StringComparison.OrdinalIgnoreCase)
                || item.Extension.Contains(term, StringComparison.OrdinalIgnoreCase));
        }

        query = SortMode switch
        {
            LibrarySortMode.ExpirationSoonest => query
                .OrderBy(i => i.ExpiresAt ?? DateTimeOffset.MaxValue)
                .ThenBy(i => i.FileName, StringComparer.OrdinalIgnoreCase),
            LibrarySortMode.LargestFirst => query
                .OrderByDescending(i => i.SizeBytes)
                .ThenByDescending(i => i.LastObservedAt),
            LibrarySortMode.NameAscending => query
                .OrderBy(i => i.FileName, StringComparer.OrdinalIgnoreCase),
            _ => query
                .OrderByDescending(i => i.LastObservedAt)
                .ThenBy(i => i.FileName, StringComparer.OrdinalIgnoreCase),
        };

        VisibleItems.Clear();
        foreach (var item in query)
            VisibleItems.Add(item);

        UpdateSelectionSummary();
        OnPropertyChanged(nameof(HasVisibleItems));
        OnPropertyChanged(nameof(CanNavigatePreview));
        OnPropertyChanged(nameof(IsEmptyLibrary));
        OnPropertyChanged(nameof(IsFilteredEmpty));
        OnPropertyChanged(nameof(ResultSummary));
    }

    private void UpdateSelectionSummary()
    {
        var selected = allItems.Where(i => i.IsSelected).ToList();
        SelectedCount = selected.Count;
        long totalBytes = selected.Sum(i => Math.Max(0, i.SizeBytes));
        SelectedSizeDisplay = ByteSizeFormatter.Format(totalBytes);
        OnPropertyChanged(nameof(HasSelection));
    }

    private static bool MatchesCollection(MediaItemViewModel item, LibraryCollectionFilter filter) => filter switch
    {
        LibraryCollectionFilter.All => true,
        LibraryCollectionFilter.ReviewQueue => item.IsReviewEligible,
        LibraryCollectionFilter.ExpiringSoon => item.IsExpiringSoon,
        LibraryCollectionFilter.Temporary => !item.IsKeptForever && item.ExpiresAt.HasValue,
        LibraryCollectionFilter.KeptForever => item.IsKeptForever,
        LibraryCollectionFilter.Screenshots => item.IsScreenshotHint,
        LibraryCollectionFilter.Photos => item.Type == MediaType.Image && !item.IsScreenshotHint,
        LibraryCollectionFilter.Videos => item.Type == MediaType.Video,
        _ => true,
    };
}
