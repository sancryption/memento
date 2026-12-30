using System.Diagnostics;

namespace Memento.Agent;

// When the shell is closed, keep a single click target on the existing Windows tray icon.
internal sealed class TrayCaptures : IDisposable
{
    private readonly System.Windows.Forms.Timer timer = new() { Interval = 4000 };
    private readonly NotifyIcon tray;
    private readonly CancellationToken stop;
    private CaptureTarget? pending;

    internal TrayCaptures(NotifyIcon tray, CancellationToken stop)
    {
        this.tray = tray;
        this.stop = stop;
        tray.BalloonTipClicked += Open;
        tray.BalloonTipClosed += Dismiss;
        timer.Tick += Poll;
        timer.Start();
    }

    private async void Poll(object? sender, EventArgs args)
    {
        if (pending is not null || stop.IsCancellationRequested)
            return;
        using var app = AgentControl.AppInstance();
        if (!AgentControl.TryAcquire(app))
            return;
        app.ReleaseMutex();
        timer.Stop();
        try
        {
            pending = await Task.Run(async () =>
            {
                var scope = CaptureQueue.CurrentScope(null, null);
                if (scope is null)
                    return null;
                var queue = new CaptureQueue(AgentControl.OpenStore(), AgentControl.CreateObserver());
                return await queue.ClaimAsync(scope, null, stop);
            }, stop);
            if (pending is not null && !stop.IsCancellationRequested)
                tray.ShowBalloonTip(15000, "Memento", "New media detected. Click to choose its lifetime.", ToolTipIcon.Info);
        }
        catch (Exception)
        {
            pending = null;
            DetectionLog.Instance.Fault("CAPTURE_NOTICE_UNAVAILABLE");
        }
        finally { if (!stop.IsCancellationRequested) timer.Start(); }
    }

    private void Dismiss(object? sender, EventArgs args) => pending = null;

    private void Open(object? sender, EventArgs args)
    {
        if (pending is not { } target)
            return;
        pending = null;
        try
        {
            if (CaptureQueue.CurrentScope(null, null) != target.Scope)
                return;
            var start = new ProcessStartInfo(Path.Combine(AppContext.BaseDirectory, "Memento.App.exe"))
            {
                UseShellExecute = false,
                ArgumentList = { "--capture", $"{target.Id:N}.{target.Version}" }
            };
            Process.Start(start)?.Dispose();
        }
        catch (Exception) { DetectionLog.Instance.Fault("CAPTURE_OPEN_UNAVAILABLE"); }
    }

    public void Dispose()
    {
        timer.Dispose();
        tray.BalloonTipClicked -= Open;
        tray.BalloonTipClosed -= Dismiss;
    }
}
