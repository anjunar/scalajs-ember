import { test, expect } from '@playwright/test'
import { open, call, nextFrame, expectSound } from './page-helpers.mjs'

// Floating pictures in the browser page view (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9): a picture the
// text wraps keeps its paragraph's text and the text after it above and below itself; one in front
// of the text or behind it leaves the text where it was; each stands where its paragraph began,
// placed from the margin. Every test ends with the pages a new view lays out.

async function settle(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  await nextFrame(page)
}

const near = (a, b) => Math.abs(a - b) < 1.5

test('a picture the text wraps keeps the text of its paragraph below itself, at the margin', async ({ page }) => {
  await open(page, 'prose', 3)
  const [before] = await call(page, 'partBoxes', 1)
  expect(await call(page, 'floatPicture', 1, 0, 'topAndBottom')).toBe(true)
  await settle(page)
  const boxes = await call(page, 'floatBoxes')
  expect(boxes.length).toBe(1)
  const [pageAt, left, top, width, height, behind] = boxes[0]
  expect([pageAt, width, height, behind]).toEqual([before[0], 120, 80, false])
  expect(near(top, before[1])).toBe(true)
  const body = await call(page, 'bodyBox', pageAt)
  expect(near(left + width, body[2])).toBe(true)
  const [after] = await call(page, 'partBoxes', 1)
  expect(after[1]).toBeGreaterThanOrEqual(top + height - 1.5)
  await expectSound(page)
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect(await call(page, 'floatBoxes')).toEqual([])
  const [back] = await call(page, 'partBoxes', 1)
  expect(near(back[1], before[1])).toBe(true)
  await expectSound(page)
})

test('a picture down in its paragraph divides the text above and below it', async ({ page }) => {
  await open(page, 'prose', 3)
  // A paragraph of many lines, so that widow and orphan control leave lines on both sides.
  expect(await call(page, 'caret', 1, 100000, false)).toBe(true)
  expect(await call(page, 'insertText', ' Ein Satz, der die Zeilen des Absatzes mehrt.'.repeat(12))).toBe(true)
  await settle(page)
  expect(await call(page, 'floatPicture', 1, 120, 'square')).toBe(true)
  await settle(page)
  const [[, , top, , height]] = await call(page, 'floatBoxes')
  const parts = await call(page, 'partBoxes', 1)
  expect(parts.length).toBeGreaterThanOrEqual(2)
  expect(parts[0][2]).toBeLessThanOrEqual(top + 1.5)
  expect(parts[1][1]).toBeGreaterThanOrEqual(top + height - 1.5)
  await expectSound(page)
})

// A floating picture stands outside the lines of its paragraph: the paragraph keeps a number for
// each of its lines, beside it, as a paragraph without one does.
test('a paragraph with a floating picture keeps a line number beside each of its lines', async ({ page }) => {
  await open(page, 'prose', 3)
  expect(await call(page, 'floatPicture', 1, 0, 'square')).toBe(true)
  expect(await call(page, 'lineNumbers', 1)).toBe(true)
  await settle(page)
  const middles = await call(page, 'lineMiddles', 1)
  expect(middles.length).toBeGreaterThan(1)
  const numbers = (await call(page, 'lineNumberBoxes'))[0]
  for (const middle of middles) {
    expect(numbers.filter(([, , at]) => Math.abs(at - middle) < 2).length).toBe(1)
  }
  await expectSound(page)
})

for (const wrap of ['inFront', 'behind']) {
  test(`a picture ${wrap === 'inFront' ? 'in front of' : 'behind'} the text leaves the text where it was`, async ({ page }) => {
    await open(page, 'prose', 3)
    const before = await call(page, 'partBoxes', 1)
    const next = await call(page, 'partBoxes', 2)
    expect(await call(page, 'floatPicture', 1, 0, wrap)).toBe(true)
    await settle(page)
    const [[, , top, , , behind, layer]] = await call(page, 'floatBoxes')
    expect(near(top, before[0][1])).toBe(true)
    expect(behind).toBe(wrap === 'behind')
    expect(layer).toBe(wrap === 'behind' ? '-1' : 'auto')
    const after = await call(page, 'partBoxes', 1)
    expect(after.length).toBe(before.length)
    expect(near(after[0][1], before[0][1])).toBe(true)
    expect(near((await call(page, 'partBoxes', 2))[0][1], next[0][1])).toBe(true)
    await expectSound(page)
  })
}
