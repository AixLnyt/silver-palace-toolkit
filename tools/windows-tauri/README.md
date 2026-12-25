# 破幕紀錄匯出（Windows，Tauri 版，測試中）

功能與 [C# 版](../windows/README.md)相同，使用方式也一樣；差別是可以連續複製多個卡池（收到連結立刻換 token，再依序翻頁）。實機驗證通過前，兩個版本並存。

需要系統內建的 Microsoft Edge WebView2 Runtime（Windows 11 已內建；較舊的 Windows 10 可能需要另外安裝）。

## 建置

推送到 GitHub 後由 Actions 建置，檔名為 `sp-gacha-export-tauri.exe`。本機建置需要 Rust（MSVC）：

```powershell
cargo test --lib
cargo build --release
```
