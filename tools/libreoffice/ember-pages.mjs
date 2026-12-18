// Ember's page view of DOCX and ODT files, beside LibreOffice's rendering of them (docs/WORD-LEVEL-PLAN.md,
// appendices R and W; lo_check.py in this folder).
//
//   node tools/libreoffice/ember-pages.mjs --out <folder> [--cases <cases.json>] <file or folder>...
//
// Needs the harness linked (`sbt --server "ember-integration/fullLinkJS"`) and port 4188 (or EMBER_HARNESS_PORT) free: it
// starts ember-integration/browser/server.mjs, opens /document-editor in Chromium, reads each file
// with `documentEditor.mountDocx` or `mountOdt` (ember-docx or ember-odt in the browser, the Word profile with pages) and
// writes every page as <name>-ember-<page>.png at 144 dpi, the resolution of lo_check.py. For a file
// cases.json of h2_cases.py names, it reads the probe from the page as the browser computed it:
// a cell's background, a run's weight or colour, a paragraph's space after, or where the ink of a
// paragraph's first and second line begins. It writes ember-results.json into --out.

import { spawn } from 'node:child_process'
import { createRequire } from 'node:module'
import { readdirSync, readFileSync, statSync, writeFileSync, mkdirSync } from 'node:fs'
import { basename, extname, join } from 'node:path'
import { inflateSync } from 'node:zlib'
import { fileURLToPath } from 'node:url'

const browserDir = fileURLToPath(new URL('../../ember-integration/browser/', import.meta.url))
const require = createRequire(join(browserDir, 'package.json'))
const { chromium } = require('@playwright/test')

const args = process.argv.slice(2)
let out
let casesFile
const inputs = []
while (args.length > 0) {
  const arg = args.shift()
  if (arg === '--out') out = args.shift()
  else if (arg === '--cases') casesFile = args.shift()
  else inputs.push(arg)
}
if (!out || inputs.length === 0) {
  console.error('node tools/libreoffice/ember-pages.mjs --out <folder> [--cases <cases.json>] <file or folder>...')
  process.exit(2)
}
mkdirSync(out, { recursive: true })
const cases = new Map()
if (casesFile) for (const c of JSON.parse(readFileSync(casesFile, 'utf8'))) cases.set(c.file.replace(/\.(docx|odt)$/, ''), c)
const files = inputs.flatMap((item) =>
  statSync(item).isDirectory()
    ? readdirSync(item)
        .filter((name) => /\.(docx|odt)$/i.test(name) && !/\.lo\.(docx|odt)$/.test(name))
        .sort()
        .map((name) => join(item, name))
    : [item]
)

// --- The ink of a PNG, as lo_check.py reads it -----------------------------------------------------

function inkLines(png) {
  let at = 8
  let width = 0
  let height = 0
  let color = 0
  const idat = []
  while (at < png.length) {
    const length = png.readUInt32BE(at)
    const kind = png.toString('latin1', at + 4, at + 8)
    const chunk = png.subarray(at + 8, at + 8 + length)
    if (kind === 'IHDR') {
      width = chunk.readUInt32BE(0)
      height = chunk.readUInt32BE(4)
      if (chunk[8] !== 8) throw new Error('8-bit PNG expected')
      color = chunk[9]
    } else if (kind === 'IDAT') idat.push(chunk)
    at += 12 + length
  }
  const channels = { 0: 1, 2: 3, 4: 2, 6: 4 }[color]
  const raw = inflateSync(Buffer.concat(idat))
  const stride = width * channels
  let previous = Buffer.alloc(stride)
  const lefts = []
  for (let y = 0, p = 0; y < height; y++) {
    const kind = raw[p]
    const line = Buffer.from(raw.subarray(p + 1, p + 1 + stride))
    p += 1 + stride
    for (let i = 0; i < stride; i++) {
      const a = i >= channels ? line[i - channels] : 0
      const b = previous[i]
      const c = i >= channels ? previous[i - channels] : 0
      if (kind === 1) line[i] = (line[i] + a) & 0xff
      else if (kind === 2) line[i] = (line[i] + b) & 0xff
      else if (kind === 3) line[i] = (line[i] + ((a + b) >> 1)) & 0xff
      else if (kind === 4) {
        const q = a + b - c
        const pa = Math.abs(q - a)
        const pb = Math.abs(q - b)
        const pc = Math.abs(q - c)
        line[i] = (line[i] + (pa <= pb && pa <= pc ? a : pb <= pc ? b : c)) & 0xff
      }
    }
    let left = null
    for (let x = 0; x < width; x++) {
      const n = Math.min(channels, 3)
      let sum = 0
      for (let k = 0; k < n; k++) sum += line[x * channels + k]
      if (sum / n < 128) {
        left = x
        break
      }
    }
    lefts.push(left)
    previous = line
  }
  const lines = []
  let current = null
  lefts.forEach((left, y) => {
    if (left !== null) {
      if (current === null) current = { top: y, bottom: y, left }
      else {
        current.bottom = y
        current.left = Math.min(current.left, left)
      }
    } else if (current !== null) {
      lines.push(current)
      current = null
    }
  })
  if (current !== null) lines.push(current)
  return { width, lines }
}

// --- The harness ---------------------------------------------------------------------------------

// The server inherits EMBER_HARNESS_PORT, as the suites' does: 4188 unless it names another.
const harness = `http://127.0.0.1:${process.env.EMBER_HARNESS_PORT ?? 4188}`
const server = spawn(process.execPath, ['server.mjs'], { cwd: browserDir, stdio: 'ignore' })
async function waitForServer() {
  for (let i = 0; i < 100; i++) {
    try {
      const response = await fetch(`${harness}/document-editor`)
      if (response.ok) return
    } catch {}
    await new Promise((resolve) => setTimeout(resolve, 200))
  }
  throw new Error('the harness server did not start')
}

const surface = '.ember-document-editor__surface:not(.ember-page-measure)'
const mm100 = (px) => Math.round((px * 2540) / 96)

async function probe(page, c, pagePngs) {
  const p = c.probe
  const found = await page.evaluate(
    ([surface, p]) => {
      const root = document.querySelector(surface)
      const textOf = (text) => {
        const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT)
        for (let node = walker.nextNode(); node; node = walker.nextNode()) {
          if (node.data.includes(text) && !node.parentElement.closest('.ember-page-measure')) return node
        }
        return null
      }
      const rgb = (value) => {
        const m = /rgba?\((\d+), (\d+), (\d+)(?:, ([\d.]+))?\)/.exec(value)
        if (!m || m[4] === '0') return -1
        return (Number(m[1]) << 16) | (Number(m[2]) << 8) | Number(m[3])
      }
      const node = textOf(p.text)
      if (!node) return { error: 'probe text not found' }
      const element = node.parentElement
      const style = getComputedStyle(element)
      if (p.kind === 'cell') return rgb(getComputedStyle(element.closest('td,th')).backgroundColor)
      if (p.kind === 'run' && p.property === 'CharWeight') return Number(style.fontWeight) >= 600 ? 150 : 100
      if (p.kind === 'run' && p.property === 'CharColor') {
        const control = textOf(p.control)
        return { probe: rgb(style.color), control: rgb(getComputedStyle(control.parentElement).color) }
      }
      if (p.kind === 'paragraph') {
        const block = (n) => n.parentElement.closest('p,h1,h2,h3,h4,h5,h6,li,div')
        const control = textOf(p.control)
        return {
          probe: parseFloat(getComputedStyle(block(node)).marginBottom),
          control: parseFloat(getComputedStyle(block(control)).marginBottom),
        }
      }
      if (p.kind === 'indent') {
        const pageBox = element.closest('.ember-page')
        const column = element.closest('.ember-page-column') ?? element.closest('.ember-page-body')
        return {
          page: Number(pageBox.getAttribute('data-ember-page')),
          pageLeft: pageBox.getBoundingClientRect().left,
          pageWidth: pageBox.getBoundingClientRect().width,
          zoom: window.documentEditor.zoom(),
          columnLeft: column.getBoundingClientRect().left,
        }
      }
      return { error: 'unknown probe ' + p.kind }
    },
    [surface, p]
  )
  if (p.kind === 'paragraph' && typeof found.probe === 'number')
    return { probe: mm100(found.probe), control: mm100(found.control) }
  if (p.kind === 'indent' && found.page) {
    const { width, lines } = inkLines(readFileSync(pagePngs[found.page - 1]))
    // Pixels of the screenshot per CSS pixel, and CSS pixels per real one at the view's zoom.
    const scale = width / found.pageWidth
    const margin = (found.columnLeft - found.pageLeft) * scale
    const toMm100 = 2540 / (96 * scale * found.zoom)
    return {
      zoom: found.zoom,
      columnMargin: mm100((found.columnLeft - found.pageLeft) / found.zoom),
      first_line_start: Math.round((lines[0].left - margin) * toMm100),
      other_lines_start: Math.round((lines[1].left - margin) * toMm100),
    }
  }
  return found
}

const results = []
await waitForServer()
const browser = await chromium.launch()
try {
  for (const file of files) {
    const name = basename(file, extname(file))
    const result = { file: basename(file) }
    const context = await browser.newContext({ viewport: { width: 1300, height: 1000 }, deviceScaleFactor: 1.5 })
    const page = await context.newPage()
    let resolveMedia
    const media = new Promise((resolve) => (resolveMedia = resolve))
    await page.route(/\/media\/\d+\.[a-z0-9]+$/, async (route) => {
      const map = await media
      const key = new URL(route.request().url()).pathname.slice(1)
      if (map[key]) {
        const type = key.endsWith('.png') ? 'image/png' : key.endsWith('.jpeg') || key.endsWith('.jpg') ? 'image/jpeg' : 'application/octet-stream'
        await route.fulfill({ body: Buffer.from(map[key], 'base64'), contentType: type })
      } else await route.fulfill({ status: 404 })
    })
    try {
      await page.goto(`${harness}/document-editor`)
      await page.waitForFunction(() => window.ready === true)
      const error = await page.evaluate(
        ([b64, odt]) =>
          odt
            ? window.documentEditor.mountOdt(document.getElementById('root'), b64, 'de')
            : window.documentEditor.mountDocx(document.getElementById('root'), b64, 'de'),
        [readFileSync(file).toString('base64'), file.toLowerCase().endsWith('.odt')]
      )
      resolveMedia(await page.evaluate(() => window.documentEditor.docxMedia()))
      if (error !== '') throw new Error(error)
      await page.evaluate(() => document.fonts.ready)
      await page.evaluate(() =>
        Promise.all([...document.images].map((image) => (image.complete ? null : new Promise((r) => (image.onload = image.onerror = r)))))
      )
      result.pages = await page.evaluate(() => window.documentEditor.pageCount())
      const boxes = page.locator(`${surface} .ember-page`)
      const pngs = []
      for (let n = 0; n < (await boxes.count()); n++) {
        const box = boxes.nth(n)
        await box.scrollIntoViewIfNeeded()
        await page.evaluate(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))))
        const png = join(out, `${name}-ember-${n + 1}.png`)
        await box.screenshot({ path: png })
        pngs.push(png)
      }
      if (cases.has(name)) result.probe = await probe(page, cases.get(name), pngs)
    } catch (error) {
      result.error = String(error.message ?? error)
    } finally {
      await context.close()
    }
    results.push(result)
    console.log(
      `${result.file.padEnd(28)} ${result.error ? 'ERROR ' + result.error : 'pages ' + result.pages}${result.probe !== undefined ? '  probe ' + JSON.stringify(result.probe) : ''}`
    )
  }
} finally {
  await browser.close()
  server.kill()
}
writeFileSync(join(out, 'ember-results.json'), JSON.stringify(results, null, 1) + '\n')
process.exit(results.every((r) => !r.error) ? 0 : 1)
