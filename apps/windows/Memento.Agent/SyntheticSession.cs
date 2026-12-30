using Memento.Data;
using Memento.Platform.Windows;

namespace Memento.Agent;

public static class SyntheticSession
{
    internal const string DirectoryPath = @"C:\MEMENTO\.local-data\phase16-synthetic";
    internal const string Database = DirectoryPath + @"\memento-test.sqlite";
    public const string Preferences = DirectoryPath + @"\ui-preferences.json";
    private static readonly string[] Roots = ["Screenshots", "Camera", "Recordings"];
    public static bool Active { get; private set; }

    internal static bool Requested(string[] args)
    {
        if (!args.Any(a => a.StartsWith("--data-directory", StringComparison.OrdinalIgnoreCase)))
            return false;
#if DEBUG
        if (args is ["--data-directory", DirectoryPath])
            return true;
#endif
        throw new InvalidDataException("Invalid test directory or build.");
    }

    public static void Configure(string[] args)
    {
        if (!Requested(args)) return;
        ValidateStorage();
        Active = true;
    }

    internal static void ValidateStorage()
    {
        foreach (var path in new[] { @"C:\MEMENTO", @"C:\MEMENTO\.local-data", DirectoryPath, Database })
            RejectLink(path);
        foreach (var path in new[] { Preferences, Database + "-wal", Database + "-shm", Database + "-journal" })
            if (File.Exists(path) || new FileInfo(path).LinkTarget != null) RejectLink(path);

        var store = new DetectionStore(Database, new WindowsLocalProtection());
        using var db = store.Open();
        var roots = db.WatchRoots.ToArray();
        ValidateRoots(store, roots);
        if (db.SyncBindings.Any() || db.CleanupOperations.Any())
            throw new InvalidDataException();
        var observer = new WindowsObservation(AppContext.BaseDirectory);
        foreach (var root in roots)
            observer.ValidateRoot(store.RevealPath(root.Path), store.RevealIdentity(root));
        foreach (var scan in db.ScanDirectories)
            if (store.RevealPath(scan.Path) != store.RevealPath(roots.Single(r => r.Id == scan.RootId).Path))
                throw new InvalidDataException();
        foreach (var media in db.Media)
        {
            var path = store.RevealPath(media.Path);
            if (Path.GetFullPath(path) != path ||
                Path.GetDirectoryName(path) != store.RevealPath(roots.Single(r => r.Id == media.RootId).Path))
                throw new InvalidDataException();
        }
    }

    internal static void ValidateRoots(DetectionStore store, LocalWatchRoot[] roots)
    {
        if (roots.Length != Roots.Length || roots.Any(r => !r.Enabled || r.Removed || r.Recursive) ||
            !roots.Select(r => store.RevealPath(r.Path)).ToHashSet()
                .SetEquals(Roots.Select(name => Path.Combine(DirectoryPath, name))))
            throw new InvalidDataException();
    }

    private static void RejectLink(string path)
    {
        if ((File.GetAttributes(path) & FileAttributes.ReparsePoint) != 0)
            throw new InvalidDataException();
    }

    public static Task DetectAsync(DetectionStore store, WindowsObservation observer, CancellationToken token)
    {
        if (!Active) throw new InvalidOperationException();
        return Task.Run(async () =>
        {
            await store.ResetPendingSamplesAsync(token);
            var scanner = new Reconciliation(store, observer, AgentControl.Extensions, TimeProvider.System, TimeSpan.FromSeconds(2));
            await new DetectionWorker(store, observer, scanner).RunAsync(token);
        }, token);
    }
}
