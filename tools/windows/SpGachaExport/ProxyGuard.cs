using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using Microsoft.Win32;

namespace SpGachaExport;

/// <summary>
/// 在本機提供「代理自動設定檔 (PAC)」，只讓抽卡網域連不上，其他網站照常連線。
/// 結束時一定會還原使用者原本的系統代理設定。
/// </summary>
public static class ProxyGuard
{
    private const string RegPath = @"Software\Microsoft\Windows\CurrentVersion\Internet Settings";
    private const int Port = 18733;
    private static readonly string PacUrl = $"http://127.0.0.1:{Port}/proxy.pac";

    private const string Pac =
        "function FindProxyForURL(url, host) {\n" +
        "  if (shExpMatch(host, \"pd-release-*-gacha.silverpalacegame.com\")) return \"PROXY 127.0.0.1:9\";\n" +
        "  return \"DIRECT\";\n" +
        "}";

    [DllImport("wininet.dll", SetLastError = true)]
    private static extern bool InternetSetOption(IntPtr h, int option, IntPtr buffer, int length);

    private static TcpListener? _listener;
    private static CancellationTokenSource? _cts;
    private static string? _oldAuto;
    private static int _oldEnable;
    private static readonly object Gate = new();

    public static bool Active { get; private set; }

    private static void Refresh()
    {
        InternetSetOption(IntPtr.Zero, 39, IntPtr.Zero, 0); // INTERNET_OPTION_SETTINGS_CHANGED
        InternetSetOption(IntPtr.Zero, 37, IntPtr.Zero, 0); // INTERNET_OPTION_REFRESH
    }

    /// <summary>上次異常結束時，系統代理可能還指向本工具，啟動時先清掉。</summary>
    public static void CleanupStale()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(RegPath, true);
            if (key?.GetValue("AutoConfigURL") as string == PacUrl)
            {
                key.DeleteValue("AutoConfigURL", false);
                Refresh();
            }
        }
        catch { /* 忽略 */ }
    }

    public static void Start()
    {
        lock (Gate)
        {
            if (Active) return;
            using var key = Registry.CurrentUser.OpenSubKey(RegPath, true)
                            ?? throw new InvalidOperationException("Internet Settings not found");
            _oldAuto = key.GetValue("AutoConfigURL") as string;
            _oldEnable = key.GetValue("ProxyEnable") is int e ? e : 0;
            if (_oldAuto == PacUrl) _oldAuto = null;

            var listener = new TcpListener(IPAddress.Loopback, Port);
            listener.Start(); // 連接埠被占用時會丟出例外
            _listener = listener;
            _cts = new CancellationTokenSource();
            var ct = _cts.Token;
            _ = Task.Run(() => Serve(listener, ct));

            key.SetValue("AutoConfigURL", PacUrl, RegistryValueKind.String);
            Refresh();
            Active = true;
        }
    }

    public static void Stop()
    {
        lock (Gate)
        {
            if (!Active) return;
            Active = false;
            try { _cts?.Cancel(); _listener?.Stop(); } catch { /* 忽略 */ }
            try
            {
                using var key = Registry.CurrentUser.OpenSubKey(RegPath, true);
                if (key != null)
                {
                    if (!string.IsNullOrEmpty(_oldAuto)) key.SetValue("AutoConfigURL", _oldAuto, RegistryValueKind.String);
                    else key.DeleteValue("AutoConfigURL", false);
                    key.SetValue("ProxyEnable", _oldEnable, RegistryValueKind.DWord);
                }
                Refresh();
            }
            catch { /* 忽略 */ }
        }
    }

    private static async Task Serve(TcpListener l, CancellationToken ct)
    {
        var body = Encoding.ASCII.GetBytes(Pac);
        var head = Encoding.ASCII.GetBytes(
            "HTTP/1.1 200 OK\r\nContent-Type: application/x-ns-proxy-autoconfig\r\n" +
            $"Content-Length: {body.Length}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n");
        while (!ct.IsCancellationRequested)
        {
            TcpClient c;
            try { c = await l.AcceptTcpClientAsync(ct); }
            catch { break; }
            _ = Task.Run(async () =>
            {
                using (c)
                {
                    try
                    {
                        var s = c.GetStream();
                        var buf = new byte[4096];
                        await s.ReadAsync(buf, 0, buf.Length, ct);
                        await s.WriteAsync(head, 0, head.Length, ct);
                        await s.WriteAsync(body, 0, body.Length, ct);
                        await s.FlushAsync(ct);
                    }
                    catch { /* 忽略 */ }
                }
            });
        }
    }
}
