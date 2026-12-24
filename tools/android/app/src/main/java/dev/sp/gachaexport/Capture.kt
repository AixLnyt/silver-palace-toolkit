package dev.sp.gachaexport

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/** 處理剪貼簿裡的連結：換 token、抓全部分頁、加入本輪。可在 App 不在前景時繼續執行。 */
object Capture {
    enum class Result { NO_LINK, USED, STARTED }

    private val redeemExec = Executors.newCachedThreadPool() // 換 token：立即執行
    private val fetchExec = Executors.newSingleThreadExecutor() // 翻頁：一次一個，先進先出
    private val main = Handler(Looper.getMainLooper())

    fun toast(ctx: Context, msg: String) {
        val app = ctx.applicationContext
        main.post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
    }

    fun handle(ctx: Context, raw: String): Result {
        val link = LinkParser.find(raw) ?: return Result.NO_LINK
        if (!Session.tryUse(link.ticket)) return Result.USED
        val app = ctx.applicationContext
        val poolId = link.poolId.toIntOrNull() ?: 0
        val name = I18n.poolName(poolId)
        val waiting = Session.pending()
        Session.enqueue(link.ticket, poolId)
        toast(app, if (waiting == 0) I18n.t("toast_fetching") else I18n.t("toast_queued", name, waiting))

        val redeemed = redeemExec.submit(Callable {
            Session.log(I18n.t("ticket_age", link.poolId, link.ageSeconds()))
            GachaClient { Session.log(it) }.redeem(link)
        })
        // 依複製順序排進翻頁佇列；換 token 失敗也在這裡回報
        fetchExec.execute {
            try {
                val auth = redeemed.get()
                Session.startFetch(link.ticket)
                val records = GachaClient { Session.log(it) }.fetchPages(auth)
                if (Session.add(link, records)) toast(app, I18n.t("toast_newround"))
                Session.log(I18n.t("toast_ok", name, records.size))
                toast(app, I18n.t("toast_ok", name, records.size))
            } catch (e: Exception) {
                fail(app, name, reason((e as? ExecutionException)?.cause ?: e))
            } finally {
                Session.finish(link.ticket)
            }
            if (Session.count() >= Session.ORDER.size && Session.pending() == 0) {
                toast(app, I18n.t("toast_done_all"))
                DnsVpnService.instance?.requestStop()
            }
        }
        return Result.STARTED
    }

    private fun reason(e: Throwable): String = when (e) {
        is GachaException -> e.message ?: ""
        is java.net.ConnectException, is java.net.UnknownHostException -> I18n.t("net_err")
        else -> "${e.javaClass.simpleName} ${e.message ?: ""}"
    }

    private fun fail(app: Context, pool: String, msg: String) {
        val text = I18n.t("toast_fail_pool", pool, msg)
        Session.log(text)
        toast(app, text)
    }
}
