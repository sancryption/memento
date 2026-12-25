using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Shapes;
using Memento.App.Services;

namespace Memento.App.Controls.Brand;

/// <summary>
/// Implements the exact 8-step approved Memento opening choreography (DESIGN.md §G.1 &amp; motion-tokens.json):
/// 1) Primary stroke (0ms / 1100ms), 2) Secondary stroke (380ms / 900ms), 3) Eyebrow mask rise (520ms / 760ms),
/// 4) Wordmark mask rise (680ms / 880ms), 5) Hairline rule expand (980ms / 720ms), 6) Mono subtitle fade (1220ms / 500ms),
/// 7) Enter button reveal (1420ms / 500ms), 8) Vertical curtain lift exit (780ms editorial).
/// Uses DoubleAnimationUsingKeyFrames targeting FrameworkElements directly so every Freezable transform and stroke
/// animates deterministically without stale pre-delay flashes or dropped Storyboard targets.
/// </summary>
public partial class OpeningSequenceOverlay : UserControl
{
    public static readonly DependencyProperty ReducedMotionProperty =
        DependencyProperty.Register(
            nameof(ReducedMotion),
            typeof(bool),
            typeof(OpeningSequenceOverlay),
            new PropertyMetadata(false));

    public bool ReducedMotion
    {
        get => (bool)GetValue(ReducedMotionProperty);
        set => SetValue(ReducedMotionProperty, value);
    }

    private Storyboard? activeEntrance;
    private bool isExiting;

    public event EventHandler? Completed;

    public OpeningSequenceOverlay()
    {
        InitializeComponent();
        SizeChanged += (_, _) => UpdateResponsiveGeometry();
    }

    public void Play(bool reducedMotion)
    {
        ReducedMotion = reducedMotion;
        isExiting = false;
        ClearActiveAnimations();
        Visibility = Visibility.Visible;
        Opacity = 1.0;
        UpdateResponsiveGeometry();
        Focus();

        if (reducedMotion)
        {
            ShowStaticFinalFrame();
            return;
        }

        // Prepare deterministic initial frame before attaching keyframe timelines.
        LogoMark.PrepareForStrokeAnimation();
        EyebrowShift.Y = 52.0;
        WordmarkShift.Y = 128.0;
        RuleScale.ScaleX = 0.0;
        SubtitleText.Opacity = 0.0;
        EnterButton.Opacity = 0.0;
        EnterShift.Y = 10.0;

        var sb = new Storyboard { FillBehavior = FillBehavior.HoldEnd };
        var editorial = MotionTokens.Editorial;

        // Steps 1 & 2: Replaceable logo stroke drawing (0ms/1100ms, 380ms/900ms) + center fill (820ms/500ms)
        foreach (var stroke in LogoMark.PrimaryStrokes)
        {
            double startOffset = stroke.StrokeDashOffset;
            AddKeyFrameAnimation(sb, stroke, new PropertyPath(Shape.StrokeDashOffsetProperty),
                startOffset, 0.0, MotionTokens.LogoPrimaryDelayMs, MotionTokens.LogoPrimaryDurationMs, editorial);
        }

        foreach (var stroke in LogoMark.SecondaryStrokes)
        {
            double startOffset = stroke.StrokeDashOffset;
            AddKeyFrameAnimation(sb, stroke, new PropertyPath(Shape.StrokeDashOffsetProperty),
                startOffset, 0.0, MotionTokens.LogoSecondaryDelayMs, MotionTokens.LogoSecondaryDurationMs, editorial);
        }

        foreach (var dot in LogoMark.FilledShapes)
        {
            AddKeyFrameAnimation(sb, dot, new PropertyPath(OpacityProperty),
                0.0, 1.0, 820, 500, editorial);
        }

        // Step 3: Masked DM Serif Display eyebrow rise (520ms / 760ms)
        AddKeyFrameAnimation(sb, EyebrowText,
            new PropertyPath("(UIElement.RenderTransform).(TranslateTransform.Y)"),
            52.0, 0.0, MotionTokens.EyebrowDelayMs, MotionTokens.EyebrowDurationMs, editorial);

        // Step 4: Masked Instrument Sans wordmark rise (680ms / 880ms)
        AddKeyFrameAnimation(sb, WordmarkText,
            new PropertyPath("(UIElement.RenderTransform).(TranslateTransform.Y)"),
            128.0, 0.0, MotionTokens.WordmarkDelayMs, MotionTokens.WordmarkDurationMs, editorial);

        // Step 5: Hairline rule expand from center (980ms / 720ms)
        AddKeyFrameAnimation(sb, DividerRule,
            new PropertyPath("(UIElement.RenderTransform).(ScaleTransform.ScaleX)"),
            0.0, 1.0, MotionTokens.HairlineRuleDelayMs, MotionTokens.HairlineRuleDurationMs, editorial);

        // Step 6: Mono subtitle fade (1220ms / 500ms)
        AddKeyFrameAnimation(sb, SubtitleText,
            new PropertyPath(OpacityProperty),
            0.0, 1.0, MotionTokens.SubtitleDelayMs, MotionTokens.SubtitleDurationMs, editorial);

        // Step 7: Enter capsule button reveal (1420ms / 500ms)
        AddKeyFrameAnimation(sb, EnterButton,
            new PropertyPath(OpacityProperty),
            0.0, 1.0, MotionTokens.EnterButtonDelayMs, MotionTokens.EnterButtonDurationMs, editorial);
        AddKeyFrameAnimation(sb, EnterButton,
            new PropertyPath("(UIElement.RenderTransform).(TranslateTransform.Y)"),
            10.0, 0.0, MotionTokens.EnterButtonDelayMs, MotionTokens.EnterButtonDurationMs, editorial);

        activeEntrance = sb;
        sb.Begin(this, isControllable: true);
    }

    public void Dismiss(bool reducedMotion)
    {
        if (isExiting || Visibility != Visibility.Visible)
            return;

        isExiting = true;
        activeEntrance?.Stop(this);
        activeEntrance = null;

        if (reducedMotion || ActualHeight <= 0)
        {
            ClearActiveAnimations();
            ShowStaticFinalFrame();
            Visibility = Visibility.Collapsed;
            isExiting = false;
            Completed?.Invoke(this, EventArgs.Empty);
            return;
        }

        // Step 8: Vertical clip-path curtain lift (780ms editorial)
        var width = Math.Max(ActualWidth, 1);
        var height = Math.Max(ActualHeight, 1);
        var exitAnim = new RectAnimation(
            new Rect(0, 0, width, height),
            new Rect(0, 0, width, 0),
            MotionTokens.Ms(MotionTokens.OpeningExitCurtainMs))
        {
            EasingFunction = MotionTokens.Editorial,
        };
        exitAnim.Completed += (_, _) =>
        {
            Visibility = Visibility.Collapsed;
            isExiting = false;
            CurtainClip.BeginAnimation(RectangleGeometry.RectProperty, null);
            CurtainClip.Rect = new Rect(0, 0, Math.Max(ActualWidth, 1), Math.Max(ActualHeight, 1));
            Completed?.Invoke(this, EventArgs.Empty);
        };
        CurtainClip.BeginAnimation(RectangleGeometry.RectProperty, exitAnim);
    }

    private void ClearActiveAnimations()
    {
        if (activeEntrance is not null)
        {
            activeEntrance.Remove(this);
            activeEntrance = null;
        }

        CurtainClip.BeginAnimation(RectangleGeometry.RectProperty, null);
        EyebrowShift.BeginAnimation(TranslateTransform.YProperty, null);
        WordmarkShift.BeginAnimation(TranslateTransform.YProperty, null);
        RuleScale.BeginAnimation(ScaleTransform.ScaleXProperty, null);
        SubtitleText.BeginAnimation(OpacityProperty, null);
        EnterButton.BeginAnimation(OpacityProperty, null);
        EnterShift.BeginAnimation(TranslateTransform.YProperty, null);
    }

    private void ShowStaticFinalFrame()
    {
        LogoMark.ResetToFinalFrame();
        EyebrowShift.Y = 0;
        WordmarkShift.Y = 0;
        RuleScale.ScaleX = 1;
        SubtitleText.Opacity = 1;
        EnterButton.Opacity = 1;
        EnterShift.Y = 0;
    }

    private void UpdateResponsiveGeometry()
    {
        double w = Math.Max(ActualWidth, 1);
        double h = Math.Max(ActualHeight, 1);

        // Responsive type scale matching CSS clamp() tokens in docs/design/design-tokens.json
        EyebrowText.FontSize = Math.Clamp(w * 0.03, 22, 32);
        EyebrowText.LineHeight = EyebrowText.FontSize * 1.12;
        WordmarkText.FontSize = Math.Clamp(w * 0.10, 54, 118);
        WordmarkText.LineHeight = WordmarkText.FontSize * 0.98;
        DividerRule.Width = Math.Min(340, w * 0.72);

        if (!isExiting)
        {
            CurtainClip.BeginAnimation(RectangleGeometry.RectProperty, null);
            CurtainClip.Rect = new Rect(0, 0, w, h);
        }
    }

    private static void AddKeyFrameAnimation(
        Storyboard sb,
        DependencyObject target,
        PropertyPath propertyPath,
        double from,
        double to,
        int delayMs,
        int durationMs,
        IEasingFunction easing)
    {
        var anim = new DoubleAnimationUsingKeyFrames { FillBehavior = FillBehavior.HoldEnd };
        anim.KeyFrames.Add(new DiscreteDoubleKeyFrame(from, KeyTime.FromTimeSpan(TimeSpan.Zero)));
        if (delayMs > 0)
            anim.KeyFrames.Add(new DiscreteDoubleKeyFrame(from, KeyTime.FromTimeSpan(MotionTokens.Ms(delayMs))));
        anim.KeyFrames.Add(new EasingDoubleKeyFrame(to, KeyTime.FromTimeSpan(MotionTokens.Ms(delayMs + durationMs)), easing));

        Storyboard.SetTarget(anim, target);
        Storyboard.SetTargetProperty(anim, propertyPath);
        sb.Children.Add(anim);
    }

    private void OnSkipClick(object sender, RoutedEventArgs e) =>
        Dismiss(reducedMotion: ReducedMotion || !SystemParameters.ClientAreaAnimation);

    private void OnEnterClick(object sender, RoutedEventArgs e) =>
        Dismiss(reducedMotion: ReducedMotion || !SystemParameters.ClientAreaAnimation);

    private void OnOverlayPreviewKeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape)
        {
            e.Handled = true;
            Dismiss(reducedMotion: ReducedMotion || !SystemParameters.ClientAreaAnimation);
        }
    }
}
