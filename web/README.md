# 破幕紀錄分析（網站）

匯入匯出工具產生的 JSON，查看各卡池抽數、稀有度分布與高稀有度歷史。React + TypeScript + Tailwind CSS，後端為 Cloudflare Workers（Hono）與 D1。只儲存 Discord ID 與抽卡紀錄，不需要 ticket 或 token。

## 部署

1. 到 [Discord Developer Portal](https://discord.com/developers/applications) 建立 Application（只用登入功能，不用建立 Bot）。
2. 在本資料夾執行 `npm install`、`npx wrangler login`、`npx wrangler d1 create sp-gacha`，把得到的 `database_id` 填進 `wrangler.toml`。
3. `npm run db:remote` 建立資料表。
4. 分別執行 `npx wrangler secret put DISCORD_CLIENT_ID`、`DISCORD_CLIENT_SECRET`、`SESSION_SECRET`（最後一個填一長串亂數）。
5. `npm run deploy`，再到 Discord 的 OAuth2 → Redirects 加上 `https://你的網址/api/callback`。

## 本機開發

把上述三個變數寫進 `.dev.vars`，Redirects 加上 `http://localhost:8787/api/callback`，執行 `npm run db:local` 後 `npm run dev`。
