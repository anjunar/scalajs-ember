import { test, expect } from '@playwright/test'
import { SURFACE, call, divided, expectSound, leaveEvidence, nextFrame, open, openAtEdge, recordDomErrors } from './page-helpers.mjs'

// The page view (WL5.4d, 5.7.4 and 5.7.7 of the plan) at a zoom and in print: a zoomed view
// measures what it shows, and a printed page is the page on screen, one sheet each.

/** Per page: its height, and the bottoms of its body's columns' last shown elements against its
  * top. Read with every page rendered: an engine gives no rectangles in a page it skips. */
const pageMarks = (page) =>
  page.evaluate((surface) =>
    [...document.querySelectorAll(`${surface} .ember-page`)].map((box) => {
      const top = box.getBoundingClientRect().top
      const ends = [...box.querySelectorAll('.ember-page-column')].map((column) => {
        const shown = [...column.children].filter((child) => child.getBoundingClientRect().height > 0)
        const last = shown[shown.length - 1]
        return last ? Math.round((last.getBoundingClientRect().bottom - top) * 10) / 10 : 0
      })
      return { height: Math.round(box.getBoundingClientRect().height * 10) / 10, ends }
    }), SURFACE)

/** Whether every column's content ends inside its page's body, in the viewport's pixels. */
const contained = (page) =>
  page.evaluate((surface) =>
    [...document.querySelectorAll(`${surface} .ember-page`)].every((box) => {
      const body = box.querySelector('.ember-page-body').getBoundingClientRect()
      return [...box.querySelectorAll('.ember-page-column > *')].every(
        (element) => element.getBoundingClientRect().bottom <= body.bottom + 1
      )
    }), SURFACE)

/** Until the view stops watching the twins of a zoom: Firefox lays text of a new size out once more
  * after its first frames. */
const settle = (page) => page.waitForFunction(() => !window.pages.settling())

test.describe('Zoom and print of the page view', () => {
  test.beforeEach(async ({ page }) => recordDomErrors(page))
  test.afterEach(async ({ page }, testInfo) => leaveEvidence(page, testInfo))

  test('at another zoom the pages measure what they show, and come back to the same layout', async ({ page }, testInfo) => {
    await open(page, 'prose', 12)
    // Firefox lays its system fonts out once more after the first frames, and a block on a page it
    // skips keeps its first measure until the page is rendered (F-WL5P-1): the layout to come back
    // to is the one after a first zoom and back, which measures every block again once that is done.
    expect(await call(page, 'zoom', 1.25)).toBe(1.25)
    await settle(page)
    expect(await call(page, 'zoom', 1)).toBe(1)
    await settle(page)
    expect(await call(page, 'fresh')).toBe('')
    const base = await call(page, 'layoutText')
    const pages = await call(page, 'pageCount')
    for (const zoom of [1.5, 0.75, 2]) {
      expect(await call(page, 'zoom', zoom)).toBe(zoom)
      await settle(page)
      expect(await call(page, 'fresh')).toBe('')
      expect(await contained(page)).toBe(true)
      // The page boxes are drawn at the zoom.
      const height = await page.evaluate((surface) =>
        document.querySelector(`${surface} .ember-page`).getBoundingClientRect().height, SURFACE)
      const css = await page.evaluate((surface) =>
        parseFloat(getComputedStyle(document.querySelector(`${surface} .ember-page`)).height), SURFACE)
      expect(Math.abs(height - css * zoom)).toBeLessThan(1)
      testInfo.annotations.push({
        type: `layout at ${zoom}`,
        description: `${(await call(page, 'pageCount'))} pages (${pages} at 100 %), same as at 100 %: ${JSON.stringify(await call(page, 'layoutText')) === JSON.stringify(base)}`
      })
    }
    expect(await call(page, 'zoom', 1)).toBe(1)
    await settle(page)
    expect(await call(page, 'layoutText')).toEqual(base)
    expect(await call(page, 'fresh')).toBe('')
    expect(await call(page, 'errorList')).toEqual([])
  })

  test('typing and a tab at an edge at 150 %', async ({ page }) => {
    const split = await openAtEdge(page)
    expect(await call(page, 'zoom', 1.5)).toBe(1.5)
    await settle(page)
    // The edge may have moved: a line can break elsewhere at another size.
    const edge = (await divided(page)) ?? split
    const before = (await call(page, 'texts'))[edge.at]
    expect(await call(page, 'caret', edge.at, edge.edge, true)).toBe(true)
    await page.keyboard.type('Q')
    expect((await call(page, 'texts'))[edge.at]).toBe(before.slice(0, edge.edge) + 'Q' + before.slice(edge.edge))
    await expectSound(page)
    expect(await contained(page)).toBe(true)

    // A tab inside the first part's last line: the text behind it at a default stop, every half
    // inch (48 CSS pixels), counted at the zoom.
    expect(await call(page, 'caret', edge.at, edge.edge - 20, false)).toBe(true)
    expect(await call(page, 'insertText', '\t')).toBe(true)
    await expectSound(page)
    const x = await page.evaluate(([index, zoom]) => {
      const part = window.pages.partElements(index)[0]
      const column = part.closest('.ember-page-column')
      const left = column.getBoundingClientRect().left + parseFloat(getComputedStyle(column).paddingLeft) * zoom
      const walker = document.createTreeWalker(part, NodeFilter.SHOW_TEXT)
      let tabbed = false
      for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        for (let i = 0; i < node.data.length; i++) {
          if (node.data[i] === '\t') { tabbed = true; continue }
          if (tabbed) {
            const range = document.createRange()
            range.setStart(node, i)
            range.setEnd(node, i + 1)
            return (range.getBoundingClientRect().left - left) / zoom
          }
        }
      }
      return null
    }, [edge.at, 1.5])
    expect(x).not.toBeNull()
    expect(Math.abs(x - Math.round(x / 48) * 48)).toBeLessThanOrEqual(1)
  })

  test('printed, every page box is one sheet and shows what it shows on screen', async ({ page }) => {
    await open(page, 'prose', 12, { breaks: true })
    await page.addStyleTag({ content: '.ember-page{content-visibility:visible!important}' })
    await nextFrame(page)
    const screen = await pageMarks(page)
    await page.emulateMedia({ media: 'print' })
    await nextFrame(page)
    // Playwright's Firefox over WebDriver BiDi does not emulate print media. There the rules print
    // media would apply are read from the style sheets instead (D-WL125).
    if (!(await page.evaluate(() => matchMedia('print').matches))) {
      const rules = await page.evaluate((surface) => {
        const print = []
        const sheets = []
        const walk = (list, inPrint) => {
          for (const rule of list) {
            if (rule instanceof CSSMediaRule) walk(rule.cssRules, inPrint || /\bprint\b/.test(rule.media.mediaText))
            else if (rule instanceof CSSPageRule) sheets.push({ name: rule.selectorText, size: rule.style.getPropertyValue('size'), margin: rule.style.getPropertyValue('margin') })
            else if (inPrint && rule instanceof CSSStyleRule)
              print.push({ selector: rule.selectorText, after: rule.style.getPropertyValue('break-after'), shadow: rule.style.getPropertyValue('box-shadow') })
          }
        }
        for (const sheet of document.styleSheets) walk(sheet.cssRules, false)
        const names = [...document.querySelectorAll(`${surface} .ember-page`)].map((box) => getComputedStyle(box).page)
        return { print, sheets, names }
      }, SURFACE)
      const pageRule = rules.print.find((rule) => rule.selector === '.ember-page')
      expect(pageRule?.after).toBe('page')
      expect(pageRule?.shadow).toBe('none')
      expect(rules.print.find((rule) => rule.selector === '.ember-page:last-child')?.after).toBe('auto')
      expect(rules.names.length).toBeGreaterThan(1)
      for (const name of rules.names) {
        expect(name).toMatch(/^ember-\d+-\d+$/)
        const sheet = rules.sheets.find((rule) => rule.name === name)
        expect(sheet?.size).toMatch(/px/)
        expect(sheet?.margin).toMatch(/^0(px)?$/)
      }
      expect(await call(page, 'errorList')).toEqual([])
      return
    }
    // The same to a fraction of a pixel: an engine may round a length on paper the other way, as
    // Firefox did on the CI's Linux with 279.15 (F-WL5P-11).
    const printed = await pageMarks(page)
    expect(printed.map((box) => box.ends.length)).toEqual(screen.map((box) => box.ends.length))
    printed.forEach((box, at) => {
      expect(Math.abs(box.height - screen[at].height)).toBeLessThanOrEqual(0.5)
      box.ends.forEach((end, column) => expect(Math.abs(end - screen[at].ends[column])).toBeLessThanOrEqual(0.5))
    })
    const boxes = await page.evaluate((surface) =>
      [...document.querySelectorAll(`${surface} .ember-page`)].map((box) => {
        const style = getComputedStyle(box)
        return {
          top: box.getBoundingClientRect().top,
          height: box.getBoundingClientRect().height,
          after: style.breakAfter,
          shadow: style.boxShadow,
          sheet: style.page ?? null
        }
      }), SURFACE)
    // Stacked without gaps, a break after each but the last, no shadow, a named sheet where known.
    for (let i = 1; i < boxes.length; i++)
      expect(Math.abs(boxes[i].top - (boxes[i - 1].top + boxes[i - 1].height))).toBeLessThan(1)
    expect(boxes.slice(0, -1).every((box) => box.after === 'page')).toBe(true)
    expect(boxes.every((box) => box.shadow === 'none')).toBe(true)
    if (boxes[0].sheet && boxes[0].sheet !== 'auto') expect(boxes[0].sheet).toMatch(/^ember-\d+-\d+$/)
    await page.emulateMedia({ media: 'screen' })
    expect(await call(page, 'errorList')).toEqual([])
  })

  test('printed from a zoom at 100 % and back after; to PDF one sheet a page at the page size', async ({ page, browserName }) => {
    await open(page, 'prose', 12)
    const count = await call(page, 'pageCount')
    // Every engine: the view prints at 100 % and comes back to its zoom after (D-WL108).
    expect(await call(page, 'zoom', 1.5)).toBe(1.5)
    await page.evaluate(() => window.dispatchEvent(new Event('beforeprint')))
    expect(await call(page, 'currentZoom')).toBe(1)
    await page.evaluate(() => window.dispatchEvent(new Event('afterprint')))
    expect(await call(page, 'currentZoom')).toBe(1.5)
    expect(await call(page, 'zoom', 1)).toBe(1)
    await settle(page)
    // PDF output is Chromium's only (D-WL125).
    if (browserName !== 'chromium') {
      expect(await call(page, 'pageCount')).toBe(count)
      expect(await call(page, 'fresh')).toBe('')
      return
    }
    const width = await page.evaluate((surface) =>
      parseFloat(getComputedStyle(document.querySelector(`${surface} .ember-page`)).width), SURFACE)
    const height = await page.evaluate((surface) =>
      parseFloat(getComputedStyle(document.querySelector(`${surface} .ember-page`)).height), SURFACE)
    const sheets = (pdf) => {
      const text = pdf.toString('latin1')
      const pages = (text.match(/\/Type\s*\/Page(?!s)/g) ?? []).length
      const box = text.match(/\/MediaBox\s*\[\s*([\d.]+)\s+([\d.]+)\s+([\d.]+)\s+([\d.]+)\s*\]/)
      return { pages, width: box ? Number(box[3]) - Number(box[1]) : 0, height: box ? Number(box[4]) - Number(box[2]) : 0 }
    }
    const plain = sheets(await page.pdf({ preferCSSPageSize: true, printBackground: true }))
    expect(plain.pages).toBe(count)
    // CSS pixels to points: 72 to 96.
    expect(Math.abs(plain.width - width * 0.75)).toBeLessThan(1)
    expect(Math.abs(plain.height - height * 0.75)).toBeLessThan(1)

    // From 150 %: printed at 100 %, and back at 150 % after.
    expect(await call(page, 'zoom', 1.5)).toBe(1.5)
    const zoomed = sheets(await page.pdf({ preferCSSPageSize: true, printBackground: true }))
    expect(zoomed.pages).toBe(count)
    expect(await call(page, 'currentZoom')).toBe(1.5)
    expect(await call(page, 'fresh')).toBe('')
  })
})
