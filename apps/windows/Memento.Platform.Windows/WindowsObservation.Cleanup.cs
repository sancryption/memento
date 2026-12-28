using System.Globalization;
using System.Runtime.InteropServices;
using System.Security.AccessControl;
using System.Security.Principal;
using System.Text;
using Memento.Core.Abstractions;
using Microsoft.Win32.SafeHandles;

namespace Memento.Platform.Windows;

public sealed partial class WindowsObservation
{
    private const string CleanupStagingPrefix = ".memento-cleanup-";
    private const string CleanupStagePayloadName = "payload";
    private const uint ShareRead = 1;
    private const uint ShareReadWrite = 3;
    private const uint ShareReadDelete = 5;
    private const uint ShareAll = 7;
    private const uint FileCreate = 2;
    private const uint FileDirectoryFile = 0x00000001;
    private const uint FileOpenReparsePoint = 0x00200000;
    private const uint FileSynchronousIoNonAlert = 0x00000020;
    private const uint ObjCaseInsensitive = 0x00000040;
    private const uint ObjDontReparse = 0x00001000;
    private const uint WriteOwner = 0x00080000;
    private const uint FileSupportsHardLinks = 0x00400000;
    private const uint FilePersistentAcls = 0x00000008;
    private const int FileLinkInformationEx = 72;
    private const int FileRenameInformationEx = 65;
    private const int FileDispositionInfoEx = 21;
    private const uint PosixDelete = 3;
    private const int SeFileObject = 1;
    private const uint DaclSecurityInformation = 0x00000004;
    private const uint ProtectedDaclSecurityInformation = 0x80000000;
    private const uint StatusObjectNameCollision = 0xC0000035;
    private const uint StatusNotSameDevice = 0xC00000D4;
    private const uint StatusInvalidDeviceRequest = 0xC0000010;
    private const uint StatusNotSupported = 0xC00000BB;

    internal static string CleanupStageDirectory(string root, Guid operationId) =>
        Path.Combine(Canonicalize(root), CleanupStagingPrefix + operationId.ToString("N"));

    internal static string CleanupStagePath(string root, Guid operationId) =>
        Path.Combine(CleanupStageDirectory(root, operationId), CleanupStagePayloadName);

    internal static bool IsSupportedCleanupVolumeInfo(uint driveType, string fileSystemName, uint fileSystemFlags) =>
        driveType is 2 or 3 &&
        string.Equals(fileSystemName, "NTFS", StringComparison.OrdinalIgnoreCase) &&
        (fileSystemFlags & FileSupportsHardLinks) != 0 &&
        (fileSystemFlags & FilePersistentAcls) != 0;

    internal void EnsureSupportedCleanupVolume(string root, string rootIdentity)
    {
        var canonical = Canonicalize(root);
        using var rootChain = OpenDirectory(canonical, canonical, rootIdentity);
        EnsureSupportedCleanupVolume(rootChain.Handles[0], canonical);
    }

    private static void EnsureSupportedCleanupVolume(SafeFileHandle volumeHandle, string path)
    {
        var drive = Path.GetPathRoot(path)!;
        var driveType = GetDriveType(drive);
        var fsName = new char[64];
        if (!GetVolumeInformationByHandle(volumeHandle, null, 0, out _, out _, out var flags, fsName, (uint)fsName.Length))
            throw Error(Marshal.GetLastPInvokeError());
        var end = Array.IndexOf(fsName, '\0');
        var fileSystem = new string(fsName, 0, end >= 0 ? end : fsName.Length);
        if (!IsSupportedCleanupVolumeInfo(driveType, fileSystem, flags))
            throw new ObservationException(ObservationFailure.Unsupported);
    }

    internal CleanupStageSession StageCleanupLink(WindowsCleanupTarget target, Guid operationId,
        CancellationToken cancellationToken)
    {
        cancellationToken.ThrowIfCancellationRequested();
        var root = Canonicalize(target.Root);
        var stageDirectory = CleanupStageDirectory(root, operationId);
        var stageDirectoryName = Path.GetFileName(stageDirectory);
        var stagePath = Path.Combine(stageDirectory, CleanupStagePayloadName);

        // Pin and verify the source file exclusively (denying all sharing) while creating
        // the private staging directory and same-volume hard link. FILE_WRITE_ATTRIBUTES
        // is required by Windows 10/11 for NtSetInformationFile(FileLinkInformationEx).
        var source = OpenCleanupFile(target, 1, ReadData | ReadAttributes | WriteAttributes | DeleteAccess, 0);
        var sourceVolume = ReadVolumeId(source.File);

        var chain = OpenDirectory(root, root, target.RootIdentity);
        var createdDirectory = false;
        SafeFileHandle? stageDirHandle = null;
        SafeFileHandle? stagedFileHandle = null;
        try
        {
            EnsureSupportedCleanupVolume(chain.Handles[0], root);
            if (ReadVolumeId(chain.Current) != sourceVolume)
                throw new ObservationException(ObservationFailure.Unsupported);

            stageDirHandle = CreatePrivateDirectoryRelative(chain.Current, stageDirectoryName, stageDirectory);
            chain.Handles.Add(stageDirHandle);
            createdDirectory = true;

            if (ReadVolumeId(stageDirHandle) != sourceVolume)
                throw new ObservationException(ObservationFailure.Unsupported);

            var relativeName = LinkBuffer(stageDirHandle, CleanupStagePayloadName);
            var status = NtSetInformationFile(source.File, out _, relativeName, (uint)relativeName.Length,
                FileLinkInformationEx);
            if (status != 0)
                throw NtError(status);

            // Confirm link count incremented to 2 while still holding the exclusive source handle.
            CheckCleanupSnapshot(source.File, target.Expected, 2);

            // Freeze the staging directory DACL by handle BEFORE releasing the exclusive source
            // handle so no non-privileged process can add, hard-link, or rename a replacement
            // entry into the staging directory while Shell resolves and moves the staged payload.
            ApplyFrozenStagingDacl(stageDirHandle);

            // Release the exclusive handle now that the staging namespace is frozen, then
            // immediately pin the staged hard link with ReadData | ReadAttributes and
            // FILE_SHARE_READ | FILE_SHARE_DELETE (NO FILE_SHARE_WRITE) so neither link can
            // be modified while Shell runs.
            source.Dispose();

            stagedFileHandle = OpenRelative(stageDirHandle, CleanupStagePayloadName, stagePath,
                ReadData | ReadAttributes, ShareReadDelete, directory: false);
            CheckCleanupSnapshot(stagedFileHandle, target.Expected, 2);

            return new CleanupStageSession(operationId, target.Root, target.RootIdentity, stageDirectory, stagePath,
                sourceVolume, chain, stagedFileHandle);
        }
        catch
        {
            source.Dispose();
            stagedFileHandle?.Dispose();
            if (createdDirectory && stageDirHandle is not null && !stageDirHandle.IsInvalid)
            {
                try
                {
                    RestoreOwnerFullControlDacl(stageDirHandle);
                    TryUnlinkStagedPayloadIfLinked(stageDirHandle, stagePath, target.Expected);
                    var disposition = PosixDelete;
                    SetDisposition(stageDirHandle, FileDispositionInfoEx, ref disposition, sizeof(uint));
                }
                catch
                {
                    // Preserve fail-closed state; orphaned staging recovery handles leftovers.
                }
            }
            chain.Dispose();
            throw;
        }
    }

    internal void CheckStagedLink(WindowsCleanupTarget target, Guid operationId)
    {
        var stage = CleanupStagePath(target.Root, operationId);
        using var chain = OpenDirectory(target.Root, Path.GetDirectoryName(stage)!, target.RootIdentity,
            allowCleanupStaging: true);
        using var file = OpenRelative(chain.Current, Path.GetFileName(stage), stage, ReadAttributes, ShareAll, directory: false);
        CheckCleanupSnapshot(file, target.Expected, 2);
    }

    internal static void CheckRecycleEvidence(WindowsCleanupTarget target, string recyclePath, uint links)
    {
        using var recycle = OpenRecycleFile(target, recyclePath, ReadAttributes, ShareAll, links);
    }

    internal void UnlinkOriginalWithRecycleEvidence(WindowsCleanupTarget target, string recyclePath)
    {
        using var source = OpenCleanupFile(target, 2, ReadData | ReadAttributes | DeleteAccess, 0);
        using var recycle = OpenRecycleFile(target, recyclePath, ReadAttributes, ShareAll, 2);
        var sourceVolume = ReadVolumeId(source.File);
        if (ReadVolumeId(recycle.File) != sourceVolume)
            throw new ObservationException(ObservationFailure.Unsupported);
        var sourceIdentity = ReadIdentity(source.File);
        var recycleIdentity = ReadIdentity(recycle.File);
        if (!string.Equals(sourceIdentity, recycleIdentity, StringComparison.Ordinal))
            throw new ObservationException(ObservationFailure.IdentityChanged);

        var disposition = PosixDelete;
        if (!SetDisposition(source.File, FileDispositionInfoEx, ref disposition, sizeof(uint)))
            throw Error(Marshal.GetLastPInvokeError());
        source.File.Dispose();
        try
        {
            CheckCleanupSnapshot(recycle.File, target.Expected, 1);
        }
        catch (ObservationException exception)
        {
            throw new CleanupUnlinkPostCheckException(exception);
        }
    }

    /// <summary>
    /// Permanently deletes a single verified Recycle Bin ($R*) entry belonging to a prior
    /// recoverable trash operation. Never enumerates or empties the Recycle Bin, and
    /// never operates on unrelated files or live paths outside $Recycle.Bin\&lt;SID&gt;.
    /// </summary>
    internal static void PermanentDeleteRecycleEvidence(WindowsCleanupTarget target, string recyclePath)
    {
        using var recycle = OpenRecycleFile(target, recyclePath, ReadData | ReadAttributes | DeleteAccess, 0, 1);
        var disposition = PosixDelete;
        if (!SetDisposition(recycle.File, FileDispositionInfoEx, ref disposition, sizeof(uint)))
            throw Error(Marshal.GetLastPInvokeError());
        recycle.File.Dispose();
    }

    internal void RestoreRecycleEvidence(WindowsCleanupTarget target, string recyclePath)
    {
        // Note: FileRenameInfo (ReplaceIfExists = FALSE) restores the exact $R file identity
        // without risking overwriting an occupied destination. Windows exposes no documented
        // API to remove the companion $I metadata file by file identity, so the companion $I
        // record may remain orphaned in Recycle Bin UI metadata rather than manipulating
        // undocumented internals.
        var original = ValidateCleanupPath(target);
        using var destination = OpenDirectory(target.Root, Path.GetDirectoryName(original)!, target.RootIdentity,
            leafAccess: FileAddFile);
        EnsureSupportedCleanupVolume(destination.Handles[0], target.Root);
        using var recycle = OpenRecycleFile(target, recyclePath, ReadData | ReadAttributes | DeleteAccess, 0, 1);
        if (ReadVolumeId(destination.Current) != ReadVolumeId(recycle.File))
            throw new ObservationException(ObservationFailure.Unsupported);
        var rename = LinkBuffer(destination.Current, Path.GetFileName(original));
        var status = NtSetInformationFile(recycle.File, out _, rename, (uint)rename.Length, FileRenameInformationEx);
        if (status != 0)
            throw NtError(status);
        GC.KeepAlive(destination);
        CheckCleanupSnapshot(recycle.File, target.Expected, 1);
    }

    internal bool CleanupOrphanedStagingDirectory(string root, string rootIdentity, Guid operationId,
        WindowsCleanupTarget? expectedTarget)
    {
        var canonicalRoot = Canonicalize(root);
        ValidateRootCore(canonicalRoot, rootIdentity);
        var stageDirectory = CleanupStageDirectory(canonicalRoot, operationId);
        HandleChain chain;
        try
        {
            chain = OpenDirectory(canonicalRoot, stageDirectory, rootIdentity, list: true,
                allowCleanupStaging: true, leafAccess: ReadControl | WriteDac | DeleteAccess);
        }
        catch (ObservationException exception) when (exception.Failure == ObservationFailure.Missing)
        {
            return true;
        }

        using (chain)
        {
            // Owner retains implicit WRITE_DAC even if the agent crashed while the directory
            // DACL was frozen with DENY FILE_ADD_FILE / WRITE_DAC.
            RestoreOwnerFullControlDacl(chain.Current);
            var entries = ListDirectoryEntries(chain.Current);
            if (entries.Count == 0)
            {
                var disposition = PosixDelete;
                if (!SetDisposition(chain.Current, FileDispositionInfoEx, ref disposition, sizeof(uint)))
                    throw Error(Marshal.GetLastPInvokeError());
                return true;
            }

            if (entries.Count == 1 && !entries[0].IsDirectory &&
                string.Equals(entries[0].Name, CleanupStagePayloadName, StringComparison.OrdinalIgnoreCase) &&
                expectedTarget is not null)
            {
                var payloadPath = Path.Combine(stageDirectory, entries[0].Name);
                using var payload = OpenRelative(chain.Current, entries[0].Name, payloadPath,
                    ReadData | ReadAttributes | DeleteAccess, 0, directory: false);
                if (!GetFileInformationByHandle(payload, out var metadata))
                    throw Error(Marshal.GetLastPInvokeError());
                // Only remove the staged hard link if it matches the expected identity AND
                // still has link count 2 (meaning another link still holds the user's file).
                if (metadata.Links != 2)
                    return false;
                CheckCleanupSnapshot(payload, expectedTarget.Expected, 2);
                var payloadDisposition = PosixDelete;
                if (!SetDisposition(payload, FileDispositionInfoEx, ref payloadDisposition, sizeof(uint)))
                    throw Error(Marshal.GetLastPInvokeError());
                payload.Dispose();

                var dirDisposition = PosixDelete;
                if (!SetDisposition(chain.Current, FileDispositionInfoEx, ref dirDisposition, sizeof(uint)))
                    throw Error(Marshal.GetLastPInvokeError());
                return true;
            }

            return false;
        }
    }

    internal bool OriginalMatches(WindowsCleanupTarget target)
    {
        using var source = OpenCleanupFile(target, 1, ReadData | ReadAttributes | DeleteAccess, 0);
        return true;
    }

    internal bool OriginalMatches(WindowsCleanupTarget target, uint expectedLinks)
    {
        using var source = OpenCleanupFile(target, expectedLinks, ReadData | ReadAttributes, ShareAll);
        return true;
    }

    internal bool IsOriginalMissing(WindowsCleanupTarget target)
    {
        var original = ValidateCleanupPath(target);
        using var parents = OpenDirectory(target.Root, Path.GetDirectoryName(original)!, target.RootIdentity);
        try
        {
            using var source = OpenRelative(parents.Current, Path.GetFileName(original), original, ReadAttributes, ShareAll, directory: false);
            return false;
        }
        catch (ObservationException exception) when (exception.Failure == ObservationFailure.Missing)
        {
            return true;
        }
    }

    internal static bool IsRecycleMissing(WindowsCleanupTarget target, string recyclePath)
    {
        try
        {
            using var recycle = OpenRecycleDirectory(target, recyclePath, out var canonicalRecycle);
            using var file = OpenRelative(recycle.Current, Path.GetFileName(canonicalRecycle), canonicalRecycle,
                ReadAttributes, ShareAll, directory: false);
            return false;
        }
        catch (ObservationException exception) when (exception.Failure == ObservationFailure.Missing)
        {
            return true;
        }
    }

    internal bool IsStagedLinkMissing(string root, string rootIdentity, Guid operationId)
    {
        try
        {
            var stage = CleanupStagePath(root, operationId);
            using var chain = OpenDirectory(root, Path.GetDirectoryName(stage)!, rootIdentity, allowCleanupStaging: true);
            using var file = OpenRelative(chain.Current, CleanupStagePayloadName, stage, ReadAttributes, ShareAll, directory: false);
            return false;
        }
        catch (ObservationException exception) when (exception.Failure == ObservationFailure.Missing)
        {
            return true;
        }
    }

    private string ValidateCleanupPath(WindowsCleanupTarget target)
    {
        ValidateRootCore(target.Root, target.RootIdentity);
        var path = Canonicalize(target.OriginalPath);
        if (!Contains(target.Root, path) || IsProtected(path) || path.Equals(target.Root, StringComparison.OrdinalIgnoreCase) ||
            !target.Recursive && !target.Root.Equals(Path.GetDirectoryName(path), StringComparison.OrdinalIgnoreCase))
            throw new ObservationException(ObservationFailure.UnsafePath);
        return path;
    }

    private CleanupFile OpenCleanupFile(WindowsCleanupTarget target, uint links, uint access, uint share)
    {
        var path = ValidateCleanupPath(target);
        var directory = OpenDirectory(target.Root, Path.GetDirectoryName(path)!, target.RootIdentity);
        try
        {
            EnsureSupportedCleanupVolume(directory.Handles[0], target.Root);
            return OpenCleanupFile(directory, path, access, share, target.Expected, links);
        }
        catch
        {
            directory.Dispose();
            throw;
        }
    }

    private static HandleChain OpenRecycleDirectory(WindowsCleanupTarget target, string path, out string canonicalPath)
    {
        canonicalPath = Canonicalize(path);
        var volume = Path.GetPathRoot(target.OriginalPath)!;
        var recycleVolume = Path.GetPathRoot(canonicalPath)!;
        if (!string.Equals(volume, recycleVolume, StringComparison.OrdinalIgnoreCase))
            throw new ObservationException(ObservationFailure.Unsupported);
        using var principal = WindowsIdentity.GetCurrent();
        var sid = principal.User!.Value;
        var bin = Path.Combine(volume, "$Recycle.Bin", sid);
        var name = Path.GetFileName(canonicalPath);
        if (!string.Equals(Path.GetDirectoryName(canonicalPath), bin, StringComparison.OrdinalIgnoreCase) ||
            !name.StartsWith("$R", StringComparison.OrdinalIgnoreCase))
            throw new ObservationException(ObservationFailure.UnsafePath);

        var chain = new HandleChain();
        try
        {
            if (GetDriveType(volume) is not (2 or 3))
                throw new ObservationException(ObservationFailure.Unavailable);
            var volumeHandle = CreateFile(volume, ReadAttributes, ShareReadWrite, IntPtr.Zero, 3, DirectoryFlags, IntPtr.Zero);
            chain.Handles.Add(CheckHandle(volumeHandle, volume, directory: true));
            EnsureSupportedCleanupVolume(volumeHandle, volume);
            var recycleRoot = Path.Combine(volume, "$Recycle.Bin");
            chain.Handles.Add(OpenRelative(chain.Current, "$Recycle.Bin", recycleRoot, ReadAttributes, ShareReadWrite, directory: true));
            chain.Handles.Add(OpenRelative(chain.Current, sid, bin, ReadAttributes, ShareReadWrite, directory: true));
            return chain;
        }
        catch
        {
            chain.Dispose();
            throw;
        }
    }

    private static CleanupFile OpenRecycleFile(WindowsCleanupTarget target, string path, uint access, uint share, uint links)
    {
        var directory = OpenRecycleDirectory(target, path, out var canonicalPath);
        var file = OpenCleanupFile(directory, canonicalPath, access, share, target.Expected, links);
        try
        {
            var volumePrefix = ReadVolumeId(file.File).ToString("X16", CultureInfo.InvariantCulture);
            if (!target.Expected.Identity.StartsWith(volumePrefix + ":", StringComparison.Ordinal))
                throw new ObservationException(ObservationFailure.Unsupported);
            return file;
        }
        catch
        {
            file.Dispose();
            throw;
        }
    }

    private static CleanupFile OpenCleanupFile(HandleChain directory, string path, uint access, uint share,
        FileObservation expected, uint links)
    {
        try
        {
            var file = OpenRelative(directory.Current, Path.GetFileName(path), path, access, share, directory: false);
            try
            {
                CheckCleanupSnapshot(file, expected, links);
                return new CleanupFile(directory, file);
            }
            catch { file.Dispose(); throw; }
        }
        catch { directory.Dispose(); throw; }
    }

    private static ulong ReadVolumeId(SafeFileHandle handle)
    {
        if (!GetFileInformationByHandleEx(handle, 18, out var id, 24) ||
            (id.FileIdLow == 0 && id.FileIdHigh == 0))
            throw new ObservationException(ObservationFailure.IdentityUnavailable);
        return id.Volume;
    }

    private static void CheckCleanupSnapshot(SafeFileHandle file, FileObservation expected, uint links)
    {
        if (!GetFileInformationByHandle(file, out var metadata))
            throw Error(Marshal.GetLastPInvokeError());
        if (!string.Equals(ReadIdentity(file, metadata.Created.Value), expected.Identity, StringComparison.Ordinal))
            throw new ObservationException(ObservationFailure.IdentityChanged);
        if (metadata.Links != links)
            throw new ObservationException(ObservationFailure.UnsafePath);
        if (((ulong)metadata.SizeHigh << 32 | metadata.SizeLow) != (ulong)expected.Size ||
            metadata.Modified.Value != expected.ModifiedAt.ToFileTime() ||
            metadata.Created.Value != expected.CreatedAt.ToFileTime())
            throw new ObservationException(ObservationFailure.Unstable);
    }

    private static unsafe SafeFileHandle CreatePrivateDirectoryRelative(SafeFileHandle parent, string name, string fullPath)
    {
        if (!IsCleanupStagingSegment(name))
            throw new ObservationException(ObservationFailure.UnsafePath);

        var descriptor = BuildOwnerFullControlDescriptor().GetSecurityDescriptorBinaryForm();
        fixed (char* nameBuffer = name)
        fixed (byte* sdBuffer = descriptor)
        {
            var unicode = new UnicodeName
            {
                Length = (ushort)(name.Length * 2),
                MaximumLength = (ushort)(name.Length * 2),
                Buffer = nameBuffer
            };
            var attributes = new ObjectAttributes
            {
                Length = (uint)sizeof(ObjectAttributes),
                Root = parent.DangerousGetHandle(),
                Name = &unicode,
                Flags = ObjCaseInsensitive | ObjDontReparse,
                SecurityDescriptor = (IntPtr)sdBuffer
            };
            const uint dirAccess = FileListDirectory | FileAddFile | FileTraverse | ReadAttributes |
                ReadControl | WriteDac | DeleteAccess | Synchronize;
            var status = NtCreateFile(out var handle, dirAccess, &attributes, out _, IntPtr.Zero,
                FileAttributeDirectory, ShareReadWrite, FileCreate,
                FileDirectoryFile | FileOpenReparsePoint | FileSynchronousIoNonAlert, IntPtr.Zero, 0);
            GC.KeepAlive(parent);
            if (status < 0)
            {
                handle.Dispose();
                throw NtError(status);
            }
            return CheckHandle(handle, fullPath, directory: true);
        }
    }

    private const uint FileAttributeDirectory = 0x10;

    private static DirectorySecurity BuildOwnerFullControlDescriptor()
    {
        using var principal = WindowsIdentity.GetCurrent();
        var owner = principal.User!;
        var security = new DirectorySecurity();
        security.SetOwner(owner);
        security.SetAccessRuleProtection(isProtected: true, preserveInheritance: false);
        security.AddAccessRule(new FileSystemAccessRule(owner, FileSystemRights.FullControl,
            InheritanceFlags.None, PropagationFlags.None, AccessControlType.Allow));
        return security;
    }

    private static void ApplyFrozenStagingDacl(SafeFileHandle directoryHandle)
    {
        using var principal = WindowsIdentity.GetCurrent();
        var owner = principal.User!;
        var everyone = new SecurityIdentifier(WellKnownSidType.WorldSid, null);
        var security = new DirectorySecurity();
        security.SetAccessRuleProtection(isProtected: true, preserveInheritance: false);
        // Block creation, hard-linking, renaming-in, subdirectory creation, and DACL/owner
        // rewrites via normal path opens while Shell operates on the staged hard link.
        security.AddAccessRule(new FileSystemAccessRule(everyone,
            FileSystemRights.CreateFiles | FileSystemRights.CreateDirectories |
            FileSystemRights.ChangePermissions | FileSystemRights.TakeOwnership,
            InheritanceFlags.None, PropagationFlags.None, AccessControlType.Deny));
        security.AddAccessRule(new FileSystemAccessRule(owner,
            FileSystemRights.CreateFiles | FileSystemRights.CreateDirectories |
            FileSystemRights.ChangePermissions | FileSystemRights.TakeOwnership,
            InheritanceFlags.None, PropagationFlags.None, AccessControlType.Deny));
        security.AddAccessRule(new FileSystemAccessRule(owner,
            FileSystemRights.ListDirectory | FileSystemRights.ReadAttributes |
            FileSystemRights.Traverse | FileSystemRights.ReadPermissions |
            FileSystemRights.DeleteSubdirectoriesAndFiles | FileSystemRights.Delete,
            InheritanceFlags.None, PropagationFlags.None, AccessControlType.Allow));
        ApplyDaclByHandle(directoryHandle, security);
    }

    private static void RestoreOwnerFullControlDacl(SafeFileHandle directoryHandle) =>
        ApplyDaclByHandle(directoryHandle, BuildOwnerFullControlDescriptor());

    private static void ApplyDaclByHandle(SafeFileHandle handle, DirectorySecurity security)
    {
        var raw = new RawSecurityDescriptor(security.GetSecurityDescriptorBinaryForm(), 0);
        var dacl = raw.DiscretionaryAcl ?? throw new ObservationException(ObservationFailure.UnsafePath);
        var daclBytes = new byte[dacl.BinaryLength];
        dacl.GetBinaryForm(daclBytes, 0);
        var pinned = GCHandle.Alloc(daclBytes, GCHandleType.Pinned);
        try
        {
            var error = SetSecurityInfo(handle, SeFileObject,
                DaclSecurityInformation | ProtectedDaclSecurityInformation,
                IntPtr.Zero, IntPtr.Zero, pinned.AddrOfPinnedObject(), IntPtr.Zero);
            if (error != 0)
                throw Error((int)error);
        }
        finally
        {
            pinned.Free();
        }
    }

    private static void TryUnlinkStagedPayloadIfLinked(SafeFileHandle stageDirHandle, string stagePath,
        FileObservation expected)
    {
        try
        {
            using var payload = OpenRelative(stageDirHandle, CleanupStagePayloadName, stagePath,
                ReadData | ReadAttributes | DeleteAccess, 0, directory: false);
            if (!GetFileInformationByHandle(payload, out var metadata) || metadata.Links != 2)
                return;
            CheckCleanupSnapshot(payload, expected, 2);
            var disposition = PosixDelete;
            SetDisposition(payload, FileDispositionInfoEx, ref disposition, sizeof(uint));
        }
        catch
        {
            // If payload does not exist or cannot be verified safely, leave it untouched.
        }
    }

    private static List<(string Name, bool IsDirectory)> ListDirectoryEntries(SafeFileHandle directoryHandle)
    {
        var entries = new List<(string Name, bool IsDirectory)>();
        var buffer = new byte[16 * 1024];
        var infoClass = 15; // FileFullDirectoryRestartInfo
        while (true)
        {
            var error = ReadDirectory(directoryHandle, infoClass, buffer, (uint)buffer.Length)
                ? 0 : Marshal.GetLastPInvokeError();
            if (error != 0)
            {
                if (error is 18 or 2)
                    break;
                throw Error(error);
            }
            infoClass = 14; // FileFullDirectoryInfo
            var offset = 0;
            while (true)
            {
                var (next, attributes, name) = DirectoryEntry(buffer, offset);
                if (name is not "." and not "..")
                    entries.Add((name, (attributes & DirectoryAttribute) != 0));
                if (next == 0)
                    break;
                offset += next;
            }
        }
        return entries;
    }

    private static ObservationException NtError(int status)
    {
        var raw = unchecked((uint)status);
        if (raw is StatusNotSameDevice or StatusInvalidDeviceRequest or StatusNotSupported)
            return new ObservationException(ObservationFailure.Unsupported);
        if (raw == StatusObjectNameCollision)
            return new ObservationException(ObservationFailure.DestinationOccupied);
        return Error((int)RtlNtStatusToDosError(status));
    }

    private static byte[] LinkBuffer(SafeFileHandle directory, string name)
    {
        // FILE_LINK_INFORMATION_EX and FILE_RENAME_INFO share this zero-flags, no-replace layout.
        var nameBytes = Encoding.Unicode.GetBytes(name);
        var buffer = new byte[2 * IntPtr.Size + sizeof(uint) + nameBytes.Length + sizeof(char)];
        BitConverter.TryWriteBytes(buffer.AsSpan(IntPtr.Size), directory.DangerousGetHandle());
        BitConverter.TryWriteBytes(buffer.AsSpan(2 * IntPtr.Size), nameBytes.Length);
        nameBytes.CopyTo(buffer, 2 * IntPtr.Size + sizeof(uint));
        return buffer;
    }

    internal sealed class CleanupStageSession : IDisposable
    {
        private readonly HandleChain chain;
        private SafeFileHandle? stagedFile;
        private bool daclRestored;
        private bool directoryDeleted;
        private bool disposed;

        internal CleanupStageSession(Guid operationId, string root, string rootIdentity,
            string directoryPath, string stagePath, ulong volumeId,
            HandleChain chain, SafeFileHandle stagedFile)
        {
            OperationId = operationId;
            Root = root;
            RootIdentity = rootIdentity;
            DirectoryPath = directoryPath;
            StagePath = stagePath;
            VolumeId = volumeId;
            this.chain = chain;
            this.stagedFile = stagedFile;
        }

        public Guid OperationId { get; }
        public string Root { get; }
        public string RootIdentity { get; }
        public string DirectoryPath { get; }
        public string StagePath { get; }
        public ulong VolumeId { get; }

        public void ReleaseStagedFileHandle()
        {
            stagedFile?.Dispose();
            stagedFile = null;
        }

        public void RestoreDirectoryDacl()
        {
            if (!daclRestored && !directoryDeleted)
            {
                RestoreOwnerFullControlDacl(chain.Current);
                daclRestored = true;
            }
        }

        public bool TryDeleteEmptyDirectory()
        {
            ObjectDisposedException.ThrowIf(disposed, this);
            if (directoryDeleted)
                return true;
            ReleaseStagedFileHandle();
            RestoreDirectoryDacl();
            var entries = ListDirectoryEntries(chain.Current);
            if (entries.Count != 0)
                return false;
            var disposition = PosixDelete;
            if (!SetDisposition(chain.Current, FileDispositionInfoEx, ref disposition, sizeof(uint)))
                throw Error(Marshal.GetLastPInvokeError());
            directoryDeleted = true;
            chain.Dispose();
            return true;
        }

        public bool Cleanup(WindowsCleanupTarget expectedTarget)
        {
            ObjectDisposedException.ThrowIf(disposed, this);
            if (directoryDeleted)
                return true;
            ReleaseStagedFileHandle();
            RestoreDirectoryDacl();
            var entries = ListDirectoryEntries(chain.Current);
            if (entries.Count == 0)
                return TryDeleteEmptyDirectory();
            if (entries.Count == 1 && !entries[0].IsDirectory &&
                string.Equals(entries[0].Name, CleanupStagePayloadName, StringComparison.OrdinalIgnoreCase))
            {
                using var payload = OpenRelative(chain.Current, entries[0].Name, StagePath,
                    ReadData | ReadAttributes | DeleteAccess, 0, directory: false);
                if (!GetFileInformationByHandle(payload, out var metadata) || metadata.Links != 2)
                    return false;
                CheckCleanupSnapshot(payload, expectedTarget.Expected, 2);
                var payloadDisposition = PosixDelete;
                if (!SetDisposition(payload, FileDispositionInfoEx, ref payloadDisposition, sizeof(uint)))
                    throw Error(Marshal.GetLastPInvokeError());
                payload.Dispose();
                return TryDeleteEmptyDirectory();
            }
            return false;
        }

        public void Dispose()
        {
            if (disposed)
                return;
            disposed = true;
            ReleaseStagedFileHandle();
            try
            {
                if (!daclRestored && !directoryDeleted)
                {
                    RestoreOwnerFullControlDacl(chain.Current);
                    daclRestored = true;
                }
            }
            catch
            {
                // Best-effort restore; owner can always restore implicit WRITE_DAC on recovery.
            }
            chain.Dispose();
        }
    }

    private sealed class CleanupFile(HandleChain parents, SafeFileHandle file) : IDisposable
    {
        public SafeFileHandle File { get; } = file;
        public void Dispose()
        {
            File.Dispose();
            parents.Dispose();
        }
    }

    [DllImport("kernel32.dll", EntryPoint = "GetVolumeInformationByHandleW", CharSet = CharSet.Unicode, SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool GetVolumeInformationByHandle(SafeFileHandle file, char[]? volumeName, uint volumeNameSize,
        out uint serialNumber, out uint maxComponentLength, out uint fileSystemFlags,
        [Out] char[] fileSystemName, uint fileSystemNameSize);

    [DllImport("advapi32.dll", SetLastError = false)]
    private static extern uint SetSecurityInfo(SafeFileHandle handle, int objectType, uint securityInfo,
        IntPtr owner, IntPtr group, IntPtr dacl, IntPtr sacl);

    [DllImport("ntdll.dll", ExactSpelling = true)]
    private static extern int NtSetInformationFile(SafeFileHandle file, out IoStatusBlock status,
        byte[] information, uint length, int informationClass);

    [DllImport("kernel32.dll", EntryPoint = "SetFileInformationByHandle", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool SetDisposition(SafeFileHandle file, int informationClass, ref uint information, uint length);
}

internal sealed class CleanupUnlinkPostCheckException(ObservationException inner)
    : IOException("UNLINK_POST_CHECK_FAILED", inner)
{
    public ObservationException InnerObservation { get; } = inner;
}

internal sealed record WindowsCleanupTarget(string Root, string RootIdentity, bool Recursive,
    string OriginalPath, FileObservation Expected);
