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

  test('the status bar: the page of the selection, the words, the view buttons and the zoom', async ({ page }) => {
    await open(page)
    const status = '.ember-document-editor__status'
    const count = await call(page, 'pageCount')
    await expect(page.locator(`${status} [data-status="page"]`)).toHaveText(`Seite 1 von ${count}`)
    const blocks = await texts(page)
    const words = (await call(page, 'textBlocks')).join(' ').split(/\s+/).filter(Boolean).length
    expect(await call(page, 'words')).toBe(words)
    await expect(page.locator(`${status} [data-status="words"]`)).toHaveText(`${words} Wörter`)

    const block = blocks.findIndex((text, at) => at > 20 && text.length > 30)
    await selectAndFocus(page, block, 0, block, 0)
    const on = await call(page, 'pageOf', block)
    await expect(page.locator(`${status} [data-status="page"]`)).toHaveText(`Seite ${on + 1} von ${count}`)
    await page.keyboard.type('neue Wörter ')
    await expect(page.locator(`${status} [data-status="words"]`)).toHaveText(`${words + 2} Wörter`)

    const language = await call(page, 'language')
    if (language === '') await expect(page.locator(`${status} [data-status="language"]`)).toBeHidden()
    else await expect(page.locator(`${status} [data-status="language"]`)).toHaveAttribute('lang', language)

    // The zoom: the buttons go by Word's steps, the slider anywhere; the pages show at the scale.
    await expect(page.locator(`${status} [data-status="zoom-value"]`)).toHaveText('100 %')
    await page.locator(`${status} [data-command="zoom-in"]`).click()
    expect(await call(page, 'zoom')).toBe(1.25)
    await expect(page.locator(`${status} [data-status="zoom-value"]`)).toHaveText('125 %')
    await page.locator(`${status} [data-command="zoom"]`).fill('150')
    expect(await call(page, 'zoom')).toBe(1.5)
    const scale = await page.evaluate(s => {
      const sheet = document.querySelector(`${s} .ember-page`)
      return sheet.getBoundingClientRect().width / sheet.offsetWidth
    }, surface)
    expect(scale).toBeCloseTo(1.5, 2)
    expect(await call(page, 'pageCount')).toBe(count)

    // The continuous surface has no pages and no zoom; back on pages the zoom is as it was.
    await page.locator(`${status} [data-command="view-flow"]`).click()
    expect(await call(page, 'showsPages')).toBe(false)
    await expect(page.locator(`${status} [data-status="page"]`)).toBeHidden()
    await expect(page.locator(`${status} [data-status="zoom"]`)).toBeHidden()
    await expect(page.locator(`${status} [data-command="view-flow"]`)).toHaveAttribute('aria-pressed', 'true')
    await page.locator(`${status} [data-command="view-pages"]`).click()
    expect(await call(page, 'showsPages')).toBe(true)
    expect(await call(page, 'zoom')).toBe(1.5)
    await expect(page.locator(`${status} [data-status="zoom-value"]`)).toHaveText('150 %')
    await page.locator(`${status} [data-command="zoom-out"]`).click()
    expect(await call(page, 'zoom')).toBe(1.25)
  })

  test('the Layout group: margins, orientation and the page setup dialog change the pages', async ({ page }) => {
    await open(page)
    const count = await call(page, 'pageCount')
    const group = page.locator('[role="group"][aria-label="Layout"]')
    await expect(group).toHaveCount(1)
    await expect(page.locator('select[data-command="margins"]')).toHaveValue('0')
    await selectAndFocus(page, 3, 0, 3, 0)

    const width = () => page.evaluate(s => document.querySelector(`${s} .ember-page`).offsetWidth, surface)
    const upright = await width()
    await page.locator('[data-command="orientation"][data-value="1"]').click()
    await expect.poll(width).toBeGreaterThan(upright * 1.3)
    await expect(page.locator('[data-command="orientation"][data-value="1"]')).toHaveAttribute('aria-pressed', 'true')

    await page.locator('select[data-command="margins"]').selectOption({ label: 'Schmal' })
    await expect(page.locator('select[data-command="margins"]')).toHaveValue('1')

    await page.locator('[data-command="page-setup"]').click()
    const dialog = page.locator('dialog.ember-form-dialog')
    await expect(dialog).toHaveAttribute('aria-label', 'Seite einrichten')
    await expect(dialog.locator('input[name="margin-top"]')).toHaveValue('1,27 cm')
    await expect(dialog.locator('select[name="orientation"]')).toHaveValue('landscape')
    await dialog.locator('select[name="orientation"]').selectOption('portrait')
    await dialog.locator('input[name="margin-start"]').fill('3')
    await dialog.locator('[data-dialog="apply"]').click()
    await expect(dialog).toHaveCount(0)
    await expect(page.locator('[data-command="orientation"][data-value="0"]')).toHaveAttribute('aria-pressed', 'true')
    await expect(page.locator('select[data-command="margins"]')).toHaveValue('')

    // One step each: undo three times and the pages are as they were.
    await page.keyboard.press('Control+z')
    await page.keyboard.press('Control+z')
    await page.keyboard.press('Control+z')
    await expect(page.locator('select[data-command="margins"]')).toHaveValue('0')
    await expect.poll(width).toBe(upright)
    await expect.poll(() => call(page, 'pageCount')).toBe(count)

    // A page break from the Breaks list: what follows it begins the next page.
    const next = await call(page, 'pageOf', 4)
    await selectAndFocus(page, 3, 0, 3, 0)
    await page.locator('select[data-command="breaks"]').selectOption({ label: 'Seite' })
    await expect.poll(() => call(page, 'pageOf', 4)).toBe(next + 1)
    await expect(page.locator('select[data-command="breaks"]')).toHaveValue('')
  })

  test('the continuous surface only: no pages and no switch', async ({ page }) => {
    await open(page, { view: 'flow-only', prose: 0, sample: true })
    expect(await call(page, 'canShowPages')).toBe(false)
    expect(await call(page, 'showsPages')).toBe(false)
    expect(await call(page, 'showPages', true)).toBe(false)
    expect(await pages(page)).toBe(0)
    expect(await call(page, 'pageCount')).toBe(-1)
    await expect(page.locator('[role="group"][aria-label="Layout"]')).toHaveCount(0)
  })
})
