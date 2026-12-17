import { test, expect } from '@playwright/test'
import { open, call, nextFrame, expectSound } from './page-helpers.mjs'

// The mail merge in the browser page view (docs/WORD-LEVEL-PLAN.md, 5.13; WL10), the twins of the
// JavaFX page view's FxMailMergeSpec: the merge fields show the previewed record on the pages and
// their names without one, and Finish & Merge puts every record on pages of its own. Every test
// ends with the pages a new view lays out.

async function settle(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  await nextFrame(page)
}

const LIST = 'Vorname;Name\nAda;Lovelace\nGrace;Hopper\nAlan;Turing'

test('the merge fields show the previewed record, and their names without one', async ({ page }) => {
  await open(page, 'prose', 1)
  expect(await call(page, 'recipients', LIST)).toBe(true)
  expect(await call(page, 'mergeField', 0, 0, 'Vorname')).toBe(true)
  expect(await call(page, 'mergeField', 1, 0, 'Name')).toBe(true)
  await settle(page)
  expect(await call(page, 'mergeFieldTexts')).toEqual(['«Vorname»', '«Name»'])
  expect(await call(page, 'previewRecord', 0)).toBe(true)
  await settle(page)
  expect(await call(page, 'mergeFieldTexts')).toEqual(['Ada', 'Lovelace'])
  expect(await call(page, 'previewRecord', 2)).toBe(true)
  await settle(page)
  expect(await call(page, 'mergeFieldTexts')).toEqual(['Alan', 'Turing'])
  await expectSound(page)
  expect(await call(page, 'previewRecord', -1)).toBe(true)
  await settle(page)
  expect(await call(page, 'mergeFieldTexts')).toEqual(['«Vorname»', '«Name»'])
  await expectSound(page)
})

test('Finish & Merge puts every record on pages of its own', async ({ page }) => {
  await open(page, 'prose', 1)
  const blocks = await call(page, 'blockCount')
  expect(await call(page, 'recipients', LIST)).toBe(true)
  expect(await call(page, 'mergeField', 0, 0, 'Vorname')).toBe(true)
  await settle(page)
  expect(await call(page, 'finishMerge')).toBe(true)
  await settle(page)
  // Each record after the first begins with a section break, on a new page.
  expect(await call(page, 'blockCount')).toBe(blocks * 3 + 2)
  const pageOf = (at) => call(page, 'pageOfBlock', at)
  expect(await pageOf(0)).toBe(0)
  expect(await pageOf(blocks + 1)).toBeGreaterThan(await pageOf(blocks - 1))
  expect(await pageOf(2 * blocks + 2)).toBeGreaterThan(await pageOf(2 * blocks))
  expect(await call(page, 'pageCount')).toBeGreaterThanOrEqual(3)
  const texts = await call(page, 'texts')
  expect(texts.map((text) => text.match(/^(Ada|Grace|Alan)/)?.[1]).filter(Boolean)).toEqual([
    'Ada',
    'Grace',
    'Alan'
  ])
  expect(await call(page, 'mergeFieldTexts')).toEqual([])
  await expectSound(page)
})
