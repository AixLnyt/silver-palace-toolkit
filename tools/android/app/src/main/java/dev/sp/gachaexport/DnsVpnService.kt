package dev.sp.gachaexport

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executors

/**
 * 只作用於指定 App（預設為遊戲）的本機 VPN。
 * 只路由虛擬 DNS 位址：遊戲查詢抽卡網域時回覆「查無此網域」（NXDOMAIN），其他查詢轉給原本的 DNS，
 * 其餘流量完全不經過本服務。其他 App（包含本 App）不受影響。
 */
class DnsVpnService : VpnService() {

    companion object {
        const val ACTION_START = "dev.sp.gachaexport.START"
        const val ACTION_STOP = "dev.sp.gachaexport.STOP"
        const val EXTRA_PACKAGE = "pkg"
        private const val CHANNEL = "capture"
        private const val NOTIF_ID = 77
        const val DEFAULT_PACKAGE = "com.elementagames.silverpalace.google"

        @Volatile
        var running = false

        @Volatile
        var lastError: String? = null

        @Volatile
        var blockedCount = 0

        @Volatile
        var targetPackage: String = DEFAULT_PACKAGE

        @Volatile
        var instance: DnsVpnService? = null
    }

    private var pfd: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private val pool = Executors.newCachedThreadPool()
    private val writeLock = Any()

    private val progressListener: () -> Unit = { if (running) postNotification() }

    override fun onCreate() {
        super.onCreate()
        instance = this
        I18n.init(this)
        Session.addListener(progressListener)
    }

    /** 全部抓完時由背景呼叫，自動停止攔截。 */
    fun requestStop() {
        stopVpn()
        stopSelf()
    }

    private fun postNotification() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Capture", NotificationManager.IMPORTANCE_LOW))
            }
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val fetch = PendingIntent.getActivity(
                this, 1,
                Intent(this, CaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                flags
            )
            val stop = PendingIntent.getService(this, 2, Intent(this, DnsVpnService::class.java).setAction(ACTION_STOP), flags)
            val open = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                flags
            )
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
            b.setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(I18n.t("notif_title", Session.count()))
                .setContentText(I18n.t("notif_text"))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_edit), I18n.t("notif_fetch"), fetch).build())
                .addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), I18n.t("notif_stop"), stop).build())
            nm.notify(NOTIF_ID, b.build())
        } catch (e: Exception) {
            // 沒有通知權限時略過，仍可在 App 內操作
        }
    }

    private fun cancelNotification() {
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
        } catch (e: Exception) {
            // 忽略
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                stopSelf()
            }
            ACTION_START -> startVpn(intent.getStringExtra(EXTRA_PACKAGE) ?: DEFAULT_PACKAGE)
        }
        return START_NOT_STICKY
    }

    private fun startVpn(pkg: String) {
        if (running) return
        lastError = null
        blockedCount = 0
        targetPackage = pkg
        try {
            val builder = Builder()
                .setSession("破幕紀錄攔截")
                .addAddress("10.77.0.1", 32)
                .addDnsServer("10.77.0.2")
                .addRoute("10.77.0.2", 32)
                .setMtu(1500)
                .setBlocking(true)
                .addAllowedApplication(pkg)
            val fd = builder.establish()
            if (fd == null) {
                lastError = I18n.t("vpn_denied")
                stopSelf()
                return
            }
            pfd = fd
            running = true
            postNotification()
            worker = Thread { loop(fd) }.also { it.start() }
        } catch (e: PackageManager.NameNotFoundException) {
            lastError = I18n.t("pkg_missing", pkg)
            stopSelf()
        } catch (e: Exception) {
            lastError = "${e.javaClass.simpleName} ${e.message ?: ""}"
            stopSelf()
        }
    }

    private fun loop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (running) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                val q = DnsPacket.parse(buf, n) ?: continue
                if (DnsPacket.isBlocked(q.name)) {
                    blockedCount++
                    write(output, DnsPacket.wrap(q, DnsPacket.blockedDns(q)))
                } else {
                    pool.execute { forward(q, output) }
                }
            }
        } catch (e: IOException) {
            // 停止時關閉 TUN 會觸發，屬正常結束
        } finally {
            running = false
        }
    }

    private fun forward(q: DnsPacket.Query, output: FileOutputStream) {
        try {
            val up = upstream()
            DatagramSocket().use { s ->
                protect(s) // 讓這個連線不要再繞回 VPN
                s.soTimeout = 3000
                s.send(DatagramPacket(q.dns, q.dns.size, up, 53))
                val rb = ByteArray(4096)
                val rp = DatagramPacket(rb, rb.size)
                s.receive(rp)
                write(output, DnsPacket.wrap(q, rb.copyOf(rp.length)))
            }
        } catch (e: Exception) {
            // 逾時或失敗就不回覆，應用程式會自行重試
        }
    }

    private fun write(output: FileOutputStream, packet: ByteArray) {
        synchronized(writeLock) {
            try {
                output.write(packet)
            } catch (e: IOException) {
                // TUN 已關閉
            }
        }
    }

    private fun upstream(): InetAddress {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val lp = cm.getLinkProperties(cm.activeNetwork)
            val v4 = lp?.dnsServers?.firstOrNull { it is Inet4Address }
            if (v4 != null) return v4
        } catch (e: Exception) {
            // 改用備援
        }
        return InetAddress.getByName("1.1.1.1")
    }

    private fun stopVpn() {
        running = false
        cancelNotification()
        try {
            pfd?.close()
        } catch (e: IOException) {
            // 忽略
        }
        pfd = null
        worker = null
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        Session.removeListener(progressListener)
        instance = null
        stopVpn()
        pool.shutdownNow()
        super.onDestroy()
    }
}
