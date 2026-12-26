use regex::Regex;

#[derive(Clone, Debug)]
pub struct Link {
    pub url: String,
    pub host: String,
    pub pool_id: i32,
    pub role_id: String,
    pub lang: String,
    pub timestamp: i64,
    pub ticket: String,
}

impl Link {
    pub fn age_seconds(&self) -> i64 {
        chrono::Utc::now().timestamp() - self.timestamp
    }
}

/// 還原錯誤畫面造成的文字變形，並移除所有空白與換行。
fn normalize(raw: &str) -> String {
    raw.replace("&amp;", "&")
        .replace("\u{00AE}ion=", "&region=") // &reg 被顯示成 ®
        .replace("\u{00D7}tamp=", "&timestamp=") // &times 被顯示成 ×
        .split_whitespace()
        .collect()
}

/// 從任意文字中找出抽卡連結。主機限定官方網域，避免把憑證送到其他網站。
pub fn find(raw: &str) -> Option<Link> {
    let re = Regex::new(
        r"(?i)https://[a-z0-9.-]+\.silverpalacegame\.com/gacha/redirect\?\S*?sign=[0-9a-f]{32}",
    )
    .ok()?;
    let text = normalize(raw);
    let url = re.find(&text)?.as_str().to_string();
    let parsed = url::Url::parse(&url).ok()?;
    let get = |k: &str| parsed.query_pairs().find(|(n, _)| n == k).map(|(_, v)| v.into_owned());
    Some(Link {
        host: parsed.host_str()?.to_string(),
        pool_id: get("pool_id")?.parse().ok()?,
        role_id: get("role_id").unwrap_or_else(|| "unknown".into()),
        lang: get("lang").unwrap_or_else(|| "c_zhtw".into()),
        timestamp: get("timestamp").and_then(|t| t.parse().ok()).unwrap_or(0),
        ticket: get("ticket")?,
        url,
    })
}
