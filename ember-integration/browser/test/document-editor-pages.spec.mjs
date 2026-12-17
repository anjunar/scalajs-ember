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
    // The history joins typing that follows within half a second (HistoryLimits), and how long a
    // switch takes is the engine's: WebKit on the CI's Linux took longer. So the page's clock stands
    // still from the first key to the last, and what counts is whether the switch itself ends the
    // step (F-WL5P-11).
    await page.evaluate(() => {
      const now = Date.now()
      window.realNow = Date.now
      Date.now = () => now
    })
    await page.keyboard.type('Erstens ')
    expect((await texts(page))[2]).toBe('Erstens ' + blocks[2])

    expect(await call(page, 'showPages', false)).toBe(false)
    await page.keyboard.type('und ')
    expect((await texts(page))[2]).toBe('Erstens und ' + blocks[2])
    await page.evaluate(() => (Date.now = window.realNow))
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

  test('the Layout group floats a selected picture: Wrap Text and Position (WL9)', async ({ page }) => {
    await open(page)
    const wrap = page.locator('select[data-command="wrap-text"]')
    const position = page.locator('select[data-command="position"]')
    await selectAndFocus(page, 3, 0, 3, 0)
    await expect(wrap).toBeDisabled()
    expect(await call(page, 'picture', 3, 0)).toBe(true)
    await expect(wrap).toBeEnabled()
    await expect(wrap).toHaveValue('0')
    const picture = page.locator(`${surface} img[alt="Bild"]`)
    await expect(picture).toHaveCount(1)
    await expect(picture).not.toHaveAttribute('data-ember-float')

    await wrap.selectOption({ label: 'Oben und unten' })
    await expect(picture).toHaveAttribute('data-ember-float', '')
    await expect(wrap).toHaveValue('4')
    // Aligned at the bottom right of the margins: its page's body ends where the picture ends.
    await position.selectOption({ label: 'Unten rechts' })
    await expect(position).toHaveValue('8')
    const ends = () =>
      picture.evaluate(element => {
        const body = element.closest('.ember-page').querySelector('.ember-page-body').getBoundingClientRect()
        const box = element.getBoundingClientRect()
        return [Math.round(body.right - box.right), Math.round(body.bottom - box.bottom)]
      })
    await expect.poll(ends).toEqual([0, 0])
    await wrap.selectOption({ label: 'Hinter den Text' })
    await expect(picture).toHaveAttribute('data-ember-float-behind', '')

    // One step each: three undos put it back in its line.
    for (let step = 0; step < 3; step++) expect(await call(page, 'undo')).toBe(true)
    await expect(picture).not.toHaveAttribute('data-ember-float')
  })

  test('the Layout group puts a text box on the page, and the keys write in it (WL9)', async ({ page }) => {
    await open(page)
    const button = page.locator('[data-command="text-box"]')
    await selectAndFocus(page, 3, 0, 3, 0)
    await expect(button).toBeEnabled()
    await button.click()
    const areas = page.locator(`${surface} .ember-text-box`)
    await expect(areas).toHaveCount(1)
    await page.keyboard.type('Im Kasten')
    await expect(areas).toHaveText('Im Kasten')
    // No box in a box.
    await expect(button).toBeDisabled()
    // Undo takes back what was typed, then the box, a step each.
    await page.keyboard.press('ControlOrMeta+z')
    await expect(areas).toHaveText('')
    await page.keyboard.press('ControlOrMeta+z')
    await expect(areas).toHaveCount(0)
    expect(await inSurface(page)).toBe(true)
  })

  test('the Header & Footer and References groups put stories on the pages (WL6)', async ({ page }) => {
    await open(page)
    const count = await call(page, 'pageCount')
    expect(count).toBeGreaterThan(1)
    await expect(page.locator('[role="group"][aria-label="Kopf- und Fußzeile"]')).toHaveCount(1)
    await expect(page.locator('[role="group"][aria-label="Kopf- und Fußzeilentools"]')).toHaveCount(1)
    await expect(page.locator('[role="group"][aria-label="Referenzen"]')).toHaveCount(1)
    await selectAndFocus(page, 3, 0, 3, 0)
    await expect(page.locator('[data-command="close-header-footer"]')).toBeDisabled()

    // Header puts the caret into a new header; what is typed there stands on every page.
    await page.locator('[data-command="header"]').click()
    await expect(page.locator('[data-command="close-header-footer"]')).toBeEnabled()
    await page.keyboard.type('Titel')
    await page.locator('select[data-command="page-number"]').selectOption({ label: 'Seite X von Y' })
    const headers = page.locator(`${surface} .ember-page-story[data-ember-story="header"]`)
    await expect(headers).toHaveCount(count)
    const shown = () => headers.evaluateAll(all => all.map(header => header.textContent.replace(/\s+/g, ' ').trim()))
    await expect.poll(shown).toEqual(Array.from({ length: count }, (_, at) => `TitelSeite ${at + 1} von ${count}`))
    // Every page draws the header the caret is in in full.
    await expect(page.locator(`${surface} [data-ember-story-active]`)).toHaveCount(count)

    // Close puts the caret back where it was in the body.
    await page.locator('[data-command="close-header-footer"]').click()
    expect(await call(page, 'selection')).toEqual([3, 0, 3, 0])
    await expect(page.locator(`${surface} [data-ember-story-active]`)).toHaveCount(0)
    expect(await inSurface(page)).toBe(true)

    // A footnote at the caret, with its text at the foot of the page; Next Footnote goes to it.
    await page.locator('[data-command="insert-footnote"]').click()
    await page.keyboard.type('Quelle')
    expect(await call(page, 'noteTexts')).toEqual(['Quelle'])
    await expect(page.locator(`${surface} .ember-page-column [data-ember-note-label="1"]`)).toHaveCount(1)
    await selectAndFocus(page, 1, 0, 1, 0)
    await page.locator('select[data-command="go-to-note"]').selectOption({ label: 'Nächste Fußnote' })
    expect(await call(page, 'selection')).toEqual([3, 0, 3, 0])

    // Undo takes back what was typed in the note, the note, then the page numbers, a step each.
    await page.keyboard.press('ControlOrMeta+z')
    expect(await call(page, 'noteTexts')).toEqual([''])
    await page.keyboard.press('ControlOrMeta+z')
    expect(await call(page, 'noteTexts')).toEqual([])
    await page.keyboard.press('ControlOrMeta+z')
    await expect.poll(shown).toEqual(Array.from({ length: count }, () => 'Titel'))
  })

  test('the Mailings group: recipients from a list, a merge field, the preview and Finish & Merge (WL10)', async ({ page }) => {
    await open(page, { prose: 2 })
    await expect(page.locator('[role="group"][aria-label="Sendungen"]')).toHaveCount(1)
    await selectAndFocus(page, 1, 0, 1, 0)
    const field = page.locator('[data-command="insert-merge-field"]')
    await expect(field).toBeDisabled()
    await expect(page.locator('[data-command="finish-merge"]')).toBeDisabled()

    // Select Recipients takes a list typed or pasted into its box, the first line the columns.
    await page.locator('[data-command="select-recipients"]').click()
    const dialog = page.locator('dialog.ember-form-dialog')
    await expect(dialog).toHaveAttribute('aria-label', 'Empfänger auswählen')
    const list = dialog.locator('textarea[name="recipients"]')
    await expect(list).toHaveValue('Vorname;Nachname;Ort')
    await list.fill('Vorname;Name\nAda;Lovelace\nGrace;Hopper')
    await dialog.locator('[data-dialog="apply"]').click()
    await expect(dialog).toHaveCount(0)

    // Insert Merge Field offers the columns; the field shows its name until the preview.
    await selectAndFocus(page, 1, 0, 1, 0)
    await expect(field).toBeEnabled()
    await field.click()
    await dialog.locator('select[name="merge-field"]').selectOption('Name')
    await dialog.locator('[data-dialog="apply"]').click()
    const body = page.locator(surface)
    await expect(body).toContainText('«Name»')
    const preview = page.locator('[data-command="preview-results"]')
    await preview.click()
    await expect(preview).toHaveAttribute('aria-pressed', 'true')
    await expect(body).toContainText('Lovelace')
    await expect(body).not.toContainText('«Name»')
    await page.locator('select[data-command="go-to-record"]').selectOption({ label: 'Nächster Datensatz' })
    await expect(body).toContainText('Hopper')
    await expect(body).not.toContainText('Lovelace')

    // Finish & Merge: each record on pages of its own, as one step undo takes back.
    const before = await call(page, 'pageCount')
    const blocks = (await texts(page)).length
    await page.locator('[data-command="finish-merge"]').click()
    await expect.poll(() => texts(page).then(all => all.length)).toBe(2 * blocks + 1)
    await expect.poll(() => call(page, 'pageCount')).toBeGreaterThan(before)
    await expect(body).toContainText('Lovelace')
    await expect(body).toContainText('Hopper')
    await page.keyboard.press('ControlOrMeta+z')
    await expect.poll(() => texts(page).then(all => all.length)).toBe(blocks)
    await expect(field).toBeEnabled()
  })

  test('the ruler: above the page of the caret, its markers set the indents, a click adds a tab stop', async ({ page }) => {
    await open(page)
    await selectAndFocus(page, 3, 0, 3, 0)
    const ruler = page.locator('.ember-document-editor__ruler')
    await expect(ruler).toBeVisible()
    // The ruler at the viewport's top, so that a tab dragged off it stays in the viewport, as
    // Firefox wants it, below a toolbar of any height.
    await ruler.evaluate(element => element.scrollIntoView({ block: 'start' }))
    const format = block => call(page, 'formatOf', block).then(JSON.parse)
    const box = selector => page.locator(selector).first().boundingBox()
    // The ruler stands where the caret's page stands, as wide.
    const sheet = await page.evaluate(s => {
      const caret = document.getSelection().focusNode
      const element = caret.nodeType === 1 ? caret : caret.parentElement
      const rect = element.closest('.ember-page').getBoundingClientRect()
      return { x: rect.left, width: rect.width }
    }, surface)
    const bar = await box('.ember-ruler__page')
    expect(Math.abs(bar.x - sheet.x)).toBeLessThan(1.5)
    expect(Math.abs(bar.width - sheet.width)).toBeLessThan(1.5)

    // A centimetre and a quarter is 47.24 pixels; the drop snaps to the quarter centimetre.
    const cm = 96 / 2.54
    const drag = async (selector, dx, dy = 0) => {
      const from = await box(selector)
      const x = from.x + from.width / 2
      const y = from.y + from.height / 2
      await page.mouse.move(x, y)
      await page.mouse.down()
      await page.mouse.move(x + dx / 2, y + dy / 2)
      await page.mouse.move(x + dx, y + dy)
      await page.mouse.up()
    }
    const before = await format(3)
    await drag('[data-marker="first-line"]', 1.25 * cm + 2)
    await expect.poll(async () => (await format(3)).firstLine).toBe(before.firstLine + 450000)
    await drag('[data-marker="start"]', 1 * cm)
    await expect.poll(async () => (await format(3)).indentStart).toBe(before.indentStart + 360000)
    expect((await format(3)).firstLine).toBe(before.firstLine + 450000)
    await drag('[data-marker="hanging"]', -0.5 * cm)
    await expect.poll(async () => (await format(3)).indentStart).toBe(before.indentStart + 180000)
    expect((await format(3)).firstLine).toBe(before.firstLine + 630000)
    await drag('[data-marker="end"]', -2 * cm)
    await expect.poll(async () => (await format(3)).indentEnd).toBe(720000)
    await expect(page.locator('[data-marker="end"]')).toHaveAttribute('aria-valuetext', '2 cm')
    expect(await inSurface(page)).toBe(true)

    // A click on the body adds a tab stop; dragged off the ruler it goes away.
    const start = await box('.ember-ruler__margin')
    await page.mouse.click(start.x + start.width + 5 * cm + 1, start.y + start.height - 4)
    await expect.poll(async () => (await format(3)).tabs).toEqual(['Start@1800000'])
    await expect(page.locator('.ember-ruler__tab')).toHaveCount(1)
    await drag('.ember-ruler__tab', 1 * cm)
    await expect.poll(async () => (await format(3)).tabs).toEqual(['Start@2160000'])
    await drag('.ember-ruler__tab', 0, 60)
    await expect.poll(async () => (await format(3)).tabs).toEqual([])

    // Each drop is one step of the history.
    for (let step = 0; step < 7; step++) await page.keyboard.press('Control+z')
    const back = await format(3)
    expect([back.indentStart, back.firstLine, back.indentEnd]).toEqual([before.indentStart, before.firstLine, 0])

    // At a zoom the ruler scales with the page.
    await call(page, 'setZoom', 1.5)
    await expect
      .poll(async () => Math.abs((await box('.ember-ruler__page')).width - sheet.width * 1.5))
      .toBeLessThan(2)

    // The continuous surface shows no ruler.
    await call(page, 'showPages', false)
    await expect(ruler).toBeHidden()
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
