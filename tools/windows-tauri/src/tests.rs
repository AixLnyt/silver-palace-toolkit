use crate::{gacha, link, queue::Queue, session::*};
use std::sync::{Arc, Mutex};
use std::time::Duration;

fn url(pool: i32, role: &str) -> String {
    format!(
        "https://pd-release-a-gacha.silverpalacegame.com/gacha/redirect?pool_id={pool}&role_id={role}&lang=c_zhtw&timestamp=1&ticket=t{pool}&sign={}",
        "a".repeat(32)
    )
}

#[test]
fn parses_mangled_link() {
    let raw = url(2001, "9").replace("&timestamp=", "\u{00D7}tamp=").replace("&lang", "\n &amp;lang");
    let l = link::find(&format!("Failed to load URL {raw} more")).unwrap();
    assert_eq!((l.pool_id, l.timestamp, l.ticket.as_str()), (2001, 1, "t2001"));
    assert!(link::find(&raw.replace("silverpalacegame.com", "evil.com")).is_none());
}

#[test]
fn exports_in_fixed_order_and_resets_on_new_account() {
    let rec = Record {
        date: "d".into(),
        pool_type_name: "p".into(),
        item_type_name: "i".into(),
        item_name: "n".into(),
        level: 4,
        occ: 0,
    };
    let mut rows = vec![rec.clone(), rec];
    gacha::number(&mut rows);
    assert_eq!(rows[1].occ, 2);
    let mut s = Session::default();
    s.add(&link::find(&url(4001, "1")).unwrap(), rows.clone());
    s.add(&link::find(&url(2001, "1")).unwrap(), vec![]);
    let v: serde_json::Value = serde_json::from_str(&s.build_json().unwrap()).unwrap();
    assert_eq!(v["pools"][0]["pool_id"], 2001);
    assert_eq!(v["pools"][1]["total"], 2);
    assert_eq!(v["schema_version"], "1.1");
    assert!(s.add(&link::find(&url(1001, "2")).unwrap(), vec![]));
    assert_eq!(s.pools.len(), 1);
}

#[test]
fn redeems_in_parallel_and_fetches_in_copy_order() {
    let q = Queue::new();
    let log = Arc::new(Mutex::new(Vec::new()));
    // 第一個換 token 最慢，翻頁仍要照複製順序；中間那個失敗不影響後面
    for (id, delay, ok) in [(1, 300, true), (2, 10, false), (3, 10, true)] {
        let (a, b) = (log.clone(), log.clone());
        q.push(
            move || {
                std::thread::sleep(Duration::from_millis(delay));
                a.lock().unwrap().push(format!("redeem{id}"));
                if ok { Ok(id) } else { Err("boom".to_string()) }
            },
            move |r| b.lock().unwrap().push(format!("fetch{id}:{}", r.is_ok())),
        );
    }
    std::thread::sleep(Duration::from_millis(800));
    let log = log.lock().unwrap();
    assert_eq!(log[2], "redeem1");
    assert_eq!(log[3..], ["fetch1:true", "fetch2:false", "fetch3:true"]);
}
