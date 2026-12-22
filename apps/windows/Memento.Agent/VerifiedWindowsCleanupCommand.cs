using System.Buffers.Text;
using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using Memento.Generated;
using Org.BouncyCastle.Crypto.Parameters;
using Org.BouncyCastle.Crypto.Signers;

namespace Memento.Agent;

internal sealed class VerifiedWindowsCleanupCommand
{
    private VerifiedWindowsCleanupCommand(SignedDeviceCommandDto command, string hash, DateTimeOffset expiresAt)
    {
        Command = command;
        Hash = hash;
        ExpiresAt = expiresAt;
    }

    public SignedDeviceCommandDto Command { get; }
    public string Hash { get; }
    public DateTimeOffset ExpiresAt { get; }

    public static VerifiedWindowsCleanupCommand Verify(SignedDeviceCommandDto command, string deviceId,
        string trustedKeyId, Ed25519PublicKeyParameters trustedPublicKey)
    {
        if (command.deviceId != deviceId || command.keyId != trustedKeyId ||
            trustedKeyId.Length is < 1 or > 128 || trustedKeyId.Any(c => !char.IsAsciiLetterOrDigit(c) && c is not ('.' or '-' or '_')) ||
            !IsCanonicalId(command.commandId) || !IsCanonicalId(command.deviceId) ||
            !IsCanonicalId(command.confirmationId) || !IsCanonicalId(command.itemId) ||
            command.expectedVersion < 1 || command.expectedObservationVersion is null or < 1 ||
            command.type != "TRASH" || command.status != "DELIVERED" ||
            !DateTimeOffset.TryParseExact(command.expiresAt, "yyyy-MM-dd'T'HH:mm:ss.fff'Z'", CultureInfo.InvariantCulture,
                DateTimeStyles.AssumeUniversal, out var expiresAt) ||
            command.signature is not { Length: 86 })
            throw new IOException("INVALID_CLEANUP_COMMAND");

        byte[] signature;
        try { signature = Base64Url.DecodeFromChars(command.signature); }
        catch (FormatException) { throw new IOException("INVALID_CLEANUP_SIGNATURE"); }
        if (signature.Length != 64 || PhaseFourSigning.Encode(signature) != command.signature)
            throw new IOException("INVALID_CLEANUP_SIGNATURE");
        var canonical = Encoding.UTF8.GetBytes(string.Join('\n',
            "memento-windows-cleanup-command-v1", command.commandId, command.deviceId, command.confirmationId,
            command.itemId, command.expectedVersion.ToString(CultureInfo.InvariantCulture),
            command.expectedObservationVersion.Value.ToString(CultureInfo.InvariantCulture),
            command.type, command.expiresAt, command.keyId));
        var verifier = new Ed25519Signer();
        verifier.Init(false, trustedPublicKey);
        verifier.BlockUpdate(canonical, 0, canonical.Length);
        if (!verifier.VerifySignature(signature))
            throw new IOException("INVALID_CLEANUP_SIGNATURE");
        return new VerifiedWindowsCleanupCommand(command, Convert.ToHexString(SHA256.HashData(canonical)), expiresAt);
    }

    private static bool IsCanonicalId(string id) =>
        Guid.TryParseExact(id, "D", out var parsed) && parsed != Guid.Empty && parsed.ToString("D") == id;
}
