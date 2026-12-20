namespace Memento.Agent;

/// <summary>
/// Phase 1 entry point for the Windows background/tray agent.
/// Watcher, reconciliation, stability checking, local scheduling, notifications,
/// and device-command execution are implemented in Phases 5–6.
/// </summary>
internal static class Program
{
    [STAThread]
    private static void Main()
    {
        // Intentionally exits cleanly without registering startup tasks or watching folders in Phase 1.
    }
}
