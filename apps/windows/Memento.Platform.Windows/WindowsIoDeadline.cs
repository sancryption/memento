using System.Runtime.InteropServices;
using Memento.Core.Abstractions;
using Microsoft.Win32.SafeHandles;

namespace Memento.Platform.Windows;

internal static class WindowsIoDeadline
{
    internal static T Invoke<T>(Func<T> operation, CancellationToken cancellationToken)
    {
        cancellationToken.ThrowIfCancellationRequested();
        using var thread = OpenThread(1, false, GetCurrentThreadId()); // THREAD_TERMINATE for cancellation
        if (thread.IsInvalid)
            throw new ObservationException(ObservationFailure.Unavailable);
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
        timeout.CancelAfter(TimeSpan.FromSeconds(5));
        using var registration = timeout.Token.UnsafeRegister(_ => CancelSynchronousIo(thread), null);
        T result;
        try { result = operation(); }
        catch (ObservationException) when (timeout.IsCancellationRequested)
        {
            cancellationToken.ThrowIfCancellationRequested();
            throw new ObservationException(ObservationFailure.TimedOut);
        }
        // Dispose waits for any callback already running. It must never cancel a later
        // operation on this pooled thread after the caller resumes.
        registration.Dispose();
        if (!timeout.IsCancellationRequested)
            return result;
        (result as IDisposable)?.Dispose();
        cancellationToken.ThrowIfCancellationRequested();
        throw new ObservationException(ObservationFailure.TimedOut);
    }

    [DllImport("kernel32.dll")]
    private static extern uint GetCurrentThreadId();

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern SafeWaitHandle OpenThread(uint access, [MarshalAs(UnmanagedType.Bool)] bool inherit, uint id);

    [DllImport("kernel32.dll", SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool CancelSynchronousIo(SafeWaitHandle thread);
}
