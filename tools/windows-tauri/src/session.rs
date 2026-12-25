//! 一輪匯出的狀態，並負責產生合併的 JSON（schema 1.1）。
use crate::link::Link;
use serde::Serialize;
use std::collections::{HashMap, HashSet};

pub const ORDER: [i32; 5] = [2001, 3001, 1001, 1002, 4001];

#[derive(Clone, Debug, Serialize)]
pub struct Record {
    pub date: String,
    pub pool_type_name: String,
    pub item_type_name: String,
    pub item_name: String,
    pub level: i64,
    pub occ: u32,
}

#[derive(Clone, Serialize)]
pub struct Pool {
    pub pool_id: i32,
    pub lang: String,
    pub fetched_at: String,
    pub total: usize,
    pub records: Vec<Record>,
}

#[derive(Serialize)]
struct Source {
    app: &'static str,
    app_version: &'static str,
    platform: &'static str,
}

#[derive(Serialize)]
struct Export<'a> {
    schema_version: &'static str,
    game: &'static str,
    source: Source,
    exported_at: String,
    uid: &'a str,
    date_timezone: &'static str,
    pools: Vec<&'a Pool>,
}

pub fn now_iso() -> String {
    chrono::Local::now().format("%Y-%m-%dT%H:%M:%S%:z").to_string()
}

#[derive(Default)]
pub struct Session {
    pub pools: HashMap<i32, Pool>,
    pub uid: Option<String>,
    used: HashSet<String>,
}

impl Session {
    pub fn try_use(&mut self, ticket: &str) -> bool {
        self.used.insert(ticket.to_string())
    }

    /// 加入一個卡池；若帳號與本輪不同則清空重來並回傳 true。
    pub fn add(&mut self, link: &Link, records: Vec<Record>) -> bool {
        let new_round = self.uid.as_ref().is_some_and(|u| u != &link.role_id);
        if new_round {
            self.pools.clear();
        }
        self.uid = Some(link.role_id.clone());
        self.pools.insert(
            link.pool_id,
            Pool {
                pool_id: link.pool_id,
                lang: link.lang.clone(),
                fetched_at: now_iso(),
                total: records.len(),
                records,
            },
        );
        new_round
    }

    pub fn build_json(&self) -> Option<String> {
        let uid = self.uid.as_deref()?;
        let mut pools: Vec<&Pool> = self.pools.values().collect();
        if pools.is_empty() {
            return None;
        }
        pools.sort_by_key(|p| {
            ORDER
                .iter()
                .position(|&id| id == p.pool_id)
                .map_or(100 + i64::from(p.pool_id), |i| i as i64)
        });
        serde_json::to_string_pretty(&Export {
            schema_version: "1.1",
            game: "silver-palace",
            source: Source { app: "sp-gacha-export", app_version: env!("CARGO_PKG_VERSION"), platform: "windows" },
            exported_at: now_iso(),
            uid,
            date_timezone: "server",
            pools,
        })
        .ok()
    }
}
