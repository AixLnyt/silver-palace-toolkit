using System.Text.RegularExpressions;

namespace SpGachaExport;

public sealed record GachaRecord(string Date, string PoolTypeName, string ItemTypeName, string ItemName, int Level, int Occ);

public sealed record PoolData(int PoolId, string Lang, string FetchedAt, List<GachaRecord> Records);

public sealed record Link(string Url, string Host, string PoolId, string RoleId, string Lang, long Timestamp, string Ticket)
{
    public long AgeSeconds => DateTimeOffset.UtcNow.ToUnixTimeSeconds() - Timestamp;
}

public sealed class GachaException : Exception
{
    public GachaException(string message) : base(message) { }
}

/// <summary>從剪貼簿的任意文字中找出抽卡連結。</summary>
public static class LinkParser
{
    // 主機限定為 silverpalacegame.com 底下，避免把憑證送到其他網站
    private static readonly Regex LinkRe = new(
        @"https://[a-z0-9.-]+\.silverpalacegame\.com/gacha/redirect\?[^\s]*?sign=[0-9a-f]{32}",
        RegexOptions.IgnoreCase | RegexOptions.Compiled);

    /// <summary>還原錯誤畫面造成的文字變形，並移除所有空白與換行。</summary>
    public static string Normalize(string raw)
    {
        var t = raw.Replace("&amp;", "&")
                   .Replace("\u00AEion=", "&region=")   // &reg 被顯示成 ®
                   .Replace("\u00D7tamp=", "&timestamp="); // &times 被顯示成 ×
        return Regex.Replace(t, @"\s+", "");
    }

    public static Link? Find(string raw)
    {
        var m = LinkRe.Match(Normalize(raw));
        if (!m.Success) return null;
        var url = m.Value;
        var host = url.Substring("https://".Length).Split('/')[0];
        var q = ParseQuery(url.Substring(url.IndexOf('?') + 1));
        if (!q.TryGetValue("ticket", out var ticket) || !q.TryGetValue("pool_id", out var pool)) return null;
        q.TryGetValue("role_id", out var role);
        q.TryGetValue("lang", out var lang);
        q.TryGetValue("timestamp", out var ts);
        long.TryParse(ts, out var tsv);
        return new Link(url, host, pool, role ?? "unknown", lang ?? "c_zhtw", tsv, ticket);
    }

    public static Dictionary<string, string> ParseQuery(string query)
    {
        var d = new Dictionary<string, string>();
        foreach (var part in query.Split('&'))
        {
            var i = part.IndexOf('=');
            if (i <= 0) continue;
            d[part.Substring(0, i)] = Uri.UnescapeDataString(part.Substring(i + 1));
        }
        return d;
    }
}
