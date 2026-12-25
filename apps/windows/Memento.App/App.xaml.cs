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
        instance = AgentControl.AppInstance();
        ownsInstance = AgentControl.TryAcquire(instance);
        if (!ownsInstance)
        {
            Shutdown();
            return;
        }

        ThemeService = new ThemeService();
        ThemeService.ApplyTheme(ThemeService.Preferences.Theme, persist: false);

        var startWindow = new MainWindow(ThemeService, e.Args);
        MainWindow = startWindow;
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
