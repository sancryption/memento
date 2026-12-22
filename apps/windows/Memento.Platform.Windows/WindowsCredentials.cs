using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text.Json;

namespace Memento.Platform.Windows;

public sealed class WindowsCredentials(string target)
{
    public T? Read<T>() where T : class
    {
        if (!CredRead(target, 1, 0, out var pointer))
        {
            if (Marshal.GetLastPInvokeError() == 1168)
                return null;
            throw new IOException("CREDENTIAL_READ_FAILED");
        }
        try
        {
            var credential = Marshal.PtrToStructure<NativeCredential>(pointer);
            if (credential.BlobSize is 0 or > 2560)
                throw new IOException("INVALID_DEVICE_CREDENTIAL");
            var bytes = new byte[credential.BlobSize];
            try
            {
                Marshal.Copy(credential.Blob, bytes, 0, bytes.Length);
                return JsonSerializer.Deserialize<T>(bytes) ?? throw new IOException("INVALID_DEVICE_CREDENTIAL");
            }
            finally { CryptographicOperations.ZeroMemory(bytes); }
        }
        finally { CredFree(pointer); }
    }

    public unsafe void Write<T>(T value) where T : class
    {
        var bytes = JsonSerializer.SerializeToUtf8Bytes(value);
        try
        {
            if (bytes.Length > 2560)
                throw new IOException("DEVICE_CREDENTIAL_TOO_LARGE");
            fixed (byte* buffer = bytes)
            {
                var credential = new NativeCredential
                {
                    Type = 1, Target = target, Persist = 2, Blob = (IntPtr)buffer, BlobSize = (uint)bytes.Length
                };
                if (!CredWrite(ref credential, 0))
                    throw new IOException("CREDENTIAL_WRITE_FAILED");
            }
        }
        finally { CryptographicOperations.ZeroMemory(bytes); }
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct NativeCredential
    {
        public uint Flags, Type;
        public string? Target, Comment;
        public System.Runtime.InteropServices.ComTypes.FILETIME LastWritten;
        public uint BlobSize;
        public IntPtr Blob;
        public uint Persist, AttributeCount;
        public IntPtr Attributes;
        public string? TargetAlias, UserName;
    }

    [DllImport("advapi32.dll", EntryPoint = "CredReadW", CharSet = CharSet.Unicode, SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool CredRead(string target, uint type, uint flags, out IntPtr credential);

    [DllImport("advapi32.dll", EntryPoint = "CredWriteW", CharSet = CharSet.Unicode, SetLastError = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool CredWrite(ref NativeCredential credential, uint flags);

    [DllImport("advapi32.dll")]
    private static extern void CredFree(IntPtr credential);
}
