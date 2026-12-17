import { test, expect } from '@playwright/test'

// WL8 of docs/WORD-LEVEL-PLAN.md: comments and tracked changes in the browser's document editor
// (`ember-browser-review` over `ember-review`): the Review group, the displays, the change bars and
// the reviewing pane. The JavaFX editor (`FxReviewSpec`) runs the same review.

async function open(page, { language = 'de', author = 'alice' } = {}) {
  await page.goto('/document-editor')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([language, author]) => window.documentEditor.mountReview(document.getElementById('root'), language, author),
    [language, author]
  )
  expect(error).toBe('')
  await page.evaluate(() => document.fonts.ready)
}

const surface = '.ember-document-editor__surface'
const texts = page => page.evaluate(() => [...window.documentEditor.texts()])
const select = (page, ...range) => page.evaluate(r => window.documentEditor.select(...r), range)
const overview = page => page.evaluate(() => JSON.parse(window.documentEditor.reviewOverview()))
const selection = page => page.evaluate(() => [...window.documentEditor.selection()])
const shownText = page => page.locator(surface).evaluate(s => s.innerText.replace(/\n+$/, ''))

async function caretInto(page, block, offset) {
  await select(page, block, offset, block, offset)
  await page.evaluate(() => window.documentEditor.focus())
}

async function tracked(page) {
  await caretInto(page, 0, 0)
  await page.keyboard.type('Ein alter Satz.')
  await page.locator('[data-command="track-changes"]').click()
  await expect(page.locator('[data-command="track-changes"]')).toHaveAttribute('aria-pressed', 'true')
  await caretInto(page, 0, 15)
  await page.keyboard.type(' Neu.')
  await select(page, 0, 4, 0, 10)
  await page.evaluate(() => window.documentEditor.focus())
  await page.keyboard.press('Backspace')
}

test('tracks typing and deleting, and marks the changed paragraph with a bar', async ({ page }) => {
  await open(page)
  await tracked(page)
  // Deleted text stays in the document, marked; the view draws it struck through.
  expect(await texts(page)).toEqual(['Ein alter Satz. Neu.'])
  await expect(page.locator(`${surface} ins`)).toHaveText(' Neu.')
  await expect(page.locator(`${surface} del`)).toHaveText('alter ')
  await expect(page.locator(`${surface}`)).toHaveAttribute('data-ember-review-display', 'all-markup')
  await expect(page.locator('.ember-review-bar')).toHaveCount(1)
  const changes = (await overview(page)).changes
  expect(changes.map(c => [c.author, c.kinds, c.text])).toEqual([
    ['alice', ['deletion'], 'alter '],
    ['alice', ['insertion'], ' Neu.']
  ])
})

test('shows the document as it would be, as it was, and with simple markup', async ({ page }) => {
  await open(page)
  await tracked(page)
  const display = page.locator('select[data-command="review-display"]')
  await display.selectOption({ label: 'Kein Markup' })
  await expect(page.locator(surface)).toHaveAttribute('data-ember-review-display', 'final')
  expect(await shownText(page)).toBe('Ein Satz. Neu.')
  await expect(page.locator('.ember-review-bar')).toHaveCount(0)
  await display.selectOption({ label: 'Original' })
  expect(await shownText(page)).toBe('Ein alter Satz.')
  await display.selectOption({ label: 'Einfaches Markup' })
  expect(await shownText(page)).toBe('Ein Satz. Neu.')
  await expect(page.locator('.ember-review-bar')).toHaveCount(1)
  // The model keeps its text; typing in the final view is tracked like any other.
  expect(await texts(page)).toEqual(['Ein alter Satz. Neu.'])
  await display.selectOption({ label: 'Alle Markups' })
  expect(await shownText(page)).toBe('Ein alter Satz. Neu.')
})

test('keeps a caret in hidden text where it can be seen', async ({ page }) => {
  await open(page)
  await tracked(page)
  await page.locator('select[data-command="review-display"]').selectOption({ label: 'Kein Markup' })
  // The model's caret in the deleted "alter " is shown after "Ein ", in text that is shown.
  await caretInto(page, 0, 6)
  expect(await selection(page)).toEqual([0, 6, 0, 6])
  const shown = await page.evaluate(() => {
    const range = getSelection().getRangeAt(0)
    const hidden = range.startContainer.parentElement?.closest('del')
    return hidden === null || hidden === undefined
  })
  expect(shown).toBe(true)
})

test('accepts and rejects from the group and walks the changes', async ({ page }) => {
  await open(page)
  await tracked(page)
  await caretInto(page, 0, 0)
  await page.locator('[data-command="next-change"]').click()
  await page.locator('[data-command="accept"]').click()
  expect(await texts(page)).toEqual(['Ein Satz. Neu.'])
  await page.locator('[data-command="next-change"]').click()
  await page.locator('[data-command="reject"]').click()
  expect(await texts(page)).toEqual(['Ein Satz.'])
  expect((await overview(page)).changes).toEqual([])
  await expect(page.locator('.ember-review-bar')).toHaveCount(0)
})

test('adds a comment through its dialog and works the thread in the reviewing pane', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('Ein Satz hier.')
  await select(page, 0, 4, 0, 8)
  await page.locator('[data-command="new-comment"]').click()
  const dialog = page.locator('dialog.ember-form-dialog')
  await expect(dialog).toBeVisible()
  await dialog.locator('input[name="comment-text"]').fill('Warum?')
  await dialog.locator('[data-dialog="apply"]').click()
  await expect(dialog).toHaveCount(0)
  // The range of an open thread is highlighted (where the browser paints highlights).
  expect((await overview(page)).threads).toEqual([{ quoted: 'Satz', resolved: false, comments: ['Warum?'] }])
  await page.locator('[data-command="reviewing-pane"]').click()
  const pane = page.locator('aside.ember-review-pane')
  await expect(pane).toBeVisible()
  await expect(page.locator('.ember-document-editor')).toHaveClass(/ember-review-side/)
  // The pane stands beside the surface.
  const [surfaceBox, paneBox] = await Promise.all([page.locator(surface).boundingBox(), pane.boundingBox()])
  expect(paneBox.x).toBeGreaterThan(surfaceBox.x + surfaceBox.width - 1)
  const thread = pane.locator('li.ember-review-pane__thread')
  await expect(thread.locator('.ember-review-pane__quote')).toHaveText('Satz')
  await thread.locator('input.ember-review-pane__reply').fill('Darum.')
  await thread.getByRole('button', { name: 'Antworten' }).click()
  await expect(pane.locator('.ember-review-pane__text')).toHaveText(['Warum?', 'Darum.'])
  await pane.getByRole('button', { name: 'Lösen' }).click()
  expect((await overview(page)).threads[0].resolved).toBe(true)
  await pane.getByRole('button', { name: 'Erneut öffnen' }).click()
  await pane.getByRole('button', { name: 'Löschen' }).click()
  expect((await overview(page)).threads).toEqual([])
  await expect(pane.locator('.ember-review-pane__empty')).toBeVisible()
  await page.locator('[data-command="reviewing-pane"]').click()
  await expect(pane).toBeHidden()
})

test('lists the changes of two authors in the pane and accepts one there', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('Text.')
  await page.locator('[data-command="track-changes"]').click()
  await caretInto(page, 0, 5)
  await page.keyboard.type(' Von Alice.')
  await page.evaluate(() => window.documentEditor.actAs('bob'))
  await caretInto(page, 0, 16)
  await page.keyboard.type(' Von Bob.')
  await page.locator('[data-command="reviewing-pane"]').click()
  const changes = page.locator('aside.ember-review-pane li.ember-review-pane__change')
  await expect(changes).toHaveCount(2)
  await expect(changes.locator('.ember-review-pane__byline')).toHaveText([
    'Alice Example, 2027-01-15 08:00',
    'Bob Example, 2027-01-15 08:00'
  ])
  // Each author has a colour of their own, where the browser paints inline decorations.
  await changes.nth(1).getByRole('button', { name: 'Annehmen' }).click()
  await expect(changes).toHaveCount(1)
  expect((await overview(page)).changes.map(c => c.author)).toEqual(['alice'])
  await changes.first().getByRole('button', { name: 'Ablehnen' }).click()
  expect(await texts(page)).toEqual(['Text. Von Bob.'])
})
