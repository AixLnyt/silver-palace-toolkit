use crate::{balloon, proxy};
use serde::Serialize;
use sp_gacha_export::{gacha, i18n, link, queue::Queue, session::*};
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tauri::{AppHandle, Emitter, Manager, WindowEvent};

struct Data {
    zh: bool,
    exports: u32,
    session: Session,
    jobs: Vec<(String, i32, bool)>, // (ticket, 卡池, 抓取中)，依複製順序
    frac: f64,                      // 目前卡池的抓取進度 0..1
    msg: String,
    msg_err: bool,
    saved: bool,
    last_saved: Option<PathBuf>,
}

struct App {
    data: Mutex<Data>,
    queue: Mutex<Queue>,
    hwnd: Mutex<isize>,
}

type Shared = Arc<App>;

// ---------- 設定（與 C# 版共用同一個檔案） ----------

fn settings_path() -> Option<PathBuf> {
    std::env::var_os("APPDATA").map(|d| PathBuf::from(d).join("SpGachaExport").join("settings.txt"))
}

fn load_settings() -> (bool, u32) {
    let system_zh = unsafe { windows_sys::Win32::Globalization::GetUserDefaultUILanguage() } & 0x3ff == 0x04;
    let text = settings_path().and_then(|p| std::fs::read_to_string(p).ok()).unwrap_or_default();
    let mut lines = text.lines();
    let zh = match lines.next() {
        Some("zh") => true,
        Some("en") => false,
        _ => system_zh,
    };
    (zh, lines.next().and_then(|n| n.parse().ok()).unwrap_or(0))
}

fn save_settings(d: &Data) {
    if let Some(p) = settings_path() {
        if let Some(dir) = p.parent() {
            let _ = std::fs::create_dir_all(dir);
        }
        let _ = std::fs::write(p, format!("{}\r\n{}\r\n", if d.zh { "zh" } else { "en" }, d.exports));
    }
}

// ---------- 畫面資料 ----------

#[derive(Serialize, Clone)]
struct Row {
    name: String,
    id: i32,
    count: Option<usize>,
    status: String,
    busy: bool,
}

#[derive(Serialize, Clone)]
struct View {
    zh: bool,
    text: HashMap<&'static str, String>,
    no: String,
    running: bool,
    uid: String,
    steps: [u8; 3], // 0 = 等待、1 = 進行中、2 = 完成
    progress: String,
    rows: Vec<Row>,
    queue: Vec<i32>,
    active: Option<i32>,
    frac: f64,
    msg: String,
    msg_err: bool,
    has_data: bool,
}

fn view(d: &Data) -> View {
    let zh = d.zh;
    let running = proxy::active();
    let has = !d.session.pools.is_empty();
    let keys = [
        "step1_t", "step1_d", "step2_t", "step2_d", "step3_t", "step3_d", "th_pool", "th_id", "th_count",
        "th_status", "folder", "copy", "save", "sec",
    ];
    let mut text: HashMap<&'static str, String> = keys.iter().map(|k| (*k, i18n::t(zh, k))).collect();
    text.insert("status", i18n::t(zh, if running { "status_wait" } else { "status_idle" }));
    text.insert("action", i18n::t(zh, if running { "stop" } else { "start" }));
    text.insert("note", i18n::t(zh, if running { "note_run" } else { "note_idle" }));

    let rows = ORDER
        .iter()
        .map(|&id| {
            let pool = d.session.pools.get(&id);
            let job = d.jobs.iter().filter(|j| j.1 == id).map(|j| j.2).max();
            let status = match (job, pool) {
                (Some(true), _) => i18n::t(zh, "st_fetching"),
                (Some(false), _) => i18n::t(zh, "st_queued"),
                (None, Some(p)) => i18n::tf(zh, "st_done", &[p.fetched_at.get(11..16).unwrap_or("")]),
                (None, None) => i18n::t(zh, "st_wait"),
            };
            Row { name: i18n::pool_name(zh, id), id, count: pool.map(|p| p.total), status, busy: job.is_some() }
        })
        .collect();

    let uid = match d.session.uid.as_deref() {
        None => "—".to_string(),
        Some(u) if u.len() >= 6 && u.is_ascii() => format!("{}•••••{}", &u[..4], &u[u.len() - 1..]),
        Some(u) => u.to_string(),
    };
    View {
        zh,
        text,
        no: format!("NO.{:04}　{}", d.exports, chrono::Local::now().format("%Y-%m-%d")),
        running,
        uid,
        steps: [
            if running || has { 2 } else { 1 },
            u8::from(running || has),
            if d.saved { 2 } else { 0 },
        ],
        progress: format!("{} / {}", d.session.pools.len(), ORDER.len()),
        rows,
        queue: d.jobs.iter().filter(|j| !j.2).map(|j| j.1).collect(),
        active: d.jobs.iter().find(|j| j.2).map(|j| j.1),
        frac: d.frac,
        msg: d.msg.clone(),
        msg_err: d.msg_err,
        has_data: has,
    }
}

fn update(handle: &AppHandle, app: &Shared, f: impl FnOnce(&mut Data)) {
    let v = {
        let mut d = app.data.lock().unwrap();
        f(&mut d);
        view(&d)
    };
    let _ = handle.emit("view", v);
}

fn message(d: &mut Data, text: String, error: bool) {
    d.msg = text;
    d.msg_err = error;
}

fn notify(app: &Shared, zh: bool, text: &str, error: bool) {
    balloon::show(*app.hwnd.lock().unwrap(), &i18n::t(zh, "title"), text, error);
}

// ---------- 剪貼簿與抓取 ----------

fn watch_clipboard(handle: AppHandle, app: Shared) {
    std::thread::spawn(move || {
        let sequence = || unsafe { windows_sys::Win32::System::DataExchange::GetClipboardSequenceNumber() };
        let mut last = sequence();
        loop {
            std::thread::sleep(Duration::from_millis(100));
            let now = sequence();
            if now == last {
                continue;
            }
            // 剪貼簿可能暫時被其他程式占用，稍後再試
            let mut text = None;
            for _ in 0..5 {
                match arboard::Clipboard::new().and_then(|mut c| c.get_text()) {
                    Ok(t) => {
                        text = Some(t);
                        break;
                    }
                    Err(arboard::Error::ContentNotAvailable) => break,
                    Err(_) => std::thread::sleep(Duration::from_millis(30)),
                }
            }
            last = now;
            if let Some(found) = text.as_deref().and_then(link::find) {
                let _ = arboard::Clipboard::new().and_then(|mut c| c.set_text(" "));
                handle_link(&handle, &app, found);
            }
        }
    });
}

fn handle_link(handle: &AppHandle, app: &Shared, link: link::Link) {
    if !app.data.lock().unwrap().session.try_use(&link.ticket) {
        let zh = app.data.lock().unwrap().zh;
        let m = i18n::t(zh, "msg_used");
        notify(app, zh, &m, true);
        update(handle, app, |d| message(d, m, true));
        return;
    }

    let (mut zh, mut waiting) = (true, 0);
    let ticket = link.ticket.clone();
    update(handle, app, |d| {
        zh = d.zh;
        waiting = d.jobs.len();
        d.jobs.push((ticket, link.pool_id, false));
        let pool = link.pool_id.to_string();
        let text = if waiting == 0 {
            i18n::tf(zh, "msg_fetching", &[&pool, &link.age_seconds().to_string()])
        } else {
            i18n::tf(zh, "msg_queued", &[&i18n::pool_name(zh, link.pool_id), &waiting.to_string()])
        };
        message(d, text, false);
    });

    let first_link = link.clone();
    let (h, a) = (handle.clone(), app.clone());
    app.queue.lock().unwrap().push(
        move || gacha::Client::new(zh)?.redeem(&first_link),
        move |redeemed| {
            let result = redeemed.and_then(|r| {
                update(&h, &a, |d| {
                    d.frac = 0.0;
                    if let Some(j) = d.jobs.iter_mut().find(|j| j.0 == link.ticket) {
                        j.2 = true;
                    }
                });
                gacha::Client::new(zh)?.fetch_pages(&r, |page, total| {
                    update(&h, &a, |d| {
                        d.frac = page as f64 / total as f64;
                        message(d, i18n::tf(d.zh, "msg_page", &[&page.to_string(), &total.to_string()]), false)
                    })
                })
            });
            finish(&h, &a, &link, result);
        },
    );
}

fn finish(handle: &AppHandle, app: &Shared, link: &link::Link, result: Result<Vec<Record>, String>) {
    let mut balloons: Vec<(String, bool)> = Vec::new();
    let mut all_done = false;
    let mut zh = true;
    update(handle, app, |d| {
        zh = d.zh;
        d.jobs.retain(|j| j.0 != link.ticket);
        let name = i18n::pool_name(zh, link.pool_id);
        match result {
            Ok(records) => {
                let ok = i18n::tf(zh, "msg_ok", &[&name, &records.len().to_string()]);
                if d.session.add(link, records) {
                    balloons.push((format!("{}\n{ok}", i18n::t(zh, "msg_newround")), false));
                } else {
                    balloons.push((ok.clone(), false));
                }
                d.saved = false;
                message(d, ok, false);
            }
            Err(e) => {
                let m = i18n::tf(zh, "msg_fail_pool", &[&name, &e]);
                balloons.push((m.clone(), true));
                message(d, m, true);
            }
        }
        all_done = d.session.pools.len() >= ORDER.len() && d.jobs.is_empty() && proxy::active();
    });
    if all_done {
        proxy::stop();
        let m = i18n::t(zh, "msg_all_done");
        balloons.push((m.clone(), false));
        update(handle, app, |d| message(d, m, false));
    }
    for (text, error) in balloons {
        notify(app, zh, &text, error);
    }
}

// ---------- 畫面指令 ----------

#[tauri::command]
fn state(app: tauri::State<'_, Shared>) -> View {
    view(&app.data.lock().unwrap())
}

#[tauri::command]
fn set_lang(handle: AppHandle, app: tauri::State<'_, Shared>, zh: bool) {
    update(&handle, app.inner(), |d| {
        d.zh = zh;
        save_settings(d);
    });
    if let Some(w) = handle.get_webview_window("main") {
        let _ = w.set_title(&i18n::t(zh, "title"));
    }
}

#[tauri::command]
fn toggle(handle: AppHandle, app: tauri::State<'_, Shared>) {
    update(&handle, app.inner(), |d| {
        if proxy::active() {
            proxy::stop();
            if !d.session.pools.is_empty() {
                message(d, i18n::t(d.zh, "after_stop"), false);
            }
            return;
        }
        match proxy::start() {
            Ok(()) => message(d, String::new(), false),
            Err(proxy::StartError::PortInUse) => message(d, i18n::t(d.zh, "msg_port"), true),
            Err(proxy::StartError::Other(e)) => message(d, i18n::tf(d.zh, "msg_start_err", &[&e]), true),
        }
    });
}

#[tauri::command]
fn copy_json(handle: AppHandle, app: tauri::State<'_, Shared>) -> bool {
    let mut ok = false;
    update(&handle, app.inner(), |d| {
        let Some(json) = d.session.build_json() else {
            return message(d, i18n::t(d.zh, "empty"), true);
        };
        match arboard::Clipboard::new().and_then(|mut c| c.set_text(json)) {
            Ok(()) => {
                ok = true;
                d.exports += 1;
                save_settings(d);
                message(d, i18n::t(d.zh, "copied"), false);
            }
            Err(e) => message(d, i18n::tf(d.zh, "msg_fail", &[&e.to_string()]), true),
        }
    });
    ok
}

#[tauri::command]
async fn save_json(handle: AppHandle, app: tauri::State<'_, Shared>) -> Result<bool, ()> {
    // 先取出資料再開對話框，避免對話框開著時卡住背景抓取
    let (json, name, dir, zh) = {
        let d = app.data.lock().unwrap();
        (
            d.session.build_json(),
            format!(
                "silver-palace_{}_{}.json",
                d.session.uid.as_deref().unwrap_or("unknown"),
                chrono::Local::now().format("%Y%m%d-%H%M%S")
            ),
            d.last_saved.as_ref().and_then(|p| p.parent().map(PathBuf::from)),
            d.zh,
        )
    };
    let Some(json) = json else {
        update(&handle, app.inner(), |d| message(d, i18n::t(zh, "empty"), true));
        return Ok(false);
    };
    let mut dialog = rfd::AsyncFileDialog::new().add_filter("JSON", &["json"]).set_file_name(&name);
    if let Some(dir) = dir.or_else(desktop) {
        dialog = dialog.set_directory(dir);
    }
    if let Some(window) = handle.get_webview_window("main") {
        dialog = dialog.set_parent(&window);
    }
    let Some(file) = dialog.save_file().await else { return Ok(false) };
    let mut ok = false;
    let path = file.path().to_path_buf();
    update(&handle, app.inner(), |d| match std::fs::write(&path, json) {
        Ok(()) => {
            ok = true;
            d.saved = true;
            d.exports += 1;
            save_settings(d);
            message(d, i18n::tf(zh, "saved", &[&path.display().to_string()]), false);
            d.last_saved = Some(path.clone());
        }
        Err(e) => message(d, i18n::tf(zh, "msg_fail", &[&e.to_string()]), true),
    });
    Ok(ok)
}

fn desktop() -> Option<PathBuf> {
    std::env::var_os("USERPROFILE").map(|p| PathBuf::from(p).join("Desktop"))
}

#[tauri::command]
fn open_folder(app: tauri::State<'_, Shared>) {
    use std::os::windows::process::CommandExt;
    let last = app.data.lock().unwrap().last_saved.clone();
    let mut cmd = std::process::Command::new("explorer.exe");
    match (last, desktop()) {
        (Some(p), _) => {
            cmd.raw_arg(format!("/select,\"{}\"", p.display()));
        }
        (None, Some(d)) => {
            cmd.arg(d);
        }
        (None, None) => {}
    }
    let _ = cmd.spawn();
}

pub fn run() {
    let (zh, exports) = load_settings();
    let app: Shared = Arc::new(App {
        data: Mutex::new(Data {
            zh,
            exports,
            session: Session::default(),
            jobs: Vec::new(),
            frac: 0.0,
            msg: String::new(),
            msg_err: false,
            saved: false,
            last_saved: None,
        }),
        queue: Mutex::new(Queue::new()),
        hwnd: Mutex::new(0),
    });
    let shared = app.clone();
    let result = tauri::Builder::default()
        .manage(app.clone())
        .invoke_handler(tauri::generate_handler![state, set_lang, toggle, copy_json, save_json, open_folder])
        .setup(move |tauri_app| {
            if let Some(w) = tauri_app.get_webview_window("main") {
                let _ = w.set_title(&i18n::t(zh, "title"));
                let hwnd = w.hwnd()?.0 as isize;
                *shared.hwnd.lock().unwrap() = hwnd;
                balloon::add(hwnd, &i18n::t(zh, "title"));
            }
            watch_clipboard(tauri_app.handle().clone(), shared.clone());
            Ok(())
        })
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { .. } | WindowEvent::Destroyed = event {
                proxy::stop();
                balloon::remove(*window.state::<Shared>().hwnd.lock().unwrap());
            }
        })
        .run(tauri::generate_context!());
    proxy::stop();
    if let Err(e) = result {
        crate::error_box(&e.to_string());
    }
}
