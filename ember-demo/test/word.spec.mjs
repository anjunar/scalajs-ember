import { test, expect } from '@playwright/test'

// The Word editor's page (D-WL123): DocumentEditor with pages over the demos' sample document.
const host = page => page.locator('.word-host')
const status = page => page.locator('.word-host .ember-document-editor__status')
const pageStatus = page => status(page).locator('[data-status="page"]')
const firstPage = page => page.locator('.word-host .ember-page').first()
// The sheets the reader sees, not the copies the page view measures with.
const sheets = page => page.locator('.word-host .ember-document-editor__surface:not(.ember-page-measure) .ember-page')

async function open(page) {
  await page.goto('./#word')
  await expect(host(page)).toHaveAttribute('data-word', 'ready')
}

test('the Word page shows the sample on pages, in German, and switches to the flow view and back', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  await expect(page.getByRole('link', { name: 'Word-Dokument' })).toHaveAttribute('aria-current', 'page')
  await expect(page.getByRole('heading', { name: 'Ein Dokument mit Seiten.' })).toBeVisible()
  await expect(pageStatus(page)).toHaveText(/^Seite 1 von \d+$/)
  const count = Number((await pageStatus(page).textContent()).match(/von (\d+)/)[1])
  expect(count).toBeGreaterThanOrEqual(3)
  await expect(status(page).locator('[data-status="language"]')).toHaveAttribute('lang', 'de-DE')
  await expect(firstPage(page)).toContainText('Ember Word-Editor')
  // The headings, the outline list, the table with its merged row.
  await expect(host(page)).toContainText('Formatvorlagen und Zeichen')
  await expect(host(page)).toContainText('Ziele sammeln')
  // The merged row may break across two pages (D-WL225): its first part starts the text.
  await expect(host(page).locator('td[colspan="3"]').first()).toContainText('Gemeinsam')
  // The caret is in the document, so the toolbar works.
  await expect(page.locator('.word-host [data-command="bold"]')).toBeEnabled()

  await status(page).locator('[data-command="view-flow"]').click()
  await expect(pageStatus(page)).toBeHidden()
  await expect(page.locator('.word-host .ember-page')).toHaveCount(0)
  await expect(status(page).locator('[data-command="view-flow"]')).toHaveAttribute('aria-pressed', 'true')
  await expect(host(page)).toContainText('Ember Word-Editor')
  await status(page).locator('[data-command="view-pages"]').click()
  await expect(pageStatus(page)).toHaveText(`Seite 1 von ${count}`)
  expect(errors).toEqual([])
})

test('typing in the Word page, then another page and back, keeps the document', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  await page.keyboard.type('Neu: ')
  await expect(firstPage(page)).toContainText('Neu: Ember Word-Editor')
  await page.getByRole('link', { name: 'Artikel schreiben' }).click()
  await expect(host(page)).toHaveCount(0)
  await page.getByRole('link', { name: 'Word-Dokument' }).click()
  await expect(host(page)).toHaveAttribute('data-word', 'ready')
  await expect(firstPage(page)).toContainText('Neu: Ember Word-Editor')
  expect(errors).toEqual([])
})

// Autocorrect (WL10) as the browser types: the sample is German, so quotes are German ones; the
// demo's own entries and a symbol are replaced; undo right after a correction takes back that
// correction alone and keeps the typing. The options dialog shows the options as they are.
test('typing in the Word page corrects as Word does, and undo takes a correction back', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  await page.keyboard.type('udn "so" (c) dsa ')
  await expect(firstPage(page)).toContainText('Und „so“ © das Ember Word-Editor')
  await page.keyboard.press('Control+z')
  await expect(firstPage(page)).toContainText('Und „so“ © dsa Ember Word-Editor')
  await page.locator('.word-host [data-command="autocorrect-options"]').click()
  const dialog = page.locator('dialog.ember-form-dialog')
  await expect(dialog).toHaveAttribute('aria-label', 'AutoKorrektur-Optionen')
  await expect(dialog.locator('textarea[name="entries"]')).toHaveValue(/^udn und$/m)
  await dialog.getByRole('button', { name: 'Abbrechen' }).click()
  expect(errors).toEqual([])
})

// Restrict Editing (WL10): read only with a password; typing is refused until the protection is
// lifted with the same password, which the dialogs ask for in fields that do not show it.
test('Restrict Editing protects the Word page until its password lifts it', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  const button = page.locator('.word-host [data-command="restrict-editing"]')
  const dialog = page.locator('dialog.ember-form-dialog')
  await button.click()
  await expect(dialog).toHaveAttribute('aria-label', 'Schutz anwenden')
  await expect(dialog.locator('input[name="password"]')).toHaveAttribute('type', 'password')
  await dialog.locator('select[name="restriction"]').selectOption('readOnly')
  await dialog.locator('input[name="password"]').fill('geheim')
  await dialog.locator('input[name="confirmation"]').fill('gehiem')
  await dialog.getByRole('button', { name: 'OK' }).click()
  await expect(dialog.locator('.ember-dialog-error')).toHaveText('Die Kennwörter stimmen nicht überein.')
  await dialog.locator('input[name="confirmation"]').fill('geheim')
  await dialog.getByRole('button', { name: 'OK' }).click()
  await expect(dialog).toBeHidden()
  await expect(button).toHaveAttribute('aria-pressed', 'true')
  await firstPage(page).getByText('Ember Word-Editor', { exact: true }).click()
  await page.keyboard.type('Neu')
  await expect(firstPage(page)).not.toContainText('Neu')
  await button.click()
  await expect(dialog).toHaveAttribute('aria-label', 'Schutz aufheben')
  await dialog.locator('input[name="password"]').fill('falsch')
  await dialog.getByRole('button', { name: 'OK' }).click()
  await expect(dialog.locator('.ember-dialog-error')).toHaveText('Das Kennwort ist falsch.')
  await dialog.locator('input[name="password"]').fill('geheim')
  await dialog.getByRole('button', { name: 'OK' }).click()
  await expect(dialog).toBeHidden()
  await expect(button).toHaveAttribute('aria-pressed', 'false')
  await firstPage(page).getByText('Ember Word-Editor', { exact: true }).click()
  await page.keyboard.type('Neu')
  await expect(firstPage(page)).toContainText('Neu')
  expect(errors).toEqual([])
})

// The template gallery (WL10): a template's styles give the sample the minutes' look, New from
// Template makes the page a letter; each is a step undo takes back.
test('a template\'s styles and New from Template, each a step undo takes back', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  const title = () => firstPage(page).getByText('Ember Word-Editor', { exact: true })
  const font = async () => title().evaluate(element => getComputedStyle(element).fontFamily)
  expect(await font()).not.toContain('Arial')
  const gallery = page.locator('.word-host select[data-command="template-styles"]')
  await expect(gallery.locator('option')).toHaveText(['Leeres Dokument', 'Brief', 'Bericht', 'Protokoll'])
  await gallery.selectOption({ label: 'Protokoll' })
  await expect.poll(font).toContain('Arial')
  await expect(gallery.locator('option:checked')).toHaveText('Protokoll')
  await title().click()
  await page.keyboard.press('Control+z')
  await expect.poll(font).not.toContain('Arial')
  await page.locator('.word-host [data-command="new-from-template"]').click()
  const dialog = page.locator('dialog.ember-form-dialog')
  await expect(dialog).toHaveAttribute('aria-label', 'Neu aus Vorlage')
  await dialog.locator('select[name="template"]').selectOption('letter')
  await dialog.getByRole('button', { name: 'Erstellen' }).click()
  await expect(dialog).toBeHidden()
  await expect(firstPage(page)).toContainText('[Betreff]')
  await expect(sheets(page)).toHaveCount(1)
  await firstPage(page).getByText('[Betreff]').click()
  await page.keyboard.press('Control+z')
  await expect(firstPage(page)).toContainText('Ember Word-Editor')
  expect(errors).toEqual([])
})

test('Ctrl+F finds a word over all pages', async ({ page }) => {
  await open(page)
  await page.keyboard.press('Control+f')
  const dialog = page.locator('dialog.ember-form-dialog')
  await expect(dialog).toHaveAttribute('aria-label', 'Suchen und Ersetzen')
  await dialog.locator('input[name="find"]').fill('Seite')
  await dialog.locator('input[name="find"]').press('Enter')
  await expect(dialog.locator('.ember-dialog-error')).toHaveText(/^Treffer 1 \/ \d+$/)
})

// The Word page wears the demo's theme, light and dark: the toolbar, the ruler and the status bar in
// its colours, the pages on its desk, the sheets white with black ink (Word's colours are made for
// paper), and the flow view a sheet as well. The icons come from Material Symbols, which has the
// table icons the classic icon font lacks.
for (const scheme of ['light', 'dark']) {
  test(`the Word page wears the demo's ${scheme} theme`, async ({ page }) => {
    await page.emulateMedia({ colorScheme: scheme })
    await open(page)
    if ((await page.evaluate(() => document.documentElement.dataset.theme)) !== scheme) {
      await page.getByRole('button', { name: 'Hell / Dunkel' }).click()
    }
    await expect(page.locator('html')).toHaveAttribute('data-theme', scheme)

    const look = () => page.evaluate(() => {
      const token = name => {
        const probe = document.createElement('div')
        probe.style.background = `var(${name})`
        document.body.append(probe)
        const value = getComputedStyle(probe).backgroundColor
        probe.remove()
        return value
      }
      const style = selector => getComputedStyle(document.querySelector(`.word-host ${selector}`))
      const surface = document.querySelector('.word-host .ember-document-editor__surface:not(.ember-page-measure)')
      return {
        desk: token('--desk'), panel: token('--panel'), canvas: token('--canvas'),
        pages: document.querySelector('.word-host .ember-pages') && style('.ember-pages').backgroundColor,
        paper: document.querySelector('.word-host .ember-page') && style('.ember-page').backgroundColor,
        ink: document.querySelector('.word-host .ember-page') && style('.ember-page').color,
        surface: getComputedStyle(surface).backgroundColor,
        surfaceInk: getComputedStyle(surface).color,
        ruler: style('.ember-ruler__page').backgroundColor,
        toolbar: style('.ember-toolbar').backgroundColor,
        status: style('.ember-document-editor__status').backgroundColor,
        icons: [...new Set([...document.querySelectorAll('.word-host .ember-toolbar__icon')].map(icon => getComputedStyle(icon).fontFamily))],
      }
    })
    const brightness = color => color.match(/\d+/g).slice(0, 3).map(Number).reduce((sum, part) => sum + part, 0) / 3

    const pages = await look()
    expect(pages.pages).toBe(pages.desk)
    expect(brightness(pages.desk)).toBeLessThan(scheme === 'dark' ? 60 : 250)
    if (scheme === 'light') expect(brightness(pages.desk)).toBeGreaterThan(190)
    expect(pages.paper).toBe('rgb(255, 255, 255)')
    expect(pages.ink).toBe('rgb(0, 0, 0)')
    expect(pages.ruler).toBe(pages.panel)
    expect(pages.toolbar).toBe(pages.canvas)
    expect(pages.status).toBe(pages.canvas)
    expect(pages.icons).toEqual(['"Material Symbols Outlined"'])

    await status(page).locator('[data-command="view-flow"]').click()
    await expect(page.locator('.word-host .ember-page')).toHaveCount(0)
    const flow = await look()
    expect(flow.surface).toBe('rgb(255, 255, 255)')
    expect(flow.surfaceInk).toBe('rgb(0, 0, 0)')
  })
}

// WL8: the review on the Word page. Track Changes on, typing is inserted text on the page, with a
// change bar; the display for review hides it, the reviewing pane lists it beside the pages.
test('the Word page tracks changes and lists them in the reviewing pane', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  const count = Number((await pageStatus(page).textContent()).match(/von (\d+)/)[1])
  // The sample brings two changes of its own (WL8): each has its bar already.
  const bars = page.locator('.word-host .ember-review-bar')
  await expect(bars.first()).toBeAttached()
  const before = await bars.count()
  await page.locator('.word-host [data-command="track-changes"]').click()
  await expect(page.locator('.word-host [data-command="track-changes"]')).toHaveAttribute('aria-pressed', 'true')
  await page.keyboard.type('Neu: ')
  await expect(firstPage(page).locator('ins')).toHaveText('Neu: ')
  await expect.poll(() => bars.count()).toBe(before + 1)
  const display = page.locator('.word-host select[data-command="review-display"]')
  await display.selectOption({ label: 'Original' })
  await expect(firstPage(page)).not.toContainText('Neu:', { useInnerText: true })
  await display.selectOption({ label: 'Alle Markups' })
  await expect(firstPage(page)).toContainText('Neu: Ember Word-Editor', { useInnerText: true })
  await page.locator('.word-host [data-command="reviewing-pane"]').click()
  const pane = page.locator('.word-host aside.ember-review-pane')
  await expect(pane).toBeVisible()
  const changes = pane.locator('.ember-review-pane__change')
  await expect(changes).toHaveCount(3)
  const typed = changes.filter({ hasText: 'Neu:' })
  await expect(typed.locator('.ember-review-pane__byline')).toHaveText(/^Demo, /)
  await typed.getByRole('button', { name: 'Ablehnen' }).click()
  await expect(changes).toHaveCount(2)
  await expect(changes.filter({ hasText: 'Neu:' })).toHaveCount(0)
  await expect(firstPage(page)).toContainText('Ember Word-Editor')
  await expect(pageStatus(page)).toHaveText(`Seite 1 von ${count}`)
  expect(errors).toEqual([])
})

// WL6 to WL9 in the sample: header and footer with "Seite X von Y", the table of contents, a
// footnote, fields, a comment, two tracked changes, a floating picture, a text box, line numbers
// and automatic hyphenation.
test('the Word page shows the sample\'s header, footer, contents, notes, review and objects', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  const count = Number((await pageStatus(page).textContent()).match(/von (\d+)/)[1])
  await expect(firstPage(page).locator('[data-ember-story="header"]')).toContainText('Ember Word-Editor · Beispieldokument')
  await expect(firstPage(page).locator('[data-ember-story="footer"]')).toHaveText(`Seite 1 von ${count}`)
  await expect(sheets(page).nth(count - 1).locator('[data-ember-story="footer"]')).toHaveText(`Seite ${count} von ${count}`)
  const contents = firstPage(page).locator('.ember-toc-entry')
  expect(await contents.count()).toBeGreaterThanOrEqual(7)
  await expect(contents.filter({ hasText: 'Objekte, Zeilennummern und Silbentrennung' })).toHaveCount(1)
  await expect(host(page)).toContainText('Die Fußnote steht unten auf der Seite ihres Verweises')
  // A date field in the text shows today's date, as the one in a header would.
  await expect(sheets(page).filter({ hasText: 'Querverweis' })).toContainText(/heute ist der \d\d\.\d\d\.\d{4}\./)
  await expect(sheets(page).locator('ins').filter({ hasText: 'dieser Text ist als eingefügt markiert' })).toHaveCount(1)
  await expect(sheets(page).locator('del').filter({ hasText: 'dieser als gelöscht' })).toHaveCount(1)
  const picture = sheets(page).locator('img[alt="Abstrakte Landschaft in warmen Abendfarben"]')
  await expect(picture).toBeVisible()
  await expect.poll(() => picture.evaluate(image => image.complete && image.naturalWidth > 0)).toBe(true)
  await expect(sheets(page).locator('img[data-ember-float]')).toHaveCount(1)
  await expect(sheets(page).locator('.ember-text-box')).toContainText('Ein Textfeld')
  expect(await sheets(page).locator('.ember-page-line-numbers').count()).toBeGreaterThanOrEqual(1)
  await expect(host(page).locator('.ember-pages[data-ember-hyphenate]').first()).toBeAttached()
  // The comment and the two changes in the reviewing pane: Word's balloons are not built (D-WL202).
  await page.locator('.word-host [data-command="reviewing-pane"]').click()
  const pane = page.locator('.word-host aside.ember-review-pane')
  await expect(pane.locator('.ember-review-pane__thread')).toContainText('Ein Kommentar: der Überarbeitungsbereich zeigt ihn')
  await expect(pane.locator('.ember-review-pane__change')).toHaveCount(2)
  expect(errors).toEqual([])
})
