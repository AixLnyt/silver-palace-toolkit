fn main() {
    // 只有 Windows 目標需要 Tauri 的資源檔；其他平台僅用來跑單元測試
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        tauri_build::build();
    }
}
