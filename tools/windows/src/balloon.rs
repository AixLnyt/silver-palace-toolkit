//! 系統匣圖示與通知（使用者通常停在遊戲裡，靠通知得知結果）。
use windows_sys::Win32::Foundation::HWND;
use windows_sys::Win32::UI::Shell::{
    Shell_NotifyIconW, NIF_ICON, NIF_INFO, NIF_TIP, NIIF_INFO, NIIF_WARNING, NIM_ADD, NIM_DELETE,
    NIM_MODIFY, NOTIFYICONDATAW,
};
use windows_sys::Win32::UI::WindowsAndMessaging::{LoadIconW, IDI_APPLICATION};

fn copy(dst: &mut [u16], text: &str) {
    let max = dst.len() - 1;
    for (d, s) in dst.iter_mut().zip(text.encode_utf16().take(max).chain(std::iter::once(0))) {
        *d = s;
    }
}

fn data(hwnd: isize) -> NOTIFYICONDATAW {
    let mut d: NOTIFYICONDATAW = unsafe { std::mem::zeroed() };
    d.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
    d.hWnd = hwnd as HWND;
    d.uID = 1;
    d
}

pub fn add(hwnd: isize, title: &str) {
    let mut d = data(hwnd);
    d.uFlags = NIF_ICON | NIF_TIP;
    d.hIcon = unsafe { LoadIconW(std::ptr::null_mut(), IDI_APPLICATION) };
    copy(&mut d.szTip, title);
    unsafe { Shell_NotifyIconW(NIM_ADD, &d) };
}

pub fn show(hwnd: isize, title: &str, text: &str, warning: bool) {
    let mut d = data(hwnd);
    d.uFlags = NIF_INFO;
    d.dwInfoFlags = if warning { NIIF_WARNING } else { NIIF_INFO };
    copy(&mut d.szInfoTitle, title);
    copy(&mut d.szInfo, text);
    unsafe { Shell_NotifyIconW(NIM_MODIFY, &d) };
}

pub fn remove(hwnd: isize) {
    let d = data(hwnd);
    unsafe { Shell_NotifyIconW(NIM_DELETE, &d) };
}
