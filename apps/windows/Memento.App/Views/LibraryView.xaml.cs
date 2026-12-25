using System.ComponentModel;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using Memento.App.Models;
using Memento.App.Services;
using Memento.App.ViewModels;

namespace Memento.App.Views;

public partial class LibraryView : UserControl
{
    public static readonly DependencyProperty ReducedMotionProperty =
        DependencyProperty.Register(
            nameof(ReducedMotion),
            typeof(bool),
            typeof(LibraryView),
            new PropertyMetadata(false, OnReducedMotionChanged));

    private const double ExpandedThumbWidth = 56.0;
    private const double ExpandedThumbGap = 18.0;

    private readonly Dictionary<CollectionIndexRowViewModel, RowVisuals> rowVisuals = [];
    private LibraryViewModel? subscribedViewModel;
    private CollectionIndexRowViewModel? hoveredRow;
    private CollectionIndexRowViewModel? focusedRow;

    public bool ReducedMotion
    {
        get => (bool)GetValue(ReducedMotionProperty);
        set => SetValue(ReducedMotionProperty, value);
    }

    public event EventHandler<AppDestination>? NavigateRequested;

    public LibraryView()
    {
        InitializeComponent();
        DataContextChanged += OnDataContextChanged;
        IsVisibleChanged += OnIsVisibleChanged;
    }

    private LibraryViewModel? ViewModel => DataContext as LibraryViewModel;
    private bool UseReducedMotion => ReducedMotion || !SystemParameters.ClientAreaAnimation;

    public void RefreshCollectionTheme()
    {
        UpdateCollectionVisualStates(animate: !UseReducedMotion, force: true, useThemeDuration: true);
    }

    private static void OnReducedMotionChanged(DependencyObject d, DependencyPropertyChangedEventArgs e)
    {
        if (d is LibraryView view && (bool)e.NewValue)
            view.UpdateCollectionVisualStates(animate: false, force: true);
    }

    private void OnDataContextChanged(object sender, DependencyPropertyChangedEventArgs e)
    {
        if (subscribedViewModel is not null)
        {
            subscribedViewModel.PropertyChanged -= OnViewModelPropertyChanged;
            subscribedViewModel = null;
        }

        hoveredRow = null;
        focusedRow = null;

        if (e.NewValue is LibraryViewModel vm)
        {
            subscribedViewModel = vm;
            subscribedViewModel.PropertyChanged += OnViewModelPropertyChanged;
            UpdateCollectionVisualStates(animate: false, force: true);
        }
    }

    private void OnIsVisibleChanged(object sender, DependencyPropertyChangedEventArgs e)
    {
        if (!IsVisible && hoveredRow is not null)
        {
            hoveredRow = null;
            UpdateCollectionVisualStates(animate: false, force: true);
        }
    }

    private void OnViewModelPropertyChanged(object? sender, PropertyChangedEventArgs e)
    {
        if (e.PropertyName == nameof(LibraryViewModel.ActiveFilter))
            UpdateCollectionVisualStates(animate: !UseReducedMotion);
    }

    private void OnCollectionRowLoaded(object sender, RoutedEventArgs e)
    {
        if (sender is not Button { DataContext: CollectionIndexRowViewModel row } button)
            return;

        var thumbWrap = FindNamedChild<Border>(button, "ThumbWrap");
        var labelText = FindNamedChild<TextBlock>(button, "LabelText");
        var countText = FindNamedChild<TextBlock>(button, "CountText");
        if (thumbWrap is null || labelText is null || countText is null)
            return;

        var initialLabelColor = ResolveColor("InkFadedBrush", Color.FromRgb(0xD0, 0xCD, 0xCB));
        var initialCountColor = ResolveColor("InkMetadataBrush", Color.FromRgb(0x5C, 0x58, 0x57));
        var labelBrush = new SolidColorBrush(initialLabelColor);
        var countBrush = new SolidColorBrush(initialCountColor);
        labelText.Foreground = labelBrush;
        countText.Foreground = countBrush;

        var visuals = new RowVisuals(thumbWrap, labelBrush, countBrush);
        rowVisuals[row] = visuals;
        ApplyRowState(row, visuals, ComputeRowVisualState(row), animate: false, force: true, useThemeDuration: false);
    }

    private void OnCollectionRowUnloaded(object sender, RoutedEventArgs e)
    {
        if (sender is not Button { DataContext: CollectionIndexRowViewModel row })
            return;

        if (hoveredRow == row) hoveredRow = null;
        if (focusedRow == row) focusedRow = null;
        rowVisuals.Remove(row);
    }

    private void OnCollectionRowMouseEnter(object sender, MouseEventArgs e)
    {
        if (sender is not Button { DataContext: CollectionIndexRowViewModel row })
            return;

        if (hoveredRow == row)
            return;

        hoveredRow = row;
        UpdateCollectionVisualStates(animate: !UseReducedMotion);
    }

    private void OnCollectionRowMouseLeave(object sender, MouseEventArgs e)
    {
        if (sender is not Button { DataContext: CollectionIndexRowViewModel row })
            return;

        if (hoveredRow != row)
            return;

        hoveredRow = null;
        UpdateCollectionVisualStates(animate: !UseReducedMotion);
    }

    private void OnCollectionIndexMouseLeave(object sender, MouseEventArgs e)
    {
        if (hoveredRow is null)
            return;

        hoveredRow = null;
        UpdateCollectionVisualStates(animate: !UseReducedMotion);
    }

    private void OnCollectionRowGotKeyboardFocus(object sender, KeyboardFocusChangedEventArgs e)
    {
        if (sender is not Button { DataContext: CollectionIndexRowViewModel row })
            return;

        if (focusedRow == row)
            return;

        focusedRow = row;
        UpdateCollectionVisualStates(animate: !UseReducedMotion);
    }

    private void OnCollectionRowLostKeyboardFocus(object sender, KeyboardFocusChangedEventArgs e)
    {
        if (sender is not Button { DataContext: CollectionIndexRowViewModel row })
            return;

        if (focusedRow != row)
            return;

        focusedRow = null;
        UpdateCollectionVisualStates(animate: !UseReducedMotion);
    }

    private void OnCollectionRowClick(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: LibraryCollectionFilter filter } && ViewModel is { } vm)
        {
            vm.SelectCollection(filter);
            UpdateCollectionVisualStates(animate: !UseReducedMotion);
        }
    }

    private CollectionRowVisualState ComputeRowVisualState(CollectionIndexRowViewModel row)
    {
        // Hover takes immediate visual precedence while pointing; otherwise keyboard focus;
        // otherwise the actual selected collection remains expanded. Hover/focus never mutate ActiveFilter.
        var previewed = hoveredRow ?? focusedRow;
        if (previewed is not null)
        {
            if (row == previewed)
                return CollectionRowVisualState.Expanded;
            return row.IsActive
                ? CollectionRowVisualState.SelectedDimmed
                : CollectionRowVisualState.Inactive;
        }

        return row.IsActive
            ? CollectionRowVisualState.Expanded
            : CollectionRowVisualState.Inactive;
    }

    private void UpdateCollectionVisualStates(bool animate, bool force = false, bool useThemeDuration = false)
    {
        foreach (var (row, visuals) in rowVisuals)
        {
            var nextState = ComputeRowVisualState(row);
            ApplyRowState(row, visuals, nextState, animate, force, useThemeDuration);
        }
    }

    private void ApplyRowState(
        CollectionIndexRowViewModel row,
        RowVisuals visuals,
        CollectionRowVisualState targetState,
        bool animate,
        bool force,
        bool useThemeDuration)
    {
        var inkColor = ResolveColor("InkBrush", Color.FromRgb(0x0D, 0x0D, 0x0D));
        var secondaryColor = ResolveColor("InkSecondaryBrush", Color.FromRgb(0x5C, 0x58, 0x57));
        var fadedColor = ResolveColor("InkFadedBrush", Color.FromRgb(0xD0, 0xCD, 0xCB));
        var metadataColor = ResolveColor("InkMetadataBrush", Color.FromRgb(0x5C, 0x58, 0x57));

        var (targetWidth, targetOpacity, targetMargin, targetLabelColor, targetCountColor) = targetState switch
        {
            CollectionRowVisualState.Expanded => (
                ExpandedThumbWidth,
                1.0,
                new Thickness(0, 0, ExpandedThumbGap, 0),
                inkColor,
                inkColor),
            CollectionRowVisualState.SelectedDimmed => (
                0.0,
                0.0,
                new Thickness(0),
                secondaryColor,
                metadataColor),
            _ => (
                0.0,
                0.0,
                new Thickness(0),
                fadedColor,
                metadataColor),
        };

        if (!force
            && visuals.LastState == targetState
            && visuals.LastLabelColor == targetLabelColor
            && visuals.LastCountColor == targetCountColor)
        {
            return;
        }

        visuals.LastState = targetState;
        visuals.LastLabelColor = targetLabelColor;
        visuals.LastCountColor = targetCountColor;

        if (!animate || UseReducedMotion)
        {
            visuals.ThumbWrap.BeginAnimation(FrameworkElement.WidthProperty, null);
            visuals.ThumbWrap.BeginAnimation(UIElement.OpacityProperty, null);
            visuals.ThumbWrap.BeginAnimation(FrameworkElement.MarginProperty, null);
            visuals.LabelBrush.BeginAnimation(SolidColorBrush.ColorProperty, null);
            visuals.CountBrush.BeginAnimation(SolidColorBrush.ColorProperty, null);

            visuals.ThumbWrap.Width = targetWidth;
            visuals.ThumbWrap.Opacity = targetOpacity;
            visuals.ThumbWrap.Margin = targetMargin;
            visuals.LabelBrush.Color = targetLabelColor;
            visuals.CountBrush.Color = targetCountColor;
            return;
        }

        var expandDuration = MotionTokens.Ms(MotionTokens.IndexThumbExpandMs);
        var opacityDuration = MotionTokens.Ms(MotionTokens.IndexThumbOpacityMs);
        var colorDuration = MotionTokens.Ms(useThemeDuration ? MotionTokens.ThemeSwitchMs : MotionTokens.IndexRowColorMs);

        // Omit From so mid-flight row switches smoothly retarget from the live animated value.
        visuals.ThumbWrap.BeginAnimation(
            FrameworkElement.WidthProperty,
            new DoubleAnimation(targetWidth, expandDuration) { EasingFunction = MotionTokens.Editorial });

        visuals.ThumbWrap.BeginAnimation(
            FrameworkElement.MarginProperty,
            new ThicknessAnimation(targetMargin, expandDuration) { EasingFunction = MotionTokens.Editorial });

        visuals.ThumbWrap.BeginAnimation(
            UIElement.OpacityProperty,
            new DoubleAnimation(targetOpacity, opacityDuration) { EasingFunction = MotionTokens.UiStandard });

        visuals.LabelBrush.BeginAnimation(
            SolidColorBrush.ColorProperty,
            new ColorAnimation(targetLabelColor, colorDuration) { EasingFunction = MotionTokens.UiStandard });

        visuals.CountBrush.BeginAnimation(
            SolidColorBrush.ColorProperty,
            new ColorAnimation(targetCountColor, colorDuration) { EasingFunction = MotionTokens.UiStandard });
    }

    private Color ResolveColor(string brushKey, Color fallback) =>
        TryFindResource(brushKey) is SolidColorBrush brush ? brush.Color : fallback;

    private static T? FindNamedChild<T>(DependencyObject root, string name) where T : FrameworkElement
    {
        int count = VisualTreeHelper.GetChildrenCount(root);
        for (int i = 0; i < count; i++)
        {
            var child = VisualTreeHelper.GetChild(root, i);
            if (child is T element && element.Name == name)
                return element;
            var nested = FindNamedChild<T>(child, name);
            if (nested is not null)
                return nested;
        }
        return null;
    }

    private enum CollectionRowVisualState
    {
        Inactive,
        SelectedDimmed,
        Expanded,
    }

    private sealed class RowVisuals(Border thumbWrap, SolidColorBrush labelBrush, SolidColorBrush countBrush)
    {
        public Border ThumbWrap { get; } = thumbWrap;
        public SolidColorBrush LabelBrush { get; } = labelBrush;
        public SolidColorBrush CountBrush { get; } = countBrush;
        public CollectionRowVisualState? LastState { get; set; }
        public Color? LastLabelColor { get; set; }
        public Color? LastCountColor { get; set; }
    }

    private void OnMediaCardClick(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: MediaItemViewModel item } && ViewModel is { } vm)
        {
            if (Keyboard.Modifiers.HasFlag(ModifierKeys.Shift))
                vm.ToggleSelectItem(item);
            else
                vm.OpenPreview(item);
        }
    }

    private void OnSwitchGrid(object sender, RoutedEventArgs e) => ViewModel?.ToggleGridView(true);
    private void OnSwitchList(object sender, RoutedEventArgs e) => ViewModel?.ToggleGridView(false);
    private void OnResetFilter(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not { } vm) return;
        vm.SearchQuery = "";
        vm.SelectCollection(LibraryCollectionFilter.All);
    }

    private void OnToggleBlurAll(object sender, RoutedEventArgs e)
    {
        if (ViewModel is { } vm)
            vm.IsPrivacyBlurAll = !vm.IsPrivacyBlurAll;
    }

    private void OnOpenReview(object sender, RoutedEventArgs e) => NavigateRequested?.Invoke(this, AppDestination.Review);
    private void OnGoToDevices(object sender, RoutedEventArgs e) => NavigateRequested?.Invoke(this, AppDestination.Devices);
}
