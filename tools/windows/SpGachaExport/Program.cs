namespace SpGachaExport;

internal static class Program
{
    [STAThread]
    private static void Main()
    {
        using var mutex = new Mutex(true, "SpGachaExport.SingleInstance", out bool created);
        if (!created) return;

        // 若上次異常結束，先清掉本工具留下的系統代理設定
        ProxyGuard.CleanupStale();

        AppDomain.CurrentDomain.UnhandledException += (_, _) => ProxyGuard.Stop();
        Application.ThreadException += (_, e) =>
        {
            ProxyGuard.Stop();
            MessageBox.Show(e.Exception.Message, "sp-gacha-export", MessageBoxButtons.OK, MessageBoxIcon.Error);
        };

        ApplicationConfiguration.Initialize();
        Application.Run(new MainForm());
    }
}
