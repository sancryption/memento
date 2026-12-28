using System.Diagnostics;
using System.Security.Cryptography;
using System.Text;
using Memento.Agent;
using Memento.Data;
using Memento.Generated;
using Memento.Platform.Windows;
using Org.BouncyCastle.Crypto.Parameters;

// Test-only isolated process harness used by WindowsCrashRecoveryTests to exercise
// real TerminateProcess (Process.Kill) crashes at exact Phase 6 operation boundaries.
// Never operates on personal folders or unrelated Recycle Bin entries.
if (args.Length < 6)
{
    Console.Error.WriteLine("Usage: CrashProbe <mode> <dbPath> <root> <originalPath> <scope> <commandId> [killBoundary] [sourceOpId]");
    return 2;
}

var mode = args[0]; // trash | restore | permdelete
var dbPath = Path.GetFullPath(args[1]);
var root = Path.GetFullPath(args[2]);
var originalPath = Path.GetFullPath(args[3]);
var scope = args[4];
var commandId = args[5];
var killBoundary = args.Length > 6 ? args[6] : "";
var sourceOpId = args.Length > 7 ? args[7] : "";

var protection = new WindowsLocalProtection();
var store = new DetectionStore(dbPath, protection);
await store.InitializeAsync(CancellationToken.None);
var windows = new WindowsObservation();
var journal = new WindowsCleanupJournal(store, protection);
var executor = new WindowsCleanupExecutor(journal, windows);

var deviceId = "11111111-1111-4111-8111-111111111111";
var itemId = "22222222-2222-4222-8222-222222222222";
var confirmationId = "33333333-3333-4333-8333-333333333333";
var seed = SHA256.HashData(Encoding.UTF8.GetBytes("memento-crash-probe-synthetic-key-v1"));
var key = new Ed25519PrivateKeyParameters(seed, 0);
var now = DateTimeOffset.UtcNow;
var expiresAt = WindowsCleanupJournal.Timestamp(now.AddMinutes(15));

void MaybeKill(string boundary)
{
    if (string.Equals(boundary, killBoundary, StringComparison.Ordinal))
    {
        Console.Out.WriteLine($"CRASHING_AT:{boundary}");
        Console.Out.Flush();
        Process.GetCurrentProcess().Kill();
    }
}

SignedDeviceCommandDto SignTrash()
{
    const string keyId = "crash-probe-key";
    var cmd = new SignedDeviceCommandDto(commandId, deviceId, confirmationId, itemId, 4, "TRASH",
        expiresAt, keyId, "", "DELIVERED", 5);
    var canonical = Encoding.UTF8.GetBytes(string.Join('\n',
        "memento-windows-cleanup-command-v1", cmd.commandId, cmd.deviceId, cmd.confirmationId,
        cmd.itemId, cmd.expectedVersion, cmd.expectedObservationVersion, cmd.type, cmd.expiresAt, cmd.keyId));
    return cmd with { signature = PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, canonical)) };
}

SignedDeviceCommandDto SignRestore()
{
    const string keyId = "crash-probe-key";
    var cmd = new SignedDeviceCommandDto(commandId, deviceId, confirmationId, itemId, 5, "RESTORE",
        expiresAt, keyId, "", "DELIVERED", sourceOperationId: sourceOpId);
    var canonical = Encoding.UTF8.GetBytes(string.Join('\n',
        "memento-windows-restore-command-v1", cmd.commandId, cmd.deviceId, cmd.confirmationId,
        cmd.itemId, cmd.sourceOperationId, cmd.expectedVersion, cmd.type, cmd.expiresAt, cmd.keyId));
    return cmd with { signature = PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, canonical)) };
}

SignedDeviceCommandDto SignPermanentDelete()
{
    const string keyId = "crash-probe-key";
    var recent = WindowsCleanupJournal.Timestamp(now.AddSeconds(-10));
    var cmd = new SignedDeviceCommandDto(commandId, deviceId, confirmationId, itemId, 5, "PERMANENT_DELETE",
        expiresAt, keyId, "", "DELIVERED", sourceOperationId: sourceOpId, recentAuthAt: recent);
    var canonical = Encoding.UTF8.GetBytes(string.Join('\n',
        "memento-windows-permanent-delete-command-v1", cmd.commandId, cmd.deviceId, cmd.confirmationId,
        cmd.itemId, cmd.sourceOperationId, cmd.expectedVersion, cmd.recentAuthAt, cmd.type, cmd.expiresAt, cmd.keyId));
    return cmd with { signature = PhaseFourSigning.Encode(PhaseFourSigning.Sign(key, canonical)) };
}

switch (mode)
{
    case "trash":
    {
        var selected = windows.ValidateRoot(root);
        var obs = windows.Probe(root, selected.Identity, originalPath);
        var target = new WindowsCleanupTarget(root, selected.Identity, true, originalPath, obs);
        var signed = SignTrash();
        var verified = VerifiedWindowsCleanupCommand.Verify(signed, deviceId, signed.keyId, key.GeneratePublicKey());
        var result = await executor.ExecuteTrashAsync(scope, verified, target, MaybeKill);
        Console.Out.WriteLine($"DONE:{result.status}:{result.failureReason ?? "NONE"}:{result.receiptId ?? "NONE"}");
        return 0;
    }
    case "restore":
    {
        var signed = SignRestore();
        var verified = VerifiedWindowsCleanupCommand.Verify(signed, deviceId, signed.keyId, key.GeneratePublicKey());
        var result = await executor.ExecuteRestoreAsync(scope, verified, MaybeKill);
        Console.Out.WriteLine($"DONE:{result.status}:{result.failureReason ?? "NONE"}:{result.receiptId ?? "NONE"}");
        return 0;
    }
    case "permdelete":
    {
        var signed = SignPermanentDelete();
        var verified = VerifiedWindowsCleanupCommand.Verify(signed, deviceId, signed.keyId, key.GeneratePublicKey());
        var result = await executor.ExecutePermanentDeleteAsync(scope, verified, MaybeKill);
        Console.Out.WriteLine($"DONE:{result.status}:{result.failureReason ?? "NONE"}:{result.receiptId ?? "NONE"}");
        return 0;
    }
    default:
        Console.Error.WriteLine($"Unknown mode: {mode}");
        return 2;
}
