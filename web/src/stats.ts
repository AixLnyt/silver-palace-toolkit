export type Pull = { pool_id: number; date: string; item_type: string; item_name: string; level: number }

export const POOLS: [number, string][] = [[2001, '限時劇目'], [3001, '限時獨白'], [1001, '固定劇目'], [1002, '固定獨白'], [4001, '首演劇目']]

/** pulls 由舊到新。min 是要追蹤的最低稀有度。 */
export function analyze(pulls: Pull[], min: number) {
  let since = 0
  const hits: (Pull & { after: number })[] = []
  const levels = new Map<number, number>()
  for (const p of pulls) {
    since++
    levels.set(p.level, (levels.get(p.level) ?? 0) + 1)
    if (p.level >= min) {
      hits.push({ ...p, after: since })
      since = 0
    }
  }
  const average = hits.length ? hits.reduce((n, h) => n + h.after, 0) / hits.length : null
  return { total: pulls.length, since, average, hits: hits.reverse(), levels: [...levels].sort((a, b) => b[0] - a[0]) }
}
