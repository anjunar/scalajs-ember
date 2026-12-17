import { test, expect } from '@playwright/test'
import { open, call, nextFrame, expectSound } from './page-helpers.mjs'

// Table rows across pages in the browser page view (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9): a row
// taller than what is left of its page breaks between lines of its cells, shows every cell on both
// pages, and goes back to one page when it is short again. Every test ends with the pages a new
// view lays out.

async function settle(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  await nextFrame(page)
}

// The last text block of the table on its first page: a cell of the last row there.
async function lastOnFirstPage(page) {
  let found = -1
  for (let at = 1; ; at++) {
    const parts = await call(page, 'partBoxes', at)
    if (parts.length === 0 || parts[0][0] > 0) break
    found = at
  }
  return found
}

test('a row taller than what is left of its page breaks across it, every cell on both pages', async ({ page }) => {
  await open(page, 'table', 40)
  const cell = await lastOnFirstPage(page)
  expect(cell).toBeGreaterThan(3)
  expect(await call(page, 'rowPages', cell)).toEqual([0])

  expect(await call(page, 'caret', cell, 100000, false)).toBe(true)
  expect(await call(page, 'insertText', ' Ein Satz, der die Zeile wachsen lässt.'.repeat(12))).toBe(true)
  await settle(page)
  const parts = await call(page, 'partBoxes', cell)
  expect(parts.map(part => part[0])).toEqual([0, 1])
  expect(await call(page, 'rowPages', cell)).toEqual([0, 1])
  // A short cell of the same row stands whole on one of the two pages, where its lines are (the
  // browser centres a cell in its row unless it says otherwise); the row shows it empty on the other.
  const short = await call(page, 'partBoxes', cell - 1)
  expect(short.length).toBe(1)
  expect([0, 1]).toContain(short[0][0])
  await expectSound(page)

  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect(await call(page, 'rowPages', cell)).toEqual([0])
  await expectSound(page)
})
