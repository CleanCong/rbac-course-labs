/**
 * Edge 截图脚本：用本机安装的 Microsoft Edge 驱动 RBAC 前端
 * 用法: node scripts/shot-edge.mjs <url> <outFile>
 */
import { chromium } from 'playwright-core'
import { mkdirSync } from 'node:fs'
import { dirname } from 'node:path'

const [,, url, outFile] = process.argv
if (!url || !outFile) {
  console.error('用法: node scripts/shot-edge.mjs <url> <outFile>')
  process.exit(1)
}

mkdirSync(dirname(outFile), { recursive: true })

const browser = await chromium.launch({
  channel: 'msedge',
  headless: true,
  args: ['--no-sandbox', '--disable-dev-shm-usage']
})

try {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  await page.goto(url, { waitUntil: 'networkidle', timeout: 30000 })
  await page.waitForTimeout(1200)
  await page.screenshot({ path: outFile, fullPage: false })
  console.log(`OK ${outFile}`)
} finally {
  await browser.close()
}
