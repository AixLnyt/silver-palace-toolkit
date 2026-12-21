package dev.sp.gachaexport

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle

/**
 * 從通知列按鈕啟動的透明畫面：取得焦點後讀剪貼簿、交給背景處理，然後立刻關閉，
 * 使用者會直接留在遊戲裡。（Android 10 以上，只有取得焦點的 App 才能讀剪貼簿。）
 */
class CaptureActivity : Activity() {
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.init(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || done) return
        done = true
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString() else null
        if (text.isNullOrBlank()) {
            Capture.toast(this, I18n.t("toast_nolink"))
        } else {
            when (Capture.handle(this, text)) {
                Capture.Result.NO_LINK -> Capture.toast(this, I18n.t("toast_nolink"))
                Capture.Result.USED -> Capture.toast(this, I18n.t("toast_used"))
                Capture.Result.STARTED -> cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
        finish()
        overridePendingTransition(0, 0)
    }
}
