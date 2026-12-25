using System.Windows;
using System.Windows.Media.Animation;

namespace Memento.App.Services;

/// <summary>
/// Authoritative motion timings and cubic-bezier easing functions synchronized with
/// <c>docs/design/motion-tokens.json</c>.
/// </summary>
public static class MotionTokens
{
    public const int TotalOpeningChoreographyMs = 1920;
    public const int OpeningExitCurtainMs = 780;

    // Opening sequence exact timings (ms)
    public const int LogoPrimaryDelayMs = 0;
    public const int LogoPrimaryDurationMs = 1100;
    public const int LogoSecondaryDelayMs = 380;
    public const int LogoSecondaryDurationMs = 900;
    public const int EyebrowDelayMs = 520;
    public const int EyebrowDurationMs = 760;
    public const int WordmarkDelayMs = 680;
    public const int WordmarkDurationMs = 880;
    public const int HairlineRuleDelayMs = 980;
    public const int HairlineRuleDurationMs = 720;
    public const int SubtitleDelayMs = 1220;
    public const int SubtitleDurationMs = 500;
    public const int EnterButtonDelayMs = 1420;
    public const int EnterButtonDurationMs = 500;

    // Everyday interaction durations (ms)
    public const int SectionEnterMs = 480;
    public const int IndexThumbExpandMs = 280;
    public const int IndexThumbOpacityMs = 220;
    public const int IndexRowColorMs = 200;
    public const int GalleryImageHoverMs = 320;
    public const int NavUnderlineMs = 150;
    public const int HeaderScrollBorderMs = 200;
    public const int LightboxBackdropMs = 240;
    public const int LightboxFocusMs = 420;
    public const int SelectionBarMs = 240;
    public const int ThemeSwitchMs = 240;
    public const int CalendarHoverMs = 150;

    // Limits
    public const double MaxOpticalBlurPx = 12.0;
    public const double LightboxBlurPx = 10.0;
    public const int MaxSimultaneousBlurNodes = 4;

    /// <summary>cubic-bezier(0.22, 1, 0.36, 1) — Memento Synth editorial deceleration.</summary>
    public static IEasingFunction Editorial { get; } = CreateFrozen(new CubicBezierEase(0.22, 1.0, 0.36, 1.0));

    /// <summary>cubic-bezier(0.16, 1, 0.3, 1) — optical focus settle.</summary>
    public static IEasingFunction OpticalExpo { get; } = CreateFrozen(new CubicBezierEase(0.16, 1.0, 0.3, 1.0));

    /// <summary>cubic-bezier(0.4, 0, 0.2, 1) — crisp UI hover/underline transition.</summary>
    public static IEasingFunction UiStandard { get; } = CreateFrozen(new CubicBezierEase(0.4, 0.0, 0.2, 1.0));

    /// <summary>cubic-bezier(0.4, 0, 0, 1) — architectural deceleration.</summary>
    public static IEasingFunction Architectural { get; } = CreateFrozen(new CubicBezierEase(0.4, 0.0, 0.0, 1.0));

    /// <summary>cubic-bezier(0.4, 0, 1, 1) — fast departure.</summary>
    public static IEasingFunction Exit { get; } = CreateFrozen(new CubicBezierEase(0.4, 0.0, 1.0, 1.0));

    public static TimeSpan Ms(int ms) => TimeSpan.FromMilliseconds(ms);

    private static IEasingFunction CreateFrozen(EasingFunctionBase easing)
    {
        easing.Freeze();
        return easing;
    }
}

/// <summary>
/// Exact CSS-equivalent cubic-bezier(x1, y1, x2, y2) easing function for WPF animations.
/// </summary>
public sealed class CubicBezierEase : EasingFunctionBase
{
    private readonly double x1;
    private readonly double y1;
    private readonly double x2;
    private readonly double y2;

    public CubicBezierEase() : this(0.22, 1.0, 0.36, 1.0) { }

    public CubicBezierEase(double x1, double y1, double x2, double y2)
    {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        EasingMode = EasingMode.EaseIn;
    }

    protected override double EaseInCore(double normalizedTime)
    {
        if (normalizedTime <= 0.0) return 0.0;
        if (normalizedTime >= 1.0) return 1.0;

        // Solve Bx(t) = normalizedTime with Newton-Raphson (clamped fallback).
        double t = normalizedTime;
        for (int i = 0; i < 8; i++)
        {
            double x = Sample(t, x1, x2) - normalizedTime;
            if (Math.Abs(x) < 1e-6) break;
            double dx = SampleDerivative(t, x1, x2);
            if (Math.Abs(dx) < 1e-6) break;
            t = Math.Clamp(t - x / dx, 0.0, 1.0);
        }

        return Sample(t, y1, y2);
    }

    protected override Freezable CreateInstanceCore() => new CubicBezierEase(x1, y1, x2, y2);

    private static double Sample(double t, double p1, double p2)
    {
        double mt = 1.0 - t;
        return 3.0 * mt * mt * t * p1 + 3.0 * mt * t * t * p2 + t * t * t;
    }

    private static double SampleDerivative(double t, double p1, double p2)
    {
        double mt = 1.0 - t;
        return 3.0 * mt * mt * p1 + 6.0 * mt * t * (p2 - p1) + 3.0 * t * t * (1.0 - p2);
    }
}
