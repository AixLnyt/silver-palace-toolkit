# 破幕紀錄匯出（Windows）

《白銀之城》PC 版破幕紀錄的非官方匯出程式，單一 exe，免安裝。在本機暫時讓抽卡網域連不上，遊戲內嵌瀏覽器便會在錯誤畫面顯示完整連結；複製後，程式在背景自動偵測剪貼簿、抓取全部分頁，合併成一個 JSON。

API 的運作方式見[抽卡紀錄 API 文件](../../docs/gacha.md)。

> [!WARNING]
> 本程式與遊戲官方無關。連結內的 `ticket`、`sign` 在有效期內等同登入憑證，程式只在記憶體中使用，不寫入任何檔案。

## 使用方式

1. 開啟 `sp-gacha-export.exe`，按右上方「開始攔截」。
2. 到遊戲打開破幕紀錄，畫面會顯示 `Failed to load URL` 的錯誤。
3. 在錯誤畫面按 Ctrl+A、Ctrl+C。**不用回到本視窗**，程式會在背景自動抓取，並用系統通知告訴你結果。
4. 在遊戲切換其他破幕類型，每個都重複步驟 3。
5. 回到本視窗，「本輪進度」會顯示五個卡池的狀態。按「儲存全部 JSON 格式」或「複製 JSON 格式」。五個都抓完會自動停止攔截；只抓其中幾個也可以。

關閉視窗或停止攔截時，會還原原本的系統代理設定。介面支援繁體中文與 English，可在右上角切換，預設跟隨系統語言。

## 運作方式

程式在本機提供一個「代理自動設定檔 (PAC)」，只讓 `pd-release-*-gacha.silverpalacegame.com` 連不上，其他網站照常連線。程式自己的請求不走系統代理。若上次異常結束留下設定，下次啟動會自動清除。

## 注意

- 第一次執行時，Windows SmartScreen 可能顯示「Windows 已保護您的電腦」，這是未簽章程式的常見提示：點「其他資訊」→「仍要執行」。
- 程式使用 18733 連接埠，若被占用會顯示提示。
- 檔案較大（約數十 MB），因為內含 .NET 執行環境，不需要另外安裝。

## 匯出格式

見[匯出格式說明](../../docs/export-format.md)。

## 建置

推送到 GitHub 後，GitHub Actions 會自動建置，`sp-gacha-export.exe` 會放在 Releases 的「最新版」頁面。本機建置需要 .NET 8 SDK：

```powershell
dotnet publish SpGachaExport/SpGachaExport.csproj -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true
```

## 授權

MIT，詳見[專案授權](../../LICENSE)。
