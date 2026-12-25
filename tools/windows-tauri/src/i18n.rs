//! 介面文字（繁體中文 / English）。{0}、{1} 為參數位置。

pub fn pool_name(zh: bool, id: i32) -> String {
    let (z, e) = match id {
        2001 => ("限時劇目", "Limited-Time Repertoire"),
        3001 => ("限時獨白", "Limited-Time Monologue"),
        1001 => ("固定劇目", "Standard Repertoire"),
        1002 => ("固定獨白", "Standard Monologue"),
        4001 => ("首演劇目", "Debut Performance"),
        _ => return id.to_string(),
    };
    (if zh { z } else { e }).to_string()
}

const TEXTS: &[(&str, &str, &str)] = &[
    ("title", "破幕紀錄匯出", "Revelation Export"),
    ("step1_t", "開始攔截", "Start intercept"),
    ("step1_d", "只作用於遊戲", "Game only"),
    ("step2_t", "複製錯誤畫面", "Copy the error page"),
    ("step2_d", "每個類型各複製一次", "Copy once per type"),
    ("step3_t", "自動抓取並合併", "Fetch and merge"),
    ("step3_d", "背景偵測到連結就抓", "Grabs links in the background"),
    ("status_wait", "等待複製連結", "Waiting for the link"),
    ("status_idle", "尚未開始攔截", "Not intercepting"),
    ("note_run", "在遊戲切換破幕類型，每個都按 Ctrl+A、Ctrl+C，可以連續複製。\n不用回到這個視窗，我在背景自動讀取。", "Switch the type in the game, then Ctrl+A, Ctrl+C each time. You can copy back to back.\nNo need to come back here. I read it in the background."),
    ("note_idle", "按右上方「開始攔截」，再到遊戲打開破幕紀錄。", "Click \"Start intercepting\" at the top right, then open Revelation Records in the game."),
    ("start", "開始攔截", "Start intercepting"),
    ("stop", "停止攔截", "Stop intercepting"),
    ("sec", "本輪進度", "This round"),
    ("th_pool", "卡池", "Pool"),
    ("th_id", "編號", "ID"),
    ("th_count", "筆數", "Records"),
    ("th_status", "狀態", "Status"),
    ("st_done", "已抓取 {0}", "Fetched {0}"),
    ("st_wait", "等待中", "Waiting"),
    ("st_fetching", "抓取中", "Fetching"),
    ("st_queued", "排隊中", "Queued"),
    ("folder", "開啟輸出資料夾", "Open output folder"),
    ("copy", "複製 JSON 格式", "Copy JSON"),
    ("save", "儲存全部 JSON 格式", "Save all JSON"),
    ("msg_fetching", "卡池 {0}，ticket 已產生 {1} 秒，立即驗證…", "Pool {0}, ticket is {1} s old, verifying…"),
    ("msg_queued", "已排入佇列：{0}（前面還有 {1} 個）", "Queued: {0} ({1} ahead)"),
    ("msg_page", "第 {0} / {1} 頁", "Page {0} / {1}"),
    ("msg_ok", "已抓取 {0}：{1} 筆", "Fetched {0}: {1} records"),
    ("msg_fail", "抓取失敗：{0}", "Fetch failed: {0}"),
    ("msg_fail_pool", "{0} 抓取失敗，請回遊戲重新複製。原因：{1}", "{0} failed. Copy it again in the game. Reason: {1}"),
    ("msg_used", "這個連結已使用過，請回遊戲重新複製。", "This link was already used. Go back to the game and copy again."),
    ("msg_newround", "偵測到不同帳號，已開始新的一輪。", "A different account was detected. Started a new round."),
    ("msg_all_done", "五個卡池都抓完了，已自動停止攔截。", "All five pools fetched. Interception stopped."),
    ("msg_port", "無法啟動攔截：連接埠 18733 已被占用。", "Could not start interception: port 18733 is in use."),
    ("msg_start_err", "無法啟動攔截：{0}", "Could not start interception: {0}"),
    ("after_stop", "已停止攔截。回遊戲請關閉破幕紀錄視窗再重新打開。", "Interception stopped. In the game, close Revelation Records and reopen it."),
    ("saved", "已儲存：{0}", "Saved: {0}"),
    ("copied", "已複製", "Copied"),
    ("empty", "目前沒有可匯出的資料", "Nothing to export yet"),
    ("err_token", "沒有取得 token，ticket 可能已過期。請重新打開破幕紀錄再複製。", "No token received; the ticket may have expired. Reopen Revelation Records and copy again."),
    ("err_ticket", "驗證未通過（invalid_ticket）：ticket 已過期或已被使用。", "Verification failed (invalid_ticket): the ticket expired or was already used."),
    ("err_sign", "驗證未通過（invalid_sign）：連結可能複製不完整，請重新全選複製。", "Verification failed (invalid_sign): the link may be incomplete. Select all and copy again."),
    ("err_other", "驗證未通過（{0}）。", "Verification failed ({0})."),
];

pub fn t(zh: bool, key: &str) -> String {
    TEXTS
        .iter()
        .find(|(k, _, _)| *k == key)
        .map(|(_, z, e)| if zh { *z } else { *e })
        .unwrap_or(key)
        .to_string()
}

pub fn tf(zh: bool, key: &str, args: &[&str]) -> String {
    let mut s = t(zh, key);
    for (i, a) in args.iter().enumerate() {
        s = s.replace(&format!("{{{i}}}"), a);
    }
    s
}
