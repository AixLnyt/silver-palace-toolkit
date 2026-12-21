using System.Text.Json;
using System.Text.RegularExpressions;

namespace SpGachaExport;

/// <summary>用連結換取 token，再依游標翻完所有分頁。</summary>
public sealed class GachaClient
{
    private const string UserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";

    // 本程式自己的請求一律直連，不走系統代理（否則會被自己的 PAC 擋住）
    private static readonly HttpClient Http = new(new HttpClientHandler
    {
        UseProxy = false,
        AllowAutoRedirect = false,
        UseCookies = false,
    })
    { Timeout = TimeSpan.FromSeconds(20) };

    private readonly Action<string> _log;

    public GachaClient(Action<string> log) => _log = log;

    public async Task<List<GachaRecord>> FetchAllAsync(Link link)
    {
        var baseUrl = "https://" + link.Host;
        var (finalUrl, html) = await OpenWithRedirects(link.Url);

        var qi = finalUrl.IndexOf('?');
        var query = qi >= 0 ? LinkParser.ParseQuery(finalUrl.Substring(qi + 1)) : new Dictionary<string, string>();
        if (query.TryGetValue("result", out var result) && result.Length > 0)
            throw new GachaException(Explain(result));

        var token = Regex.Match(html, "GACHA_ACCESS_TOKEN\\s*=\\s*\"([^\"]*)\"").Groups[1].Value;
        if (string.IsNullOrEmpty(token)) throw new GachaException(I18n.T("err_token"));
        var listPath = Regex.Match(html, "GACHA_LIST_URL\\s*=\\s*\"([^\"]*)\"").Groups[1].Value;
        if (string.IsNullOrEmpty(listPath)) listPath = "/server/index.php/gacha/get_list";
        var listUrl = listPath.StartsWith("http", StringComparison.OrdinalIgnoreCase) ? listPath : baseUrl + listPath;
        EnsureOfficial(listUrl);

        var rows = new List<string[]>(); // date, poolType, itemType, name, level
        var cursor = "";
        var total = 1;
        for (var page = 1; page <= total; page++)
        {
            using var doc = await GetPage(listUrl, page, cursor, token, baseUrl);
            var data = doc.RootElement.GetProperty("data");
            if (page == 1 && data.TryGetProperty("total_page", out var tp)) total = Math.Max(1, GetInt(tp));
            if (data.TryGetProperty("log_data", out var arr) && arr.ValueKind == JsonValueKind.Array)
            {
                foreach (var o in arr.EnumerateArray())
                {
                    rows.Add(new[]
                    {
                        Str(o, "date"), Str(o, "pool_type_name"), Str(o, "item_type_name"), Str(o, "item_name"),
                        o.TryGetProperty("level", out var lv) ? GetInt(lv).ToString() : "0",
                    });
                }
            }
            cursor = data.TryGetProperty("next_cursor", out var nc) && nc.ValueKind != JsonValueKind.Null ? nc.ToString() : "";
            _log(I18n.T("msg_page", page, total));
            await Task.Delay(700);
        }

        // 同一次十連的時間相同、回應也沒有唯一 ID，用「相同內容的第幾筆」當序號
        var count = new Dictionary<string, int>();
        var list = new List<GachaRecord>();
        foreach (var r in rows)
        {
            var key = string.Join("|", r);
            count[key] = count.TryGetValue(key, out var c) ? c + 1 : 1;
            list.Add(new GachaRecord(r[0], r[1], r[2], r[3], int.Parse(r[4]), count[key]));
        }
        return list;
    }

    private static string Str(JsonElement o, string name) =>
        o.TryGetProperty(name, out var v) && v.ValueKind != JsonValueKind.Null ? v.ToString() : "";

    private static int GetInt(JsonElement v) =>
        v.ValueKind == JsonValueKind.Number ? v.GetInt32() : int.TryParse(v.ToString(), out var n) ? n : 0;

    private static async Task<JsonDocument> GetPage(string listUrl, int page, string cursor, string token, string baseUrl)
    {
        Exception? last = null;
        for (var attempt = 1; attempt <= 3; attempt++)
        {
            try
            {
                var sep = listUrl.Contains('?') ? "&" : "?";
                var url = $"{listUrl}{sep}page={page}&cursor={Uri.EscapeDataString(cursor)}&t={DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()}";
                using var req = new HttpRequestMessage(HttpMethod.Get, url);
                req.Headers.TryAddWithoutValidation("User-Agent", UserAgent);
                req.Headers.TryAddWithoutValidation("Authorization", "Bearer " + token);
                req.Headers.TryAddWithoutValidation("Referer", baseUrl + "/c_zhtw/gacha");
                req.Headers.TryAddWithoutValidation("Accept", "application/json");
                using var resp = await Http.SendAsync(req);
                if ((int)resp.StatusCode != 200) throw new GachaException("HTTP " + (int)resp.StatusCode);
                var body = await resp.Content.ReadAsStringAsync();
                var doc = JsonDocument.Parse(body);
                var code = doc.RootElement.TryGetProperty("code", out var c) ? GetInt(c) : -1;
                if (code != 0)
                {
                    var desc = doc.RootElement.TryGetProperty("desc", out var d) ? d.ToString() : "";
                    doc.Dispose();
                    throw new GachaException($"page {page}: code={code} {desc}");
                }
                return doc;
            }
            catch (Exception e)
            {
                last = e;
                if (attempt < 3) await Task.Delay(1000);
            }
        }
        throw new GachaException(last?.Message ?? "request failed");
    }

    /// <summary>手動處理轉址，並確認每一跳都在官方網域內。</summary>
    private static async Task<(string Url, string Body)> OpenWithRedirects(string start)
    {
        var current = start;
        for (var i = 0; i < 6; i++)
        {
            EnsureOfficial(current);
            using var req = new HttpRequestMessage(HttpMethod.Get, current);
            req.Headers.TryAddWithoutValidation("User-Agent", UserAgent);
            using var resp = await Http.SendAsync(req);
            var code = (int)resp.StatusCode;
            if (code is >= 300 and <= 399)
            {
                var loc = resp.Headers.Location ?? throw new GachaException("redirect without Location");
                current = new Uri(new Uri(current), loc).ToString();
                continue;
            }
            if (code != 200) throw new GachaException("HTTP " + code);
            return (current, await resp.Content.ReadAsStringAsync());
        }
        throw new GachaException("too many redirects");
    }

    private static void EnsureOfficial(string url)
    {
        var u = new Uri(url);
        if (u.Scheme != "https" || !u.Host.EndsWith(".silverpalacegame.com", StringComparison.OrdinalIgnoreCase))
            throw new GachaException("blocked host: " + u.Host);
    }

    private static string Explain(string code) => code switch
    {
        "invalid_ticket" => I18n.T("err_ticket"),
        "invalid_sign" => I18n.T("err_sign"),
        _ => I18n.T("err_other", code),
    };
}
