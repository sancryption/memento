using System.Collections.ObjectModel;
using CommunityToolkit.Mvvm.ComponentModel;
using CommunityToolkit.Mvvm.Input;
using Memento.App.Models;
using Memento.Core.Domain;

namespace Memento.App.ViewModels;

public sealed record TimelineGroup(
    string Heading,
    string Subtitle,
    bool IsOverdue,
    IReadOnlyList<MediaItemViewModel> Items);

public sealed partial class TimelineViewModel : ObservableObject
{
    private IReadOnlyList<MediaItemViewModel> sourceItems = [];

    public TimelineViewModel()
    {
        var today = DateOnly.FromDateTime(DateTime.Now);
        CurrentMonth = new DateOnly(today.Year, today.Month, 1);
        SelectedDate = today;
        Presets =
        [
            new("1_HOUR", "1 hour", "Elapsed 60 minutes from now"),
            new("3_HOURS", "3 hours", "Elapsed 3 hours from now"),
            new("TONIGHT", "Tonight", "23:59:59 in selected timezone"),
            new("TOMORROW", "Tomorrow", "23:59:59 tomorrow in selected timezone"),
            new("7_DAYS", "7 days", "Elapsed 7 days from now"),
            new("30_DAYS", "30 days", "Elapsed 30 days from now"),
        ];
        RebuildCalendar();
    }

    public IReadOnlyList<ExpirationPresetOption> Presets { get; }
    public ObservableCollection<TimelineGroup> TimelineGroups { get; } = [];
    public ObservableCollection<CalendarDayCell> CalendarDays { get; } = [];
    public ObservableCollection<MediaItemViewModel> SelectedDayItems { get; } = [];

    [ObservableProperty] private bool isCalendarMode = true;
    [ObservableProperty] private DateOnly currentMonth;
    [ObservableProperty] private DateOnly selectedDate;
    [ObservableProperty] private string selectedTimezoneId = TimeZoneInfo.Local.Id;
    [ObservableProperty] private string customDateInput = DateTime.Now.AddDays(7).ToString("yyyy-MM-dd");
    [ObservableProperty] private string customTimeInput = "23:59";
    [ObservableProperty] private string resolvedCustomPreview = "";
    [ObservableProperty] private string? customError;

    public string MonthHeading => CurrentMonth.ToDateTime(TimeOnly.MinValue).ToString("MMMM yyyy");
    public string SelectedDateHeading => SelectedDate.ToDateTime(TimeOnly.MinValue).ToString("dddd, MMM d");
    public bool HasSelectedDayItems => SelectedDayItems.Count > 0;
    public int OverdueCount => sourceItems.Count(i => i.IsReviewEligible);
    public int Upcoming24hCount => sourceItems.Count(i => i.IsExpiringSoon);
    public int ScheduledCount => sourceItems.Count(i => !i.IsKeptForever && i.ExpiresAt.HasValue);

    partial void OnCurrentMonthChanged(DateOnly value)
    {
        OnPropertyChanged(nameof(MonthHeading));
        RebuildCalendar();
    }

    partial void OnSelectedDateChanged(DateOnly value)
    {
        OnPropertyChanged(nameof(SelectedDateHeading));
        RebuildCalendar();
        RebuildSelectedDayItems();
    }

    partial void OnCustomDateInputChanged(string value) => UpdateCustomResolutionPreview();
    partial void OnCustomTimeInputChanged(string value) => UpdateCustomResolutionPreview();
    partial void OnSelectedTimezoneIdChanged(string value) => UpdateCustomResolutionPreview();

    public void UpdateItems(IReadOnlyList<MediaItemViewModel> items)
    {
        sourceItems = items;
        RebuildTimeline();
        RebuildCalendar();
        RebuildSelectedDayItems();
        UpdateCustomResolutionPreview();
        OnPropertyChanged(nameof(OverdueCount));
        OnPropertyChanged(nameof(Upcoming24hCount));
        OnPropertyChanged(nameof(ScheduledCount));
    }

    [RelayCommand]
    public void PreviousMonth() => CurrentMonth = CurrentMonth.AddMonths(-1);

    [RelayCommand]
    public void NextMonth() => CurrentMonth = CurrentMonth.AddMonths(1);

    [RelayCommand]
    public void JumpToToday()
    {
        var today = DateOnly.FromDateTime(DateTime.Now);
        CurrentMonth = new DateOnly(today.Year, today.Month, 1);
        SelectedDate = today;
    }

    [RelayCommand]
    public void SelectDay(CalendarDayCell? cell)
    {
        if (cell is null) return;
        SelectedDate = cell.Date;
        if (cell.Date.Month != CurrentMonth.Month || cell.Date.Year != CurrentMonth.Year)
            CurrentMonth = new DateOnly(cell.Date.Year, cell.Date.Month, 1);
    }

    [RelayCommand]
    public void SwitchMode(bool calendar) => IsCalendarMode = calendar;

    /// <summary>
    /// Resolves a local date/time in the configured timezone to UTC using owner-approved Phase 3 DST rules:
    /// nonexistent local times are rejected; ambiguous overlap times resolve to the earlier instant.
    /// </summary>
    public static (bool Ok, DateTimeOffset? Utc, string Message) ResolveLocalDateTime(
        string dateText,
        string timeText,
        TimeZoneInfo timezone,
        DateTimeOffset nowUtc)
    {
        if (!DateOnly.TryParse(dateText, out var date) || !TimeOnly.TryParse(timeText, out var time))
            return (false, null, "Enter a valid date (YYYY-MM-DD) and time (HH:mm).");

        var local = date.ToDateTime(time, DateTimeKind.Unspecified);
        if (timezone.IsInvalidTime(local))
            return (false, null, $"That local time does not exist in {timezone.Id} (DST spring-forward gap).");

        TimeSpan offset;
        string overlapNote = "";
        if (timezone.IsAmbiguousTime(local))
        {
            var offsets = timezone.GetAmbiguousTimeOffsets(local);
            // Owner-approved Phase 3 rule: resolve overlap to the earlier instant (larger offset).
            offset = offsets.Max();
            overlapNote = " (ambiguous DST time resolved to earlier instant)";
        }
        else
        {
            offset = timezone.GetUtcOffset(local);
        }

        var instant = new DateTimeOffset(local, offset).ToUniversalTime();
        var delta = instant - nowUtc;
        if (delta < TimeSpan.FromMinutes(1))
            return (false, null, "Custom expiration must be at least 1 minute in the future.");
        if (delta > TimeSpan.FromDays(365))
            return (false, null, "Custom expiration cannot exceed 365 days in the future.");

        return (true, instant, $"{local:yyyy-MM-dd HH:mm} ({timezone.Id}) → {instant:yyyy-MM-dd HH:mm} UTC{overlapNote}");
    }

    public void UpdateCustomResolutionPreview()
    {
        TimeZoneInfo tz;
        try { tz = TimeZoneInfo.FindSystemTimeZoneById(SelectedTimezoneId); }
        catch { tz = TimeZoneInfo.Local; }

        var (ok, _, message) = ResolveLocalDateTime(CustomDateInput, CustomTimeInput, tz, DateTimeOffset.UtcNow);
        if (ok)
        {
            CustomError = null;
            ResolvedCustomPreview = message;
        }
        else
        {
            CustomError = message;
            ResolvedCustomPreview = "";
        }
    }

    private void RebuildTimeline()
    {
        TimelineGroups.Clear();
        var overdue = sourceItems.Where(i => i.IsReviewEligible).OrderBy(i => i.ExpiresAt).ToList();
        if (overdue.Count > 0)
            TimelineGroups.Add(new("Eligible for review", "Expiration passed — never auto-deleted", true, overdue));

        var upcoming = sourceItems
            .Where(i => !i.IsKeptForever && i.ExpiresAt.HasValue && !i.IsReviewEligible)
            .GroupBy(i => DateOnly.FromDateTime(i.ExpiresAt!.Value.ToLocalTime().DateTime))
            .OrderBy(g => g.Key);

        foreach (var group in upcoming)
        {
            var label = group.Key.ToDateTime(TimeOnly.MinValue).ToString("dddd, MMMM d");
            TimelineGroups.Add(new(label, $"{group.Count()} scheduled", false, group.OrderBy(i => i.ExpiresAt).ToList()));
        }

        var unscheduled = sourceItems.Where(i => !i.IsKeptForever && !i.ExpiresAt.HasValue).ToList();
        if (unscheduled.Count > 0)
            TimelineGroups.Add(new("Awaiting expiration decision", "Observed locally — no schedule assigned", false, unscheduled));
    }

    private void RebuildCalendar()
    {
        CalendarDays.Clear();
        var today = DateOnly.FromDateTime(DateTime.Now);
        int startOffset = ((int)CurrentMonth.DayOfWeek + 6) % 7; // Monday-first editorial calendar
        var gridStart = CurrentMonth.AddDays(-startOffset);

        for (int i = 0; i < 42; i++)
        {
            var day = gridStart.AddDays(i);
            var matching = sourceItems
                .Where(item => item.ExpiresAt.HasValue
                    && DateOnly.FromDateTime(item.ExpiresAt.Value.ToLocalTime().DateTime) == day)
                .ToList();

            CalendarDays.Add(new CalendarDayCell(
                Date: day,
                IsCurrentMonth: day.Month == CurrentMonth.Month && day.Year == CurrentMonth.Year,
                IsToday: day == today,
                IsSelected: day == SelectedDate,
                TotalCount: matching.Count,
                ExpiringCount: matching.Count(m => m.IsExpiringSoon),
                OverdueCount: matching.Count(m => m.IsReviewEligible)));
        }
    }

    private void RebuildSelectedDayItems()
    {
        SelectedDayItems.Clear();
        foreach (var item in sourceItems.Where(m =>
            m.ExpiresAt.HasValue && DateOnly.FromDateTime(m.ExpiresAt.Value.ToLocalTime().DateTime) == SelectedDate))
        {
            SelectedDayItems.Add(item);
        }
        OnPropertyChanged(nameof(HasSelectedDayItems));
    }
}
