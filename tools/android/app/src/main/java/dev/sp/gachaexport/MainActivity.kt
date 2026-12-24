package dev.sp.gachaexport

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val paper = Color.parseColor("#E8E3D6")
    private val ink = Color.parseColor("#1B1B1F")
    private val red = Color.parseColor("#B3261E")
    private val muted = Color.parseColor("#5B574E")
    private val line = Color.parseColor("#47000000")

    private val handler = Handler(Looper.getMainLooper())
    private var resumed = false
    private var pendingPkg = DnsVpnService.DEFAULT_PACKAGE

    private lateinit var noText: TextView
    private lateinit var langZh: TextView
    private lateinit var langEn: TextView
    private lateinit var title: TextView
    private lateinit var statusText: TextView
    private lateinit var subText: TextView
    private lateinit var actionLink: TextView
    private lateinit var noteText: TextView
    private lateinit var roundTitle: TextView
    private lateinit var roundCount: TextView
    private lateinit var rowsBox: LinearLayout
    private lateinit var saveBtn: Button
    private lateinit var copyBtn: Button
    private lateinit var detailsToggle: TextView
    private lateinit var detailsBox: LinearLayout
    private lateinit var logText: TextView
    private lateinit var pasteInput: EditText
    private lateinit var readBtn: Button
    private lateinit var fetchBtn: Button
    private lateinit var restartLink: TextView
    private lateinit var pkgInput: EditText
    private lateinit var hintText: TextView

    private val reqSave = 1001
    private val reqVpn = 1002
    private val reqNotif = 1003

    private val refresher = object : Runnable {
        override fun run() {
            if (!resumed) return
            refreshAll()
            handler.postDelayed(this, 1000)
        }
    }
    private val sessionListener: () -> Unit = { runOnUiThread { if (resumed) refreshAll() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.init(this)
        buildUi()
        applyTexts()
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        Session.addListener(sessionListener)
        handler.post(refresher)
    }

    override fun onPause() {
        resumed = false
        Session.removeListener(sessionListener)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 回到本 App 時順便讀一次剪貼簿（Android 10 以上只有前景才能讀）
        if (hasFocus) readClipboard(manual = false)
    }

    // ---------- 介面 ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun box(fill: Int, stroke: Int, width: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            setStroke(width, stroke)
        }

    private fun styledButton(primary: Boolean): Button = Button(this).apply {
        isAllCaps = false
        textSize = 16f
        stateListAnimator = null
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(12), 0, dp(12), 0)
        background = if (primary) box(ink, ink, dp(2)) else box(Color.TRANSPARENT, ink, dp(2))
        setTextColor(if (primary) Color.parseColor("#F2EEE3") else ink)
        if (primary) typeface = Typeface.DEFAULT_BOLD
    }

    private fun linkText(color: Int = ink): TextView = TextView(this).apply {
        textSize = 14f
        setTextColor(color)
        paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
    }

    private fun divider(w: Int, color: Int): View = View(this).apply {
        setBackgroundColor(color)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, w)
    }

    private fun buildUi() {
        val pad = dp(22)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(paper)
            setPadding(pad, dp(40), pad, pad)
        }

        // 編號與語言切換
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        noText = TextView(this).apply {
            textSize = 12f
            setTextColor(muted)
            letterSpacing = 0.1f
        }
        top.addView(noText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        langZh = TextView(this).apply {
            textSize = 13f
            text = "中文"
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { setLang("zh") }
        }
        langEn = TextView(this).apply {
            textSize = 13f
            text = "English"
            setPadding(dp(8), dp(6), dp(0), dp(6))
            setOnClickListener { setLang("en") }
        }
        top.addView(langZh)
        top.addView(langEn)
        col.addView(top)

        title = TextView(this).apply {
            textSize = 30f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(4), 0, dp(14))
        }
        col.addView(title)

        // 攔截狀態
        col.addView(divider(dp(2), ink))
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val statusCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        statusText = TextView(this).apply {
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        }
        subText = TextView(this).apply {
            textSize = 13f
            setTextColor(muted)
        }
        statusCol.addView(statusText)
        statusCol.addView(subText)
        statusRow.addView(statusCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actionLink = linkText().apply {
            setPadding(dp(8), dp(8), 0, dp(8))
            setOnClickListener { if (DnsVpnService.running) stopIntercept() else startIntercept() }
        }
        statusRow.addView(actionLink)
        col.addView(statusRow)
        col.addView(divider(dp(1), ink))

        noteText = TextView(this).apply {
            textSize = 15f
            setTextColor(red)
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(14), 0, dp(4))
        }
        col.addView(noteText)

        // 本輪進度
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(14), 0, dp(6))
        }
        roundTitle = TextView(this).apply {
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }
        roundCount = TextView(this).apply {
            textSize = 15f
            setTextColor(ink)
        }
        head.addView(roundTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(roundCount)
        col.addView(head)
        col.addView(divider(dp(2), ink))
        rowsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(rowsBox)

        // 按鈕
        val btns = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(20), 0, 0)
        }
        saveBtn = styledButton(true).apply { setOnClickListener { openSavePicker() } }
        copyBtn = styledButton(false).apply { setOnClickListener { copyJson() } }
        btns.addView(saveBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)))
        btns.addView(
            copyBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(10) }
        )
        col.addView(btns)

        hintText = TextView(this).apply {
            textSize = 14f
            setTextColor(red)
            setPadding(0, dp(14), 0, 0)
        }
        col.addView(hintText)

        // 詳細記錄
        detailsToggle = linkText(muted).apply {
            setPadding(0, dp(22), 0, dp(10))
            setOnClickListener {
                detailsBox.visibility = if (detailsBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                applyTexts()
            }
        }
        col.addView(detailsToggle)
        detailsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        logText = TextView(this).apply {
            textSize = 12f
            setTextColor(ink)
            setTextIsSelectable(true)
        }
        detailsBox.addView(logText)
        pasteInput = EditText(this).apply {
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP
        }
        detailsBox.addView(pasteInput)
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        readBtn = styledButton(false).apply {
            textSize = 14f
            setOnClickListener { readClipboard(manual = true) }
        }
        fetchBtn = styledButton(false).apply {
            textSize = 14f
            setOnClickListener { startFromText(pasteInput.text.toString()) }
        }
        r.addView(readBtn, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
        r.addView(fetchBtn, LinearLayout.LayoutParams(0, dp(44), 1f))
        detailsBox.addView(r)
        pkgInput = EditText(this).apply {
            textSize = 13f
            setText(DnsVpnService.DEFAULT_PACKAGE)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        detailsBox.addView(pkgInput)
        restartLink = linkText(muted).apply {
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { Session.reset() }
        }
        detailsBox.addView(restartLink)
        col.addView(detailsBox)

        setContentView(ScrollView(this).apply {
            isFillViewport = true // 內容比螢幕短時也填滿
            setBackgroundColor(paper)
            addView(col)
        })
    }

    private fun applyTexts() {
        title.text = I18n.t("app_title")
        val zh = I18n.lang == "zh"
        langZh.setTypeface(null, if (zh) Typeface.BOLD else Typeface.NORMAL)
        langZh.setTextColor(if (zh) ink else muted)
        langEn.setTypeface(null, if (!zh) Typeface.BOLD else Typeface.NORMAL)
        langEn.setTextColor(if (!zh) ink else muted)
        roundTitle.text = I18n.t("round")
        saveBtn.text = I18n.t("save_all")
        copyBtn.text = I18n.t("copy_json")
        val open = detailsBox.visibility == View.VISIBLE
        detailsToggle.text = I18n.t("details") + if (open) " ▾" else " ▸"
        pasteInput.hint = I18n.t("paste_hint")
        readBtn.text = I18n.t("read_clip")
        fetchBtn.text = I18n.t("fetch")
        restartLink.text = I18n.t("restart")
        pkgInput.hint = I18n.t("pkg_hint")
        refreshAll()
    }

    private fun setLang(l: String) {
        I18n.set(this, l)
        applyTexts()
    }

    private fun refreshAll() {
        val running = DnsVpnService.running
        val err = DnsVpnService.lastError
        statusText.text = I18n.t(if (running) "status_on" else "status_off")
        statusText.setTextColor(if (running) red else ink)
        subText.text = if (!running && err != null) I18n.t("vpn_err", err) else I18n.t(if (running) "sub_on" else "sub_off")
        actionLink.text = I18n.t(if (running) "stop" else "start")
        noteText.text = I18n.t(if (running) "note_on" else "note_off")

        val snap = Session.snapshot()
        roundCount.text = "${snap.size} / ${Session.ORDER.size}"
        rowsBox.removeAllViews()
        for (id in Session.ORDER) {
            val p = snap[id]
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
            }
            row.addView(
                TextView(this).apply {
                    text = I18n.poolName(id)
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (p != null) ink else muted)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val job = Session.jobState(id)
            row.addView(TextView(this).apply {
                if (job != null) {
                    text = I18n.t(if (job) "st_fetching" else "st_queued")
                    textSize = 14f
                    setTextColor(red)
                } else if (p != null) {
                    text = "✓ ${p.records.size}" + I18n.t("unit")
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ink)
                } else {
                    text = I18n.t("wait")
                    textSize = 14f
                    setTextColor(muted)
                }
            })
            rowsBox.addView(row)
            rowsBox.addView(divider(dp(1), line))
        }
        val has = snap.isNotEmpty()
        saveBtn.isEnabled = has
        copyBtn.isEnabled = has
        saveBtn.alpha = if (has) 1f else 0.4f
        copyBtn.alpha = if (has) 1f else 0.4f
        hintText.text = if (!running && has) I18n.t("after_stop") else ""
        noText.text = String.format(Locale.ROOT, "NO.%04d　%s", exportCount(), SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
        logText.text = Session.logs.joinToString("\n")
    }

    // ---------- 攔截 ----------

    private fun startIntercept() {
        pendingPkg = pkgInput.text.toString().trim().ifEmpty { DnsVpnService.DEFAULT_PACKAGE }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), reqNotif)
        } else {
            prepareVpn()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == reqNotif) prepareVpn() // 沒有通知權限時仍可攔截，只是少了通知列按鈕
    }

    private fun prepareVpn() {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, reqVpn)
        } else {
            launchVpn()
        }
    }

    private fun launchVpn() {
        startService(
            Intent(this, DnsVpnService::class.java)
                .setAction(DnsVpnService.ACTION_START)
                .putExtra(DnsVpnService.EXTRA_PACKAGE, pendingPkg)
        )
        handler.postDelayed({ refreshAll() }, 800)
    }

    private fun stopIntercept() {
        startService(Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP))
        handler.postDelayed({ refreshAll() }, 500)
    }

    // ---------- 抓取 ----------

    private fun readClipboard(manual: Boolean) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString() else null
        if (text.isNullOrBlank() || LinkParser.find(text) == null) {
            if (manual) Toast.makeText(this, I18n.t("toast_nolink"), Toast.LENGTH_SHORT).show()
            return
        }
        startFromText(text, clearClipboard = cm)
    }

    private fun startFromText(raw: String, clearClipboard: ClipboardManager? = null) {
        when (Capture.handle(this, raw)) {
            Capture.Result.NO_LINK -> Toast.makeText(this, I18n.t("toast_nolink"), Toast.LENGTH_SHORT).show()
            Capture.Result.USED -> Toast.makeText(this, I18n.t("toast_used"), Toast.LENGTH_SHORT).show()
            Capture.Result.STARTED -> {
                clearClipboard?.setPrimaryClip(ClipData.newPlainText("", ""))
                pasteInput.setText("")
            }
        }
    }

    // ---------- 匯出 ----------

    private fun exportCount(): Int = getSharedPreferences("sp", Context.MODE_PRIVATE).getInt("exports", 0)

    private fun bumpExportCount() {
        val p = getSharedPreferences("sp", Context.MODE_PRIVATE)
        p.edit().putInt("exports", p.getInt("exports", 0) + 1).apply()
    }

    private fun copyJson() {
        val json = Session.mergedJson()
        if (json == null) {
            Toast.makeText(this, I18n.t("empty"), Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("json", json))
        bumpExportCount()
        refreshAll()
        Toast.makeText(this, I18n.t("copied"), Toast.LENGTH_SHORT).show()
    }

    private fun openSavePicker() {
        if (Session.mergedJson() == null) {
            Toast.makeText(this, I18n.t("empty"), Toast.LENGTH_SHORT).show()
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "silver-palace_${Session.uid ?: "unknown"}_$stamp.json")
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, reqSave)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqVpn) {
            if (resultCode == RESULT_OK) launchVpn() else Toast.makeText(this, I18n.t("vpn_denied"), Toast.LENGTH_LONG).show()
            return
        }
        if (requestCode != reqSave || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val json = Session.mergedJson() ?: return
        try {
            contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: throw IllegalStateException("openOutputStream")
            bumpExportCount()
            refreshAll()
            Toast.makeText(this, I18n.t("saved"), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, I18n.t("toast_fail", e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }
}
