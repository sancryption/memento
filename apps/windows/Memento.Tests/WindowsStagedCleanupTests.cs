using System.Security.AccessControl;
using System.Security.Principal;
using Memento.Core.Abstractions;
using Memento.Platform.Windows;
using Memento.Platform.Windows.Adapters;
using Xunit;

namespace Memento.Tests;

public sealed class WindowsStagedCleanupTests
{
    [Fact]
    public async Task StagedLinkReallyRecyclesAndRestoresTheSelectedIdentity()
    {
        var root = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"staged-cleanup-{Guid.NewGuid():N}")).FullName;
        var original = Path.Combine(root, "selected.jpg");
        var windows = new WindowsObservation();
        var id = Guid.NewGuid();
        string? recycled = null;
        File.WriteAllText(original, "synthetic staged media");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        try
        {
            using (var session = windows.StageCleanupLink(target, id, default))
            {
                var stage = WindowsObservation.CleanupStagePath(root, id);
                Assert.Equal(stage, session.StagePath);
                Assert.True(File.Exists(original));
                Assert.True(File.Exists(stage));

                // While staged, the frozen DACL blocks adding/replacing entries inside staging,
                // the directory handle blocks renaming staging, and the pinned staged file handle
                // blocks modifying bytes via either hard-link name.
                var rogue = Path.Combine(session.DirectoryPath, "rogue.jpg");
                Assert.ThrowsAny<UnauthorizedAccessException>(() => File.WriteAllText(rogue, "attacker"));
                Assert.ThrowsAny<IOException>(() => Directory.Move(session.DirectoryPath, Path.Combine(root, "moved-stage")));
                Assert.ThrowsAny<IOException>(() => File.WriteAllText(original, "concurrent write"));

                try
                {
                    recycled = await WindowsShellRecycle.RecycleAsync(
                        stage,
                        () => windows.CheckStagedLink(target, id),
                        raw => recycled = raw,
                        path => WindowsObservation.CheckRecycleEvidence(target, path, 2),
                        default);
                }
                catch (ShellRecycleException exception)
                {
                    recycled ??= exception.RawReceiptPath;
                    throw;
                }

                Assert.False(File.Exists(stage));
                Assert.True(File.Exists(original));
                session.ReleaseStagedFileHandle();
                windows.UnlinkOriginalWithRecycleEvidence(target, recycled);
                Assert.True(session.TryDeleteEmptyDirectory());
                Assert.False(Directory.Exists(session.DirectoryPath));
            }

            Assert.False(File.Exists(original));
            WindowsObservation.CheckRecycleEvidence(target, recycled, 1);

            File.WriteAllText(original, "new unrelated file");
            var occupied = Assert.Throws<ObservationException>(() => windows.RestoreRecycleEvidence(target, recycled));
            Assert.Equal(ObservationFailure.DestinationOccupied, occupied.Failure);
            Assert.Equal("new unrelated file", File.ReadAllText(original));

            File.Delete(original);
            windows.RestoreRecycleEvidence(target, recycled);
            recycled = null;
            Assert.Equal(expected, windows.Probe(root, selected.Identity, original));
            Assert.Equal("synthetic staged media", File.ReadAllText(original));
        }
        finally
        {
            CleanupSyntheticFixture(windows, target, root, original, recycled);
        }
    }

    [Fact]
    public async Task ReplacedOriginalIsNeverUnlinkedWhenRecycleEvidenceMatchesSelectedIdentity()
    {
        var root = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"staged-replace-{Guid.NewGuid():N}")).FullName;
        var original = Path.Combine(root, "selected.jpg");
        var movedAside = Path.Combine(root, "moved-aside.jpg");
        var windows = new WindowsObservation();
        var id = Guid.NewGuid();
        string? recycled = null;
        File.WriteAllText(original, "original bytes");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        try
        {
            using var session = windows.StageCleanupLink(target, id, default);
            try
            {
                recycled = await WindowsShellRecycle.RecycleAsync(
                    session.StagePath,
                    () => windows.CheckStagedLink(target, id),
                    raw => recycled = raw,
                    path => WindowsObservation.CheckRecycleEvidence(target, path, 2),
                    default);
            }
            catch (ShellRecycleException exception)
            {
                recycled ??= exception.RawReceiptPath;
                throw;
            }
            session.ReleaseStagedFileHandle();

            File.Move(original, movedAside);
            File.WriteAllText(original, "unrelated replacement");
            var failure = Assert.Throws<ObservationException>(() => windows.UnlinkOriginalWithRecycleEvidence(target, recycled));
            Assert.Equal(ObservationFailure.IdentityChanged, failure.Failure);
            Assert.Equal("unrelated replacement", File.ReadAllText(original));
            Assert.True(File.Exists(movedAside));
            Assert.True(session.TryDeleteEmptyDirectory());
        }
        finally
        {
            if (File.Exists(original) && File.ReadAllText(original) == "unrelated replacement")
                File.Delete(original);
            if (File.Exists(movedAside))
                File.Move(movedAside, original);
            if (recycled is not null && File.Exists(recycled) && File.Exists(original))
            {
                // Still linked at original; unlink our test link at original so finally can restore $R cleanly.
                windows.UnlinkOriginalWithRecycleEvidence(target, recycled);
            }
            CleanupSyntheticFixture(windows, target, root, original, recycled);
        }
    }

    [Fact]
    public async Task ShellCancellationAndValidationAbortLeaveOriginalAndStagedLinkIntact()
    {
        var root = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"staged-abort-{Guid.NewGuid():N}")).FullName;
        var original = Path.Combine(root, "selected.jpg");
        var windows = new WindowsObservation();
        var id = Guid.NewGuid();
        File.WriteAllText(original, "keep me");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        try
        {
            using var session = windows.StageCleanupLink(target, id, default);
            using var cancelled = new CancellationTokenSource();
            await cancelled.CancelAsync();
            await Assert.ThrowsAsync<OperationCanceledException>(() =>
                WindowsShellRecycle.RecycleAsync(session.StagePath, () => { }, _ => { }, _ => { }, cancelled.Token));
            Assert.True(File.Exists(original));
            Assert.True(File.Exists(session.StagePath));

            var abort = await Assert.ThrowsAsync<ShellRecycleException>(() =>
                WindowsShellRecycle.RecycleAsync(
                    session.StagePath,
                    () => throw new ObservationException(ObservationFailure.Unstable),
                    _ => { },
                    _ => { },
                    default));
            Assert.Equal(unchecked((int)0x80004004), abort.DeleteHResult);
            Assert.Null(abort.RawReceiptPath);
            Assert.IsType<ObservationException>(abort.InnerException);
            Assert.True(File.Exists(original));
            Assert.Equal("keep me", File.ReadAllText(original));
            Assert.True(session.Cleanup(target));
            Assert.False(Directory.Exists(session.DirectoryPath));
        }
        finally
        {
            Directory.Delete(root, recursive: true);
        }
    }

    [Fact]
    public async Task PostDeleteValidationFailureStillPreservesRawReceiptPath()
    {
        var root = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"staged-receipt-{Guid.NewGuid():N}")).FullName;
        var original = Path.Combine(root, "selected.jpg");
        var windows = new WindowsObservation();
        var id = Guid.NewGuid();
        string? rawCaptured = null;
        File.WriteAllText(original, "receipt capture fixture");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
        try
        {
            using var session = windows.StageCleanupLink(target, id, default);
            var exception = await Assert.ThrowsAsync<ShellRecycleException>(() =>
                WindowsShellRecycle.RecycleAsync(
                    session.StagePath,
                    () => windows.CheckStagedLink(target, id),
                    raw => rawCaptured = raw,
                    _ => throw new ObservationException(ObservationFailure.IdentityChanged),
                    default));
            Assert.True(exception.PostDeleteInvoked);
            Assert.NotNull(rawCaptured);
            Assert.Equal(rawCaptured, exception.RawReceiptPath);
            Assert.IsType<ObservationException>(exception.InnerException);
            Assert.True(File.Exists(original));
            session.ReleaseStagedFileHandle();
            Assert.True(session.TryDeleteEmptyDirectory());
        }
        finally
        {
            if (rawCaptured is not null && File.Exists(rawCaptured) && File.Exists(original))
                windows.UnlinkOriginalWithRecycleEvidence(target, rawCaptured);
            CleanupSyntheticFixture(windows, target, root, original, rawCaptured);
        }
    }

    [Fact]
    public void RejectsSnapshotMismatchesLocksDeniedAccessUnsupportedVolumesAndInvalidReceipts()
    {
        var root = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"staged-checks-{Guid.NewGuid():N}")).FullName;
        var original = Path.Combine(root, "selected.jpg");
        var windows = new WindowsObservation();
        File.WriteAllText(original, "snapshot fixture");
        var selected = windows.ValidateRoot(root);
        var expected = windows.Probe(root, selected.Identity, original);
        try
        {
            var wrongId = new WindowsCleanupTarget(root, selected.Identity, true, original,
                expected with { Identity = "0000000000000000:00000000000000000000000000000001:0000000000000001" });
            Assert.Equal(ObservationFailure.IdentityChanged,
                Assert.Throws<ObservationException>(() => windows.StageCleanupLink(wrongId, Guid.NewGuid(), default)).Failure);

            var wrongSize = new WindowsCleanupTarget(root, selected.Identity, true, original,
                expected with { Size = expected.Size + 1 });
            Assert.Equal(ObservationFailure.Unstable,
                Assert.Throws<ObservationException>(() => windows.StageCleanupLink(wrongSize, Guid.NewGuid(), default)).Failure);

            var wrongModified = new WindowsCleanupTarget(root, selected.Identity, true, original,
                expected with { ModifiedAt = expected.ModifiedAt.AddSeconds(-5) });
            Assert.Equal(ObservationFailure.Unstable,
                Assert.Throws<ObservationException>(() => windows.StageCleanupLink(wrongModified, Guid.NewGuid(), default)).Failure);

            var wrongCreated = new WindowsCleanupTarget(root, selected.Identity, true, original,
                expected with { CreatedAt = expected.CreatedAt.AddSeconds(-5) });
            Assert.Equal(ObservationFailure.Unstable,
                Assert.Throws<ObservationException>(() => windows.StageCleanupLink(wrongCreated, Guid.NewGuid(), default)).Failure);

            var validTarget = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
            using (var locked = new FileStream(original, FileMode.Open, FileAccess.ReadWrite, FileShare.None))
            {
                Assert.Equal(ObservationFailure.Locked,
                    Assert.Throws<ObservationException>(() => windows.StageCleanupLink(validTarget, Guid.NewGuid(), default)).Failure);
            }

            var info = new FileInfo(original);
            var originalAcl = info.GetAccessControl().GetSecurityDescriptorBinaryForm();
            var denied = info.GetAccessControl();
            using var identity = WindowsIdentity.GetCurrent();
            denied.AddAccessRule(new FileSystemAccessRule(identity.User!, FileSystemRights.WriteAttributes, AccessControlType.Deny));
            info.SetAccessControl(denied);
            try
            {
                Assert.Equal(ObservationFailure.PermissionDenied,
                    Assert.Throws<ObservationException>(() => windows.StageCleanupLink(validTarget, Guid.NewGuid(), default)).Failure);
            }
            finally
            {
                var restored = new FileSecurity();
                restored.SetSecurityDescriptorBinaryForm(originalAcl, AccessControlSections.Access);
                info.SetAccessControl(restored);
            }

            // Unsupported volume / filesystem checks.
            Assert.True(WindowsObservation.IsSupportedCleanupVolumeInfo(3, "NTFS", 0x00400008));
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(4, "NTFS", 0x00400008)); // network
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(5, "NTFS", 0x00400008)); // cdrom
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(6, "NTFS", 0x00400008)); // ramdisk
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(3, "FAT32", 0x00400008));
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(3, "exFAT", 0x00400008));
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(3, "ReFS", 0x00400008));
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(3, "NTFS", 0x00000008)); // no hard links
            Assert.False(WindowsObservation.IsSupportedCleanupVolumeInfo(3, "NTFS", 0x00400000)); // no persistent ACLs

            // Invalid receipt paths (cross-volume or non-$Recycle.Bin/$R).
            Assert.Equal(ObservationFailure.Unsupported,
                Assert.Throws<ObservationException>(() => WindowsObservation.CheckRecycleEvidence(validTarget, @"Z:\$Recycle.Bin\fake\$R12345.jpg", 1)).Failure);
            Assert.Equal(ObservationFailure.UnsafePath,
                Assert.Throws<ObservationException>(() => WindowsObservation.CheckRecycleEvidence(validTarget, original, 1)).Failure);
        }
        finally
        {
            Directory.Delete(root, recursive: true);
        }
    }

    [Fact]
    public void StagingPrefixDoesNotCollideWithLegitimateUserFolders()
    {
        Assert.False(WindowsObservation.IsCleanupStagingSegment(".memento-cleanup-notes"));
        Assert.False(WindowsObservation.IsCleanupStagingSegment(".memento-cleanup-1234"));
        Assert.False(WindowsObservation.IsCleanupStagingSegment(".memento-cleanup-zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"));
        Assert.True(WindowsObservation.IsCleanupStagingSegment($".memento-cleanup-{Guid.NewGuid():N}"));

        var root = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"prefix-test-{Guid.NewGuid():N}")).FullName;
        var userFolder = Directory.CreateDirectory(Path.Combine(root, ".memento-cleanup-notes")).FullName;
        var userFile = Path.Combine(userFolder, "photo.jpg");
        File.WriteAllText(userFile, "legitimate user media");
        var windows = new WindowsObservation();
        try
        {
            var selected = windows.ValidateRoot(root);
            var probe = windows.Probe(root, selected.Identity, userFile);
            Assert.True(probe.Size > 0);
        }
        finally
        {
            Directory.Delete(root, recursive: true);
        }
    }

    [Fact]
    public void OrphanedStagingRecoveryCleansLinkedOrEmptyAndPreservesSoleOrUnexpectedFiles()
    {
        var root = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"orphan-stage-{Guid.NewGuid():N}")).FullName;
        var windows = new WindowsObservation();
        var selected = windows.ValidateRoot(root);
        try
        {
            // 1. Empty orphaned staging dir -> safely cleaned.
            var emptyId = Guid.NewGuid();
            var emptyDir = Directory.CreateDirectory(WindowsObservation.CleanupStageDirectory(root, emptyId)).FullName;
            Assert.True(windows.CleanupOrphanedStagingDirectory(root, selected.Identity, emptyId, null));
            Assert.False(Directory.Exists(emptyDir));

            // 2. Linked payload (links == 2) matching target -> safely unlinked, original preserved!
            var original = Path.Combine(root, "keep.jpg");
            File.WriteAllText(original, "linked orphan fixture");
            var expected = windows.Probe(root, selected.Identity, original);
            var target = new WindowsCleanupTarget(root, selected.Identity, true, original, expected);
            var linkedId = Guid.NewGuid();
            string linkedDir;
            using (var session = windows.StageCleanupLink(target, linkedId, default))
            {
                linkedDir = session.DirectoryPath;
                // Simulate leaving the staging directory behind without cleaning it.
            }
            Assert.True(Directory.Exists(linkedDir));
            Assert.True(windows.CleanupOrphanedStagingDirectory(root, selected.Identity, linkedId, target));
            Assert.False(Directory.Exists(linkedDir));
            Assert.True(File.Exists(original));
            Assert.Equal("linked orphan fixture", File.ReadAllText(original));

            // 3. Unexpected extra file -> refused (preserved!).
            var extraId = Guid.NewGuid();
            var extraDir = Directory.CreateDirectory(WindowsObservation.CleanupStageDirectory(root, extraId)).FullName;
            var extraFile = Path.Combine(extraDir, "unknown.txt");
            File.WriteAllText(extraFile, "do not delete");
            Assert.False(windows.CleanupOrphanedStagingDirectory(root, selected.Identity, extraId, target));
            Assert.True(File.Exists(extraFile));

            // 4. Sole remaining copy inside staging (links == 1) -> refused (preserved!).
            var soleId = Guid.NewGuid();
            var soleDir = Directory.CreateDirectory(WindowsObservation.CleanupStageDirectory(root, soleId)).FullName;
            var soleFile = Path.Combine(soleDir, "payload");
            File.WriteAllText(soleFile, "only copy");
            var soleExpected = new FileObservation(expected.Identity, 9, expected.CreatedAt, expected.ModifiedAt);
            Assert.False(windows.CleanupOrphanedStagingDirectory(root, selected.Identity, soleId,
                new WindowsCleanupTarget(root, selected.Identity, true, original, soleExpected)));
            Assert.True(File.Exists(soleFile));
        }
        finally
        {
            Directory.Delete(root, recursive: true);
        }
    }

    [Fact]
    public async Task LiveAdaptersRemainFailClosed()
    {
        var trash = await new FailClosedTrashAdapter().MoveToRecoverableTrashAsync(
            new ResolvedFile(Guid.NewGuid(), 1, new PlatformLocator("C:\\synthetic.jpg", "WINDOWS_PATH"),
                new FileIdentity("fake", 1)),
            Guid.NewGuid(),
            default);
        Assert.False(trash.Succeeded);
        Assert.Equal("RECYCLE_IDENTITY_BINDING_UNAVAILABLE", trash.FailureCode);

        var restore = await new FailClosedRestoreAdapter().RestoreAsync(
            new TrashReceipt(Guid.NewGuid(), "fake", DateTimeOffset.UtcNow),
            default);
        Assert.False(restore.Succeeded);
        Assert.Equal("RESTORE_UNAVAILABLE", restore.FailureCode);
    }

    private static void CleanupSyntheticFixture(WindowsObservation windows, WindowsCleanupTarget target,
        string root, string original, string? recycled)
    {
        try
        {
            if (recycled is not null && File.Exists(recycled) && !File.Exists(original))
                windows.RestoreRecycleEvidence(target, recycled);
        }
        finally
        {
            if (Directory.Exists(root))
                Directory.Delete(root, recursive: true);
        }
    }
}
