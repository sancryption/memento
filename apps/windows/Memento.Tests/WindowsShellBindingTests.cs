using System.Runtime.InteropServices;
using Xunit;

namespace Memento.Tests;

public sealed class WindowsShellBindingTests
{
    [Fact]
    public async Task RecoverableShellDeleteCannotRunWhileTheValidatedPathIsPinned()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"shell-binding-{Guid.NewGuid():N}"));
        var path = Path.Combine(fixture.FullName, "fixture.jpg");
        File.WriteAllText(path, "synthetic Windows Shell fixture");
        var result = new TaskCompletionSource<(int HResult, bool Aborted)>(TaskCreationOptions.RunContinuationsAsynchronously);
        try
        {
            var apartment = new Thread(() =>
            {
                try { result.SetResult(TryRecyclePinnedFile(path)); }
                catch (Exception exception) { result.SetException(exception); }
            }) { IsBackground = true };
            apartment.SetApartmentState(ApartmentState.STA);
            apartment.Start();
            var (hresult, aborted) = await result.Task.WaitAsync(TimeSpan.FromSeconds(30));
            Assert.True(hresult < 0 || aborted);
            Assert.Equal("synthetic Windows Shell fixture", File.ReadAllText(path));
        }
        finally
        {
            if (result.Task.IsCompleted)
            {
                File.Delete(path);
                fixture.Delete();
            }
        }
    }

    [Fact]
    public void AllowingDeleteSharingLeavesTheOriginalShellPathReplaceable()
    {
        var fixture = Directory.CreateDirectory(Path.Combine(AppContext.BaseDirectory, $"shell-sharing-{Guid.NewGuid():N}"));
        var original = Path.Combine(fixture.FullName, "fixture.jpg");
        var moved = Path.Combine(fixture.FullName, "moved.jpg");
        try
        {
            File.WriteAllText(original, "selected identity");
            using var handle = new FileStream(original, FileMode.Open, FileAccess.Read, FileShare.Read | FileShare.Delete);
            File.Move(original, moved);
            File.WriteAllText(original, "replacement identity");
            using var selected = new StreamReader(handle, leaveOpen: true);
            Assert.Equal("selected identity", selected.ReadToEnd());
            Assert.Equal("replacement identity", File.ReadAllText(original));
        }
        finally
        {
            File.Delete(original);
            File.Delete(moved);
            fixture.Delete();
        }
    }

    private static (int HResult, bool Aborted) TryRecyclePinnedFile(string path)
    {
        var shellItemId = new Guid("43826D1E-E718-42EE-BC55-A1E261C37BFE");
        Marshal.ThrowExceptionForHR(SHCreateItemFromParsingName(path, IntPtr.Zero, in shellItemId, out var item));
        try
        {
            var fileOperationId = new Guid("3AD05575-8857-4850-9277-11B85BDB8E09");
            var operation = (IFileOperation)Activator.CreateInstance(Type.GetTypeFromCLSID(fileOperationId, throwOnError: true)!)!;
            try
            {
                const uint silent = 0x00000004;
                const uint noErrorUi = 0x00000400;
                const uint recycleOnDelete = 0x00080000;
                const uint earlyFailure = 0x00100000;
                Marshal.ThrowExceptionForHR(operation.SetOperationFlags(silent | noErrorUi | recycleOnDelete | earlyFailure));
                Marshal.ThrowExceptionForHR(operation.DeleteItem(item, IntPtr.Zero));
                // The production identity check also denies delete sharing. A Shell item
                // queued before the lock still cannot use the held handle to recycle it.
                using var pinned = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read);
                var status = operation.PerformOperations();
                Marshal.ThrowExceptionForHR(operation.GetAnyOperationsAborted(out var aborted));
                return (status, aborted);
            }
            finally { Marshal.FinalReleaseComObject(operation); }
        }
        finally { Marshal.Release(item); }
    }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode, ExactSpelling = true)]
    private static extern int SHCreateItemFromParsingName(string path, IntPtr bindContext, in Guid interfaceId, out IntPtr item);

    [ComImport]
    [Guid("947AAB5F-0A5C-4C13-B4D6-4BF7836FC9F8")]
    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IFileOperation
    {
        [PreserveSig] int Advise(IntPtr sink, out uint cookie);
        [PreserveSig] int Unadvise(uint cookie);
        [PreserveSig] int SetOperationFlags(uint flags);
        [PreserveSig] int SetProgressMessage([MarshalAs(UnmanagedType.LPWStr)] string message);
        [PreserveSig] int SetProgressDialog(IntPtr dialog);
        [PreserveSig] int SetProperties(IntPtr properties);
        [PreserveSig] int SetOwnerWindow(IntPtr hwnd);
        [PreserveSig] int ApplyPropertiesToItem(IntPtr item);
        [PreserveSig] int ApplyPropertiesToItems(IntPtr items);
        [PreserveSig] int RenameItem(IntPtr item, [MarshalAs(UnmanagedType.LPWStr)] string name, IntPtr sink);
        [PreserveSig] int RenameItems(IntPtr items, [MarshalAs(UnmanagedType.LPWStr)] string name);
        [PreserveSig] int MoveItem(IntPtr item, IntPtr destination, [MarshalAs(UnmanagedType.LPWStr)] string name, IntPtr sink);
        [PreserveSig] int MoveItems(IntPtr items, IntPtr destination);
        [PreserveSig] int CopyItem(IntPtr item, IntPtr destination, [MarshalAs(UnmanagedType.LPWStr)] string name, IntPtr sink);
        [PreserveSig] int CopyItems(IntPtr items, IntPtr destination);
        [PreserveSig] int DeleteItem(IntPtr item, IntPtr sink);
        [PreserveSig] int DeleteItems(IntPtr items);
        [PreserveSig] int NewItem(IntPtr destination, uint attributes, [MarshalAs(UnmanagedType.LPWStr)] string name,
            [MarshalAs(UnmanagedType.LPWStr)] string template, IntPtr sink);
        [PreserveSig] int PerformOperations();
        [PreserveSig] int GetAnyOperationsAborted([MarshalAs(UnmanagedType.Bool)] out bool aborted);
    }
}
