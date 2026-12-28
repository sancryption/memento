using System.IO;
using System.Windows.Media.Imaging;

namespace Memento.App.Services;

/// <summary>
/// Bounded LRU thumbnail cache that decodes local media off the UI thread with
/// <see cref="BitmapImage.DecodePixelWidth"/> so large collections stay responsive.
/// </summary>
public sealed class ThumbnailCacheService(int maxEntries = 180)
{
    private readonly object sync = new();
    private readonly Dictionary<string, LinkedListNode<(string Key, BitmapSource Image)>> map = new(StringComparer.Ordinal);
    private readonly LinkedList<(string Key, BitmapSource Image)> lru = new();

    public int CachedCount
    {
        get { lock (sync) return map.Count; }
    }

    public bool TryGet(string cacheKey, out BitmapSource? image)
    {
        lock (sync)
        {
            if (map.TryGetValue(cacheKey, out var node))
            {
                lru.Remove(node);
                lru.AddFirst(node);
                image = node.Value.Image;
                return true;
            }
        }

        image = null;
        return false;
    }

    public async Task<BitmapSource?> LoadAsync(
        string filePath,
        int decodeWidth,
        CancellationToken cancellationToken)
    {
        if (string.IsNullOrWhiteSpace(filePath))
            return null;

        var cacheKey = $"{decodeWidth}|{filePath}";
        if (TryGet(cacheKey, out var cached))
            return cached;

        return await Task.Run(() =>
        {
            cancellationToken.ThrowIfCancellationRequested();
            if (!File.Exists(filePath))
                return null;

            var ext = Path.GetExtension(filePath).ToLowerInvariant();
            if (ext is ".mp4" or ".mov" or ".mkv" or ".webm" or ".avi" or ".m4v")
                return null;

            try
            {
                using var stream = new FileStream(
                    filePath,
                    FileMode.Open,
                    FileAccess.Read,
                    FileShare.ReadWrite | FileShare.Delete);

                var bitmap = new BitmapImage();
                bitmap.BeginInit();
                bitmap.CacheOption = BitmapCacheOption.OnLoad;
                bitmap.DecodePixelWidth = Math.Clamp(decodeWidth, 64, 1600);
                bitmap.CreateOptions = BitmapCreateOptions.IgnoreColorProfile;
                bitmap.StreamSource = stream;
                bitmap.EndInit();
                bitmap.Freeze();

                Store(cacheKey, bitmap);
                return (BitmapSource)bitmap;
            }
            catch (Exception)
            {
                return null;
            }
        }, cancellationToken).ConfigureAwait(false);
    }

    public void Clear()
    {
        lock (sync)
        {
            map.Clear();
            lru.Clear();
        }
    }

    private void Store(string cacheKey, BitmapSource image)
    {
        lock (sync)
        {
            if (map.TryGetValue(cacheKey, out var existing))
            {
                lru.Remove(existing);
                map.Remove(cacheKey);
            }

            var node = lru.AddFirst((cacheKey, image));
            map[cacheKey] = node;

            while (lru.Count > maxEntries && lru.Last is { } oldest)
            {
                lru.RemoveLast();
                map.Remove(oldest.Value.Key);
            }
        }
    }
}
