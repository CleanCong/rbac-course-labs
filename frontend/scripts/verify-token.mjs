/**
 * JWT 过期分支验证
 * -------------------------------------------------------------------------
 * 与 verify-real.mjs 的区别：那套脚本测的是"缺 token / 畸形 / 签名被改"，
 * 走的都是 verify() 里的签名分支；真正过期走的是 exp 分支，必须等时间过去。
 * 为了不让脚本等 8 小时，服务端 TTL 做成了可配置（-Drbac.jwt.ttl），
 * 这里用一个 3 秒 TTL 的实例跑一次。
 *
 * 用法：
 *   # 终端 1：以 3 秒 TTL 启动
 *   java -Drbac.jwt.ttl=3 -cp "target/classes;target/lib/*" com.rbac.web.WebServerMain sqlite 8080
 *   # 终端 2：
 *   TOKEN_TTL=3 node scripts/verify-token.mjs
 */
const BASE = process.env.VERIFY_API || 'http://127.0.0.1:8080'
const TTL = Number(process.env.TOKEN_TTL || 3)

const checks = []
function check(name, pass, actual, expected) {
  checks.push({ name, pass: Boolean(pass), actual, expected })
}

async function call(path, token, options = {}) {
  const response = await fetch(`${BASE}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(options.headers || {})
    }
  })
  const body = await response.json().catch(() => null)
  return { status: response.status, body }
}

const login = await call('/api/auth/login', null, {
  method: 'POST',
  body: JSON.stringify({ username: 'admin', password: 'password' })
})
const token = login.body?.data?.token || ''
check('登录签发 token', login.status === 200 && !!token, login.status, 200)

const fresh = await call('/api/users?page=1&size=1', token)
check('新签 token 可用', fresh.status === 200, fresh.status, 200)

await new Promise((resolve) => setTimeout(resolve, (TTL + 2) * 1000))

const expired = await call('/api/users?page=1&size=1', token)
check(`过期 token 被拒（TTL=${TTL}s）`, expired.status === 401, expired.status, 401)
check('过期响应带提示', /登录已过期/.test(expired.body?.message || ''), expired.body?.message || '', '含“登录已过期”')

const passed = checks.filter((c) => c.pass).length
console.log(JSON.stringify({
  total: checks.length,
  passed,
  failed: checks.length - passed,
  ttlSeconds: TTL,
  failures: checks.filter((c) => !c.pass)
}, null, 2))
if (passed !== checks.length) process.exitCode = 1
