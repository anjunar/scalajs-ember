import { test, expect } from '@playwright/test'
import { open, call, nextFrame, expectSound } from './page-helpers.mjs'

// Text boxes in the browser page view (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9; D-WL226): a floating
// text box stands where its paragraph begins, placed from the margin, the text wrapping around it as
// around a picture; its text is a story of its own, typed in the box. Every test ends with the pages
// a new view lays out.

async function settle(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  await nextFrame(page)
}

const near = (a, b) => Math.abs(a - b) < 1.5

const focusInBox = (page) =>
  page.evaluate(() => {
    const node = getSelection().focusNode
    const element = node && (node.nodeType === Node.TEXT_NODE ? node.parentElement : node)
    return !!(element && element.closest('.ember-text-box'))
  })

test('a text box floats at its paragraph, the text below it, and its text is typed in it', async ({ page }) => {
  await open(page, 'prose', 3)
  const [before] = await call(page, 'partBoxes', 1)
  expect(await call(page, 'textBox', 1, 0, 'topAndBottom')).toBe(true)
  await settle(page)
  expect(await call(page, 'selectionStory')).toBe('textBox')
  expect(await call(page, 'insertText', 'Im Kasten')).toBe(true)
  await settle(page)
  const areas = await call(page, 'textBoxAreas')
  expect(areas.length).toBe(1)
  const [pageAt, left, top, width, height, text] = areas[0]
  expect([pageAt, width, height, text]).toEqual([before[0], 200, 90, 'Im Kasten'])
  expect(near(top, before[1])).toBe(true)
  const body = await call(page, 'bodyBox', pageAt)
  expect(near(left + width, body[2])).toBe(true)
  const [after] = await call(page, 'partBoxes', 1)
  expect(after[1]).toBeGreaterThanOrEqual(top + height - 1.5)
  expect(await focusInBox(page)).toBe(true)
  await expectSound(page)

  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect((await call(page, 'textBoxAreas'))[0][5]).toBe('')
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect(await call(page, 'textBoxAreas')).toEqual([])
  const [back] = await call(page, 'partBoxes', 1)
  expect(near(back[1], before[1])).toBe(true)
  await expectSound(page)
})

test('a click in a text box puts the caret into its text, and the keys write there', async ({ page }) => {
  await open(page, 'prose', 3)
  expect(await call(page, 'textBox', 1, 40, 'square')).toBe(true)
  expect(await call(page, 'insertText', 'Kasten')).toBe(true)
  await settle(page)
  expect(await call(page, 'caret', 2, 0, false)).toBe(true)
  expect(await call(page, 'selectionStory')).toBe('body')

  const box = await page.locator('.ember-pages .ember-text-box').first().boundingBox()
  await page.mouse.click(box.x + box.width - 16, box.y + 14)
  await settle(page)
  expect(await call(page, 'selectionStory')).toBe('textBox')
  await page.keyboard.type('!')
  await settle(page)
  expect((await call(page, 'textBoxAreas'))[0][5]).toBe('Kasten!')
  expect(await focusInBox(page)).toBe(true)
  await page.keyboard.press('Enter')
  await page.keyboard.type('Zwei')
  await settle(page)
  expect((await call(page, 'textBoxAreas'))[0][5]).toBe('Kasten!Zwei')
  await expectSound(page)
})
