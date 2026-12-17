import { test, expect } from '@playwright/test'
import { call, domFocus, expectSound, leaveEvidence, nextFrame, open, partRects, recordDomErrors, showEdge } from './page-helpers.mjs'

// The caret keys in a cell of a row that a page cuts (F-WL10-1; docs/WORD-LEVEL-PLAN.md, 5.7.10):
// since WL9 a row breaks across pages, and its cells show their text in two parts, one in each
// page's part of the table. The engine's own step follows the table, to the next cell on the same
// page; Word's, and the view's, goes on in the cell's text on the next page. The rest of a table's
// keys stay the engine's. Every test ends with the pages a new view lays out.

const texts = (page) => call(page, 'texts')

async function settle(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  await nextFrame(page)
}

async function selected(page) {
  await nextFrame(page)
  const value = await call(page, 'selection')
  const [anchor, focus] = value.includes('-') ? value.split('-') : [value, value]
  const point = (text) => text.split(':').map(Number)
  return { anchor: point(anchor), focus: point(focus), collapsed: !value.includes('-') }
}

async function press(page, key) {
  await page.keyboard.press(key)
  const now = await selected(page)
  const dom = await domFocus(page)
  return { block: now.focus[0], offset: now.focus[1], page: dom.page, x: dom.x, y: dom.y }
}

/** A table whose last row on the first page is made to break across it: the last cell there gets a
  * long text, wider than the cell and taller than what is left of the page. Its text block, the
  * offset its second part begins at, and the pages of the two parts.
  */
async function openCutCell(page) {
  await open(page, 'table', 40)
  let cell = -1
  for (let at = 1; ; at++) {
    const parts = await call(page, 'partBoxes', at)
    if (parts.length === 0 || parts[0][0] > 0) break
    cell = at
  }
  expect(cell).toBeGreaterThan(3)
  expect(await call(page, 'caret', cell, 100000, false)).toBe(true)
  expect(await call(page, 'insertText', ' Ein Satz, der die Zeile wachsen lässt.'.repeat(12))).toBe(true)
  await settle(page)
  const parts = await call(page, 'parts', cell)
  expect(parts.length).toBe(2)
  expect(parts[1].page).toBe(parts[0].page + 1)
  // Two lines at least on each side of the cut.
  expect(parts[0].length).toBeGreaterThan(40)
  expect(parts[1].length).toBeGreaterThan(40)
  await showEdge(page, cell)
  return { at: cell, edge: parts[0].length, first: parts[0].page, second: parts[1].page }
}

test.describe('The caret keys in a cell a page cuts', () => {
  test.beforeEach(async ({ page }) => recordDomErrors(page))
  test.afterEach(async ({ page }, testInfo) => leaveEvidence(page, testInfo))

  test('ArrowRight and ArrowLeft go on in the cell over the cut, not to the next cell', async ({ page }) => {
    const cut = await openCutCell(page)
    expect(await call(page, 'caret', cut.at, cut.edge - 3, false)).toBe(true)

    const right = []
    for (let i = 0; i < 7; i++) right.push(await press(page, 'ArrowRight'))
    let last = cut.edge - 3
    for (const step of right) {
      expect(step.block).toBe(cut.at)
      expect(step.offset).toBeGreaterThanOrEqual(last)
      last = step.offset
    }
    expect(last).toBeGreaterThan(cut.edge)
    expect(right[right.length - 1].page).toBe(cut.second)

    const left = []
    for (let i = 0; i < 7; i++) left.push(await press(page, 'ArrowLeft'))
    for (const step of left) {
      expect(step.block).toBe(cut.at)
      expect(step.offset).toBeLessThanOrEqual(last)
      last = step.offset
    }
    expect(last).toBeLessThan(cut.edge)
    expect(left[left.length - 1].page).toBe(cut.first)

    // What is typed there goes into the cell at that place.
    const before = (await texts(page))[cut.at]
    await page.keyboard.type('Q')
    expect((await texts(page))[cut.at]).toBe(before.slice(0, last) + 'Q' + before.slice(last))
    await expectSound(page)
  })

  test("ArrowDown on the cell's lowest line on one page goes to its top line on the next, ArrowUp back", async ({ page }) => {
    const cut = await openCutCell(page)
    expect(await call(page, 'caret', cut.at, cut.edge - 8, false)).toBe(true)
    const start = await domFocus(page)
    expect(start.page).toBe(cut.first)

    const down = await press(page, 'ArrowDown')
    expect(down.block).toBe(cut.at)
    expect(down.page).toBe(cut.second)
    expect(down.offset).toBeGreaterThanOrEqual(cut.edge)
    // The top line of the next part, and the caret's x kept.
    const [, second] = await partRects(page, cut.at)
    expect(down.y).toBeLessThan(second.top + second.lineHeight)
    expect(Math.abs(down.x - start.x)).toBeLessThan(40)

    const up = await press(page, 'ArrowUp')
    expect(up.block).toBe(cut.at)
    expect(up.page).toBe(cut.first)
    expect(up.offset).toBeLessThanOrEqual(cut.edge)
    expect(up.offset).toBeGreaterThan(cut.edge - 60)

    const before = (await texts(page))[cut.at]
    await page.keyboard.type('!')
    expect((await texts(page))[cut.at]).toBe(before.slice(0, up.offset) + '!' + before.slice(up.offset))
    await expectSound(page)
  })

  test('Shift and the caret keys select over the cut, and typing replaces the selection', async ({ page }) => {
    const cut = await openCutCell(page)
    const text = (await texts(page))[cut.at]
    expect(await call(page, 'caret', cut.at, cut.edge - 3, false)).toBe(true)
    for (let i = 0; i < 7; i++) await page.keyboard.press('Shift+ArrowRight')
    let now = await selected(page)
    expect(now.collapsed).toBe(false)
    expect(now.anchor).toEqual([cut.at, cut.edge - 3])
    expect(now.focus[0]).toBe(cut.at)
    expect(now.focus[1]).toBeGreaterThan(cut.edge)
    expect((await domFocus(page)).page).toBe(cut.second)

    expect(await call(page, 'caret', cut.at, cut.edge - 8, false)).toBe(true)
    await page.keyboard.press('Shift+ArrowDown')
    now = await selected(page)
    expect(now.anchor).toEqual([cut.at, cut.edge - 8])
    expect(now.focus[0]).toBe(cut.at)
    expect(now.focus[1]).toBeGreaterThanOrEqual(cut.edge)
    expect((await domFocus(page)).page).toBe(cut.second)

    await page.keyboard.type('X')
    expect((await texts(page))[cut.at]).toBe(text.slice(0, cut.edge - 8) + 'X' + text.slice(now.focus[1]))
    await expectSound(page)
  })

  test('in a cell the page does not cut, ArrowRight at its end still goes to the next cell', async ({ page }) => {
    const cut = await openCutCell(page)
    // The cell before the cut one, in the same row, stands whole on one page.
    const whole = cut.at - 1
    expect((await call(page, 'parts', whole)).length).toBe(1)
    const length = (await texts(page))[whole].length
    expect(await call(page, 'caret', whole, length, false)).toBe(true)
    const step = await press(page, 'ArrowRight')
    expect(step.block).toBe(cut.at)
    expect(await call(page, 'errorList')).toEqual([])
  })
})
