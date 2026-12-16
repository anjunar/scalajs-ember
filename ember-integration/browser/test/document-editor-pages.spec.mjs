import { test, expect } from '@playwright/test'

// WL5.5 of docs/WORD-LEVEL-PLAN.md: the Word profile's editor with the page module's addition
// (5.12, the view option). It shows pages or the continuous surface and switches between them with
// the selection and the history kept; with FlowOnly there is no switch.

async function open(page, { view = 'page', prose = 9, sample = false, language = 'de' } = {}) {
  await page.goto('/document-editor')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([sample, language, view, prose]) =>
      window.documentEditor.mount(document.getElementById('root'), language, sample, undefined, view, prose),
    [sample, language, view, prose]
  )
  expect(error).toBe('')
  await page.evaluate(() => document.fonts.ready)
}

const call = (page, name, ...args) => page.evaluate(([name, args]) => window.documentEditor[name](...args), [name, args])
const texts = page => call(page, 'texts')
const surface = '.ember-document-editor__surface:not(.ember-page-measure)'
const inSurface = page =>
  page.evaluate(s => document.querySelector(s).contains(document.activeElement), surface)
const pages = page => page.locator(`${surface} .ember-page`).count()
const nativeText = page => page.evaluate(() => document.getSelection().toString())

async function selectAndFocus(page, ...range) {
  expect(await call(page, 'select', ...range)).toBe(true)
  await call(page, 'focus')
}

// Whether the element of the selection's focus is on screen.
const focusVisible = page =>
  page.evaluate(() => {
    const selection = document.getSelection()
    if (selection.rangeCount === 0) return false
    const range = selection.getRangeAt(0).cloneRange()
    range.collapse(false)
    const rect = range.getClientRects()[0] ?? range.startContainer.parentElement.getBoundingClientRect()
    return rect.bottom > 0 && rect.top < window.innerHeight
  })

test.describe('The document editor with pages', () => {
  test('starts with pages, switches to the continuous surface and back, the selection kept', async ({ page }) => {
    await open(page)
    expect(await call(page, 'showsPages')).toBe(true)
    expect(await call(page, 'canShowPages')).toBe(true)
    const count = await call(page, 'pageCount')
    expect(count).toBeGreaterThan(5)
    expect(await pages(page)).toBe(count)
    // A section break shows nothing in the page view.
    await expect(page.locator(`${surface} [data-ember-section-label]`)).toHaveCount(0)

    const blocks = await texts(page)
    const block = blocks.findIndex((text, at) => at > 20 && text.length > 30)
    expect(await call(page, 'pageOf', block)).toBeGreaterThan(1)
    await selectAndFocus(page, block, 5, block, 25)
    const before = await call(page, 'selection')
    expect(before).toEqual([block, 5, block, 25])
    expect(await nativeText(page)).toBe(blocks[block].slice(5, 25))

    expect(await call(page, 'showPages', false)).toBe(false)
    expect(await pages(page)).toBe(0)
    expect(await call(page, 'pageCount')).toBe(-1)
    // Two section breaks in nine sections, each a line with its name.
    await expect(page.locator(`${surface} [data-ember-section-label]`)).toHaveCount(2)
    await expect(page.locator(`${surface} [data-ember-section-label]`).first()).toHaveAttribute(
      'data-ember-section-label',
      /.+/
    )
    expect(await call(page, 'selection')).toEqual(before)
    expect(await nativeText(page)).toBe(blocks[block].slice(5, 25))
    expect(await inSurface(page)).toBe(true)
    expect(await focusVisible(page)).toBe(true)

    expect(await call(page, 'showPages', true)).toBe(true)
    expect(await pages(page)).toBe(count)
    expect(await call(page, 'selection')).toEqual(before)
    expect(await nativeText(page)).toBe(blocks[block].slice(5, 25))
    expect(await inSurface(page)).toBe(true)
    expect(await focusVisible(page)).toBe(true)
    expect(await texts(page)).toEqual(blocks)
  })

  test('typing on either side of a switch, and undo and redo across it', async ({ page }) => {
    await open(page)
    const blocks = await texts(page)
    await selectAndFocus(page, 2, 0, 2, 0)
    await page.keyboard.type('Erstens ')
    expect((await texts(page))[2]).toBe('Erstens ' + blocks[2])

    expect(await call(page, 'showPages', false)).toBe(false)
    await page.keyboard.type('und ')
    expect((await texts(page))[2]).toBe('Erstens und ' + blocks[2])
    // A switch is no edit: the typing on both sides of it is one step of the history, as in Word.
    await page.keyboard.press('ControlOrMeta+z')
    expect((await texts(page))[2]).toBe(blocks[2])

    expect(await call(page, 'showPages', true)).toBe(true)
    await page.keyboard.press('ControlOrMeta+y')
    expect((await texts(page))[2]).toBe('Erstens und ' + blocks[2])
    await page.keyboard.type('zweitens ')
    expect((await texts(page))[2]).toBe('Erstens und zweitens ' + blocks[2])
    expect(await call(page, 'selection')).toEqual([2, 21, 2, 21])
    await page.keyboard.press('ControlOrMeta+z')
    expect((await texts(page))[2]).toBe('Erstens und ' + blocks[2])
  })

  test('the toolbar works on the view it was built again for', async ({ page }) => {
    await open(page, { view: 'flow' })
    expect(await call(page, 'showsPages')).toBe(false)
    await expect(page.locator(`${surface} [data-ember-section-label]`)).toHaveCount(2)
    expect(await call(page, 'showPages', true)).toBe(true)
    await selectAndFocus(page, 1, 0, 1, 10)
    await page.locator('[data-command="bold"]').click()
    expect(JSON.parse(await call(page, 'formatOf', 1)).bold).toBe(true)
    await expect(page.locator('[data-command="bold"]')).toHaveAttribute('aria-pressed', 'true')
    expect(await inSurface(page)).toBe(true)
    expect(await call(page, 'showPages', false)).toBe(false)
    await selectAndFocus(page, 1, 0, 1, 10)
    await page.locator('[data-command="bold"]').click()
    expect(JSON.parse(await call(page, 'formatOf', 1)).bold).toBe(false)
    expect(await inSurface(page)).toBe(true)
  })

  test('the continuous surface only: no pages and no switch', async ({ page }) => {
    await open(page, { view: 'flow-only', prose: 0, sample: true })
    expect(await call(page, 'canShowPages')).toBe(false)
    expect(await call(page, 'showsPages')).toBe(false)
    expect(await call(page, 'showPages', true)).toBe(false)
    expect(await pages(page)).toBe(0)
    expect(await call(page, 'pageCount')).toBe(-1)
  })
})
