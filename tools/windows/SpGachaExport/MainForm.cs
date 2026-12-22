using System.Diagnostics;
using System.Drawing.Drawing2D;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;

namespace SpGachaExport;

public sealed class MainForm : Form
{
    private const int WM_CLIPBOARDUPDATE = 0x031D;

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool AddClipboardFormatListener(IntPtr hwnd);

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool RemoveClipboardFormatListener(IntPtr hwnd);

    private static readonly Color Paper = Color.FromArgb(0xE8, 0xE3, 0xD6);
    private static readonly Color Ink = Color.FromArgb(0x1B, 0x1B, 0x1F);
    private static readonly Color Red = Color.FromArgb(0xB3, 0x26, 0x1E);
    private static readonly Color Muted = Color.FromArgb(0x5B, 0x57, 0x4E);
    private static readonly Color Light = Color.FromArgb(0xF2, 0xEE, 0xE3);
    private const string FontName = "Microsoft JhengHei UI";

    private sealed class Surface : Panel
    {
        public Action<Graphics>? OnDraw;

        public Surface()
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer |
                     ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true);
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            e.Graphics.Clear(BackColor);
            OnDraw?.Invoke(e.Graphics);
        }
    }

    private readonly float _k;
    private readonly Font _fSmall, _fBody, _fBold, _fTitle, _fNote, _fSec, _fBtn, _fBtnBold, _fLink, _fLinkBold;
    private readonly Font _fNum, _fStep, _fStepDone, _fHead, _fCount, _fCountBold;
    private readonly Surface _side = new();
    private readonly Surface _table = new();
    private readonly Label _no, _status, _msgLabel, _note, _sec, _action, _langZh, _langEn, _folder;
    private readonly Button _copyBtn, _saveBtn;
    private readonly NotifyIcon _tray = new();

    private string _msg = "";
    private bool _msgErr;
    private bool _busy;
    private bool _pending;
    private bool _saved;
    private string? _lastSaved;

    private int S(int v) => (int)Math.Round(v * _k);

    private Font F(float pt, FontStyle st = FontStyle.Regular) => new(FontName, pt, st, GraphicsUnit.Point);

    private static string T(string k) => I18n.T(k);

    public MainForm()
    {
        Settings.Load();
        _k = DeviceDpi / 96f;
        AutoScaleMode = AutoScaleMode.None;
        FormBorderStyle = FormBorderStyle.FixedSingle;
        MaximizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = Paper;
        ClientSize = new Size(S(1040), S(680));

        _fSmall = F(8.5f); _fBody = F(10f); _fBold = F(11f, FontStyle.Bold); _fTitle = F(24f, FontStyle.Bold);
        _fNote = F(11f); _fSec = F(13f, FontStyle.Bold); _fBtn = F(10.5f); _fBtnBold = F(10.5f, FontStyle.Bold);
        _fLink = F(10f, FontStyle.Underline); _fLinkBold = F(10f, FontStyle.Bold | FontStyle.Underline);
        _fNum = F(18f, FontStyle.Bold); _fStep = F(12.5f, FontStyle.Bold); _fStepDone = F(12.5f, FontStyle.Bold | FontStyle.Strikeout);
        _fHead = F(8.5f); _fCount = F(11.5f); _fCountBold = F(11.5f, FontStyle.Bold);

        _side.SetBounds(0, 0, S(260), ClientSize.Height);
        _side.BackColor = Paper;
        _side.OnDraw = DrawSide;
        Controls.Add(_side);

        _no = L(_fSmall, Muted, 296, 26, 400, 20);
        _status = L(_fTitle, Ink, 296, 46, 560, 52);
        _langZh = L(_fLink, Ink, 868, 22, 58, 22, ContentAlignment.TopRight);
        _langEn = L(_fLink, Ink, 930, 22, 74, 22, ContentAlignment.TopRight);
        _action = L(_fLink, Ink, 760, 76, 244, 24, ContentAlignment.TopRight);
        _note = L(_fNote, Red, 296, 112, 708, 56);
        _msgLabel = L(_fBody, Muted, 296, 174, 708, 24);
        _sec = L(_fSec, Ink, 296, 208, 600, 28);
        _langZh.Text = "中文"; _langEn.Text = "English";
        _langZh.Cursor = _langEn.Cursor = _action.Cursor = Cursors.Hand;
        _langZh.Click += (_, _) => SetLang("zh");
        _langEn.Click += (_, _) => SetLang("en");
        _action.Click += (_, _) => ToggleIntercept();

        _table.SetBounds(S(296), S(244), S(708), S(250));
        _table.BackColor = Paper;
        _table.OnDraw = DrawTable;
        Controls.Add(_table);

        _folder = L(_fLink, Muted, 296, 614, 300, 24);
        _folder.Cursor = Cursors.Hand;
        _folder.Click += (_, _) => OpenFolder();
        _copyBtn = MakeButton(false, 626, 600, 170, 46);
        _saveBtn = MakeButton(true, 810, 600, 194, 46);
        _copyBtn.Click += (_, _) => CopyJson();
        _saveBtn.Click += (_, _) => Save();

        _tray.Icon = SystemIcons.Application;
        _tray.Visible = true;

        ApplyTexts();
    }

    // ---------- 建立控制項 ----------

    private Label L(Font f, Color c, int x, int y, int w, int h, ContentAlignment a = ContentAlignment.TopLeft)
    {
        var l = new Label
        {
            Font = f, ForeColor = c, BackColor = Color.Transparent, AutoSize = false, UseMnemonic = false,
            Left = S(x), Top = S(y), Width = S(w), Height = S(h), TextAlign = a,
        };
        Controls.Add(l);
        return l;
    }

    private Button MakeButton(bool primary, int x, int y, int w, int h)
    {
        var b = new InkButton
        {
            Primary = primary,
            Left = S(x), Top = S(y), Width = S(w), Height = S(h),
            Font = primary ? _fBtnBold : _fBtn,
        };
        Controls.Add(b);
        return b;
    }

    /// <summary>自行繪製的按鈕：停用時改為紙色底、灰框灰字，避免黑底配灰字看不清楚。</summary>
    private sealed class InkButton : Button
    {
        public bool Primary;
        private bool _hover;

        public InkButton()
        {
            SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint |
                     ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
            Cursor = Cursors.Hand;
        }

        protected override void OnMouseEnter(EventArgs e) { _hover = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { _hover = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnEnabledChanged(EventArgs e) { Invalidate(); base.OnEnabledChanged(e); }

        protected override void OnPaint(PaintEventArgs e)
        {
            Color fill, border, text;
            if (!Enabled)
            {
                fill = Paper;
                border = Color.FromArgb(0xA8, 0xA3, 0x98);
                text = Color.FromArgb(0x8C, 0x87, 0x7C);
            }
            else if (Primary)
            {
                fill = _hover ? Color.FromArgb(0x35, 0x35, 0x3B) : Ink;
                border = Ink;
                text = Light;
            }
            else
            {
                fill = _hover ? Color.FromArgb(0xDB, 0xD5, 0xC6) : Paper;
                border = Ink;
                text = Ink;
            }

            var g = e.Graphics;
            using (var br = new SolidBrush(fill)) g.FillRectangle(br, ClientRectangle);
            var bw = Math.Max(2, (int)Math.Round(2 * DeviceDpi / 96f));
            using (var pen = new Pen(border, bw) { Alignment = System.Drawing.Drawing2D.PenAlignment.Inset })
                g.DrawRectangle(pen, 0, 0, Width - 1, Height - 1);
            TextRenderer.DrawText(g, Text, Font, ClientRectangle, text,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter |
                TextFormatFlags.NoPadding | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);
        }
    }

    // ---------- 畫面文字與狀態 ----------

    private void SetLang(string lang)
    {
        I18n.Lang = lang;
        Settings.Save();
        ApplyTexts();
    }

    private void ApplyTexts()
    {
        Text = T("title");
        var zh = I18n.Lang == "zh";
        _langZh.Font = zh ? _fLinkBold : _fLink;
        _langZh.ForeColor = zh ? Ink : Muted;
        _langEn.Font = zh ? _fLink : _fLinkBold;
        _langEn.ForeColor = zh ? Muted : Ink;
        _folder.Text = T("folder");
        _copyBtn.Text = T("copy");
        _saveBtn.Text = T("save");
        RefreshAll();
    }

    private void RefreshAll()
    {
        var run = ProxyGuard.Active;
        var snap = Session.Snapshot();
        _no.Text = $"NO.{Settings.Exports:0000}　{DateTime.Now:yyyy-MM-dd}";
        _status.Text = T(run ? "status_wait" : "status_idle");
        _action.Text = T(run ? "stop" : "start");
        _note.Text = T(run ? "note_run" : "note_idle");
        _sec.Text = $"{T("sec")}　{snap.Count} / {Session.Order.Length}";
        _msgLabel.Text = _msg;
        _msgLabel.ForeColor = _msgErr ? Red : Muted;
        var has = snap.Count > 0;
        _copyBtn.Enabled = has;
        _saveBtn.Enabled = has;
        _side.Invalidate();
        _table.Invalidate();
    }

    private void SetMsg(string text, bool error)
    {
        _msg = text;
        _msgErr = error;
        _msgLabel.Text = text;
        _msgLabel.ForeColor = error ? Red : Muted;
    }

    private void Balloon(string text, bool error = false)
    {
        _tray.ShowBalloonTip(4000, T("title"), text, error ? ToolTipIcon.Warning : ToolTipIcon.Info);
    }

    // ---------- 繪製 ----------

    private static string Mask(string? uid)
    {
        if (string.IsNullOrEmpty(uid)) return "—";
        return uid.Length >= 6 ? uid.Substring(0, 4) + "•••••" + uid[^1] : uid;
    }

    private void DrawText(Graphics g, string text, Font f, Color c, Rectangle r, TextFormatFlags flags)
    {
        TextRenderer.DrawText(g, text, f, r, c,
            flags | TextFormatFlags.NoPadding | TextFormatFlags.EndEllipsis | TextFormatFlags.SingleLine);
    }

    private void DrawSide(Graphics g)
    {
        using (var pen = new Pen(Ink, S(2)) { DashStyle = DashStyle.Dash })
            g.DrawLine(pen, _side.Width - S(1), 0, _side.Width - S(1), _side.Height);

        var run = ProxyGuard.Active;
        var has = Session.Count > 0;
        // 0 = 等待、1 = 進行中、2 = 完成
        var state = new[]
        {
            run || has ? 2 : 1,
            run || has ? 1 : 0,
            _saved ? 2 : 0,
        };
        var titles = new[] { T("step1_t"), T("step2_t"), T("step3_t") };
        var descs = new[] { T("step1_d"), T("step2_d"), T("step3_d") };
        for (var i = 0; i < 3; i++)
        {
            var y = S(30 + i * 92);
            var st = state[i];
            DrawText(g, $"0{i + 1}", _fNum, st == 1 ? Red : Muted,
                new Rectangle(S(24), y, S(44), S(32)), TextFormatFlags.Left);
            var tf = st == 2 ? _fStepDone : _fStep;
            var tr = new Rectangle(S(72), y + S(2), S(176), S(26));
            DrawText(g, titles[i], tf, st == 1 ? Ink : Muted, tr, TextFormatFlags.Left);
            if (st == 1)
            {
                var w = TextRenderer.MeasureText(g, titles[i], tf, new Size(S(176), S(26)), TextFormatFlags.NoPadding).Width;
                using var pen = new Pen(Red, S(3));
                g.DrawLine(pen, S(72), y + S(30), S(72) + Math.Min(w, S(176)), y + S(30));
            }
            DrawText(g, descs[i], _fSmall, Muted, new Rectangle(S(72), y + S(38), S(176), S(34)), TextFormatFlags.Left | TextFormatFlags.WordBreak);
        }
        DrawText(g, "UID " + Mask(Session.Uid), _fSmall, Muted,
            new Rectangle(S(24), _side.Height - S(48), S(220), S(20)), TextFormatFlags.Left);
    }

    private void DrawTable(Graphics g)
    {
        var w = _table.Width;
        int c0 = 0, c1 = (int)(w * 0.38), c2 = (int)(w * 0.52), c3 = (int)(w * 0.72);
        var head = _fHead;
        var hy = S(4);
        var hh = S(24);
        DrawText(g, T("th_pool"), head, Muted, new Rectangle(c0 + S(6), hy, c1 - c0, hh), TextFormatFlags.Left);
        DrawText(g, T("th_id"), head, Muted, new Rectangle(c1, hy, c2 - c1, hh), TextFormatFlags.Left);
        DrawText(g, T("th_count"), head, Muted, new Rectangle(c2, hy, c3 - c2 - S(6), hh), TextFormatFlags.Right);
        DrawText(g, T("th_status"), head, Muted, new Rectangle(c3, hy, w - c3 - S(6), hh), TextFormatFlags.Right);
        using (var p2 = new Pen(Ink, S(2))) g.DrawLine(p2, 0, S(30), w, S(30));

        var snap = Session.Snapshot();
        var rowH = S(40);
        using var thin = new Pen(Color.FromArgb(72, Ink), 1);
        for (var i = 0; i < Session.Order.Length; i++)
        {
            var id = Session.Order[i];
            var y = S(34) + i * rowH;
            snap.TryGetValue(id, out var p);
            var done = p != null;
            DrawText(g, I18n.PoolName(id), _fBold, done ? Ink : Muted, new Rectangle(c0 + S(6), y, c1 - c0 - S(8), rowH), TextFormatFlags.Left | TextFormatFlags.VerticalCenter);
            DrawText(g, id.ToString(), _fBody, Muted, new Rectangle(c1, y, c2 - c1, rowH), TextFormatFlags.Left | TextFormatFlags.VerticalCenter);
            DrawText(g, done ? p!.Records.Count.ToString() : "—", done ? _fCountBold : _fCount, done ? Ink : Muted,
                new Rectangle(c2, y, c3 - c2 - S(6), rowH), TextFormatFlags.Right | TextFormatFlags.VerticalCenter);
            var st = done ? I18n.T("st_done", DateTime.Parse(p!.FetchedAt, null, System.Globalization.DateTimeStyles.RoundtripKind).ToString("HH:mm")) : T("st_wait");
            DrawText(g, st, _fBody, Muted, new Rectangle(c3, y, w - c3 - S(6), rowH), TextFormatFlags.Right | TextFormatFlags.VerticalCenter);
            var by = y + rowH - 1;
            if (i == Session.Order.Length - 1)
                using (var p2 = new Pen(Ink, S(2))) g.DrawLine(p2, 0, by, w, by);
            else
                g.DrawLine(thin, 0, by, w, by);
        }
    }

    // ---------- 攔截 ----------

    private void ToggleIntercept()
    {
        if (ProxyGuard.Active) StopIntercept(false);
        else StartIntercept();
    }

    private void StartIntercept()
    {
        try
        {
            ProxyGuard.Start();
            SetMsg("", false);
        }
        catch (SocketException)
        {
            SetMsg(T("msg_port"), true);
        }
        catch (Exception ex)
        {
            SetMsg(I18n.T("msg_start_err", ex.Message), true);
        }
        RefreshAll();
    }

    private void StopIntercept(bool auto)
    {
        ProxyGuard.Stop();
        if (!auto && Session.Count > 0) SetMsg(T("after_stop"), false);
        RefreshAll();
    }

    // ---------- 剪貼簿（在背景自動偵測） ----------

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        AddClipboardFormatListener(Handle);
    }

    protected override void WndProc(ref Message m)
    {
        if (m.Msg == WM_CLIPBOARDUPDATE) BeginInvoke(new Action(HandleClipboard));
        base.WndProc(ref m);
    }

    private static string? ClipText()
    {
        for (var i = 0; i < 5; i++)
        {
            try { return Clipboard.ContainsText() ? Clipboard.GetText() : null; }
            catch (ExternalException) { Thread.Sleep(30); }
        }
        return null;
    }

    private async void HandleClipboard()
    {
        if (_busy) { _pending = true; return; }
        var text = ClipText();
        if (string.IsNullOrEmpty(text)) return;
        var link = LinkParser.Find(text);
        if (link == null) return;
        try { Clipboard.SetText(" "); } catch { /* 忽略 */ }

        if (!Session.TryUse(link.Ticket))
        {
            SetMsg(T("msg_used"), true);
            Balloon(T("msg_used"), true);
            return;
        }

        _busy = true;
        SetMsg(I18n.T("msg_fetching", link.PoolId, link.AgeSeconds), false);
        try
        {
            var client = new GachaClient(m => BeginInvoke(new Action(() => SetMsg(m, false))));
            var records = await client.FetchAllAsync(link);
            var newRound = Session.Add(link, records);
            _saved = false;
            int.TryParse(link.PoolId, out var pid);
            var ok = I18n.T("msg_ok", I18n.PoolName(pid), records.Count);
            SetMsg(ok, false);
            Balloon(newRound ? T("msg_newround") + "\n" + ok : ok);
            if (Session.Count >= Session.Order.Length)
            {
                Balloon(T("msg_all_done"));
                StopIntercept(true);
                SetMsg(T("msg_all_done"), false);
            }
        }
        catch (Exception ex)
        {
            var m = I18n.T("msg_fail", ex.Message);
            SetMsg(m, true);
            Balloon(m, true);
        }
        finally
        {
            _busy = false;
            RefreshAll();
            if (_pending) { _pending = false; HandleClipboard(); }
        }
    }

    // ---------- 匯出 ----------

    private void CopyJson()
    {
        var json = Session.BuildJson();
        if (json == null) { SetMsg(T("empty"), true); return; }
        try
        {
            Clipboard.SetText(json);
            Settings.Exports++;
            Settings.Save();
            SetMsg(T("copied"), false);
        }
        catch (Exception ex) { SetMsg(I18n.T("msg_fail", ex.Message), true); }
        RefreshAll();
    }

    private void Save()
    {
        var json = Session.BuildJson();
        if (json == null) { SetMsg(T("empty"), true); return; }
        using var dlg = new SaveFileDialog
        {
            Filter = "JSON (*.json)|*.json",
            FileName = $"silver-palace_{Session.Uid}_{DateTime.Now:yyyyMMdd-HHmmss}.json",
            InitialDirectory = _lastSaved != null ? Path.GetDirectoryName(_lastSaved)! : Environment.GetFolderPath(Environment.SpecialFolder.Desktop),
            OverwritePrompt = true,
        };
        if (dlg.ShowDialog(this) != DialogResult.OK) return;
        try
        {
            File.WriteAllText(dlg.FileName, json, new UTF8Encoding(false));
            _lastSaved = dlg.FileName;
            _saved = true;
            Settings.Exports++;
            Settings.Save();
            SetMsg(I18n.T("saved", dlg.FileName), false);
        }
        catch (Exception ex) { SetMsg(I18n.T("msg_fail", ex.Message), true); }
        RefreshAll();
    }

    private void OpenFolder()
    {
        try
        {
            if (_lastSaved != null)
                Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{_lastSaved}\"") { UseShellExecute = true });
            else
                Process.Start(new ProcessStartInfo("explorer.exe", $"\"{Environment.GetFolderPath(Environment.SpecialFolder.Desktop)}\"") { UseShellExecute = true });
        }
        catch { /* 忽略 */ }
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        ProxyGuard.Stop();
        try { RemoveClipboardFormatListener(Handle); } catch { /* 忽略 */ }
        _tray.Visible = false;
        _tray.Dispose();
        base.OnFormClosing(e);
    }
}
