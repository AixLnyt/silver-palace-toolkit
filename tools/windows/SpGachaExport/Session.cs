using System.Text.Encodings.Web;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace SpGachaExport;

/// <summary>一輪匯出的狀態，並負責產生合併的 JSON（schema 1.1）。</summary>
public static class Session
{
    public static readonly int[] Order = { 2001, 3001, 1001, 1002, 4001 };
    public const string AppVersion = "0.2.0";

    private static readonly object Gate = new();
    private static readonly Dictionary<int, PoolData> Pools = new();
    private static readonly HashSet<string> Used = new();

    public static string? Uid { get; private set; }

    public static int Count { get { lock (Gate) return Pools.Count; } }

    public static bool TryUse(string ticket) { lock (Gate) return Used.Add(ticket); }

    public static Dictionary<int, PoolData> Snapshot() { lock (Gate) return new Dictionary<int, PoolData>(Pools); }

    /// <summary>加入一個卡池；若帳號與本輪不同則清空重來並回傳 true。</summary>
    public static bool Add(Link link, List<GachaRecord> records)
    {
        lock (Gate)
        {
            var newRound = false;
            if (Uid != null && Uid != link.RoleId) { Pools.Clear(); newRound = true; }
            Uid = link.RoleId;
            int.TryParse(link.PoolId, out var id);
            Pools[id] = new PoolData(id, link.Lang, NowIso(), records);
            return newRound;
        }
    }

    public static void Reset() { lock (Gate) { Pools.Clear(); Uid = null; } }

    private static string NowIso() => DateTimeOffset.Now.ToString("yyyy-MM-dd'T'HH:mm:sszzz", System.Globalization.CultureInfo.InvariantCulture);

    public static string? BuildJson()
    {
        Dictionary<int, PoolData> snap;
        string? uid;
        lock (Gate) { snap = new Dictionary<int, PoolData>(Pools); uid = Uid; }
        if (snap.Count == 0 || uid == null) return null;

        var doc = new ExportDoc
        {
            ExportedAt = NowIso(),
            Uid = uid,
            Pools = snap.Values
                .OrderBy(p => { var i = Array.IndexOf(Order, p.PoolId); return i >= 0 ? i : 100 + p.PoolId; })
                .Select(p => new ExportPool
                {
                    PoolId = p.PoolId,
                    Lang = p.Lang,
                    FetchedAt = p.FetchedAt,
                    Total = p.Records.Count,
                    Records = p.Records.Select(r => new ExportRecord
                    {
                        Date = r.Date, PoolTypeName = r.PoolTypeName, ItemTypeName = r.ItemTypeName,
                        ItemName = r.ItemName, Level = r.Level, Occ = r.Occ,
                    }).ToList(),
                }).ToList(),
        };
        return JsonSerializer.Serialize(doc, new JsonSerializerOptions
        {
            WriteIndented = true,
            Encoder = JavaScriptEncoder.UnsafeRelaxedJsonEscaping,
        });
    }

    private sealed class ExportSource
    {
        [JsonPropertyName("app")] public string App { get; set; } = "sp-gacha-export";
        [JsonPropertyName("app_version")] public string AppVersion { get; set; } = Session.AppVersion;
        [JsonPropertyName("platform")] public string Platform { get; set; } = "windows";
    }

    private sealed class ExportDoc
    {
        [JsonPropertyName("schema_version")] public string SchemaVersion { get; set; } = "1.1";
        [JsonPropertyName("game")] public string Game { get; set; } = "silver-palace";
        [JsonPropertyName("source")] public ExportSource Source { get; set; } = new();
        [JsonPropertyName("exported_at")] public string ExportedAt { get; set; } = "";
        [JsonPropertyName("uid")] public string Uid { get; set; } = "";
        [JsonPropertyName("date_timezone")] public string DateTimezone { get; set; } = "server";
        [JsonPropertyName("pools")] public List<ExportPool> Pools { get; set; } = new();
    }

    private sealed class ExportPool
    {
        [JsonPropertyName("pool_id")] public int PoolId { get; set; }
        [JsonPropertyName("lang")] public string Lang { get; set; } = "";
        [JsonPropertyName("fetched_at")] public string FetchedAt { get; set; } = "";
        [JsonPropertyName("total")] public int Total { get; set; }
        [JsonPropertyName("records")] public List<ExportRecord> Records { get; set; } = new();
    }

    private sealed class ExportRecord
    {
        [JsonPropertyName("date")] public string Date { get; set; } = "";
        [JsonPropertyName("pool_type_name")] public string PoolTypeName { get; set; } = "";
        [JsonPropertyName("item_type_name")] public string ItemTypeName { get; set; } = "";
        [JsonPropertyName("item_name")] public string ItemName { get; set; } = "";
        [JsonPropertyName("level")] public int Level { get; set; }
        [JsonPropertyName("occ")] public int Occ { get; set; }
    }
}
