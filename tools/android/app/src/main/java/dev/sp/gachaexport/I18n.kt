package dev.sp.gachaexport

import android.content.Context
import java.util.Locale

/** 介面文字（繁體中文 / English）。語言設定會記住，預設跟隨系統。 */
object I18n {
    @Volatile
    var lang: String = "zh"

    fun init(ctx: Context) {
        val saved = ctx.getSharedPreferences("sp", Context.MODE_PRIVATE).getString("lang", null)
        lang = saved ?: if (Locale.getDefault().language == "zh") "zh" else "en"
    }

    fun set(ctx: Context, l: String) {
        lang = l
        ctx.getSharedPreferences("sp", Context.MODE_PRIVATE).edit().putString("lang", l).apply()
    }

    fun t(key: String): String = (if (lang == "zh") ZH else EN)[key] ?: key

    fun t(key: String, vararg args: Any): String = String.format(Locale.ROOT, t(key), *args)

    /** 卡池名稱（與遊戲介面的名稱一致）。 */
    fun poolName(id: Int): String {
        val zh = lang == "zh"
        return when (id) {
            2001 -> if (zh) "限時劇目" else "Limited-Time Repertoire"
            3001 -> if (zh) "限時獨白" else "Limited-Time Monologue"
            1001 -> if (zh) "固定劇目" else "Standard Repertoire"
            1002 -> if (zh) "固定獨白" else "Standard Monologue"
            4001 -> if (zh) "首演劇目" else "Debut Performance"
            else -> id.toString()
        }
    }

    private val ZH = mapOf(
        "app_title" to "破幕紀錄匯出",
        "status_on" to "攔截中",
        "status_off" to "未攔截",
        "sub_on" to "持續模式：全部抓完再停止",
        "sub_off" to "按「開始攔截」進入持續模式",
        "start" to "開始攔截",
        "stop" to "停止攔截",
        "note_on" to "在遊戲同一個破幕紀錄視窗切換類型、全選複製，再從通知列點「抓取剪貼簿」。",
        "note_off" to "先按「開始攔截」，再到遊戲打開破幕紀錄。",
        "round" to "本輪進度",
        "wait" to "等待",
        "unit" to " 筆",
        "save_all" to "儲存全部 JSON 格式",
        "copy_json" to "複製 JSON 格式",
        "details" to "詳細記錄",
        "manual_btn" to "剪貼簿讀不到？手動貼上",
        "manual_title" to "手動貼上（備案）",
        "manual_msg" to "一般不需要使用：複製後切回 App 或按通知的「抓取剪貼簿」就會自動抓取。\n\n只有 App 完全沒反應時，才把剛複製的整段文字貼在下面。連結約 24 秒就失效，舊的貼了也抓不到。",
        "cancel" to "取消",
        "fetch" to "開始抓取",
        "restart" to "重新開始本輪",
        "pkg_hint" to "遊戲套件名稱",
        "notif_title" to "已抓取 %d / 5 個卡池",
        "notif_text" to "切換類型並複製後，點下方按鈕",
        "notif_fetch" to "抓取剪貼簿",
        "notif_stop" to "停止攔截",
        "toast_fetching" to "抓取中…",
        "toast_queued" to "已排入佇列：%s（前面還有 %d 個）",
        "toast_fail_pool" to "%s 抓取失敗，請回遊戲重新複製。原因：%s",
        "st_fetching" to "抓取中",
        "st_queued" to "排隊中",
        "toast_ok" to "已抓取 %s：%d 筆",
        "toast_fail" to "抓取失敗：%s",
        "toast_nolink" to "剪貼簿裡沒有抽卡連結",
        "toast_used" to "這個連結已使用過，請回遊戲重新複製",
        "toast_newround" to "偵測到不同帳號，已開始新的一輪",
        "toast_done_all" to "五個卡池都抓完了，已自動停止攔截",
        "saved" to "已儲存",
        "copied" to "已複製",
        "empty" to "目前沒有可匯出的資料",
        "vpn_denied" to "未取得 VPN 授權，無法攔截。",
        "vpn_err" to "攔截啟動失敗：%s",
        "pkg_missing" to "找不到遊戲 App：%s",
        "net_err" to "無法連線到抽卡伺服器，請檢查網路後重試。",
        "after_stop" to "停止後，回遊戲請關閉破幕紀錄視窗再重新打開。",
        "ticket_age" to "卡池 %s，ticket 已產生 %d 秒，立即驗證…",
        "err_token" to "沒有取得 token，ticket 可能已過期。請重新打開破幕紀錄再複製。",
        "err_ticket" to "驗證未通過（invalid_ticket）：ticket 已過期或已被使用。請回遊戲重新打開破幕紀錄，再複製一次。",
        "err_sign" to "驗證未通過（invalid_sign）：連結可能複製不完整，請重新全選複製。",
        "err_other" to "驗證未通過（%s）。請重新打開破幕紀錄再複製。",
    )

    private val EN = mapOf(
        "app_title" to "Revelation Export",
        "status_on" to "Intercepting",
        "status_off" to "Not intercepting",
        "sub_on" to "Continuous mode: stops when you are done",
        "sub_off" to "Tap Start to enter continuous mode",
        "start" to "Start",
        "stop" to "Stop",
        "note_on" to "Switch the type in the same Revelation Records window, select all, copy, then tap \"Fetch clipboard\" in the notification.",
        "note_off" to "Tap Start, then open Revelation Records in the game.",
        "round" to "This round",
        "wait" to "Waiting",
        "unit" to " records",
        "save_all" to "Save all JSON",
        "copy_json" to "Copy JSON",
        "details" to "Details",
        "manual_btn" to "Clipboard not working? Paste manually",
        "manual_title" to "Manual paste (fallback)",
        "manual_msg" to "You normally don't need this: switching back to the app or tapping \"Fetch clipboard\" in the notification fetches automatically.\n\nUse it only if nothing happens. Paste the whole text you just copied. Links expire in about 24 seconds, so old ones won't work.",
        "cancel" to "Cancel",
        "fetch" to "Fetch",
        "restart" to "Start a new round",
        "pkg_hint" to "Game package name",
        "notif_title" to "%d / 5 pools fetched",
        "notif_text" to "After switching type and copying, tap below",
        "notif_fetch" to "Fetch clipboard",
        "notif_stop" to "Stop",
        "toast_fetching" to "Fetching…",
        "toast_queued" to "Queued: %s (%d ahead)",
        "toast_fail_pool" to "%s failed. Copy it again in the game. Reason: %s",
        "st_fetching" to "Fetching",
        "st_queued" to "Queued",
        "toast_ok" to "Fetched %s: %d records",
        "toast_fail" to "Fetch failed: %s",
        "toast_nolink" to "No gacha link in the clipboard",
        "toast_used" to "This link was already used. Go back to the game and copy again.",
        "toast_newround" to "A different account was detected. Started a new round.",
        "toast_done_all" to "All five pools fetched. Interception stopped.",
        "saved" to "Saved",
        "copied" to "Copied",
        "empty" to "Nothing to export yet",
        "vpn_denied" to "VPN permission was not granted.",
        "vpn_err" to "Could not start interception: %s",
        "pkg_missing" to "Game app not found: %s",
        "net_err" to "Could not reach the server. Check your connection and try again.",
        "after_stop" to "After stopping, close Revelation Records in the game and reopen it.",
        "ticket_age" to "Pool %s, ticket is %d s old, verifying…",
        "err_token" to "No token received; the ticket may have expired. Reopen Revelation Records and copy again.",
        "err_ticket" to "Verification failed (invalid_ticket): the ticket expired or was already used. Reopen Revelation Records in the game and copy again.",
        "err_sign" to "Verification failed (invalid_sign): the link may be incomplete. Select all and copy again.",
        "err_other" to "Verification failed (%s). Reopen Revelation Records and copy again.",
    )
}
