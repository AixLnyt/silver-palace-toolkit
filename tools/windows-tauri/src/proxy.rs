//! 本機提供代理自動設定檔 (PAC)，只讓抽卡網域連不上；結束時還原使用者原本的系統代理。
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use windows_sys::Win32::Networking::WinInet::{
    InternetSetOptionW, INTERNET_OPTION_REFRESH, INTERNET_OPTION_SETTINGS_CHANGED,
};
use winreg::enums::{HKEY_CURRENT_USER, KEY_READ, KEY_WRITE};
use winreg::RegKey;

const REG_PATH: &str = r"Software\Microsoft\Windows\CurrentVersion\Internet Settings";
const PORT: u16 = 18733;
const PAC: &str = "function FindProxyForURL(url, host) {\n  if (shExpMatch(host, \"pd-release-*-gacha.silverpalacegame.com\")) return \"PROXY 127.0.0.1:9\";\n  return \"DIRECT\";\n}";

struct Running {
    stop: Arc<AtomicBool>,
    old_auto: Option<String>,
    old_enable: u32,
}

static STATE: Mutex<Option<Running>> = Mutex::new(None);

fn pac_url() -> String {
    format!("http://127.0.0.1:{PORT}/proxy.pac")
}

fn settings() -> std::io::Result<RegKey> {
    RegKey::predef(HKEY_CURRENT_USER).open_subkey_with_flags(REG_PATH, KEY_READ | KEY_WRITE)
}

fn refresh() {
    unsafe {
        InternetSetOptionW(std::ptr::null(), INTERNET_OPTION_SETTINGS_CHANGED, std::ptr::null(), 0);
        InternetSetOptionW(std::ptr::null(), INTERNET_OPTION_REFRESH, std::ptr::null(), 0);
    }
}

pub fn active() -> bool {
    STATE.lock().map(|s| s.is_some()).unwrap_or(false)
}

/// 上次異常結束時，系統代理可能還指向本工具，啟動時先清掉。
pub fn cleanup_stale() {
    let Ok(key) = settings() else { return };
    if key.get_value::<String, _>("AutoConfigURL").is_ok_and(|v| v == pac_url()) {
        let _ = key.delete_value("AutoConfigURL");
        refresh();
    }
}

pub enum StartError {
    PortInUse,
    Other(String),
}

pub fn start() -> Result<(), StartError> {
    let other = |e: std::io::Error| StartError::Other(e.to_string());
    let mut state = STATE.lock().map_err(|e| StartError::Other(e.to_string()))?;
    if state.is_some() {
        return Ok(());
    }
    let key = settings().map_err(other)?;
    let old_auto = key.get_value::<String, _>("AutoConfigURL").ok().filter(|v| *v != pac_url());
    let old_enable = key.get_value::<u32, _>("ProxyEnable").unwrap_or(0);

    let listener = TcpListener::bind(("127.0.0.1", PORT)).map_err(|_| StartError::PortInUse)?;
    listener.set_nonblocking(true).map_err(other)?;
    let stop = Arc::new(AtomicBool::new(false));
    let flag = stop.clone();
    std::thread::spawn(move || {
        while !flag.load(Ordering::Relaxed) {
            match listener.accept() {
                Ok((stream, _)) => {
                    std::thread::spawn(move || serve(stream));
                }
                Err(_) => std::thread::sleep(Duration::from_millis(50)),
            }
        }
    });

    key.set_value("AutoConfigURL", &pac_url()).map_err(other)?;
    refresh();
    *state = Some(Running { stop, old_auto, old_enable });
    Ok(())
}

pub fn stop() {
    let Some(run) = STATE.lock().ok().and_then(|mut s| s.take()) else { return };
    run.stop.store(true, Ordering::Relaxed);
    if let Ok(key) = settings() {
        match &run.old_auto {
            Some(v) => {
                let _ = key.set_value("AutoConfigURL", v);
            }
            None => {
                let _ = key.delete_value("AutoConfigURL");
            }
        }
        let _ = key.set_value("ProxyEnable", &run.old_enable);
        refresh();
    }
}

fn serve(mut s: TcpStream) {
    let _ = s.set_nonblocking(false);
    let _ = s.set_read_timeout(Some(Duration::from_secs(5)));
    let mut buf = [0u8; 4096];
    let _ = s.read(&mut buf);
    let _ = write!(
        s,
        "HTTP/1.1 200 OK\r\nContent-Type: application/x-ns-proxy-autoconfig\r\nContent-Length: {}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n{PAC}",
        PAC.len()
    );
}
