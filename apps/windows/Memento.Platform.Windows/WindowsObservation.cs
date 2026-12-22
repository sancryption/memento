using System.Runtime.InteropServices;
using System.Text;
using System.Buffers.Binary;
using Memento.Core.Abstractions;
using Microsoft.Win32.SafeHandles;

namespace Memento.Platform.Windows;

public sealed partial class WindowsObservation
{
    private const uint ReadData = 0x80000000;
    private const uint ReadAttributes = 0x80;
    private const uint WriteAttributes = 0x0100;
    private const uint DeleteAccess = 0x00010000;
    private const uint ReadControl = 0x00020000;
    private const uint WriteDac = 0x00040000;
    private const uint Synchronize = 0x00100000;
    private const uint FileListDirectory = 0x0001;
    private const uint FileAddFile = 0x0002;
    private const uint FileAddSubdirectory = 0x0004;
    private const uint FileTraverse = 0x0020;
    private const uint FileDeleteChild = 0x0040;
    private const uint DirectoryFlags = 0x02200000;
    private const uint DirectoryAttribute = 0x10;
    private const uint ReparseAttribute = 0x400;
    private readonly string[] protectedPaths;

    public WindowsObservation(params string[] applicationPaths)
    {
        protectedPaths = new[]
        {
            Environment.GetFolderPath(Environment.SpecialFolder.Windows),
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),
            Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData)
        }.Concat(applicationPaths).Where(path => !string.IsNullOrWhiteSpace(path))
            .Select(Canonicalize).Distinct(StringComparer.OrdinalIgnoreCase).ToArray();
    }

    public (string Path, string Identity) ValidateRoot(string path, string? expectedIdentity = null,
        CancellationToken cancellationToken = default) =>
        WindowsIoDeadline.Invoke(() => ValidateRootCore(path, expectedIdentity), cancellationToken);

    private (string Path, string Identity) ValidateRootCore(string path, string? expectedIdentity)
    {
        path = Canonicalize(path);
        if (string.Equals(path, Path.GetPathRoot(path), StringComparison.OrdinalIgnoreCase) || IsSystemVolumePath(path) ||
            protectedPaths.Any(excluded => Contains(path, excluded) || Contains(excluded, path)))
            throw new ObservationException(ObservationFailure.UnsafePath);

        using var directory = OpenDirectory(path, path, expectedIdentity, list: true);
        return (path, ReadIdentity(directory.Current));
    }

    public IEnumerable<(string Path, bool IsDirectory)> Enumerate(
        string root, string rootIdentity, string path, CancellationToken cancellationToken)
    {
        using var chain = WindowsIoDeadline.Invoke(() => OpenDirectory(root, path, rootIdentity, list: true), cancellationToken);
        var buffer = new byte[16 * 1024];
        var infoClass = 15; // FileFullDirectoryRestartInfo
        while (true)
        {
            cancellationToken.ThrowIfCancellationRequested();
            var error = WindowsIoDeadline.Invoke(() =>
                ReadDirectory(chain.Current, infoClass, buffer, (uint)buffer.Length) ? 0 : Marshal.GetLastPInvokeError(),
                cancellationToken);
            if (error != 0)
            {
                if (error is 18 or 2)
                    yield break;
                throw Error(error);
            }
            infoClass = 14; // FileFullDirectoryInfo
            var offset = 0;
            while (true)
            {
                cancellationToken.ThrowIfCancellationRequested();
                var (next, attributes, name) = DirectoryEntry(buffer, offset);
                if (name is not "." and not ".." && (attributes & ReparseAttribute) == 0)
                {
                    var entry = Path.Combine(path, name);
                    if (!IsProtected(entry))
                        yield return (entry, (attributes & DirectoryAttribute) != 0);
                }
                if (next == 0)
                    break;
                offset += next;
            }
        }
    }

    private static (int Next, uint Attributes, string Name) DirectoryEntry(byte[] buffer, int offset)
    {
        const int header = 68; // offsetof(FILE_FULL_DIR_INFO, FileName)
        var entry = buffer.AsSpan(offset);
        if (entry.Length < header)
            throw new ObservationException(ObservationFailure.Unavailable);
        var next = BinaryPrimitives.ReadInt32LittleEndian(entry);
        var length = BinaryPrimitives.ReadInt32LittleEndian(entry[60..]);
        if (length <= 0 || length % 2 != 0 || length > entry.Length - header ||
            (next != 0 && (next < header + length || next > entry.Length - header)))
            throw new ObservationException(ObservationFailure.Unavailable);
        return (next, BinaryPrimitives.ReadUInt32LittleEndian(entry[56..]), Encoding.Unicode.GetString(entry.Slice(header, length)));
    }

    public FileObservation Probe(string root, string rootIdentity, string path,
        CancellationToken cancellationToken = default) =>
        WindowsIoDeadline.Invoke(() => ProbeCore(root, rootIdentity, path, ReadData | ReadAttributes, share: 1), cancellationToken);

    // A preflight validates what is currently visible. Any adapter must acquire and validate
    // the target again at the execution boundary before treating a command as executable.
    public void ValidateCleanupTarget(string root, string rootIdentity, string path, FileObservation expected,
        CancellationToken cancellationToken = default) =>
        WindowsIoDeadline.Invoke(() =>
        {
            ValidateRootCore(root, rootIdentity);
            var current = ProbeCore(root, rootIdentity, path, ReadData | ReadAttributes | DeleteAccess, share: 0);
            if (!string.Equals(expected.Identity, current.Identity, StringComparison.Ordinal))
                throw new ObservationException(ObservationFailure.IdentityChanged);
            if (expected.Size != current.Size || expected.ModifiedAt != current.ModifiedAt || expected.CreatedAt != current.CreatedAt)
                throw new ObservationException(ObservationFailure.Unstable);
            return true;
        }, cancellationToken);

    private FileObservation ProbeCore(string root, string rootIdentity, string path, uint access, uint share)
    {
        path = Canonicalize(path);
        if (!Contains(root, path) || IsProtected(path) ||
            string.Equals(root, path, StringComparison.OrdinalIgnoreCase))
            throw new ObservationException(ObservationFailure.UnsafePath);

        using var parents = OpenDirectory(root, Path.GetDirectoryName(path)!, rootIdentity);
        using var file = OpenRelative(parents.Current, Path.GetFileName(path), path, access, share, directory: false);
        if (!GetFileInformationByHandle(file, out var metadata))
            throw Error(Marshal.GetLastPInvokeError());
        if (metadata.Links != 1)
            throw new ObservationException(ObservationFailure.UnsafePath);
        var birth = metadata.Created.Value;
        return new FileObservation(
            ReadIdentity(file, birth),
            checked((long)(((ulong)metadata.SizeHigh << 32) | metadata.SizeLow)),
            DateTimeOffset.FromFileTime(birth).ToUniversalTime(),
            DateTimeOffset.FromFileTime(metadata.Modified.Value).ToUniversalTime());
    }

    private static string ReadIdentity(SafeFileHandle handle, long? birth = null)
    {
        if (birth is null)
        {
            if (!GetFileInformationByHandle(handle, out var metadata))
                throw Error(Marshal.GetLastPInvokeError());
            birth = metadata.Created.Value;
        }
        if (!GetFileInformationByHandleEx(handle, 18, out var id, 24) ||
            (id.FileIdLow == 0 && id.FileIdHigh == 0))
            throw new ObservationException(ObservationFailure.IdentityUnavailable);
        return $"{id.Volume:X16}:{id.FileIdHigh:X16}{id.FileIdLow:X16}:{birth:X16}";
    }

    public static bool Contains(string directory, string path) =>
        string.Equals(directory, path, StringComparison.OrdinalIgnoreCase) ||
        path.StartsWith(Path.EndsInDirectorySeparator(directory) ? directory : directory + '\\',
            StringComparison.OrdinalIgnoreCase);

    private bool IsProtected(string path) => IsSystemVolumePath(path) || protectedPaths.Any(prefix => Contains(prefix, path)) ||
        path.Split('\\').Any(IsCleanupStagingSegment);

    internal static bool IsCleanupStagingSegment(string segment)
    {
        if (!segment.StartsWith(CleanupStagingPrefix, StringComparison.OrdinalIgnoreCase) ||
            segment.Length != CleanupStagingPrefix.Length + 32)
            return false;
        foreach (var ch in segment.AsSpan(CleanupStagingPrefix.Length))
        {
            if (!char.IsAsciiHexDigit(ch))
                return false;
        }
        return true;
    }

    private bool IsProtectedIgnoringCleanupStaging(string path) =>
        IsSystemVolumePath(path) || protectedPaths.Any(prefix => Contains(prefix, path));

    private static bool IsSystemVolumePath(string path)
    {
        var drive = Path.GetPathRoot(path)!;
        var first = path[drive.Length..].Split('\\', 2)[0];
        return first.Equals("$Recycle.Bin", StringComparison.OrdinalIgnoreCase) ||
            first.Equals("System Volume Information", StringComparison.OrdinalIgnoreCase) ||
            first.Equals("Recovery", StringComparison.OrdinalIgnoreCase) ||
            first.Equals("Boot", StringComparison.OrdinalIgnoreCase) ||
            first.Equals("EFI", StringComparison.OrdinalIgnoreCase) ||
            first.Equals("$WinREAgent", StringComparison.OrdinalIgnoreCase);
    }

    private static string Canonicalize(string path)
    {
        // Accept drive paths only. Exclude namespaces, UNC, streams and Win32-normalized names.
        if (string.IsNullOrWhiteSpace(path) || path.Length < 3 || path[1] != ':' || path[2] != '\\' ||
            !char.IsAsciiLetter(path[0]) || path.AsSpan(2).Contains(':') || path.Contains('/') ||
            path[3..].Split('\\', StringSplitOptions.RemoveEmptyEntries)
                .Any(part => part.EndsWith('.') || part.EndsWith(' ') || part.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0))
            throw new ObservationException(ObservationFailure.UnsafePath);
        try { return Path.TrimEndingDirectorySeparator(Path.GetFullPath(path)); }
        catch (Exception exception) when (exception is ArgumentException or NotSupportedException or PathTooLongException)
        {
            throw new ObservationException(ObservationFailure.UnsafePath);
        }
    }

    private HandleChain OpenDirectory(string root, string path, string? identity, bool list = false,
        bool allowCleanupStaging = false, uint leafAccess = 0)
    {
        path = Canonicalize(path);
        var blocked = allowCleanupStaging ? IsProtectedIgnoringCleanupStaging(path) : IsProtected(path);
        if (!Contains(root, path) || blocked)
            throw new ObservationException(ObservationFailure.UnsafePath);

        var chain = new HandleChain();
        try
        {
            var drive = Path.GetPathRoot(path)!;
            if (GetDriveType(drive) is not (2 or 3))
                throw new ObservationException(ObservationFailure.Unavailable);
            var volume = CreateFile(drive, ReadAttributes, 3, IntPtr.Zero, 3, DirectoryFlags, IntPtr.Zero);
            chain.Handles.Add(CheckHandle(volume, drive, directory: true));
            var current = drive;
            foreach (var segment in path[drive.Length..].Split('\\', StringSplitOptions.RemoveEmptyEntries))
            {
                current = Path.Combine(current, segment);
                var isLeaf = string.Equals(current, path, StringComparison.OrdinalIgnoreCase);
                var access = ReadAttributes | (list && isLeaf ? FileListDirectory : 0u) | (isLeaf ? leafAccess : 0u);
                chain.Handles.Add(OpenRelative(chain.Current, segment, current, access, share: 3, directory: true));
                if (identity is not null && string.Equals(current, root, StringComparison.OrdinalIgnoreCase) &&
                    !string.Equals(identity, ReadIdentity(chain.Current), StringComparison.Ordinal))
                    throw new ObservationException(ObservationFailure.UnsafePath);
            }
            return chain;
        }
        catch
        {
            chain.Dispose();
            throw;
        }
    }

    private static unsafe SafeFileHandle OpenRelative(SafeFileHandle parent, string name, string path,
        uint access, uint share, bool directory)
    {
        if (name.Length is < 1 or > 255 || name is "." or ".." || name.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0)
            throw new ObservationException(ObservationFailure.UnsafePath);
        fixed (char* buffer = name)
        {
            var unicode = new UnicodeName { Length = (ushort)(name.Length * 2), MaximumLength = (ushort)(name.Length * 2), Buffer = buffer };
            var attributes = new ObjectAttributes
            {
                Length = (uint)sizeof(ObjectAttributes), Root = parent.DangerousGetHandle(), Name = &unicode,
                Flags = 0x1040 // OBJ_CASE_INSENSITIVE | OBJ_DONT_REPARSE
            };
            // One component relative to a verified, pinned parent; the final component is
            // opened without following a reparse point and validated on the returned handle.
            var status = NtCreateFile(out var handle, access | 0x00100000, &attributes,
                out _, IntPtr.Zero, 0, share, 1, 0x00200020, IntPtr.Zero, 0);
            GC.KeepAlive(parent);
            if (status < 0)
            {
                handle.Dispose();
                if (unchecked((uint)status) == 0xc000050b)
                    throw new ObservationException(ObservationFailure.UnsafePath);
                throw Error((int)RtlNtStatusToDosError(status));
            }
            return CheckHandle(handle, path, directory);
        }
    }

    private static unsafe SafeFileHandle CheckHandle(SafeFileHandle handle, string path, bool directory)
    {
        if (handle.IsInvalid)
        {
            var error = Marshal.GetLastPInvokeError();
            handle.Dispose();
            throw Error(error);
        }

        try
        {
            if (!GetFileInformationByHandle(handle, out var info))
                throw Error(Marshal.GetLastPInvokeError());
            if ((info.Attributes & ReparseAttribute) != 0 ||
                ((info.Attributes & DirectoryAttribute) != 0) != directory)
                throw new ObservationException(ObservationFailure.UnsafePath);

            // Denying delete sharing keeps each independently checked ancestor in place.
            var buffer = new char[path.Length + 260];
            fixed (char* name = buffer)
            {
                var length = GetFinalPathNameByHandle(handle, name, (uint)buffer.Length, 0);
                if (length == 0)
                    throw Error(Marshal.GetLastPInvokeError());
                if (length >= buffer.Length ||
                    !buffer.AsSpan(0, (int)length).Equals((@"\\?\" + path).AsSpan(), StringComparison.OrdinalIgnoreCase))
                    throw new ObservationException(ObservationFailure.UnsafePath);
            }
            return handle;
        }
        catch
        {
            handle.Dispose();
            throw;
        }
    }

    private static ObservationException Error(int error) => new(error switch
    {
        2 or 3 => ObservationFailure.Missing,
        5 or 65 or 1314 => ObservationFailure.PermissionDenied,
        32 or 33 => ObservationFailure.Locked,
        1 or 17 or 50 => ObservationFailure.Unsupported,
        80 or 183 => ObservationFailure.DestinationOccupied,
        _ => ObservationFailure.Unavailable
    });

    internal sealed class HandleChain : IDisposable
    {
        public List<SafeFileHandle> Handles { get; } = [];
        public SafeFileHandle Current => Handles[^1];
        public void Dispose()
        {
            for (var index = Handles.Count - 1; index >= 0; index--)
                Handles[index].Dispose();
        }
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct NativeTime
    {
        public uint Low, High;
        public readonly long Value => ((long)High << 32) | Low;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct FileMetadata
    {
        public uint Attributes;
        public NativeTime Created, Accessed, Modified;
        public uint Volume, SizeHigh, SizeLow, Links, FileIndexHigh, FileIndexLow;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct NativeFileId
    {
        public ulong Volume, FileIdLow, FileIdHigh;
    }

    [StructLayout(LayoutKind.Sequential)]
    private unsafe struct UnicodeName
    {
        public ushort Length, MaximumLength;
        public char* Buffer;
    }

    [StructLayout(LayoutKind.Sequential)]
    private unsafe struct ObjectAttributes
    {
        public uint Length;
        public IntPtr Root;
        public UnicodeName* Name;
        public uint Flags;
        public IntPtr SecurityDescriptor, SecurityQualityOfService;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct IoStatusBlock
    {
        public IntPtr Status, Information;
    }

    [DllImport("ntdll.dll", ExactSpelling = true)]
    private static extern unsafe int NtCreateFile(out SafeFileHandle handle, uint access,
        ObjectAttributes* attributes, out IoStatusBlock status, IntPtr allocationSize, uint fileAttributes,
        uint share, uint disposition, uint options, IntPtr eaBuffer, uint eaLength);

    [DllImport("ntdll.dll", ExactSpelling = true)]
    private static extern uint RtlNtStatusToDosError(int status);

    [DllImport("kernel32.dll", EntryPoint = "GetDriveTypeW", CharSet = CharSet.Unicode)]
    private static extern uint GetDriveType(string root);

    [DllImport("kernel32.dll", EntryPoint = "GetFileInformationByHandleEx", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool ReadDirectory(SafeFileHandle handle, int infoClass, [Out] byte[] buffer, uint size);

    [DllImport("kernel32.dll", EntryPoint = "CreateFileW", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern SafeFileHandle CreateFile(string path, uint access, uint share, IntPtr security,
        uint disposition, uint flags, IntPtr template);

    [DllImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool GetFileInformationByHandle(SafeFileHandle handle, out FileMetadata metadata);

    [DllImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool GetFileInformationByHandleEx(SafeFileHandle handle, int infoClass, out NativeFileId id, uint size);

    [DllImport("kernel32.dll", EntryPoint = "GetFinalPathNameByHandleW", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern unsafe uint GetFinalPathNameByHandle(SafeFileHandle handle, char* path, uint length, uint flags);
}
