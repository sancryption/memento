using System.Security.Cryptography;
using System.Text;
using Memento.Core.Abstractions;

namespace Memento.Platform.Windows;

public sealed class WindowsLocalProtection : ILocalSecretProtection
{
    private static ReadOnlySpan<byte> Purpose => "Memento.Windows.Detection.v1"u8;

    public byte[] Protect(string value)
    {
        var bytes = Encoding.UTF8.GetBytes(value);
        try { return ProtectedData.Protect(bytes, Purpose.ToArray(), DataProtectionScope.CurrentUser); }
        finally { CryptographicOperations.ZeroMemory(bytes); }
    }

    public string Unprotect(byte[] value)
    {
        var bytes = ProtectedData.Unprotect(value, Purpose.ToArray(), DataProtectionScope.CurrentUser);
        try { return Encoding.UTF8.GetString(bytes); }
        finally { CryptographicOperations.ZeroMemory(bytes); }
    }
}
