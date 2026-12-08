/**
 * 像素级视觉差异率
 * -------------------------------------------------------------------------
 * 手册口径：「与设计稿视觉差异率≤10%」。verify-visual.mjs 只量关键尺寸，
 * 量不出"看起来差多少"，所以这里补一层像素比对。
 *
 * 方法（写进报告，便于复核）：
 *   1. 设计稿与实现截图都统一到 1440×900，同尺寸直接叠；
 *   2. 逐像素算 RGB 三通道最大差值 Δ；
 *      - 结构差异（strict）：Δ > 96，只保留"块状/颜色"级别的差异，忽略字形抗锯齿；
 *      - 宽松差异（loose）：Δ > 24，包含字体渲染边缘；
 *   3. 再降采样到 1/4（360×225）比对一次：字形噪声被平均掉，剩下的主要是版式与配色差异；
 *   4. 分区统计：顶栏 64、侧栏 240、内容区，避免"一处错位拉高整页"看不出原因。
 *
 * 已知前提：设计稿里是样例数据（张明/李华…），实现里是 Mock 种子（同源，但条数、
 * 分页文案不同）。所以表格数据区天然有差异，报告里把"表格数据区"单列，
 * 不拿它当还原度结论；结论看顶栏、侧栏、页头、表头这些数据无关的区域。
 *
 * 用法：node scripts/verify-diff.mjs   （先 npm run dev，用 Mock 数据截图）
 */
import { chromium } from 'playwright-core'
import fs from 'node:fs'
import path from 'node:path'

const ROOT = process.cwd()
const OUT_DIR = path.join(ROOT, 'screenshots', 'visual-diff')

const PAIRS = [
  { name: 'login', design: 'docs/images/figma/login-main.png', impl: 'screenshots/acceptance/01-login.png' },
  { name: 'users', design: 'docs/images/figma/users-main.png', impl: 'screenshots/acceptance/03-users.png' },
  { name: 'roles', design: 'docs/images/figma/roles-main.png', impl: 'screenshots/acceptance/05-roles.png' },
  { name: 'audit', design: 'docs/images/figma/audit-main.png', impl: 'screenshots/acceptance/07-audit.png' }
]

// 系统框架页在设计稿里是"外壳 + 业务内容占位"，实现里对应真实业务页，
// 只能比外壳（顶栏 + 侧栏 + 页头），不能把表格区算进去。
const SHELL = { name: 'layout-shell', design: 'docs/images/figma/layout-main.png', impl: 'screenshots/acceptance/03-users.png', shellOnly: true }

function dataUrl(file) {
  const absolute = path.join(ROOT, file)
  if (!fs.existsSync(absolute)) throw new Error(`缺少图片：${file}`)
  return `data:image/png;base64,${fs.readFileSync(absolute).toString('base64')}`
}

const browser = await chromium.launch({
  channel: 'msedge',
  headless: true,
  args: ['--no-sandbox', '--disable-dev-shm-usage']
})
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })

const results = []
for (const pair of [...PAIRS, SHELL]) {
  const design = dataUrl(pair.design)
  const impl = dataUrl(pair.impl)

  const metrics = await page.evaluate(async ({ design, impl, shellOnly }) => {
    const load = (src) => new Promise((resolve, reject) => {
      const image = new Image()
      image.onload = () => resolve(image)
      image.onerror = reject
      image.src = src
    })
    const [da, db] = await Promise.all([load(design), load(impl)])
    const W = da.width
    const H = da.height

    const draw = (image) => {
      const canvas = document.createElement('canvas')
      canvas.width = W
      canvas.height = H
      const ctx = canvas.getContext('2d', { willReadFrequently: true })
      ctx.drawImage(image, 0, 0, W, H)
      return ctx.getImageData(0, 0, W, H)
    }
    const a = draw(da)
    const b = draw(db)

    const regions = [
      { key: 'header', label: '顶栏', x: 0, y: 0, w: W, h: 64 },
      { key: 'sidebar', label: '侧栏', x: 0, y: 64, w: 240, h: H - 64 },
      { key: 'content', label: '内容区', x: 240, y: 64, w: W - 240, h: H - 64 }
    ].map((r) => ({ ...r, total: 0, loose: 0, strict: 0 }))

    let loose = 0
    let strict = 0
    let total = 0
    const diff = document.createElement('canvas')
    diff.width = W
    diff.height = H
    const dctx = diff.getContext('2d')
    // 以设计稿为底，差异像素涂红，便于肉眼定位
    dctx.drawImage(da, 0, 0, W, H)
    const overlay = dctx.getImageData(0, 0, W, H)

    for (let y = 0; y < H; y++) {
      for (let x = 0; x < W; x++) {
        const i = (y * W + x) * 4
        const d = Math.max(
          Math.abs(a.data[i] - b.data[i]),
          Math.abs(a.data[i + 1] - b.data[i + 1]),
          Math.abs(a.data[i + 2] - b.data[i + 2])
        )
        // 外壳比对时，顶栏以下的业务区不计入
        const inShell = !shellOnly || y < 184
        const region = regions.find((r) => x >= r.x && x < r.x + r.w && y >= r.y && y < r.y + r.h)
        if (region && inShell) {
          region.total += 1
          if (d > 24) region.loose += 1
          if (d > 96) region.strict += 1
        }
        if (inShell) {
          total += 1
          if (d > 24) loose += 1
          if (d > 96) strict += 1
        }
        if (d > 96) {
          overlay.data[i] = 220
          overlay.data[i + 1] = 38
          overlay.data[i + 2] = 38
        } else if (d > 24) {
          overlay.data[i] = 255
          overlay.data[i + 1] = 176
          overlay.data[i + 2] = 32
        }
      }
    }
    dctx.putImageData(overlay, 0, 0)

    // 降采样比对：1/4 尺寸，滤掉字形边缘噪声
    const small = (image) => {
      const canvas = document.createElement('canvas')
      canvas.width = 360
      canvas.height = 225
      const ctx = canvas.getContext('2d', { willReadFrequently: true })
      ctx.imageSmoothingEnabled = true
      ctx.drawImage(image, 0, 0, 360, 225)
      return ctx.getImageData(0, 0, 360, 225).data
    }
    const sa = small(da)
    const sb = small(db)
    let smallChanged = 0
    const smallTotal = 360 * 225 * (shellOnly ? 0.205 : 1)
    for (let i = 0; i < sa.length; i += 4) {
      const y = Math.floor(i / 4 / 360)
      if (shellOnly && y >= 46) continue
      const d = Math.max(
        Math.abs(sa[i] - sb[i]),
        Math.abs(sa[i + 1] - sb[i + 1]),
        Math.abs(sa[i + 2] - sb[i + 2])
      )
      if (d > 10) smallChanged += 1
    }

    return {
      width: W,
      height: H,
      total,
      looseRatio: loose / total,
      strictRatio: strict / total,
      smallRatio: smallChanged / smallTotal,
      regions: regions.map((r) => ({
        key: r.key,
        label: r.label,
        looseRatio: r.total ? r.loose / r.total : 0,
        strictRatio: r.total ? r.strict / r.total : 0
      })),
      diffImage: diff.toDataURL('image/png')
    }
  }, { design, impl, shellOnly: Boolean(pair.shellOnly) })

  fs.mkdirSync(OUT_DIR, { recursive: true })
  const diffPath = path.join(OUT_DIR, `${pair.name}-diff.png`)
  fs.writeFileSync(diffPath, Buffer.from(metrics.diffImage.split(',')[1], 'base64'))
  delete metrics.diffImage

  results.push({ name: pair.name, ...metrics })
}

await browser.close()

const pct = (value) => `${(value * 100).toFixed(2)}%`
for (const row of results) {
  console.log(
    `${row.name.padEnd(12)} 整页 strict=${pct(row.strictRatio)} loose=${pct(row.looseRatio)} ` +
    `降采样=${pct(row.smallRatio)} | ` +
    row.regions.map((r) => `${r.label} strict=${pct(r.strictRatio)}`).join(' ')
  )
}

fs.writeFileSync(
  path.join(OUT_DIR, 'visual-diff.json'),
  JSON.stringify({ threshold: 0.1, generatedAt: new Date().toISOString(), results }, null, 2)
)
console.log(`\n对比图与 JSON 已写入 ${path.relative(ROOT, OUT_DIR)}/`)
