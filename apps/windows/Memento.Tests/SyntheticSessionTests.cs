using Memento.Agent;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace Memento.Tests;

public sealed class SyntheticSessionTests
{
    [Fact]
    public void NormalStartupKeepsProductionDefault()
    {
        Assert.False(SyntheticSession.Requested([]));
        Assert.False(SyntheticSession.Active);
        Assert.Equal(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Memento"), AgentControl.DataDirectory);
    }

    [Fact]
    public void OnlyExactDebugDirectoryCanSelectSyntheticStorage()
    {
        const string root = @"C:\MEMENTO\.local-data\phase16-synthetic";
        Assert.Equal(Path.Combine(root, "memento-test.sqlite"), SyntheticSession.Database);
        Assert.Equal(Path.Combine(root, "ui-preferences.json"), SyntheticSession.Preferences);
#if DEBUG
        Assert.True(SyntheticSession.Requested(["--data-directory", root]));
#else
        Assert.Throws<InvalidDataException>(() => SyntheticSession.Requested(["--data-directory", root]));
#endif
        foreach (var other in new[] { "", root + "-other", root + @"\..", @"C:\other" })
            Assert.Throws<InvalidDataException>(() => SyntheticSession.Requested(["--data-directory", other]));
        Assert.Throws<InvalidDataException>(() => SyntheticSession.Requested(["--data-directory"]));
    }
}
