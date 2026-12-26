CREATE TABLE IF NOT EXISTS pulls (
  user_id TEXT NOT NULL,   -- Discord ID
  uid TEXT NOT NULL,       -- 遊戲 UID
  pool_id INTEGER NOT NULL,
  date TEXT NOT NULL,
  ord INTEGER NOT NULL,    -- 同一秒內的順序（0 最新）
  item_type TEXT NOT NULL,
  item_name TEXT NOT NULL,
  level INTEGER NOT NULL,
  occ INTEGER NOT NULL,
  PRIMARY KEY (user_id, uid, pool_id, date, item_type, item_name, level, occ)
) WITHOUT ROWID;
