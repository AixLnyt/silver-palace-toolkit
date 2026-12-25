//! 用連結換取 token，再依游標翻完所有分頁。
use crate::i18n;
use crate::link::Link;
use crate::session::Record;
use regex::Regex;
use serde_json::Value;
use std::collections::HashMap;
use std::sync::Arc;
use std::thread::sleep;
use std::time::Duration;

const USER_AGENT: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";

/// 階段一的結果：之後翻頁只需要這些，不再需要 ticket。
pub struct Redeemed {
    token: String,
    list_url: String,
    base: String,
}

pub struct Client {
    agent: ureq::Agent,
    zh: bool,
}

fn ensure_official(url: &str) -> Result<(), String> {
    let u = url::Url::parse(url).map_err(|e| e.to_string())?;
    let host = u.host_str().unwrap_or("");
    if u.scheme() != "https" || !host.to_ascii_lowercase().ends_with(".silverpalacegame.com") {
        return Err(format!("blocked host: {host}"));
    }
    Ok(())
}

fn int(v: &Value) -> i64 {
    v.as_i64().or_else(|| v.as_str().and_then(|s| s.parse().ok())).unwrap_or(0)
}

fn text(v: &Value) -> String {
    match v {
        Value::Null => String::new(),
        Value::String(s) => s.clone(),
        other => other.to_string(),
    }
}

impl Client {
    pub fn new(zh: bool) -> Result<Self, String> {
        let tls = native_tls::TlsConnector::new().map_err(|e| e.to_string())?;
        // ureq 預設不讀系統代理，所以不會被自己的 PAC 擋住；轉址改由本程式逐跳檢查
        let agent = ureq::AgentBuilder::new()
            .tls_connector(Arc::new(tls))
            .redirects(0)
            .timeout(Duration::from_secs(20))
            .user_agent(USER_AGENT)
            .build();
        Ok(Self { agent, zh })
    }

    /// 手動處理轉址，並確認每一跳都在官方網域內。
    fn open(&self, start: &str) -> Result<(url::Url, String), String> {
        let mut current = url::Url::parse(start).map_err(|e| e.to_string())?;
        for _ in 0..6 {
            ensure_official(current.as_str())?;
            let resp = self.agent.request_url("GET", &current).call().map_err(describe)?;
            let code = resp.status();
            if (300..400).contains(&code) {
                let loc = resp.header("Location").ok_or("redirect without Location")?;
                current = current.join(loc).map_err(|e| e.to_string())?;
                continue;
            }
            if code != 200 {
                return Err(format!("HTTP {code}"));
            }
            let body = resp.into_string().map_err(|e| e.to_string())?;
            return Ok((current, body));
        }
        Err("too many redirects".into())
    }

    /// 階段一：ticket 約 24 秒失效，收到連結就要立刻執行。
    pub fn redeem(&self, link: &Link) -> Result<Redeemed, String> {
        let base = format!("https://{}", link.host);
        let (url, html) = self.open(&link.url)?;
        if let Some((_, code)) = url.query_pairs().find(|(k, v)| k == "result" && !v.is_empty()) {
            return Err(match code.as_ref() {
                "invalid_ticket" => i18n::t(self.zh, "err_ticket"),
                "invalid_sign" => i18n::t(self.zh, "err_sign"),
                other => i18n::tf(self.zh, "err_other", &[other]),
            });
        }
        let var = |name: &str| {
            Regex::new(&format!(r#"{name}\s*=\s*"([^"]*)""#))
                .ok()
                .and_then(|re| re.captures(&html).map(|c| c[1].to_string()))
                .filter(|s| !s.is_empty())
        };
        let token = var("GACHA_ACCESS_TOKEN").ok_or_else(|| i18n::t(self.zh, "err_token"))?;
        let path = var("GACHA_LIST_URL").unwrap_or_else(|| "/server/index.php/gacha/get_list".into());
        let list_url = if path.starts_with("http") { path } else { format!("{base}{path}") };
        ensure_official(&list_url)?;
        Ok(Redeemed { token, list_url, base })
    }

    fn page(&self, r: &Redeemed, page: i64, cursor: &str) -> Result<Value, String> {
        let mut last = String::new();
        for attempt in 1..=3 {
            let result = self
                .agent
                .get(&r.list_url)
                .query("page", &page.to_string())
                .query("cursor", cursor)
                .query("t", &chrono::Utc::now().timestamp_millis().to_string())
                .set("Authorization", &format!("Bearer {}", r.token))
                .set("Referer", &format!("{}/c_zhtw/gacha", r.base))
                .set("Accept", "application/json")
                .call()
                .map_err(describe)
                .and_then(|resp| {
                    if resp.status() != 200 {
                        return Err(format!("HTTP {}", resp.status()));
                    }
                    let body = resp.into_string().map_err(|e| e.to_string())?;
                    let doc: Value = serde_json::from_str(&body).map_err(|e| e.to_string())?;
                    let code = doc.get("code").map_or(-1, int);
                    if code != 0 {
                        return Err(format!("page {page}: code={code} {}", text(&doc["desc"])));
                    }
                    Ok(doc)
                });
            match result {
                Ok(doc) => return Ok(doc),
                Err(e) => last = e,
            }
            if attempt < 3 {
                sleep(Duration::from_secs(1));
            }
        }
        Err(last)
    }

    /// 階段二：翻完所有分頁，可以排隊執行。
    pub fn fetch_pages(&self, r: &Redeemed, mut progress: impl FnMut(i64, i64)) -> Result<Vec<Record>, String> {
        let mut records = Vec::new();
        let mut cursor = String::new();
        let mut total = 1;
        let mut page = 1;
        while page <= total {
            let doc = self.page(r, page, &cursor)?;
            let data = &doc["data"];
            if !data.is_object() {
                return Err(format!("page {page}: no data"));
            }
            if page == 1 {
                total = int(&data["total_page"]).max(1);
            }
            for o in data["log_data"].as_array().into_iter().flatten() {
                records.push(Record {
                    date: text(&o["date"]),
                    pool_type_name: text(&o["pool_type_name"]),
                    item_type_name: text(&o["item_type_name"]),
                    item_name: text(&o["item_name"]),
                    level: int(&o["level"]),
                    occ: 0,
                });
            }
            cursor = text(&data["next_cursor"]);
            progress(page, total);
            page += 1;
            sleep(Duration::from_millis(700));
        }
        number(&mut records);
        Ok(records)
    }
}

/// 同一次十連的時間相同、回應也沒有唯一 ID，用「相同內容的第幾筆」當序號。
pub fn number(records: &mut [Record]) {
    let mut count: HashMap<String, u32> = HashMap::new();
    for r in records {
        let key = format!("{}|{}|{}|{}|{}", r.date, r.pool_type_name, r.item_type_name, r.item_name, r.level);
        let n = count.entry(key).or_insert(0);
        *n += 1;
        r.occ = *n;
    }
}

fn describe(e: ureq::Error) -> String {
    match e {
        ureq::Error::Status(code, _) => format!("HTTP {code}"),
        // 不帶出完整網址，避免 ticket 出現在畫面上
        ureq::Error::Transport(t) => format!("{} {}", t.kind(), t.message().unwrap_or("")),
    }
}
