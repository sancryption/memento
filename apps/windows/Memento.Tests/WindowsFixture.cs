namespace Memento.Tests;

internal static class WindowsFixture
{
    // Shell staging adds its own directory and filename. Keep test data independent
    // of the depth of bin/Release and parameterized test names.
    internal static string NewPath()
    {
        var directory = new DirectoryInfo(AppContext.BaseDirectory);
        while (directory != null && !File.Exists(Path.Combine(directory.FullName, "Memento.sln")))
            directory = directory.Parent;
        return Path.Combine(directory?.FullName ?? AppContext.BaseDirectory, $"fixture-{Guid.NewGuid():N}");
    }
}
