package dev.sp.gachaexport

import java.util.concurrent.CopyOnWriteArrayList

data class PoolData(val poolId: Int, val lang: String, val fetchedAt: String, val records: List<Record>)

/** 一輪匯出的狀態（行程內共用，螢幕旋轉或切到遊戲都不會遺失）。 */
object Session {
    val ORDER = listOf(2001, 3001, 1001, 1002, 4001)

    @Volatile
    var uid: String? = null

    private val pools = LinkedHashMap<Int, PoolData>()
    private val used = HashSet<String>()
    val logs = CopyOnWriteArrayList<String>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Synchronized
    fun snapshot(): Map<Int, PoolData> = LinkedHashMap(pools)

    @Synchronized
    fun count(): Int = pools.size

    @Synchronized
    fun tryUse(ticket: String): Boolean = used.add(ticket)

    /** 加入一個卡池的資料；若帳號與本輪不同則清空重來，回傳 true。 */
    @Synchronized
    fun add(link: Link, records: List<Record>): Boolean {
        var newRound = false
        if (uid != null && uid != link.roleId) {
            pools.clear()
            newRound = true
        }
        uid = link.roleId
        val id = link.poolId.toIntOrNull() ?: 0
        pools[id] = PoolData(id, link.lang, ExportFormat.nowIso(), records)
        fire()
        return newRound
    }

    @Synchronized
    fun reset() {
        pools.clear()
        uid = null
        fire()
    }

    fun log(msg: String) {
        logs.add(msg)
        while (logs.size > 300) logs.removeAt(0)
        fire()
    }

    fun addListener(l: () -> Unit) {
        listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    private fun fire() {
        for (l in listeners) l()
    }

    fun mergedJson(): String? {
        val snap = snapshot()
        val u = uid
        if (snap.isEmpty() || u == null) return null
        return ExportFormat.buildMerged(u, snap.values.toList())
    }
}
