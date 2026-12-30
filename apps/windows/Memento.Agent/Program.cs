using Memento.Platform.Windows;

namespace Memento.Agent;

internal static class Program
{
    [STAThread]
    private static void Main()
    {
        using var instance = AgentControl.AgentInstance();
        if (!AgentControl.TryAcquire(instance))
            return;

        try
        {
            ApplicationConfiguration.Initialize();
            using var shutdown = new CancellationTokenSource();
            using var stop = AgentControl.StopEvent();
            using var tray = new NotifyIcon { Text = "Memento detection", Icon = SystemIcons.Application, Visible = true };
            using var menu = new ContextMenuStrip();
            menu.Items.Add("Exit detection", null, (_, _) => shutdown.Cancel());
            tray.ContextMenuStrip = menu;
            var worker = Task.Run(async () =>
            {
                try
                {
                    var store = AgentControl.OpenStore();
                    await store.InitializeAsync(shutdown.Token);
                    await store.ResetPendingSamplesAsync(shutdown.Token);
                    var windows = AgentControl.CreateObserver();
                    var scanner = new Reconciliation(store, windows, AgentControl.Extensions,
                        TimeProvider.System, TimeSpan.FromSeconds(2));
                    using var workers = CancellationTokenSource.CreateLinkedTokenSource(shutdown.Token);
                    var detection = Task.Run(() => new DetectionWorker(store, windows, scanner).RunAsync(workers.Token));
                    var synchronization = Task.Run(() => new ObservationSync(store).RunAsync(workers.Token));
                    await Task.WhenAny(detection, synchronization);
                    await workers.CancelAsync();
                    await Task.WhenAll(detection, synchronization);
                }
                catch (OperationCanceledException) when (shutdown.IsCancellationRequested) { }
                catch (Exception)
                {
                    DetectionLog.Instance.Fault("DETECTION_STOPPED");
                }
            });
            using var timer = new System.Windows.Forms.Timer { Interval = 200, Enabled = true };
            timer.Tick += (_, _) =>
            {
                if (stop.WaitOne(0))
                    shutdown.Cancel();
                if (worker.IsCompleted)
                {
                    timer.Stop();
                    Application.ExitThread();
                }
            };
            using var captures = new TrayCaptures(tray, shutdown.Token);
            Application.Run();
            shutdown.Cancel();
            worker.GetAwaiter().GetResult();
        }
        finally { instance.ReleaseMutex(); }
    }
}
