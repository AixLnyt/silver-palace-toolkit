package dev.sp.gachaexport

import java.util.concurrent.CopyOnWriteArrayList

data class PoolData(val poolId: Int, val lang: String, val fetchedAt: String, val records: List<Record>)

data class Job(val poolId: Int, val fetching: Boolean)

/** 一輪匯出的狀態（行程內共用，螢幕旋轉或切到遊戲都不會遺失）。 */
object Session {
    val ORDER = listOf(2001, 3001, 1001, 1002, 4001)

    @Volatile
    var uid: String? = null

    private val pools = LinkedHashMap<Int, PoolData>()
    private val used = HashSet<String>()
    private val jobs = LinkedHashMap<String, Job>() // ticket -> 尚未完成的工作（依複製順序）
    val logs = CopyOnWriteArrayList<String>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Synchronized
    fun snapshot(): Map<Int, PoolData> = LinkedHashMap(pools)

    @Synchronized
    fun count(): Int = pools.size

    @Synchronized
    fun tryUse(ticket: String): Boolean = used.add(ticket)

    @Synchronized
    fun enqueue(ticket: String, poolId: Int) {
        jobs[ticket] = Job(poolId, false)
        fire()
    }

    @Synchronized
    fun startFetch(ticket: String) {
        jobs[ticket]?.let { jobs[ticket] = it.copy(fetching = true) }
        fire()
    }

    @Synchronized
    fun finish(ticket: String) {
        jobs.remove(ticket)
        fire()
    }

    @Synchronized
    fun pending(): Int = jobs.size

    /** 卡池的處理狀態：true 抓取中、false 排隊中、null 沒有工作。 */
    @Synchronized
    fun jobState(poolId: Int): Boolean? {
        val mine = jobs.values.filter { it.poolId == poolId }
        return if (mine.isEmpty()) null else mine.any { it.fetching }
    }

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
