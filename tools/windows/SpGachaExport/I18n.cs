using System.Globalization;

namespace SpGachaExport;

/// <summary>介面文字（繁體中文 / English）與簡單的使用者設定。</summary>
public static class I18n
{
    public static string Lang = "zh";

    public static string T(string key) => (Lang == "zh" ? Zh : En).TryGetValue(key, out var v) ? v : key;

    public static string T(string key, params object[] args) => string.Format(CultureInfo.InvariantCulture, T(key), args);

    public static string PoolName(int id)
    {
        var zh = Lang == "zh";
        return id switch
        {
            2001 => zh ? "限時劇目" : "Limited-Time Repertoire",
            3001 => zh ? "限時獨白" : "Limited-Time Monologue",
            1001 => zh ? "固定劇目" : "Standard Repertoire",
            1002 => zh ? "固定獨白" : "Standard Monologue",
            4001 => zh ? "首演劇目" : "Debut Performance",
            _ => id.ToString(),
        };
    }

    private static readonly Dictionary<string, string> Zh = new()
    {
        ["title"] = "破幕紀錄匯出",
        ["step1_t"] = "開始攔截", ["step1_d"] = "只作用於遊戲",
        ["step2_t"] = "複製錯誤畫面", ["step2_d"] = "每個類型各複製一次",
        ["step3_t"] = "自動抓取並合併", ["step3_d"] = "背景偵測到連結就抓",
        ["status_wait"] = "等待複製連結",
        ["status_idle"] = "尚未開始攔截",
        ["note_run"] = "在遊戲切換破幕類型，每個都按 Ctrl+A、Ctrl+C。\n不用回到這個視窗，我在背景自動讀取。",
        ["note_idle"] = "按右上方「開始攔截」，再到遊戲打開破幕紀錄。",
        ["start"] = "開始攔截 →", ["stop"] = "停止攔截 →",
        ["sec"] = "本輪進度",
        ["th_pool"] = "卡池", ["th_id"] = "編號", ["th_count"] = "筆數", ["th_status"] = "狀態",
        ["st_done"] = "已抓取 {0}", ["st_wait"] = "等待中",
        ["unit"] = " 筆",
        ["folder"] = "開啟輸出資料夾", ["copy"] = "複製 JSON 格式", ["save"] = "儲存全部 JSON 格式",
        ["msg_fetching"] = "卡池 {0}，ticket 已產生 {1} 秒，立即驗證…",
        ["msg_page"] = "第 {0} / {1} 頁",
        ["msg_ok"] = "已抓取 {0}：{1} 筆",
        ["msg_fail"] = "抓取失敗：{0}",
        ["msg_used"] = "這個連結已使用過，請回遊戲重新複製。",
        ["msg_newround"] = "偵測到不同帳號，已開始新的一輪。",
        ["msg_all_done"] = "五個卡池都抓完了，已自動停止攔截。",
        ["msg_port"] = "無法啟動攔截：連接埠 18733 已被占用。",
        ["msg_start_err"] = "無法啟動攔截：{0}",
        ["after_stop"] = "已停止攔截。回遊戲請關閉破幕紀錄視窗再重新打開。",
        ["saved"] = "已儲存：{0}", ["copied"] = "已複製", ["empty"] = "目前沒有可匯出的資料",
        ["err_token"] = "沒有取得 token，ticket 可能已過期。請重新打開破幕紀錄再複製。",
        ["err_ticket"] = "驗證未通過（invalid_ticket）：ticket 已過期或已被使用。請回遊戲重新打開破幕紀錄，再複製一次。",
        ["err_sign"] = "驗證未通過（invalid_sign）：連結可能複製不完整，請重新全選複製。",
        ["err_other"] = "驗證未通過（{0}）。請重新打開破幕紀錄再複製。",
    };

    private static readonly Dictionary<string, string> En = new()
    {
        ["title"] = "Revelation Export",
        ["step1_t"] = "Start intercept", ["step1_d"] = "Game only",
        ["step2_t"] = "Copy the error page", ["step2_d"] = "Copy once per type",
        ["step3_t"] = "Fetch and merge", ["step3_d"] = "Grabs links in the background",
        ["status_wait"] = "Waiting for the link",
        ["status_idle"] = "Not intercepting",
        ["note_run"] = "Switch the type in the game, then Ctrl+A, Ctrl+C each time.\nNo need to come back here. I read it in the background.",
        ["note_idle"] = "Click \"Start intercepting\" at the top right, then open Revelation Records in the game.",
        ["start"] = "Start intercepting →", ["stop"] = "Stop intercepting →",
        ["sec"] = "This round",
        ["th_pool"] = "Pool", ["th_id"] = "ID", ["th_count"] = "Records", ["th_status"] = "Status",
        ["st_done"] = "Fetched {0}", ["st_wait"] = "Waiting",
        ["unit"] = " records",
        ["folder"] = "Open output folder", ["copy"] = "Copy JSON", ["save"] = "Save all JSON",
        ["msg_fetching"] = "Pool {0}, ticket is {1} s old, verifying…",
        ["msg_page"] = "Page {0} / {1}",
        ["msg_ok"] = "Fetched {0}: {1} records",
        ["msg_fail"] = "Fetch failed: {0}",
        ["msg_used"] = "This link was already used. Go back to the game and copy again.",
        ["msg_newround"] = "A different account was detected. Started a new round.",
        ["msg_all_done"] = "All five pools fetched. Interception stopped.",
        ["msg_port"] = "Could not start interception: port 18733 is in use.",
        ["msg_start_err"] = "Could not start interception: {0}",
        ["after_stop"] = "Interception stopped. In the game, close Revelation Records and reopen it.",
        ["saved"] = "Saved: {0}", ["copied"] = "Copied", ["empty"] = "Nothing to export yet",
        ["err_token"] = "No token received; the ticket may have expired. Reopen Revelation Records and copy again.",
        ["err_ticket"] = "Verification failed (invalid_ticket): the ticket expired or was already used. Reopen Revelation Records in the game and copy again.",
        ["err_sign"] = "Verification failed (invalid_sign): the link may be incomplete. Select all and copy again.",
        ["err_other"] = "Verification failed ({0}). Reopen Revelation Records and copy again.",
    };
}

/// <summary>語言與匯出次數，存在 %APPDATA%\SpGachaExport\settings.txt。</summary>
public static class Settings
{
    private static string FilePath => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "SpGachaExport", "settings.txt");

    public static int Exports { get; set; }

    public static void Load()
    {
        I18n.Lang = CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "zh" ? "zh" : "en";
        try
        {
            if (!File.Exists(FilePath)) return;
            var lines = File.ReadAllLines(FilePath);
            if (lines.Length > 0 && (lines[0] == "zh" || lines[0] == "en")) I18n.Lang = lines[0];
            if (lines.Length > 1 && int.TryParse(lines[1], out var n)) Exports = n;
        }
        catch { /* 使用預設值 */ }
    }

    public static void Save()
    {
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(FilePath)!);
            File.WriteAllLines(FilePath, new[] { I18n.Lang, Exports.ToString() });
        }
        catch { /* 忽略 */ }
    }
}
