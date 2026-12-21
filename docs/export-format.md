# 匯出 JSON 格式

兩個匯出工具使用同一種格式。目前版本為 **1.1**（可在一個檔案中包含多個卡池）；舊的 **1.0**（單一卡池）仍然合法，讀取時請兩種都支援。

## 1.1（目前）

```json
{
  "schema_version": "1.1",
  "game": "silver-palace",
  "source": { "app": "sp-gacha-export", "app_version": "0.2.0", "platform": "android" },
  "exported_at": "2026-12-20T10:00:00+08:00",
  "uid": "<role_id>",
  "date_timezone": "server",
  "pools": [
    {
      "pool_id": 2001,
      "lang": "c_zhtw",
      "fetched_at": "2026-12-20T10:00:00+08:00",
      "total": 1,
      "records": [
        {
          "date": "2026-12-17 12:24:48",
          "pool_type_name": "限時劇目",
          "item_type_name": "角色",
          "item_name": "法索",
          "level": 2,
          "occ": 1
        }
      ]
    }
  ]
}
```

| 欄位 | 說明 |
|---|---|
| `source.platform` | 產生檔案的平台：`android` 或 `windows` |
| `uid` | 帳號的 `role_id`。同一個檔案只會有一個帳號 |
| `date_timezone` | `date` 為伺服器時區，未做轉換 |
| `pools` | 這一輪抓到的卡池，依 2001、3001、1001、1002、4001 排序。沒抓的卡池不會出現 |
| `pools[].lang` | 該卡池抓取時的語言代碼，名稱會隨語言變動，所以放在每個卡池底下 |
| `pools[].fetched_at` | 該卡池的抓取時間 |
| `records` | 由新到舊，欄位名稱沿用 API 回應 |
| `level` | 稀有度代碼，意義見 API 文件 |
| `occ` | 相同 `date`、類型、名稱、`level` 的第幾筆。API 沒有唯一 ID，合併資料時以此去重 |

與歷史紀錄合併時，以 `date`、`item_type_name`、`item_name`、`level`、`occ` 組成去重鍵。

## 1.0（舊版，單一卡池）

頂層直接有 `lang`、`pool_id`、`total` 與 `records`，沒有 `pools` 陣列，其餘欄位相同。

檔案不包含 `ticket`、`token`、`sign`、`user_id`、`udid`。
