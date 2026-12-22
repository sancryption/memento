using System.Runtime.InteropServices;

namespace Memento.Platform.Windows;

internal sealed class ShellRecycleException(string message, string? rawReceiptPath, int? deleteHResult,
    bool postDeleteInvoked, Exception? inner = null, int? operationHResult = null, bool aborted = false,
    bool preDeleteInvoked = false, uint? preDeleteFlags = null) : IOException(message, inner)
{
    public string? RawReceiptPath { get; } = rawReceiptPath;
    public int? DeleteHResult { get; } = deleteHResult;
    public bool PostDeleteInvoked { get; } = postDeleteInvoked;
    public int? OperationHResult { get; } = operationHResult;
    public bool Aborted { get; } = aborted;
    public bool PreDeleteInvoked { get; } = preDeleteInvoked;
    public uint? PreDeleteFlags { get; } = preDeleteFlags;
}

internal static class WindowsShellRecycle
{
    public static Task<string> RecycleAsync(string path, Action verifyStagedLink, Action<string> captureReceipt,
        CancellationToken cancellationToken) =>
        RecycleAsync(path, verifyStagedLink, _ => { }, captureReceipt, cancellationToken);

    public static Task<string> RecycleAsync(string path, Action verifyStagedLink, Action<string> captureRawReceipt,
        Action<string> verifyReceipt, CancellationToken cancellationToken)
    {
        cancellationToken.ThrowIfCancellationRequested();
        var completion = new TaskCompletionSource<string>(TaskCreationOptions.RunContinuationsAsynchronously);
        var apartment = new Thread(() =>
        {
            try { completion.SetResult(Recycle(path, verifyStagedLink, captureRawReceipt, verifyReceipt, cancellationToken)); }
            catch (OperationCanceledException) when (cancellationToken.IsCancellationRequested)
            {
                completion.SetCanceled(cancellationToken);
            }
            catch (Exception exception) { completion.SetException(exception); }
        }) { IsBackground = true };
        apartment.SetApartmentState(ApartmentState.STA);
        apartment.Start();
        return completion.Task;
    }

    private static string Recycle(string path, Action verifyStagedLink, Action<string> captureRawReceipt,
        Action<string> verifyReceipt, CancellationToken cancellationToken)
    {
        var iid = typeof(IShellItem).GUID;
        Marshal.ThrowExceptionForHR(SHCreateItemFromParsingName(path, IntPtr.Zero, in iid, out var source));
        try
        {
            var type = Type.GetTypeFromCLSID(new Guid("3AD05575-8857-4850-9277-11B85BDB8E09"), throwOnError: true)!;
            var operation = (IFileOperation)Activator.CreateInstance(type)!;
            try
            {
                const uint silent = 0x00000004;              // FOF_SILENT
                const uint noConfirmation = 0x00000010;      // FOF_NOCONFIRMATION
                const uint allowUndo = 0x00000040;           // FOF_ALLOWUNDO
                const uint noErrorUi = 0x00000400;           // FOF_NOERRORUI
                const uint noConnectedElements = 0x00002000; // FOF_NOCONNECTEDELEMENTS
                const uint recycleOnDelete = 0x00080000;     // FOFX_RECYCLEONDELETE
                const uint earlyFailure = 0x00100000;        // FOFX_EARLYFAILURE
                Marshal.ThrowExceptionForHR(operation.SetOperationFlags(
                    silent | noConfirmation | allowUndo | noErrorUi | noConnectedElements |
                    recycleOnDelete | earlyFailure));
                var sink = new RecycleProgress(path, verifyStagedLink, captureRawReceipt, verifyReceipt, cancellationToken);
                var sinkPointer = Marshal.GetComInterfaceForObject(sink, typeof(IFileOperationProgressSink));
                try
                {
                    Marshal.ThrowExceptionForHR(operation.DeleteItem(source, sinkPointer));
                    cancellationToken.ThrowIfCancellationRequested();
                    var status = operation.PerformOperations();
                    Marshal.ThrowExceptionForHR(operation.GetAnyOperationsAborted(out var aborted));
                    if (sink.Error is { } error)
                        throw new ShellRecycleException("RECYCLE_RECEIPT_REJECTED", sink.RawReceiptPath,
                            sink.DeleteHResult, sink.PostDeleteInvoked, error, status, aborted,
                            sink.PreDeleteInvoked, sink.PreDeleteFlags);
                    if (sink.PostDeleteInvoked && sink.DeleteHResult == 0 && sink.ReceiptPath is null)
                        throw new ShellRecycleException("RECYCLE_MISSING_RECEIPT", sink.RawReceiptPath,
                            sink.DeleteHResult, sink.PostDeleteInvoked, null, status, aborted,
                            sink.PreDeleteInvoked, sink.PreDeleteFlags);
                    const int copyEngineDontProcessChildren = 0x00270008;
                    if ((status != 0 && !(status == copyEngineDontProcessChildren &&
                        sink.PostDeleteInvoked && sink.ReceiptPath is not null && !aborted)) ||
                        aborted || sink.ReceiptPath is null)
                        throw new ShellRecycleException(
                            $"RECYCLE_UNAVAILABLE(hr=0x{status:X8},aborted={aborted},pre={sink.PreDeleteInvoked},preFlags=0x{sink.PreDeleteFlags:X},post={sink.PostDeleteInvoked},delHr=0x{sink.DeleteHResult:X8})",
                            sink.RawReceiptPath, sink.DeleteHResult, sink.PostDeleteInvoked, null, status, aborted,
                            sink.PreDeleteInvoked, sink.PreDeleteFlags);
                    return sink.ReceiptPath;
                }
                finally { Marshal.Release(sinkPointer); }
            }
            finally { Marshal.FinalReleaseComObject(operation); }
        }
        finally { Marshal.Release(source); }
    }

    private static string? FilePath(IntPtr item)
    {
        var shellItem = (IShellItem)Marshal.GetObjectForIUnknown(item);
        try
        {
            const uint fileSystemPath = 0x80058000;
            if (shellItem.GetDisplayName(fileSystemPath, out var name) != 0)
                return null;
            try { return Marshal.PtrToStringUni(name); }
            finally { Marshal.FreeCoTaskMem(name); }
        }
        finally { Marshal.ReleaseComObject(shellItem); }
    }

    [ComVisible(true)]
    [ClassInterface(ClassInterfaceType.None)]
    private sealed class RecycleProgress(string path, Action verifyStagedLink, Action<string> captureRawReceipt,
        Action<string> verifyReceipt, CancellationToken cancellationToken) : IFileOperationProgressSink
    {
        private const int Abort = unchecked((int)0x80004004);
        public string? RawReceiptPath { get; private set; }
        public string? ReceiptPath { get; private set; }
        public int? DeleteHResult { get; private set; }
        public bool PostDeleteInvoked { get; private set; }
        public bool PreDeleteInvoked { get; private set; }
        public uint? PreDeleteFlags { get; private set; }
        public Exception? Error { get; private set; }

        public int PreDeleteItem(uint flags, IntPtr item)
        {
            const uint recycleIfPossible = 0x80; // TSF_DELETE_RECYCLE_IF_POSSIBLE
            PreDeleteInvoked = true;
            PreDeleteFlags = flags;
            try
            {
                if (cancellationToken.IsCancellationRequested || (flags & recycleIfPossible) == 0 ||
                    item == IntPtr.Zero || !string.Equals(path, FilePath(item), StringComparison.OrdinalIgnoreCase))
                    return Abort;
                verifyStagedLink();
                return 0;
            }
            catch (Exception exception) { Error = exception; return Abort; }
        }

        public int PostDeleteItem(uint flags, IntPtr item, int result, IntPtr recycled)
        {
            // NOTE: Returning Abort (E_ABORT) from PostDeleteItem does NOT undo a recycle
            // that Shell already performed. It only aborts any subsequent queued operations
            // and marks GetAnyOperationsAborted = true. Persist raw receipt evidence first
            // so callers and recovery always know whether Shell produced a Recycle Bin item.
            const int copyEngineDontProcessChildren = 0x00270008;
            PostDeleteInvoked = true;
            DeleteHResult = result;
            try
            {
                if (recycled != IntPtr.Zero && FilePath(recycled) is { } candidate)
                {
                    RawReceiptPath = candidate;
                    captureRawReceipt(candidate);
                }
                if (result != 0 && result != copyEngineDontProcessChildren)
                    return Abort;
                if (RawReceiptPath is null || ReceiptPath is not null)
                    return Abort;
                verifyReceipt(RawReceiptPath);
                ReceiptPath = RawReceiptPath;
                return 0;
            }
            catch (Exception exception) { Error = exception; return Abort; }
        }

        public int StartOperations() => 0;
        public int FinishOperations(int result) => 0;
        public int PreRenameItem(uint flags, IntPtr item, IntPtr name) => Abort;
        public int PostRenameItem(uint flags, IntPtr item, IntPtr name, int result, IntPtr target) => Abort;
        public int PreMoveItem(uint flags, IntPtr item, IntPtr destination, IntPtr name) => Abort;
        public int PostMoveItem(uint flags, IntPtr item, IntPtr destination, IntPtr name, int result, IntPtr target) => Abort;
        public int PreCopyItem(uint flags, IntPtr item, IntPtr destination, IntPtr name) => Abort;
        public int PostCopyItem(uint flags, IntPtr item, IntPtr destination, IntPtr name, int result, IntPtr target) => Abort;
        public int PreNewItem(uint flags, IntPtr destination, IntPtr name) => Abort;
        public int PostNewItem(uint flags, IntPtr destination, IntPtr name, IntPtr template, uint attributes, int result, IntPtr target) => Abort;
        public int UpdateProgress(uint total, uint completed) => 0;
        public int ResetTimer() => 0;
        public int PauseTimer() => 0;
        public int ResumeTimer() => 0;
    }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode, ExactSpelling = true)]
    private static extern int SHCreateItemFromParsingName(string path, IntPtr bindContext, in Guid interfaceId, out IntPtr item);

    [ComImport, Guid("43826D1E-E718-42EE-BC55-A1E261C37BFE"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IShellItem
    {
        [PreserveSig] int BindToHandler(IntPtr context, in Guid handler, in Guid iid, out IntPtr result);
        [PreserveSig] int GetParent(out IntPtr parent);
        [PreserveSig] int GetDisplayName(uint format, out IntPtr name);
        [PreserveSig] int GetAttributes(uint mask, out uint attributes);
        [PreserveSig] int Compare(IntPtr other, uint hint, out int order);
    }

    [ComImport, Guid("04B0F1A7-9490-44BC-96E1-4296A31252E2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IFileOperationProgressSink
    {
        [PreserveSig] int StartOperations();
        [PreserveSig] int FinishOperations(int result);
        [PreserveSig] int PreRenameItem(uint flags, IntPtr item, IntPtr name);
        [PreserveSig] int PostRenameItem(uint flags, IntPtr item, IntPtr name, int result, IntPtr target);
        [PreserveSig] int PreMoveItem(uint flags, IntPtr item, IntPtr destination, IntPtr name);
        [PreserveSig] int PostMoveItem(uint flags, IntPtr item, IntPtr destination, IntPtr name, int result, IntPtr target);
        [PreserveSig] int PreCopyItem(uint flags, IntPtr item, IntPtr destination, IntPtr name);
        [PreserveSig] int PostCopyItem(uint flags, IntPtr item, IntPtr destination, IntPtr name, int result, IntPtr target);
        [PreserveSig] int PreDeleteItem(uint flags, IntPtr item);
        [PreserveSig] int PostDeleteItem(uint flags, IntPtr item, int result, IntPtr recycled);
        [PreserveSig] int PreNewItem(uint flags, IntPtr destination, IntPtr name);
        [PreserveSig] int PostNewItem(uint flags, IntPtr destination, IntPtr name, IntPtr template, uint attributes, int result, IntPtr target);
        [PreserveSig] int UpdateProgress(uint total, uint completed);
        [PreserveSig] int ResetTimer();
        [PreserveSig] int PauseTimer();
        [PreserveSig] int ResumeTimer();
    }

    [ComImport, Guid("947AAB5F-0A5C-4C13-B4D6-4BF7836FC9F8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IFileOperation
    {
        [PreserveSig] int Advise(IntPtr sink, out uint cookie);
        [PreserveSig] int Unadvise(uint cookie);
        [PreserveSig] int SetOperationFlags(uint flags);
        [PreserveSig] int SetProgressMessage(IntPtr message);
        [PreserveSig] int SetProgressDialog(IntPtr dialog);
        [PreserveSig] int SetProperties(IntPtr properties);
        [PreserveSig] int SetOwnerWindow(IntPtr hwnd);
        [PreserveSig] int ApplyPropertiesToItem(IntPtr item);
        [PreserveSig] int ApplyPropertiesToItems(IntPtr items);
        [PreserveSig] int RenameItem(IntPtr item, IntPtr name, IntPtr sink);
        [PreserveSig] int RenameItems(IntPtr items, IntPtr name);
        [PreserveSig] int MoveItem(IntPtr item, IntPtr destination, IntPtr name, IntPtr sink);
        [PreserveSig] int MoveItems(IntPtr items, IntPtr destination);
        [PreserveSig] int CopyItem(IntPtr item, IntPtr destination, IntPtr name, IntPtr sink);
        [PreserveSig] int CopyItems(IntPtr items, IntPtr destination);
        [PreserveSig] int DeleteItem(IntPtr item, IntPtr sink);
        [PreserveSig] int DeleteItems(IntPtr items);
        [PreserveSig] int NewItem(IntPtr destination, uint attributes, IntPtr name, IntPtr template, IntPtr sink);
        [PreserveSig] int PerformOperations();
        [PreserveSig] int GetAnyOperationsAborted([MarshalAs(UnmanagedType.Bool)] out bool aborted);
    }
}
