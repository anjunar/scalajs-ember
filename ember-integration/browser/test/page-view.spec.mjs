import { test, expect } from '@playwright/test'

// The browser page view (WL5.4 of docs/WORD-LEVEL-PLAN.md): the pages of ember-page over the seeded
// documents of the JavaFX page view's tests. Every test ends with the same check: the pages after
// the edits equal the pages a new view lays out for the same document (`fresh()` is empty).

async function open(page, kind, size, options = {}) {
  await page.goto('/pages')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([k, s, b, h]) => window.pages.mount(document.getElementById('root'), k, s, b, h),
    [kind, size, options.breaks ?? false, options.header ?? 1]
  )
  expect(error).toBe('')
}

const fresh = (page) => page.evaluate(() => window.pages.fresh())
const pageCount = (page) => page.evaluate(() => window.pages.pageCount())
const texts = (page) => page.evaluate(() => window.pages.texts())
const textParts = (page) => page.evaluate(() => window.pages.textParts())
const selection = (page) => page.evaluate(() => window.pages.selection())
const errors = (page) => page.evaluate(() => window.pages.errorList())
const nextFrame = (page) => page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))))

async function select(page, paragraph, offset, toParagraph = -1, toOffset = -1) {
  await page.evaluate(() => window.pages.focus())
  const done = await page.evaluate(
    ([p, o, q, r]) => window.pages.select(p, o, q, r),
    [paragraph, offset, toParagraph, toOffset]
  )
  expect(done).toBe(true)
}

// The first text block that stands in two parts or more.
async function divided(page) {
  const parts = await textParts(page)
  const found = parts.findIndex((count) => count > 1)
  expect(found).toBeGreaterThanOrEqual(0)
  return found
}

test.describe('The page view in the browser', () => {
  test.afterEach(async ({ page }) => {
    await page.evaluate(() => window.pages?.dispose()).catch(() => {})
  })

  test('lays prose out over pages as a fresh view does', async ({ page }) => {
    await open(page, 'prose', 12)

    expect(await pageCount(page)).toBeGreaterThanOrEqual(8)
    expect((await textParts(page)).some((count) => count > 1)).toBe(true)
    expect(await page.locator('#root .ember-page-surface:not(.ember-page-measure) .ember-page').count()).toBe(await pageCount(page))
    expect(await fresh(page)).toBe('')
    expect(await errors(page)).toEqual([])
  })

  test('typing on a page pushes its lines on to the next', async ({ page }) => {
    await open(page, 'prose', 6)
    const before = await texts(page)
    await select(page, 3, 10)

    await page.keyboard.type('Ember setzt Seiten. '.repeat(12))

    const after = await texts(page)
    expect(after[3]).toBe(
      before[3].slice(0, 10) + 'Ember setzt Seiten. '.repeat(12) + before[3].slice(10)
    )
    expect(await selection(page)).toBe(`3:${10 + 'Ember setzt Seiten. '.length * 12}`)
    expect(await fresh(page)).toBe('')
    expect(await errors(page)).toEqual([])
  })

  test('typing in a paragraph that crosses a page edge keeps both parts right', async ({ page }) => {
    await open(page, 'prose', 6)
    const at = await divided(page)
    const before = await texts(page)
    const middle = Math.floor(before[at].length / 2)
    await select(page, at, middle)

    // A key moves no element of the paragraph and replaces none of its text nodes: what the browser
    // hangs on them (its spelling marks, the selection) stays (S-WL2, F-WL2-10).
    const marked = await page.evaluate((index) => {
      let count = 0
      window.pages.partElements(index).forEach((element, n) => {
        element.pageMark = `part${n}`
        const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
        for (let node = walker.nextNode(); node; node = walker.nextNode()) node.pageMark = `text${count++}`
      })
      return count
    }, at)
    const kept = () => page.evaluate((index) => {
      const marks = []
      const parts = [...window.pages.partElements(index)].map((element) => {
        const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
        for (let node = walker.nextNode(); node; node = walker.nextNode()) marks.push(node.pageMark ?? 'new')
        return element.pageMark ?? 'new'
      })
      return { parts, marks }
    }, at)
    await page.keyboard.type('x')
    await nextFrame(page)
    expect(await kept()).toEqual({ parts: ['part0', 'part1'], marks: [...Array(marked)].map((_, i) => `text${i}`) })
    await page.keyboard.press('Backspace')
    expect(await texts(page)).toEqual(before)

    await page.keyboard.type('xyz ')

    expect((await texts(page))[at]).toBe(before[at].slice(0, middle) + 'xyz ' + before[at].slice(middle))
    expect(await selection(page)).toBe(`${at}:${middle + 4}`)
    expect(await fresh(page)).toBe('')
  })

  test('Enter in a paragraph across an edge splits it there', async ({ page }) => {
    await open(page, 'prose', 6)
    const at = await divided(page)
    const before = await texts(page)
    const middle = Math.floor(before[at].length / 2)
    await select(page, at, middle)

    await page.keyboard.press('Enter')

    const after = await texts(page)
    expect(after[at]).toBe(before[at].slice(0, middle))
    expect(after[at + 1]).toBe(before[at].slice(middle))
    expect(await selection(page)).toBe(`${at + 1}:0`)
    expect(await fresh(page)).toBe('')
  })

  test('deleting text across a page edge pulls the next pages back', async ({ page }) => {
    await open(page, 'prose', 8)
    const pages = await pageCount(page)
    const at = await divided(page)
    await select(page, at - 2, 0, at + 2, 0)

    await page.keyboard.press('Backspace')

    expect(await pageCount(page)).toBeLessThanOrEqual(pages)
    expect(await fresh(page)).toBe('')
    expect(await errors(page)).toEqual([])
  })

  test('undo brings the pages back as they were', async ({ page }) => {
    await open(page, 'prose', 6)
    const layout = await page.evaluate(() => window.pages.layoutText())
    const before = await texts(page)
    await select(page, 2, 5)
    await page.keyboard.type('Neue Zeilen für die Seiten. '.repeat(6))
    await page.keyboard.press('Enter')
    expect(await fresh(page)).toBe('')

    while ((await texts(page)).join('\n') !== before.join('\n')) {
      expect(await page.evaluate(() => window.pages.undo())).toBe(true)
    }

    expect(await page.evaluate(() => window.pages.layoutText())).toEqual(layout)
    expect(await fresh(page)).toBe('')
  })

  test('a list longer than a page goes on on the next', async ({ page }) => {
    await open(page, 'list', 40)

    expect(await pageCount(page)).toBeGreaterThanOrEqual(2)
    expect(await page.locator('#root .ember-page-surface:not(.ember-page-measure) ol').count()).toBeGreaterThanOrEqual(2)
    expect(await fresh(page)).toBe('')

    await select(page, 12, 3)
    await page.keyboard.type('Eintrag länger, damit die Liste weiter fließt. '.repeat(3))
    expect(await fresh(page)).toBe('')
  })

  test('a table longer than a page repeats its header rows', async ({ page }) => {
    await open(page, 'table', 60)

    const pages = await pageCount(page)
    expect(pages).toBeGreaterThanOrEqual(2)
    expect(await page.locator('#root .ember-page-surface:not(.ember-page-measure) table').count()).toBeGreaterThanOrEqual(2)
    expect(await page.locator('#root [data-ember-header-copy]').count()).toBeGreaterThanOrEqual(1)
    expect(await fresh(page)).toBe('')

    // A cell on the second page.
    const parts = await textParts(page)
    await select(page, parts.length - 10, 2)
    await page.keyboard.type('Zelle wächst. '.repeat(8))
    expect(await fresh(page)).toBe('')
    expect(await errors(page)).toEqual([])
  })

  test('a quote longer than a page goes on on the next', async ({ page }) => {
    await open(page, 'quote', 14)

    expect(await page.locator('#root .ember-page-surface:not(.ember-page-measure) blockquote').count()).toBeGreaterThanOrEqual(2)
    expect(await fresh(page)).toBe('')
  })

  test('a section that starts on a new page starts one', async ({ page }) => {
    await open(page, 'prose', 9, { breaks: true })

    expect(await page.locator('#root [data-ember-section]').count()).toBeGreaterThanOrEqual(2)
    expect(await fresh(page)).toBe('')

    await select(page, 4, 0)
    await page.keyboard.type('Vor dem Abschnittswechsel. '.repeat(10))
    expect(await fresh(page)).toBe('')
  })

  test('a drift on a rendered page sends a sweep through the skipped pages (F-WL5P-1)', async ({ page }) => {
    await open(page, 'prose', 30)
    expect(await pageCount(page)).toBeGreaterThanOrEqual(20)
    const frames = () => page.evaluate(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))))
    await frames()
    await page.waitForFunction(() => !window.pages.sweeping(), null, { timeout: 20000 })
    const before = await page.evaluate(() => window.pages.stats())
    // A style that lays all text out again with no commit, as a font that arrives late does: the
    // observer sees it on the rendered pages only.
    await page.evaluate(() => {
      const style = document.createElement('style')
      style.textContent = '.ember-pages { letter-spacing: 0.6px }'
      document.head.appendChild(style)
    })
    await expect.poll(() => page.evaluate(() => window.pages.stats().sweeps)).toBeGreaterThan(before.sweeps)
    // Done when no sweep waits and no twin is watched any more (what drifted keeps its twin a second).
    const quiet = () => page.waitForFunction(() => !window.pages.sweeping() && !window.pages.settling(), null, { timeout: 20000 })
    await quiet()
    await frames()
    await quiet()
    const after = await page.evaluate(() => window.pages.stats())
    expect(after.sweptStale).toBeGreaterThan(before.sweptStale)
    // The far pages stand as a new view lays them out, though nobody scrolled there.
    expect(await fresh(page)).toBe('')
    expect(await errors(page)).toEqual([])
  })

  test('a font that arrives after the first layout is seen by its probe, and the far pages follow (F-WL5P-15)', async ({ page }) => {
    await open(page, 'prose', 30)
    const frames = () => page.evaluate(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))))
    const quiet = () => page.waitForFunction(() => !window.pages.sweeping() && !window.pages.settling(), null, { timeout: 20000 })
    await frames()
    await quiet()
    const before = await page.evaluate(() => window.pages.stats())
    // The headings' family arrives as a web font now (the icon font, whose letters are far wider), as
    // a system font does in Firefox a moment after its first use: the text set in it is laid out
    // again with no commit, and the probe of that font sees it.
    const changed = await page.evaluate(async () => {
      const heading = document.querySelector('.ember-page-column > h2, .ember-page-column > h1')
      const family = getComputedStyle(heading).fontFamily.split(',')[0].replace(/["']/g, '').trim()
      const sample = document.createElement('span')
      sample.textContent = heading.textContent
      sample.style.cssText = `font-family: "${family}"; font-size: 20px; white-space: pre; position: absolute`
      document.body.appendChild(sample)
      const width = sample.getBoundingClientRect().width
      const face = new FontFace(family, await (await fetch('/material.ttf')).arrayBuffer())
      document.fonts.add(face)
      await face.load()
      await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)))
      const moved = Math.abs(sample.getBoundingClientRect().width - width) > 0.5
      sample.remove()
      return moved
    })
    expect(changed).toBe(true)
    await expect.poll(() => page.evaluate(() => window.pages.stats().fontChanges)).toBeGreaterThan(before.fontChanges)
    await expect.poll(() => page.evaluate(() => window.pages.stats().sweeps)).toBeGreaterThan(before.sweeps)
    await quiet()
    await frames()
    await quiet()
    expect(await fresh(page)).toBe('')
    expect(await errors(page)).toEqual([])
  })
})
