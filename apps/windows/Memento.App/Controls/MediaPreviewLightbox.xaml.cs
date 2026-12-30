using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using Memento.App.Services;
using Memento.App.ViewModels;

namespace Memento.App.Controls;

public partial class MediaPreviewLightbox : UserControl
{
    public static readonly DependencyProperty CanNavigateProperty =
        DependencyProperty.Register(
            nameof(CanNavigate),
            typeof(bool),
            typeof(MediaPreviewLightbox),
            new PropertyMetadata(false));

    public static readonly DependencyProperty ReducedMotionProperty =
        DependencyProperty.Register(
            nameof(ReducedMotion),
            typeof(bool),
            typeof(MediaPreviewLightbox),
            new PropertyMetadata(false));

    public bool CanNavigate
    {
        get => (bool)GetValue(CanNavigateProperty);
        set => SetValue(CanNavigateProperty, value);
    }

    public bool ReducedMotion
    {
        get => (bool)GetValue(ReducedMotionProperty);
        set => SetValue(ReducedMotionProperty, value);
    }

    public event EventHandler? CloseRequested;
    public event EventHandler<int>? NavigateRequested;

    public MediaPreviewLightbox()
    {
        InitializeComponent();
        IsVisibleChanged += OnVisibleChanged;
    }

    private void OnVisibleChanged(object sender, DependencyPropertyChangedEventArgs e)
    {
        if (IsVisible)
        {
            CloseButton.Focus();
            if (!ReducedMotion && SystemParameters.ClientAreaAnimation)
            {
                SheetScale.BeginAnimation(ScaleTransform.ScaleXProperty,
                    new DoubleAnimation(0.96, 1.0, MotionTokens.Ms(MotionTokens.LightboxFocusMs)) { EasingFunction = MotionTokens.OpticalExpo });
                SheetScale.BeginAnimation(ScaleTransform.ScaleYProperty,
                    new DoubleAnimation(0.96, 1.0, MotionTokens.Ms(MotionTokens.LightboxFocusMs)) { EasingFunction = MotionTokens.OpticalExpo });
                BeginAnimation(OpacityProperty,
                    new DoubleAnimation(0.0, 1.0, MotionTokens.Ms(MotionTokens.LightboxBackdropMs)) { EasingFunction = MotionTokens.UiStandard });
            }
            else
            {
                SheetScale.BeginAnimation(ScaleTransform.ScaleXProperty, null);
                SheetScale.BeginAnimation(ScaleTransform.ScaleYProperty, null);
                BeginAnimation(OpacityProperty, null);
                SheetScale.ScaleX = 1.0;
                SheetScale.ScaleY = 1.0;
                Opacity = 1.0;
            }
        }
    }

    private void OnBackdropClick(object sender, MouseButtonEventArgs e) => CloseRequested?.Invoke(this, EventArgs.Empty);
    private void OnSheetClick(object sender, MouseButtonEventArgs e) => e.Handled = true;
    private void OnClose(object sender, RoutedEventArgs e) => CloseRequested?.Invoke(this, EventArgs.Empty);
    private void OnPrev(object sender, RoutedEventArgs e)
    {
        if (CanNavigate) NavigateRequested?.Invoke(this, -1);
    }

    private void OnNext(object sender, RoutedEventArgs e)
    {
        if (CanNavigate) NavigateRequested?.Invoke(this, 1);
    }

    private async void OnChooseLifetime(object sender, RoutedEventArgs e)
    {
        if (DataContext is MediaItemViewModel item && Window.GetWindow(this) is MainWindow window)
            await window.PresentCaptureAsync(item.Id);
    }

    private void OnToggleBlur(object sender, RoutedEventArgs e)
    {
        if (DataContext is MediaItemViewModel vm)
            vm.IsPrivacyBlurred = !vm.IsPrivacyBlurred;
    }

    private void OnPreviewKeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape)
        {
            e.Handled = true;
            CloseRequested?.Invoke(this, EventArgs.Empty);
        }
        else if (e.Key == Key.Left && CanNavigate)
        {
            e.Handled = true;
            NavigateRequested?.Invoke(this, -1);
        }
        else if (e.Key == Key.Right && CanNavigate)
        {
            e.Handled = true;
            NavigateRequested?.Invoke(this, 1);
        }
    }
}
