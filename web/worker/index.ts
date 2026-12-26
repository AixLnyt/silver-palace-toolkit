import { Hono, type Context } from 'hono'
import { deleteCookie, getCookie, getSignedCookie, setCookie, setSignedCookie } from 'hono/cookie'

type Env = { DB: D1Database; DISCORD_CLIENT_ID: string; DISCORD_CLIENT_SECRET: string; SESSION_SECRET: string }
type App = { Bindings: Env; Variables: { user: string } }

const app = new Hono<App>().basePath('/api')
const cookie = { path: '/', httpOnly: true, secure: true, sameSite: 'Lax' } as const
const redirectUri = (c: Context) => new URL('/api/callback', c.req.url).href

// 只接受本站送出的寫入請求
app.use(async (c, next) => {
  if (c.req.method !== 'GET' && c.req.header('Origin') !== new URL(c.req.url).origin) return c.text('forbidden', 403)
  await next()
})

app.get('/login', (c) => {
  const state = crypto.randomUUID()
  setCookie(c, 'state', state, { ...cookie, maxAge: 600 })
  const q = new URLSearchParams({ client_id: c.env.DISCORD_CLIENT_ID, redirect_uri: redirectUri(c), response_type: 'code', scope: 'identify', state })
  return c.redirect(`https://discord.com/oauth2/authorize?${q}`)
})

app.get('/callback', async (c) => {
  const { code, state } = c.req.query()
  if (!code || !state || state !== getCookie(c, 'state')) return c.redirect('/')
  const token = await fetch('https://discord.com/api/oauth2/token', {
    method: 'POST',
    body: new URLSearchParams({
      client_id: c.env.DISCORD_CLIENT_ID, client_secret: c.env.DISCORD_CLIENT_SECRET,
      grant_type: 'authorization_code', code, redirect_uri: redirectUri(c),
    }),
  })
  if (!token.ok) return c.text('Discord 登入失敗', 502)
  const { access_token } = await token.json<{ access_token: string }>()
  const me = await fetch('https://discord.com/api/users/@me', { headers: { Authorization: `Bearer ${access_token}` } })
  if (!me.ok) return c.text('Discord 登入失敗', 502)
  const { id } = await me.json<{ id: string }>()
  // 到期時間寫進簽章內容，舊 cookie 被複製也會失效
  await setSignedCookie(c, 'session', `${id}.${Date.now() + 30 * 864e5}`, c.env.SESSION_SECRET, { ...cookie, maxAge: 30 * 86400 })
  deleteCookie(c, 'state', cookie)
  return c.redirect('/')
})

app.use(async (c, next) => {
  const raw = await getSignedCookie(c, c.env.SESSION_SECRET, 'session')
  const [user, expires] = raw ? raw.split('.') : []
  if (!user || Number(expires) < Date.now()) return c.json({ error: 'login' }, 401)
  c.set('user', user)
  await next()
})

app.post('/logout', (c) => {
  deleteCookie(c, 'session', cookie)
  return c.body(null, 204)
})

app.get('/uids', async (c) => {
  const { results } = await c.env.DB.prepare('SELECT DISTINCT uid FROM pulls WHERE user_id = ? ORDER BY uid').bind(c.get('user')).all<{ uid: string }>()
  return c.json(results.map((r) => r.uid))
})

app.get('/pulls/:uid', async (c) => {
  const { results } = await c.env.DB.prepare(
    'SELECT pool_id, date, item_type, item_name, level FROM pulls WHERE user_id = ? AND uid = ? ORDER BY date, ord DESC',
  ).bind(c.get('user'), c.req.param('uid')).all()
  return c.json(results)
})

app.post('/import', async (c) => {
  const text = await c.req.text()
  if (text.length > 2_000_000) return c.json({ error: '檔案太大' }, 413)
  let rows: unknown[][] = []
  let uid = ''
  try {
    const file = JSON.parse(text)
    uid = String(file.uid)
    if (file.game !== 'silver-palace' || !String(file.schema_version).startsWith('1.') || !/^\d{1,20}$/.test(uid)) throw 0
    for (const pool of file.pools) {
      const seen: Record<string, number> = {}
      for (const r of pool.records) {
        const date = String(r.date)
        const ord = seen[date] ?? 0
        seen[date] = ord + 1
        const row = [Number(pool.pool_id), date, ord, String(r.item_type_name), String(r.item_name), Number(r.level), Number(r.occ)]
        if (!row.every((v) => typeof v === 'string' ? v.length <= 40 : Number.isInteger(v))) throw 0
        rows.push(row)
      }
    }
    if (rows.length > 10_000) throw 0
  } catch {
    return c.json({ error: '不是有效的匯出 JSON' }, 400)
  }
  // 一次用 json_each 寫入整批，避開 D1 的查詢次數與參數上限
  const pick = [0, 1, 2, 3, 4, 5, 6].map((i) => `value->>${i}`).join(', ')
  const result = await c.env.DB.prepare(
    `INSERT OR IGNORE INTO pulls (user_id, uid, pool_id, date, ord, item_type, item_name, level, occ)
     SELECT ?1, ?2, ${pick} FROM json_each(?3)`,
  ).bind(c.get('user'), uid, JSON.stringify(rows)).run()
  return c.json({ uid, total: rows.length, added: result.meta.changes })
})

app.delete('/pulls/:uid', async (c) => {
  await c.env.DB.prepare('DELETE FROM pulls WHERE user_id = ? AND uid = ?').bind(c.get('user'), c.req.param('uid')).run()
  return c.body(null, 204)
})

export default app
