package dev.sp.gachaexport

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 匯出的 JSON 格式（schema_version 1.1，可包含多個卡池）。
 * 欄位名稱沿用 API 回應的原名；不含 ticket、token、sign、user_id、udid。
 */
object ExportFormat {
    const val APP_VERSION = "0.2.0"

    fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

    fun buildMerged(uid: String, pools: List<PoolData>): String {
        val root = JSONObject()
        root.put("schema_version", "1.1")
        root.put("game", "silver-palace")
        root.put("source", JSONObject().put("app", "sp-gacha-export").put("app_version", APP_VERSION).put("platform", "android"))
        root.put("exported_at", nowIso())
        root.put("uid", uid)
        root.put("date_timezone", "server")
        val sorted = pools.sortedBy { p ->
            val i = Session.ORDER.indexOf(p.poolId)
            if (i >= 0) i else 100 + p.poolId
        }
        val arr = JSONArray()
        for (p in sorted) {
            val recs = JSONArray()
            for (r in p.records) {
                recs.put(
                    JSONObject()
                        .put("date", r.date)
                        .put("pool_type_name", r.poolTypeName)
                        .put("item_type_name", r.itemTypeName)
                        .put("item_name", r.itemName)
                        .put("level", r.level)
                        .put("occ", r.occ)
                )
            }
            arr.put(
                JSONObject()
                    .put("pool_id", p.poolId)
                    .put("lang", p.lang)
                    .put("fetched_at", p.fetchedAt)
                    .put("total", p.records.size)
                    .put("records", recs)
            )
        }
        root.put("pools", arr)
        return root.toString(2)
    }
}
