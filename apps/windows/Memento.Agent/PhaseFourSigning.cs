using System.Globalization;
using System.Buffers.Text;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using Memento.Generated;
using Org.BouncyCastle.Crypto.Parameters;
using Org.BouncyCastle.Crypto.Signers;

namespace Memento.Agent;

public static partial class PhaseFourSigning
{
    [GeneratedRegex("%(?![0-9A-Fa-f]{2})", RegexOptions.CultureInvariant)]
    private static partial Regex BadEscape();

    public static byte[] Canonical(string method, string target, string deviceId, string keyId,
        string timestamp, string nonce, ReadOnlySpan<byte> body)
    {
        method = method.ToUpperInvariant();
        if (!target.StartsWith('/') || target.Any(character => character is < '!' or > '~' or '#' or '\\') ||
            BadEscape().IsMatch(target) || method.Length == 0 || method.Any(character => character is < 'A' or > 'Z'))
            throw new InvalidOperationException("INVALID_REQUEST_TARGET");

        var split = target.Split('?', 2);
        var names = new HashSet<string>(StringComparer.Ordinal);
        var query = new SortedDictionary<string, string>(StringComparer.Ordinal);
        if (split.Length == 2 && split[1].Length != 0)
        {
            foreach (var pair in split[1].Split('&'))
            {
                var equals = pair.IndexOf('=');
                if (equals <= 0)
                    throw new InvalidOperationException("INVALID_REQUEST_TARGET");
                var name = pair[..equals];
                if (!names.Add(DecodeName(name)))
                    throw new InvalidOperationException("AMBIGUOUS_QUERY");
                query.Add(name, pair[(equals + 1)..]);
            }
        }

        string[] fields =
        [
            MementoApiContract.DeviceSignatureProtocol, method, split[0],
            string.Join('&', query.Select(pair => pair.Key + "=" + pair.Value)),
            deviceId, keyId, timestamp, nonce, Convert.ToHexStringLower(SHA256.HashData(body))
        ];
        if (fields.Any(field => field.Contains('\r') || field.Contains('\n')))
            throw new InvalidOperationException("INVALID_REQUEST_TARGET");
        return Encoding.UTF8.GetBytes(string.Join('\n', fields));
    }

    private static string DecodeName(string name)
    {
        var bytes = new byte[name.Length];
        var length = 0;
        for (var index = 0; index < name.Length; index++)
        {
            if (name[index] == '%')
            {
                bytes[length++] = byte.Parse(name.AsSpan(index + 1, 2), NumberStyles.HexNumber, CultureInfo.InvariantCulture);
                index += 2;
            }
            else
            {
                bytes[length++] = (byte)(name[index] == '+' ? ' ' : name[index]);
            }
        }
        return new UTF8Encoding(false, true).GetString(bytes, 0, length);
    }

    public static byte[] Sign(Ed25519PrivateKeyParameters key, byte[] message)
    {
        var signer = new Ed25519Signer();
        signer.Init(true, key);
        signer.BlockUpdate(message, 0, message.Length);
        return signer.GenerateSignature();
    }

    public static string Encode(ReadOnlySpan<byte> value) => Base64Url.EncodeToString(value);
}
