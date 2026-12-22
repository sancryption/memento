using System.Threading;
using System.Windows;
using Memento.Agent;

namespace Memento.App;

public partial class App : Application
{
    private Mutex? instance;
    private bool ownsInstance;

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

        MainWindow = new MainWindow();
        MainWindow.Show();
    }

    protected override void OnExit(ExitEventArgs e)
    {
        if (ownsInstance)
            instance?.ReleaseMutex();
        instance?.Dispose();
        base.OnExit(e);
    }
}
