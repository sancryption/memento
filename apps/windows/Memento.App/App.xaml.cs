using System.Threading;
using System.Windows;
using Memento.Agent;
using Memento.App.Services;

namespace Memento.App;

public partial class App : Application
{
    private Mutex? instance;
    private bool ownsInstance;

    public ThemeService ThemeService { get; private set; } = null!;

    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);
        try { SyntheticSession.Configure(e.Args); }
        catch (Exception)
        {
            Shutdown(2);
            return;
        }
        instance = SyntheticSession.Active ? new Mutex(false, @"Local\Memento.Phase16.Wpf") : AgentControl.AppInstance();
        ownsInstance = AgentControl.TryAcquire(instance);
        if (!ownsInstance)
        {
            Shutdown();
            return;
        }

        ThemeService = SyntheticSession.Active ? new ThemeService(SyntheticSession.Preferences) : new ThemeService();
        ThemeService.ApplyTheme(ThemeService.Preferences.Theme, persist: false);

        var startWindow = new MainWindow(ThemeService, e.Args);
        MainWindow = startWindow;
        if (SyntheticSession.Active) startWindow.Title = "Memento · Phase 16 synthetic";
        startWindow.Show();
    }

    protected override void OnExit(ExitEventArgs e)
    {
        if (ownsInstance)
            instance?.ReleaseMutex();
        instance?.Dispose();
        base.OnExit(e);
    }
}
