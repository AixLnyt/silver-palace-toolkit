import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { analyze, POOLS, type Pull } from './stats'
import './style.css'

const btn = 'border-2 border-ink px-4 py-2 cursor-pointer hover:bg-ink hover:text-paper'

async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch('/api' + path, init)
  const body = res.status === 204 ? null : await res.json()
  if (!res.ok) throw new Error((body as { error: string }).error)
  return body as T
}

function App() {
  const [uids, setUids] = useState<string[] | null>()
  const [uid, setUid] = useState('')
  const [pulls, setPulls] = useState<Pull[]>([])
  const [pool, setPool] = useState(2001)
  const [min, setMin] = useState(1)
  const [msg, setMsg] = useState('')

  const fail = (e: Error) => (e.message === 'login' ? setUids(null) : setMsg(e.message))
  const load = (select?: string) =>
    api<string[]>('/uids').then(async (list) => {
      const next = select ?? list[0] ?? ''
      setUids(list)
      setUid(next)
      setPulls(next ? await api<Pull[]>('/pulls/' + next) : [])
    }).catch(fail)
  useEffect(() => { void load() }, [])

  async function upload(file?: File) {
    if (!file) return
    setMsg('上傳中…')
    try {
      const r = await api<{ uid: string; total: number; added: number }>('/import', { method: 'POST', body: await file.text() })
      setMsg(`讀到 ${r.total} 筆，新增 ${r.added} 筆`)
      await load(r.uid)
    } catch (e) {
      fail(e as Error)
    }
  }

  if (uids === undefined) return <p className="p-8">{msg || '讀取中…'}</p>
  if (uids === null)
    return (
      <main className="mx-auto max-w-xl p-8">
        <h1 className="mb-6 text-3xl font-bold">破幕紀錄分析</h1>
        <a className={btn} href="/api/login">用 Discord 登入</a>
      </main>
    )

  const stats = analyze(pulls.filter((p) => p.pool_id === pool), min)
  return (
    <main className="mx-auto max-w-3xl p-6">
      <header className="flex flex-wrap items-center gap-3 border-b-2 border-ink pb-4">
        <h1 className="mr-auto text-3xl font-bold">破幕紀錄分析</h1>
        {uids.length > 0 && (
          <select className="border-2 border-ink p-2" value={uid} onChange={(e) => void load(e.target.value)}>
            {uids.map((u) => <option key={u} value={u}>UID {u}</option>)}
          </select>
        )}
        <label className={btn}>
          匯入 JSON
          <input type="file" accept=".json" hidden onChange={(e) => { void upload(e.target.files?.[0]); e.target.value = '' }} />
        </label>
        <button className="cursor-pointer underline" onClick={() => api('/logout', { method: 'POST' }).then(() => setUids(null))}>登出</button>
      </header>
      <p className="min-h-6 py-2 text-red">{msg}</p>

      {!uid ? <p>還沒有資料，先匯入匯出工具產生的 JSON。</p> : (
        <>
          <nav className="flex flex-wrap gap-4">
            {POOLS.map(([id, name]) => (
              <button key={id} onClick={() => setPool(id)} className={`cursor-pointer pb-1 ${id === pool ? 'border-b-4 border-red font-bold' : ''}`}>{name}</button>
            ))}
          </nav>
          <label className="mt-4 block text-sm">
            追蹤稀有度{' '}
            <select value={min} onChange={(e) => setMin(Number(e.target.value))} className="border border-ink">
              {[1, 2, 3, 4].map((n) => <option key={n} value={n}>{n} 以上</option>)}
            </select>
          </label>
          <dl className="my-4 grid grid-cols-3 gap-4 border-y-2 border-ink py-4">
            {[['總抽數', stats.total], ['距離上次', stats.since], ['平均幾抽', stats.average?.toFixed(1) ?? '—']].map(([k, v]) => (
              <div key={k}><dt className="text-sm">{k}</dt><dd className="text-3xl font-bold">{v}</dd></div>
            ))}
          </dl>
          {stats.levels.map(([level, n]) => (
            <div key={level} className="flex items-center gap-2 text-sm">
              <span className="w-16">稀有度 {level}</span>
              <span className="h-3 bg-red" style={{ width: `${(n / stats.total) * 60}%` }} />
              <span>{n}（{((n / stats.total) * 100).toFixed(1)}%）</span>
            </div>
          ))}
          <table className="mt-6 w-full text-left">
            <thead className="border-b-2 border-ink text-sm"><tr><th>名稱</th><th>類型</th><th>稀有度</th><th>第幾抽</th><th>時間</th></tr></thead>
            <tbody>
              {stats.hits.map((h, i) => (
                <tr key={i} className="border-b border-ink/30"><td className="py-1 font-bold">{h.item_name}</td><td>{h.item_type}</td><td>{h.level}</td><td>{h.after}</td><td className="text-sm">{h.date}</td></tr>
              ))}
            </tbody>
          </table>
          <button
            className="mt-8 cursor-pointer text-sm text-red underline"
            onClick={() => confirm(`刪除 UID ${uid} 的所有紀錄？`) && api('/pulls/' + uid, { method: 'DELETE' }).then(() => load()).catch(fail)}
          >
            刪除這個 UID 的資料
          </button>
        </>
      )}
    </main>
  )
}

createRoot(document.getElementById('root')!).render(<App />)
