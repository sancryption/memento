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
    private VerifiedWindowsCleanupCommand(SignedDeviceCommandDto command, string hash, DateTimeOffset expiresAt,
        DateTimeOffset? recentAuthAt)
    {
        Command = command;
        Hash = hash;
        ExpiresAt = expiresAt;
        RecentAuthAt = recentAuthAt;
    }

    public SignedDeviceCommandDto Command { get; }
    public string Hash { get; }
    public DateTimeOffset ExpiresAt { get; }
    public DateTimeOffset? RecentAuthAt { get; }

    public static VerifiedWindowsCleanupCommand Verify(SignedDeviceCommandDto command, string deviceId,
        string trustedKeyId, Ed25519PublicKeyParameters trustedPublicKey)
    {
        if (command.deviceId != deviceId || command.keyId != trustedKeyId ||
            trustedKeyId.Length is < 1 or > 128 || trustedKeyId.Any(c => !char.IsAsciiLetterOrDigit(c) && c is not ('.' or '-' or '_')) ||
            !IsCanonicalId(command.commandId) || !IsCanonicalId(command.deviceId) ||
            !IsCanonicalId(command.confirmationId) || !IsCanonicalId(command.itemId) ||
            command.expectedVersion < 1 || command.status != "DELIVERED" ||
            !DateTimeOffset.TryParseExact(command.expiresAt, "yyyy-MM-dd'T'HH:mm:ss.fff'Z'", CultureInfo.InvariantCulture,
                DateTimeStyles.AssumeUniversal, out var expiresAt) ||
            command.signature is not { Length: 86 })
            throw new IOException("INVALID_CLEANUP_COMMAND");

        string canonicalText;
        DateTimeOffset? recentAuthAt = null;
        switch (command.type)
        {
            case "TRASH":
                if (command.expectedObservationVersion is null or < 1 ||
                    command.sourceOperationId is not null || command.recentAuthAt is not null)
                    throw new IOException("INVALID_CLEANUP_COMMAND");
                canonicalText = string.Join('\n',
                    "memento-windows-cleanup-command-v1", command.commandId, command.deviceId, command.confirmationId,
                    command.itemId, command.expectedVersion.ToString(CultureInfo.InvariantCulture),
                    command.expectedObservationVersion.Value.ToString(CultureInfo.InvariantCulture),
                    command.type, command.expiresAt, command.keyId);
                break;

            case "RESTORE":
                if (command.sourceOperationId is null || !IsCanonicalId(command.sourceOperationId) ||
                    command.expectedObservationVersion is not null || command.recentAuthAt is not null)
                    throw new IOException("INVALID_CLEANUP_COMMAND");
                canonicalText = string.Join('\n',
                    "memento-windows-restore-command-v1", command.commandId, command.deviceId, command.confirmationId,
                    command.itemId, command.sourceOperationId,
                    command.expectedVersion.ToString(CultureInfo.InvariantCulture),
                    command.type, command.expiresAt, command.keyId);
                break;

            case "PERMANENT_DELETE":
                if (command.sourceOperationId is null || !IsCanonicalId(command.sourceOperationId) ||
                    command.expectedObservationVersion is not null ||
                    command.recentAuthAt is null ||
                    !DateTimeOffset.TryParseExact(command.recentAuthAt, "yyyy-MM-dd'T'HH:mm:ss.fff'Z'",
                        CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var parsedRecentAuth))
                    throw new IOException("INVALID_CLEANUP_COMMAND");
                recentAuthAt = parsedRecentAuth;
                canonicalText = string.Join('\n',
                    "memento-windows-permanent-delete-command-v1", command.commandId, command.deviceId, command.confirmationId,
                    command.itemId, command.sourceOperationId,
                    command.expectedVersion.ToString(CultureInfo.InvariantCulture),
                    command.recentAuthAt, command.type, command.expiresAt, command.keyId);
                break;

            default:
                throw new IOException("INVALID_CLEANUP_COMMAND");
        }

        byte[] signature;
        try { signature = Base64Url.DecodeFromChars(command.signature); }
        catch (FormatException) { throw new IOException("INVALID_CLEANUP_SIGNATURE"); }
        if (signature.Length != 64 || PhaseFourSigning.Encode(signature) != command.signature)
            throw new IOException("INVALID_CLEANUP_SIGNATURE");
        var canonical = Encoding.UTF8.GetBytes(canonicalText);
        var verifier = new Ed25519Signer();
        verifier.Init(false, trustedPublicKey);
        verifier.BlockUpdate(canonical, 0, canonical.Length);
        if (!verifier.VerifySignature(signature))
            throw new IOException("INVALID_CLEANUP_SIGNATURE");
        return new VerifiedWindowsCleanupCommand(command, Convert.ToHexString(SHA256.HashData(canonical)),
            expiresAt, recentAuthAt);
    }

    private static bool IsCanonicalId(string id) =>
        Guid.TryParseExact(id, "D", out var parsed) && parsed != Guid.Empty && parsed.ToString("D") == id;
}
