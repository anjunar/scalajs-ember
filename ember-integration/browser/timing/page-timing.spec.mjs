import { test, expect } from '@playwright/test'
import { appendFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

// WL5.6 (docs/WORD-LEVEL-PLAN.md, 5.7.9): typing in a document of 300 pages and more, in the Word
// profile's editor with everything it shows over the pages: the toolbar, the status bar, the ruler.
// The target: a keystroke stays within one frame on the visible page.
//
// Clocks inside the page, per keystroke:
//   handler  from the keydown (capture, first listener) to the task after it: the editor's script for
//            the key, its command, commit, view writes and the layout its measuring forces
//   render   from the next animation frame to the task after it: the editor's frame callbacks (the
//            ruler), style, layout and paint of the frame that shows the key
//   cost     handler + render: what has to fit into a frame of 16.7 ms; in WebKit the handler, as its
//            frame clock ticks every 30 ms under automation and its frame says nothing of the key
//            (docs/WORD-LEVEL-PLAN.md, appendix F; D-WL118)
//   shown    from the keydown to the task after that frame, waiting for it included
//   view     the page view's own part of the handler: its projection, composition and placing
//
// Run alone, under the load-run lock, on the performance cores and with the processor kept awake
// (timing/README.md, D-WL117). Each run appends its results to target/ember-page-timings.jsonl.

const target = new URL('../../../target/', import.meta.url)
const results = new URL('ember-page-timings.jsonl', target)
const record = (testInfo, entry) => {
  mkdirSync(fileURLToPath(target), { recursive: true })
  appendFileSync(results, JSON.stringify({ at: new Date().toISOString(), engine: testInfo.project.name, ...entry }) + '\n')
}

const quantile = (values, q) => {
  const sorted = [...values].sort((a, b) => a - b)
  return sorted.length === 0 ? NaN : sorted[Math.min(sorted.length - 1, Math.floor(q * (sorted.length - 1)))]
}
const round = (value) => Math.round(value * 100) / 100
const summary = (values) => ({
  median: round(quantile(values, 0.5)),
  p95: round(quantile(values, 0.95)),
  worst: round(Math.max(...values)),
  count: values.length,
})

const call = (page, name, ...args) =>
  page.evaluate(([method, values]) => window.documentEditor[method](...values), [name, args])
const frames = (page) =>
  page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))))

// The probe: a capture listener on keydown that times the key's task and its frame.
async function probe(page) {
  await page.evaluate(() => {
    window.keyTimings = []
    const after = (run) => {
      const channel = new MessageChannel()
      channel.port1.onmessage = () => run()
      channel.port2.postMessage(0)
    }
    document.addEventListener(
      'keydown',
      () => {
        const began = performance.now()
        const entry = {}
        after(() => {
          entry.handler = performance.now() - began
          entry.view = window.documentEditor.projectMillis()
        })
        requestAnimationFrame(() => {
          const frame = performance.now()
          after(() => {
            const end = performance.now()
            entry.render = end - frame
            entry.shown = end - began
            entry.cost = (entry.handler ?? end - began) + entry.render
            window.keyTimings.push(entry)
          })
        })
      },
      true
    )
  })
}

async function typeAt(page, block, offset, text) {
  expect(await call(page, 'select', block, offset, block, offset)).toBe(true)
  await call(page, 'focus')
  await page.evaluate(() => {
    const node = document.getSelection().focusNode
    const element = node.nodeType === 1 ? node : node.parentElement
    element.scrollIntoView({ block: 'center' })
  })
  await frames(page)
  await page.waitForTimeout(400)
  await page.evaluate(() => (window.keyTimings = []))
  await page.keyboard.type(text, { delay: 40 })
  await frames(page)
  await page.waitForFunction((count) => window.keyTimings.length >= count, text.length)
  const timings = await page.evaluate(() => window.keyTimings)
  return {
    handler: summary(timings.map((t) => t.handler)),
    render: summary(timings.map((t) => t.render)),
    cost: summary(timings.map((t) => t.cost)),
    shown: summary(timings.map((t) => t.shown)),
    view: summary(timings.map((t) => t.view)),
  }
}

test('typing in 300 pages stays within a frame', async ({ page }, testInfo) => {
  const sections = Number(process.env.EMBER_TIMING_SECTIONS ?? 300)
  await page.goto('/document-editor')
  await page.waitForFunction(() => window.ready === true)
  const began = Date.now()
  const error = await page.evaluate(
    (prose) => window.documentEditor.mount(document.getElementById('root'), 'de', false, undefined, 'page', prose),
    sections
  )
  expect(error).toBe('')
  await page.evaluate(() => document.fonts.ready)
  await frames(page)
  const mounted = Date.now() - began
  const pages = await call(page, 'pageCount')
  // A smaller document (EMBER_TIMING_SECTIONS) checks the run itself, not the target.
  const least = sections >= 300 ? 300 : 1
  expect(pages).toBeGreaterThanOrEqual(least)
  await probe(page)

  const places = await call(page, 'blockPlaces')
  const middle = Math.floor(pages / 2)
  const near = (index) => Math.abs(places[index].first - middle)
  const indices = places.map((_, index) => index)
  const whole = indices
    .filter((i) => places[i].kind === 'Paragraph' && places[i].first === places[i].last && places[i].length > 120)
    .sort((a, b) => near(a) - near(b))[0]
  const split = indices
    .filter((i) => places[i].kind === 'Paragraph' && places[i].last === places[i].first + 1 && places[i].length > 200)
    .sort((a, b) => near(a) - near(b))[0]
  expect(whole).toBeDefined()
  expect(split).toBeDefined()

  const text = 'Die schnelle Eingabe in der Mitte des Dokuments. '
  // The first keys compile the hot paths: a row of their own, not judged.
  const warmUp = await typeAt(page, whole, 10, text)
  const cases = [
    ['paragraph on one page', whole, 40],
    ['paragraph on two pages, on the first', split, 20],
    ['paragraph on two pages, on the second', split, places[split].length - 20],
  ]
  const rows = []
  for (const [what, block, offset] of cases) {
    const at = Math.min(offset, (await call(page, 'blockPlaces'))[block].length)
    rows.push([what, await typeAt(page, block, at, text)])
  }
  expect(await call(page, 'pageCount')).toBeGreaterThanOrEqual(least)
  // The baseline, not judged: the same editor and document in the flow view, the same paragraph.
  // What a keystroke costs there is the engine's and the editor's, without pages.
  expect(await call(page, 'showPages', false)).toBe(false)
  await frames(page)
  const flow = await typeAt(page, whole, 40, text)
  const awake = process.env.EMBER_TIMING_AWAKE ?? null
  record(testInfo, { what: 'setup', sections, pages, mountedMillis: mounted, awake, warmUp })
  for (const [what, row] of rows) record(testInfo, { what, pages, ...row })
  record(testInfo, { what: 'flow view, the same paragraph', pages, ...flow })
  console.log(
    `${testInfo.project.name}: ${pages} pages, mounted in ${mounted} ms${awake ? `, processor ${awake} kept awake` : ''}`
  )
  for (const [what, row] of rows)
    console.log(
      `  ${what}: cost median ${row.cost.median} ms, p95 ${row.cost.p95} ms; handler ${row.handler.median}, render ${row.render.median}, shown ${row.shown.median}, view ${row.view.median}`
    )
  console.log(
    `  flow view, the same paragraph: cost median ${flow.cost.median} ms, p95 ${flow.cost.p95} ms; handler ${flow.handler.median}, render ${flow.render.median}`
  )
  const judged = (row) => (testInfo.project.name === 'webkit' ? row.handler.median : row.cost.median)
  for (const [what, row] of rows) expect(judged(row), what).toBeLessThan(16.7)
})
