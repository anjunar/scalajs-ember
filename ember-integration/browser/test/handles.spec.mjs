import { test, expect } from '@playwright/test'

// The handles of pictures and tables in the browser (docs/WORD-LEVEL-PLAN.md, appendix X; WL11): a picture's frame and
// its eight handles, the rotate handle, crop mode, the keys, dragging a floating picture to the margin, a table's move,
// resize, row height and "+" handles, and the context menus. Every gesture is one step of history. The mouse moves by
// whole pixels: Firefox rounds a fractional drag (appendix X, F-WL10-9).

async function open(page, zoom = 1, flow = false) {
  await page.goto('/handles')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([z, f]) => window.handles.mount(document.getElementById('root'), 'de', z, f),
    [zoom, flow]
  )
  expect(error).toBe('')
  await settle(page)
  // The pictures are loaded, so that their boxes are their sizes.
  await page.waitForFunction(() => [...document.querySelectorAll('#root img')].every((image) => image.complete))
  await settle(page)
}

async function settle(page) {
  await page.waitForFunction(() => !window.handles.composing())
  await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))))
}

test.use({ viewport: { width: 1280, height: 900 } })

// Brings a node of the document into the middle of the window: the mouse reaches only what the window shows.
async function reveal(page, id) {
  await page.evaluate((node) => document.querySelector(`#root [data-ember-node="${node}"]`).scrollIntoView({ block: 'center' }), id)
  await settle(page)
}

const call = (page, name, ...args) => page.evaluate(([method, values]) => window.handles[method](...values), [name, args])

const img = (page, id) => page.locator(`#root [data-ember-node="${id}"]`).locator("xpath=descendant-or-self::img").first()

// An element's box as the page has it. Playwright's own measure of an element on a scrolled page can differ from the
// page's in Firefox over WebDriver BiDi (EMBER_FIREFOX_CHANNEL=moz-firefox), and the mouse goes where the page says.
const rect = (locator) =>
  locator.evaluate((element) => {
    const box = element.getBoundingClientRect()
    return { x: box.x, y: box.y, width: box.width, height: box.height }
  })

async function center(locator) {
  const box = await rect(locator)
  return [Math.round(box.x + box.width / 2), Math.round(box.y + box.height / 2)]
}

// The mouse over the middle of an element, where the page has it, without a scroll.
async function hover(page, locator) {
  const [x, y] = await center(locator)
  await page.mouse.move(x, y)
}

async function drag(page, locator, dx, dy, modifiers = []) {
  const [x, y] = await center(locator)
  for (const key of modifiers) await page.keyboard.down(key)
  await page.mouse.move(x, y)
  await page.mouse.down()
  await page.mouse.move(x + Math.round(dx / 2), y + Math.round(dy / 2), { steps: 2 })
  await page.mouse.move(x + dx, y + dy, { steps: 2 })
  await page.mouse.up()
  for (const key of modifiers) await page.keyboard.up(key)
  await settle(page)
}

async function select(page, id) {
  await reveal(page, id)
  expect(await call(page, 'selectPicture', id)).toBe(true)
  await call(page, 'focus')
  await settle(page)
}

const handle = (page, name) => page.locator(`[data-ember-handle="${name}"]`)

test('a click on a picture shows its frame, eight named handles and the rotate handle', async ({ page }) => {
  await open(page)
  await reveal(page, 'inline')
  await img(page, 'inline').click()
  await settle(page)
  expect(await call(page, 'selection')).toBe('inline')
  const frame = page.locator('[data-ember-picture-frame="inline"]')
  await expect(frame).toHaveCount(1)
  await expect(frame).toHaveAttribute('aria-label', /Bildrahmen|Bild/)
  await expect(page.locator('[data-ember-handle^="resize-"]')).toHaveCount(8)
  await expect(handle(page, 'rotate')).toHaveCount(1)
  for (const name of ['resize-top-start', 'resize-bottom-end', 'rotate']) {
    expect((await handle(page, name).getAttribute('aria-label')).length).toBeGreaterThan(3)
  }
  const box = await rect(frame)
  expect(Math.round(box.width)).toBe(120)
  expect(Math.round(box.height)).toBe(80)
})

test('a corner keeps the ratio, Shift frees it, and each drag is one step back', async ({ page }) => {
  await open(page)
  await select(page, 'inline')
  await drag(page, handle(page, 'resize-bottom-end'), 30, 0)
  let image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([141, 94])
  await drag(page, handle(page, 'resize-bottom-end'), 9, 6, ['Shift'])
  image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([150, 100])
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([141, 94])
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([120, 80])
  // A side handle changes one side only.
  await select(page, 'inline')
  await drag(page, handle(page, 'resize-end'), 20, 15)
  image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([140, 80])
})

test('the rotate handle turns the picture, in steps of 15 degrees with Shift', async ({ page }) => {
  await open(page)
  await select(page, 'inline')
  const [cx, cy] = await center(page.locator('[data-ember-picture-frame="inline"]'))
  const [x, y] = await center(handle(page, 'rotate'))
  // To the right of the middle: a quarter turn.
  await page.mouse.move(x, y)
  await page.mouse.down()
  await page.mouse.move(cx + 40, cy - 20, { steps: 3 })
  await page.mouse.move(cx + 80, cy, { steps: 3 })
  await page.mouse.up()
  await settle(page)
  expect((await call(page, 'picture', 'inline')).degrees).toBe(90)
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect((await call(page, 'picture', 'inline')).degrees).toBe(0)
  await select(page, 'inline')
  const [rx, ry] = await center(handle(page, 'rotate'))
  await page.keyboard.down('Shift')
  await page.mouse.move(rx, ry)
  await page.mouse.down()
  // 33 degrees from up, which the steps make 30.
  await page.mouse.move(cx + Math.round(100 * Math.sin((33 * Math.PI) / 180)), cy - Math.round(100 * Math.cos((33 * Math.PI) / 180)), { steps: 3 })
  await page.mouse.up()
  await page.keyboard.up('Shift')
  await settle(page)
  expect((await call(page, 'picture', 'inline')).degrees).toBe(30)
})

test('the keys resize, turn and crop a picture as the mouse does', async ({ page }) => {
  await open(page)
  await select(page, 'inline')
  await page.keyboard.press('Shift+ArrowRight')
  await settle(page)
  let image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([128, 85])
  await page.keyboard.press('Alt+ArrowRight')
  await settle(page)
  expect((await call(page, 'picture', 'inline')).degrees).toBe(15)
  await page.keyboard.press('Alt+ArrowLeft')
  await page.keyboard.press('Alt+ArrowLeft')
  await settle(page)
  expect((await call(page, 'picture', 'inline')).degrees).toBe(345)
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect((await call(page, 'picture', 'inline')).degrees).toBe(0)
})

test('crop mode from the context menu: crop handles, the whole picture faintly, Enter ends it', async ({ page }) => {
  await open(page)
  await reveal(page, 'inline')
  await img(page, 'inline').click({ button: 'right' })
  const menu = page.locator('[role="menu"].ember-context-menu')
  await expect(menu).toHaveCount(1)
  await expect(menu.locator('[data-ember-menu-id="image-crop"]')).toHaveText(/Zuschneiden/)
  await expect(menu.locator('[data-ember-menu-id="alt-text"]')).toHaveCount(1)
  await menu.locator('[data-ember-menu-id="image-crop"]').click()
  await settle(page)
  await expect(menu).toHaveCount(0)
  await expect(page.locator('[data-ember-handle^="crop-"]')).toHaveCount(8)
  await expect(handle(page, 'rotate')).toHaveCount(0)
  await drag(page, handle(page, 'crop-start'), 30, 0)
  let image = await call(page, 'picture', 'inline')
  expect(image.crop).toEqual([25000, 0, 0, 0])
  expect([image.width, image.height]).toEqual([90, 80])
  await expect(page.locator('[data-ember-picture-whole]')).toHaveCount(1)
  // The key crops too, from the far side with Shift.
  await call(page, 'focus')
  await page.keyboard.press('Shift+ArrowLeft')
  await settle(page)
  image = await call(page, 'picture', 'inline')
  expect(image.crop[2]).toBeGreaterThan(0)
  await page.keyboard.press('Enter')
  await settle(page)
  await expect(page.locator('[data-ember-handle^="crop-"]')).toHaveCount(0)
  await expect(page.locator('[data-ember-handle^="resize-"]')).toHaveCount(8)
})

test('a floating picture dragged to the margin snaps to it, and undo puts it back', async ({ page }) => {
  await open(page)
  await reveal(page, 'float')
  const floating = img(page, 'float')
  const before = await call(page, 'picture', 'float')
  expect(before.horizontal.offset).toBe(40)
  // 40 pixels to the start, to the margin: it snaps there.
  await drag(page, floating, -38, 0)
  const after = await call(page, 'picture', 'float')
  expect(after.horizontal.from).toBe('Margin')
  expect(after.horizontal.align).toBe('Start')
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect((await call(page, 'picture', 'float')).horizontal.offset).toBe(40)
  // The arrow keys move a selected floating picture by 8 pixels.
  await select(page, 'float')
  await page.keyboard.press('ArrowRight')
  await settle(page)
  expect((await call(page, 'picture', 'float')).horizontal.offset).toBe(48)
  // Escape leaves it, the caret after it; the arrows move the caret again.
  await page.keyboard.press('Escape')
  await settle(page)
  expect(await call(page, 'selection')).toBe('range')
  await page.keyboard.press('ArrowRight')
  await settle(page)
  expect((await call(page, 'picture', 'float')).horizontal.offset).toBe(48)
})

test('a table shows its move handle, which selects it, and its resize handle', async ({ page }) => {
  await open(page)
  await reveal(page, 't')
  const cell = page.locator('#root td').first()
  await hover(page, cell)
  await settle(page)
  await expect(handle(page, 'table-move')).toHaveCount(1)
  await expect(handle(page, 'table-resize')).toHaveCount(1)
  await handle(page, 'table-move').click()
  await settle(page)
  expect(await call(page, 'selection')).toBe('table:t')
  await hover(page, cell)
  await settle(page)
  const rows = await call(page, 'rows')
  expect(rows.map((row) => row[1])).toEqual([2, 2])
  await drag(page, handle(page, 'table-resize'), 0, 40)
  const heights = (await call(page, 'rows')).map((row) => row[0])
  expect(heights.every((height) => height > 0)).toBe(true)
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect((await call(page, 'rows')).map((row) => row[0])).toEqual([-1, -1])
})

test('the lower edge of a row sets its height, as one step', async ({ page }) => {
  await open(page)
  await reveal(page, 't')
  const row = page.locator('#root tr').first()
  const box = await rect(row)
  const x = Math.round(box.x + box.width / 3)
  const y = Math.round(box.y + box.height) - 1
  await page.mouse.move(x, y - 10)
  await page.mouse.move(x, y)
  await page.mouse.down()
  await page.mouse.move(x, y + 15, { steps: 2 })
  await page.mouse.move(x, y + 30, { steps: 2 })
  await page.mouse.up()
  await settle(page)
  const [first] = await call(page, 'rows')
  expect(Math.abs(first[0] - (box.height + 30))).toBeLessThanOrEqual(2)
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect((await call(page, 'rows'))[0][0]).toBe(-1)
})

test('the "+" between two rows and above two columns inserts one there', async ({ page }) => {
  await open(page)
  await reveal(page, 't')
  const table = page.locator('#root table').first()
  await hover(page, page.locator('#root td').first())
  const first = await rect(page.locator('#root tr').first())
  const box = await rect(table)
  await page.mouse.move(Math.round(box.x - 8), Math.round(first.y + first.height))
  await settle(page)
  await expect(handle(page, 'insert-row')).toHaveCount(1)
  await handle(page, 'insert-row').click()
  await settle(page)
  expect((await call(page, 'rows')).length).toBe(3)
  // The new row may have scrolled the page: the table is measured again.
  const top = (await rect(table)).y
  const cell = await rect(page.locator('#root tr').first().locator('td').first())
  await hover(page, page.locator('#root td').first())
  await page.mouse.move(Math.round(cell.x + cell.width), Math.round(top - 8))
  await settle(page)
  await expect(handle(page, 'insert-column')).toHaveCount(1)
  await handle(page, 'insert-column').click()
  await settle(page)
  expect((await call(page, 'rows')).map((row) => row[1])).toEqual([3, 3, 3])
})

test('the context menu of a table runs its commands, and Shift+F10 opens it from the keys', async ({ page }) => {
  await open(page)
  await reveal(page, 't')
  await page.locator('#root td').first().click()
  await settle(page)
  await page.locator('#root td').first().click({ button: 'right' })
  const menu = page.locator('[role="menu"].ember-context-menu')
  await expect(menu).toHaveCount(1)
  for (const id of ['insert-row-above', 'insert-row-below', 'insert-column-left', 'delete-row', 'table-select']) {
    await expect(menu.locator(`[data-ember-menu-id="${id}"]`)).toHaveCount(1)
  }
  await menu.locator('[data-ember-menu-id="insert-row-below"]').click()
  await settle(page)
  expect((await call(page, 'rows')).length).toBe(3)
  await page.locator('#root td').first().click()
  await settle(page)
  await page.keyboard.press('Shift+F10')
  await expect(menu).toHaveCount(1)
  // The first entry that can be chosen has the focus: Cut cannot, with nothing selected.
  await expect(menu.locator(':focus')).toHaveCount(1)
  await page.keyboard.press('Escape')
  await expect(menu).toHaveCount(0)
  // With Shift the browser's own menu, with its spelling suggestions (D-WL273).
  await page.locator('#root td').first().click({ button: 'right', modifiers: ['Shift'] })
  await expect(menu).toHaveCount(0)
})

test('the handles follow the zoom', async ({ page }) => {
  await open(page, 1.5)
  await select(page, 'inline')
  const box = await rect(page.locator('[data-ember-picture-frame="inline"]'))
  expect(Math.round(box.width)).toBe(180)
  await drag(page, handle(page, 'resize-end'), 30, 0)
  expect((await call(page, 'picture', 'inline')).width).toBe(140)
})

test('on the continuous surface too: a click selects a picture, a corner resizes it, a row edge sets its height', async ({ page }) => {
  await open(page, 1, true)
  expect(await call(page, 'showsPages')).toBe(false)
  await reveal(page, 'inline')
  await img(page, 'inline').click()
  await settle(page)
  expect(await call(page, 'selection')).toBe('inline')
  await expect(page.locator('[data-ember-handle^="resize-"]')).toHaveCount(8)
  await drag(page, handle(page, 'resize-bottom-end'), 30, 0)
  let image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([141, 94])
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  image = await call(page, 'picture', 'inline')
  expect([image.width, image.height]).toEqual([120, 80])
  // A floating picture is no page's here: it is resized and turned as any, and not dragged (D-WL277).
  await select(page, 'float')
  await expect(page.locator('[data-ember-handle^="resize-"]')).toHaveCount(8)
  await reveal(page, 't')
  const row = page.locator('#root tr').first()
  const box = await rect(row)
  const x = Math.round(box.x + box.width / 3)
  const y = Math.round(box.y + box.height) - 1
  await page.mouse.move(x, y - 10)
  await page.mouse.move(x, y)
  await page.mouse.down()
  await page.mouse.move(x, y + 15, { steps: 2 })
  await page.mouse.move(x, y + 30, { steps: 2 })
  await page.mouse.up()
  await settle(page)
  const [first] = await call(page, 'rows')
  expect(Math.abs(first[0] - (box.height + 30))).toBeLessThanOrEqual(2)
})
