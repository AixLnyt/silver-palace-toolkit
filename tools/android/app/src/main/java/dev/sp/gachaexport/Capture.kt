package dev.sp.gachaexport

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

/** 處理剪貼簿裡的連結：換 token、抓全部分頁、加入本輪。可在 App 不在前景時繼續執行。 */
object Capture {
    enum class Result { NO_LINK, USED, STARTED }

    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun toast(ctx: Context, msg: String) {
        val app = ctx.applicationContext
        main.post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
    }

    fun handle(ctx: Context, raw: String): Result {
        val link = LinkParser.find(raw) ?: return Result.NO_LINK
        if (!Session.tryUse(link.ticket)) return Result.USED
        val app = ctx.applicationContext
        toast(app, I18n.t("toast_fetching"))
        exec.execute {
            try {
                Session.log(I18n.t("ticket_age", link.poolId, link.ageSeconds()))
                val records = GachaClient { Session.log(it) }.fetchAll(link)
                val newRound = Session.add(link, records)
                if (newRound) toast(app, I18n.t("toast_newround"))
                val name = I18n.poolName(link.poolId.toIntOrNull() ?: 0)
                Session.log(I18n.t("toast_ok", name, records.size))
                toast(app, I18n.t("toast_ok", name, records.size))
                if (Session.count() >= Session.ORDER.size) {
                    toast(app, I18n.t("toast_done_all"))
                    DnsVpnService.instance?.requestStop()
                }
            } catch (e: GachaException) {
                fail(app, e.message ?: "")
            } catch (e: java.net.ConnectException) {
                fail(app, I18n.t("net_err"))
            } catch (e: java.net.UnknownHostException) {
                fail(app, I18n.t("net_err"))
            } catch (e: Exception) {
                fail(app, "${e.javaClass.simpleName} ${e.message ?: ""}")
            }
        }
        return Result.STARTED
    }

    private fun fail(app: Context, msg: String) {
        Session.log(I18n.t("toast_fail", msg))
        toast(app, I18n.t("toast_fail", msg))
    }
}
