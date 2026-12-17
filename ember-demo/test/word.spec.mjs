import { test, expect } from '@playwright/test'

// The Word editor's page (D-WL123): DocumentEditor with pages over the demos' sample document.
const host = page => page.locator('.word-host')
const status = page => page.locator('.word-host .ember-document-editor__status')
const pageStatus = page => status(page).locator('[data-status="page"]')
const firstPage = page => page.locator('.word-host .ember-page').first()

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
  await expect(host(page).locator('td[colspan="3"]')).toContainText('Gemeinsam')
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
  await page.locator('.word-host [data-command="track-changes"]').click()
  await expect(page.locator('.word-host [data-command="track-changes"]')).toHaveAttribute('aria-pressed', 'true')
  await page.keyboard.type('Neu: ')
  await expect(firstPage(page).locator('ins')).toHaveText('Neu: ')
  await expect(page.locator('.word-host .ember-review-bar')).toHaveCount(1)
  const display = page.locator('.word-host select[data-command="review-display"]')
  await display.selectOption({ label: 'Original' })
  await expect(firstPage(page)).not.toContainText('Neu:', { useInnerText: true })
  await display.selectOption({ label: 'Alle Markups' })
  await expect(firstPage(page)).toContainText('Neu: Ember Word-Editor', { useInnerText: true })
  await page.locator('.word-host [data-command="reviewing-pane"]').click()
  const pane = page.locator('.word-host aside.ember-review-pane')
  await expect(pane).toBeVisible()
  await expect(pane.locator('.ember-review-pane__change .ember-review-pane__byline')).toHaveText(/^Demo, /)
  await pane.getByRole('button', { name: 'Ablehnen' }).click()
  await expect(pane.locator('.ember-review-pane__empty')).toBeVisible()
  await expect(firstPage(page)).toContainText('Ember Word-Editor')
  await expect(pageStatus(page)).toHaveText(`Seite 1 von ${count}`)
  expect(errors).toEqual([])
})
