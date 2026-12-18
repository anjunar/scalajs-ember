import { test, expect } from '@playwright/test'

// The mail composer's page (RB4 of docs/RIBBON-PLAN.md, 6.4): the document editor without pages under the mail ribbon,
// one line of one tab, no higher than a toolbar's row, with a chip for the table's tab.
const host = page => page.locator('.mail-host')
const ribbon = page => host(page).locator('.ember-ribbon')
const command = (page, id) => ribbon(page).locator(`[data-command="${id}"]`).first()
const menu = (page, id) => ribbon(page).locator(`[data-menu="${id}"]`).first()
const chip = (page, id) => ribbon(page).locator(`[data-chip="${id}"]`)
const popup = page => ribbon(page).locator('[popover]:popover-open:not([role="tooltip"])')
const surface = page => host(page).locator('.ember-document-editor__surface')
const height = async page => (await ribbon(page).boundingBox()).height

async function open(page) {
  await page.goto('./#mail')
  await expect(host(page)).toHaveAttribute('data-mail', 'ready')
}

test('the mail page writes a message under one line of the mail ribbon', async ({ page }) => {
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await open(page)
  await expect(page.getByRole('link', { name: 'E-Mail' })).toHaveAttribute('aria-current', 'page')
  await expect(page.locator('.mail-fields')).toContainText('Sommerfest am Donnerstag')
  await expect(surface(page)).toContainText('Hallo Anna,')
  // One tab: no strip, the line of the toolbar's height, the quick access items first.
  await expect(ribbon(page)).toHaveAttribute('data-mode', 'single-line')
  await expect(ribbon(page)).toHaveAttribute('data-strip', 'false')
  await expect(ribbon(page).getByRole('tab')).toHaveCount(0)
  await expect(ribbon(page).getByRole('toolbar', { name: 'Nachricht' })).toBeVisible()
  await expect(ribbon(page).getByRole('group', { name: 'Schnellzugriff' })).toBeVisible()
  expect(await height(page)).toBe(44)
  for (const id of ['bold', 'italic', 'underline', 'bullets', 'numbering', 'link', 'picture', 'table-grid'])
    await expect(command(page, id).or(menu(page, id)).first()).toBeVisible()
  // Bold from the line, while the caret stays in the message.
  await surface(page).getByText('Viele Grüße').click()
  await page.keyboard.press('End')
  await command(page, 'bold').click()
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  await page.keyboard.type(' und bis bald')
  await expect(surface(page)).toContainText('Viele Grüße und bis bald')
  // The arrow after a group opens all of it, under its name.
  await menu(page, 'group:font').click()
  await expect(popup(page)).toHaveCount(1)
  await expect(popup(page).locator('[data-command="strike"]')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(popup(page)).toHaveCount(0)
  // In the table the line gets the table's chip, in the accent at its end; it opens the tab's groups.
  await expect(chip(page, 'table')).toHaveCount(0)
  await surface(page).locator('td').first().click()
  await expect(chip(page, 'table')).toHaveText('Tabelle')
  expect(await height(page)).toBe(44)
  await chip(page, 'table').click()
  await expect(popup(page)).toHaveCount(1)
  expect(await popup(page).locator('[data-group]').evaluateAll(groups => groups.map(group => group.dataset.group)))
    .toEqual(['table-format', 'rows-columns', 'merge', 'cell-alignment', 'table-props'])
  await popup(page).locator('[data-command="insert-row-below"]').click()
  await expect(popup(page)).toHaveCount(0)
  await expect(surface(page).locator('tr')).toHaveCount(5)
  // Out of the table the chip goes.
  await surface(page).getByText('Hallo Anna,').click()
  await expect(chip(page, 'table')).toHaveCount(0)
  // Narrow, groups go behind "…", and the line keeps its height.
  await page.setViewportSize({ width: 400, height: 900 })
  await expect(menu(page, 'ribbon-overflow')).toBeVisible()
  expect(await height(page)).toBe(44)
  await page.setViewportSize({ width: 1440, height: 1000 })
  // Another page and back: the message is still the one written.
  await page.getByRole('link', { name: 'Word-Dokument' }).click()
  await expect(host(page)).toHaveCount(0)
  await page.getByRole('link', { name: 'E-Mail' }).click()
  await expect(host(page)).toHaveAttribute('data-mail', 'ready')
  await expect(surface(page)).toContainText('Viele Grüße und bis bald')
  await expect(surface(page).locator('tr')).toHaveCount(5)
  expect(errors).toEqual([])
})
