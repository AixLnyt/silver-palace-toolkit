#![cfg_attr(windows, windows_subsystem = "windows")]

#[cfg(windows)]
mod app;
#[cfg(windows)]
mod balloon;
#[cfg(windows)]
mod proxy;

#[cfg(windows)]
fn wide(s: &str) -> Vec<u16> {
    s.encode_utf16().chain(std::iter::once(0)).collect()
}

#[cfg(windows)]
pub fn error_box(text: &str) {
    use windows_sys::Win32::UI::WindowsAndMessaging::{MessageBoxW, MB_ICONERROR};
    let (t, c) = (wide(text), wide("sp-gacha-export"));
    unsafe { MessageBoxW(std::ptr::null_mut(), t.as_ptr(), c.as_ptr(), MB_ICONERROR) };
}

#[cfg(windows)]
fn main() {
    use windows_sys::Win32::Foundation::{GetLastError, ERROR_ALREADY_EXISTS};
    use windows_sys::Win32::System::Threading::CreateMutexW;

    // 與 C# 版共用名稱，兩個版本不會同時搶系統代理
    let name = wide("SpGachaExport.SingleInstance");
    let _mutex = unsafe { CreateMutexW(std::ptr::null(), 1, name.as_ptr()) };
    if unsafe { GetLastError() } == ERROR_ALREADY_EXISTS {
        return;
    }
    proxy::cleanup_stale();
    let previous = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        proxy::stop();
        error_box(&info.to_string());
        previous(info);
    }));
    app::run();
}

#[cfg(not(windows))]
fn main() {
    eprintln!("Windows only");
}
