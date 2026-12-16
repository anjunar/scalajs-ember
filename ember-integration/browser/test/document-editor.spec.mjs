import { test, expect } from '@playwright/test'

// WL2 of docs/WORD-LEVEL-PLAN.md: the Word profile's editor in the browser (`ember-document-control`).
// The toolbar draws `ember-actions`' model: buttons, a choice as buttons, a list for line
// spacing, the style gallery, boxes for the font and its size, colour lists and the font and
// paragraph dialogs. The JavaFX editor (`FxDocumentEditorSpec`) runs the same actions.

async function open(page, { sample = false, language = 'de' } = {}) {
  await page.goto('/document-editor')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([sample, language]) => window.documentEditor.mount(document.getElementById('root'), language, sample),
    [sample, language]
  )
  expect(error).toBe('')
  await page.evaluate(() => document.fonts.ready)
}

const format = (page, block) => page.evaluate(b => JSON.parse(window.documentEditor.formatOf(b)), block)
const texts = page => page.evaluate(() => [...window.documentEditor.texts()])
const select = (page, ...range) => page.evaluate(r => window.documentEditor.select(...r), range)
const surface = '.ember-document-editor__surface'
const inSurface = page =>
  page.evaluate(s => document.querySelector(s).contains(document.activeElement), surface)

async function caretInto(page, block, offset) {
  await select(page, block, offset, block, offset)
  await page.evaluate(() => window.documentEditor.focus())
}

test('shows the groups of the Home tab in German and the state of an empty document', async ({ page }) => {
  await open(page)
  const groups = await page.locator('.ember-ribbon-group').evaluateAll(nodes => nodes.map(n => n.getAttribute('aria-label')))
  expect(groups).toEqual(['Verlauf', 'Formatvorlagen', 'Schriftart', 'Absatz', 'Tabelle', 'Bearbeiten'])
  await caretInto(page, 0, 0)
  await expect(page.locator('[data-command="font-size"]')).toHaveValue('11')
  await expect(page.locator('select[data-command="style"] option:checked')).toHaveText('Normal')
  await expect(page.locator('[data-command="alignment"][data-value="0"]')).toHaveAttribute('aria-pressed', 'true')
  await expect(page.locator('[data-command="bold"]')).toHaveAttribute('aria-label', 'Fett')
})

test('types a tab like Word and makes a selection bold from the toolbar', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('Name')
  await page.keyboard.press('Tab')
  await page.keyboard.type('Wert')
  expect(await texts(page)).toEqual(['Name\tWert'])
  // The tab is a tab piece of the run, not a focus move.
  expect(await inSurface(page)).toBe(true)
  await expect(page.locator(`${surface} span[style*="tab-size"]`).first()).toBeAttached()
  await select(page, 0, 0, 0, 9)
  await page.locator('[data-command="bold"]').click()
  expect((await format(page, 0)).bold).toBe(true)
  await expect(page.locator('[data-command="bold"]')).toHaveAttribute('aria-pressed', 'true')
  expect(await inSurface(page)).toBe(true)
  // Escape, then Tab, leaves the editor.
  await page.keyboard.press('Escape')
  await page.keyboard.press('Tab')
  expect(await inSurface(page)).toBe(false)
})

test('sets the size and the font through their boxes and goes back to the text', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('Hello world')
  await select(page, 0, 0, 0, 11)
  const size = page.locator('[data-command="font-size"]')
  await size.fill('16')
  await size.press('Enter')
  expect((await format(page, 0)).size).toBe(16 * 12700)
  expect(await inSurface(page)).toBe(true)
  const family = page.locator('[data-command="font-family"]')
  await family.fill('Georgia')
  await family.press('Enter')
  expect((await format(page, 0)).font).toBe('Georgia')
  await expect(family).toHaveValue('Georgia')
  await size.fill('groß')
  await size.press('Enter')
  await expect(page.locator('.ember-toolbar-status')).toHaveText('Schriftgrad: groß')
  await expect(size).toHaveValue('16')
})

test('applies a style from the gallery, centres from the alignment buttons and sets line spacing', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('Title')
  await page.locator('select[data-command="style"]').selectOption({ label: 'Heading 1' })
  expect((await format(page, 0)).style).toBe('Heading1')
  expect(await inSurface(page)).toBe(true)
  await page.locator('[data-command="alignment"][data-value="1"]').click()
  expect((await format(page, 0)).align).toBe('Center')
  await expect(page.locator('[data-command="alignment"][data-value="1"]')).toHaveAttribute('aria-pressed', 'true')
  await page.locator('select[data-command="line-spacing"]').selectOption({ label: '1.5' })
  expect((await format(page, 0)).lineSpacing).toBe('Multiple(360)')
  // The gallery's entries show their styles.
  const heading = await page
    .locator('select[data-command="style"] option', { hasText: 'Heading 1' })
    .getAttribute('style')
  expect(heading).toContain('font-size')
})

test('the font dialog shows the selection and applies what was changed', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('Hello world')
  await select(page, 0, 0, 0, 5)
  await page.locator('[data-command="font-dialog"]').click()
  const dialog = page.locator('dialog.ember-form-dialog')
  await expect(dialog).toBeVisible()
  await expect(dialog).toHaveAttribute('aria-label', 'Schriftart')
  await expect(dialog.locator('select[name="style"]')).toHaveValue('regular')
  await expect(dialog.locator('input[name="size"]')).toHaveValue('11')
  await dialog.locator('select[name="style"]').selectOption('bold-italic')
  await dialog.locator('input[name="size"]').fill('14')
  await dialog.locator('select[name="underline"]').selectOption('Double')
  await dialog.locator('input[name="small-caps"]').check()
  await dialog.locator('[data-dialog="apply"]').click()
  await expect(dialog).toHaveCount(0)
  const run = await format(page, 0)
  expect(run.bold && run.italic).toBe(true)
  expect(run.size).toBe(14 * 12700)
  expect(run.underline).toBe('Double')
  expect(await inSurface(page)).toBe(true)
  // A refused value keeps the dialog open with the reason; Escape closes it without a change.
  await page.locator('[data-command="font-dialog"]').click()
  await dialog.locator('input[name="size"]').fill('riesig')
  await dialog.locator('[data-dialog="apply"]').click()
  await expect(dialog.locator('[role="alert"]')).toHaveText('Kein Schriftgrad: riesig')
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  expect((await format(page, 0)).size).toBe(14 * 12700)
})

test('the paragraph dialog sets a hanging indent, spacing and the line rule', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('1.')
  await page.keyboard.press('Tab')
  await page.keyboard.type('A hanging paragraph')
  await page.locator('[data-command="paragraph-dialog"]').click()
  const dialog = page.locator('dialog.ember-form-dialog')
  await expect(dialog).toHaveAttribute('aria-label', 'Absatz')
  await expect(dialog.locator('input[name="indent-start"]')).toHaveValue('0 cm')
  await dialog.locator('input[name="indent-start"]').fill('1,27')
  await dialog.locator('select[name="special"]').selectOption('hanging')
  await dialog.locator('input[name="by"]').fill('1,27 cm')
  await dialog.locator('input[name="space-after"]').fill('6')
  await dialog.locator('select[name="line-rule"]').selectOption('multiple')
  await dialog.locator('input[name="line-at"]').fill('1,15')
  await dialog.locator('[data-dialog="apply"]').click()
  await expect(dialog).toHaveCount(0)
  const block = await format(page, 0)
  expect(block.indentStart).toBe(457200)
  expect(block.firstLine).toBe(-457200)
  expect(block.spaceAfter).toBe(6 * 12700)
  expect(block.lineSpacing).toBe('Multiple(276)')
  // The number hangs 48px before the indent, and the hanging indent is the stop of the tab: the
  // text behind it starts at the indent.
  const lefts = await page.evaluate(s => {
    const block = document.querySelector(`${s} [data-ember-node]`)
    const walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT)
    const starts = []
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      if (node.data.startsWith('1.') || node.data.startsWith('A hanging')) {
        const range = document.createRange()
        range.setStart(node, 0)
        range.setEnd(node, 1)
        starts.push(range.getBoundingClientRect().left)
      }
    }
    return { block: block.getBoundingClientRect().left, starts }
  }, surface)
  expect(lefts.starts).toHaveLength(2)
  expect(Math.abs(lefts.starts[1] - lefts.starts[0] - 48)).toBeLessThan(1.5)
})

test('Word\'s keys, undo, and the value as Ember JSON', async ({ page }) => {
  await open(page, { sample: true })
  await caretInto(page, 0, 0)
  const before = (await format(page, 0)).align
  await page.keyboard.press('Control+e')
  expect((await format(page, 0)).align).toBe('Center')
  expect(await page.evaluate(() => window.documentEditor.changeCount())).toBeGreaterThan(0)
  const json = JSON.parse(await page.evaluate(() => window.documentEditor.json()))
  expect(json.head).toBeTruthy()
  await page.keyboard.press('Control+z')
  expect((await format(page, 0)).align).toBe(before)
  await page.keyboard.press('Control+Alt+2')
  expect((await format(page, 0)).style).toBe('Heading2')
})

test('read-only, the toolbar is disabled and nothing changes', async ({ page }) => {
  await open(page, { sample: true })
  await caretInto(page, 0, 0)
  await page.evaluate(() => window.documentEditor.setEditable(false))
  await expect(page.locator('[data-command="bold"]')).toBeDisabled()
  await expect(page.locator('[data-command="font-size"]')).toBeDisabled()
  await expect(page.locator('select[data-command="style"]')).toBeDisabled()
  await expect(page.locator('[data-command="font-dialog"]')).toBeDisabled()
})

test('inserts a table from the toolbar and drags a column edge (WL3)', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.locator('[data-command="insert-table"]').click()
  const table = page.locator(`${surface} table`)
  await expect(table).toHaveCount(1)
  // Table Grid: collapsed borders and a line on every cell.
  expect(await table.evaluate(t => getComputedStyle(t).borderCollapse)).toBe('collapse')
  const firstCell = page.locator(`${surface} td`).first()
  expect(await firstCell.evaluate(c => getComputedStyle(c).borderTopStyle)).toBe('solid')
  // Drag the end of the first column 40 pixels to the right.
  const box = await firstCell.boundingBox()
  const y = box.y + box.height / 2
  await page.mouse.move(box.x + box.width - 1, y)
  await expect(page.locator(surface)).toHaveCSS('cursor', 'col-resize')
  await page.mouse.down()
  await page.mouse.move(box.x + box.width + 19, y, { steps: 4 })
  await expect(page.locator('[data-ember-column-guide]')).toHaveCount(1)
  await page.mouse.move(box.x + box.width + 39, y, { steps: 4 })
  await page.mouse.up()
  await expect(page.locator('[data-ember-column-guide]')).toHaveCount(0)
  expect(await page.evaluate(() => window.documentEditor.json())).toContain('"widths"')
  const after = await firstCell.boundingBox()
  expect(Math.abs(after.width - (box.width + 40))).toBeLessThan(3)
  // Undo takes the drag back in one step.
  expect(await page.evaluate(() => window.documentEditor.undo())).toBe(true)
  const back = await firstCell.boundingBox()
  expect(Math.abs(back.width - box.width)).toBeLessThan(3)
})

test('finds and replaces through a dialog that stays open, the matches painted (WL4)', async ({ page }) => {
  await open(page)
  await caretInto(page, 0, 0)
  await page.keyboard.type('Glut und Ember, ember und Glut.')
  await caretInto(page, 0, 0)
  await page.keyboard.press('Control+h')
  const dialog = page.locator('dialog.ember-form-dialog')
  await expect(dialog).toBeVisible()
  await expect(dialog).toHaveAttribute('aria-label', 'Suchen und Ersetzen')
  // Beside the document, not over it.
  expect(await dialog.evaluate(d => d.matches(':modal'))).toBe(false)
  await dialog.locator('input[name="find"]').fill('ember')
  await dialog.locator('input[name="replace"]').fill('Funke')
  await dialog.locator('input[name="find"]').press('Enter')
  const message = dialog.locator('.ember-dialog-error')
  await expect(message).toHaveText('Treffer 1 / 2')
  // Both matches through the Custom Highlight API, the current one under its own name.
  const highlighted = () =>
    page.evaluate(() =>
      ['ember-search-match', 'ember-search-current'].map(name =>
        [...(CSS.highlights.get(name) ?? [])].map(range => range.toString())
      )
    )
  await expect.poll(highlighted).toEqual([['ember'], ['Ember']])
  await dialog.locator('[data-dialog="find-next"]').click()
  await expect(message).toHaveText('Treffer 2 / 2')
  await expect.poll(highlighted).toEqual([['Ember'], ['ember']])
  await dialog.locator('[data-dialog="replace-all"]').click()
  await expect(message).toHaveText('Fertig. 2 Ersetzungen vorgenommen.')
  expect(await texts(page)).toEqual(['Glut und Funke, Funke und Glut.'])
  await expect.poll(highlighted).toEqual([[], []])
  // Closed, it goes; Replace All was one step of the history.
  await dialog.locator('[data-dialog="cancel"]').click()
  await expect(dialog).toHaveCount(0)
  expect(await page.evaluate(() => window.documentEditor.undo())).toBe(true)
  expect(await texts(page)).toEqual(['Glut und Ember, ember und Glut.'])
  await expect.poll(highlighted).toEqual([[], []])
  // F3 finds again with the last query, the dialog closed.
  await caretInto(page, 0, 0)
  await page.keyboard.press('F3')
  expect(await page.evaluate(() => window.getSelection().toString())).toBe('Ember')
})
