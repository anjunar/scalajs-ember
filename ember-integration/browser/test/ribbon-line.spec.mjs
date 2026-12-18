import { readFileSync } from 'node:fs'
import { test, expect } from '@playwright/test'

// RB4 of docs/RIBBON-PLAN.md: the single line, Auto and the ribbon's own menu, the mail ribbon of one tab with its chips,
// and a strip too narrow for its tabs (8.1 to 8.3, 6.4, F-RB23), in three engines. The classic ribbon is ribbon.spec.mjs.

const call = (page, name, ...args) => page.evaluate(([name, args]) => window.ribbon[name](...args), [name, args])
const ribbon = page => page.locator('.ember-ribbon')
const command = (page, id) => page.locator(`.ember-ribbon [data-command="${id}"]`).first()
const menu = (page, id) => page.locator(`.ember-ribbon [data-menu="${id}"]`).first()
const tab = (page, id) => page.locator(`.ember-ribbon [data-tab="${id}"][role="tab"]`)
const chip = (page, id) => page.locator(`.ember-ribbon [data-chip="${id}"]`)
const popup = page => page.locator('.ember-ribbon [popover]:popover-open:not([role="tooltip"])')
const surface = '.ember-document-editor__surface:not(.ember-page-measure)'
const inDocument = page => page.evaluate(s => document.querySelector(s).contains(document.activeElement), surface)
const height = async page => (await ribbon(page).boundingBox()).height

async function open(page, { width = 1500, height = 800, query = '' } = {}) {
  await page.setViewportSize({ width, height })
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await page.goto(`/ribbon${query}`)
  await page.waitForFunction(() => window.ready === true)
  expect(await page.evaluate(() => window.mountError)).toBe('')
  // Narrow, the editor's page is wider than the window. Firefox driven over BiDi scrolls such a page to
  // put the middle of what is clicked in the middle of the window, also where it is in sight, and the
  // late scroll event closes the popup that the click has just opened (F-RB26, F-RB33): the page does
  // not scroll sideways here.
  await page.evaluate(() => { document.getElementById('root').style.overflowX = 'clip' })
  await page.evaluate(() => document.fonts.ready)
  return errors
}

// The size the ribbon follows is seen in the next frame.
const settle = page => page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(done)))))
async function resize(page, width, height = 800) {
  await page.setViewportSize({ width, height })
  await settle(page)
}

test.afterEach(async ({ page }) => page.evaluate(() => window.ribbon?.dispose()).catch(() => {}))

// The golden lists of what each control of a line is and its name, which the JavaFX ribbon's tests walk too.
const golden = name => new Map(
  readFileSync(new URL(`../../../ember-ribbon-core/src/test/golden/${name}`, import.meta.url), 'utf8')
    .split(/^# /m)
    .slice(1)
    .map(part => {
      const [name, ...lines] = part.trim().split(/\r?\n/)
      return [name.trim(), lines]
    })
)

// What a control is, in the golden list's words, from its role and states as a screen reader gets them.
const said = element => {
  const role = element.getAttribute('role')
  const kind = element.matches('input') ? { combobox: 'field', spinbutton: 'stepper' }[role]
    : { radio: 'option', checkbox: 'check', combobox: 'list', listbox: 'gallery', tab: 'tab' }[role]
      ?? (![null, 'dialog'].includes(element.getAttribute('aria-haspopup')) ? 'menu button' : element.hasAttribute('aria-pressed') ? 'toggle' : 'button')
  const name = element.getAttribute('aria-label') ?? element.textContent.replaceAll('­', '').trim()
  return `${kind} ${name}${element.getAttribute('aria-disabled') === 'true' ? ' (unavailable)' : ''}`
}

// From every control found in all four directions, as one who looks for a control; what was met, in the page's order.
async function walk(page, enter) {
  const focused = () => page.evaluate(() => {
    const element = document.activeElement
    if (element.getAttribute('role') === 'tab' || !element.closest('.ember-ribbon__groups')) return null
    window.met ??= new Map()
    if (window.met.has(element)) return null
    window.met.set(element, window.met.size)
    return window.met.size - 1
  })
  await page.evaluate(() => { window.met = new Map() })
  await enter()
  const queue = [await focused()]
  while (queue.length > 0) {
    const from = queue.shift()
    for (const key of ['ArrowRight', 'ArrowDown', 'ArrowLeft', 'ArrowUp']) {
      await page.evaluate(at => [...window.met.keys()][at].focus(), from)
      await page.keyboard.press(key)
      // Down on a control that opens something opens it: there is nothing under a control of the line.
      if (key === 'ArrowDown' && await popup(page).count() > 0) await page.keyboard.press('Escape')
      const found = await focused()
      if (found !== null) queue.push(found)
    }
  }
  return page.evaluate(source => {
    const said = eval(source)
    return [...window.met.keys()]
      .sort((a, b) => a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING ? -1 : 1)
      .map(said)
  }, `(${said})`)
}

// The line as the page has it: each group with the ids of what it shows, its arrow among them, in the page's order.
const shownLine = page => page.evaluate(() =>
  [...document.querySelectorAll('.ember-ribbon__groups > .ember-ribbon__set')].map(set => ({
    group: set.dataset.group ?? 'quick',
    ids: [...set.children].map(child => {
      const own = child.matches('[data-command], [data-menu]') ? child : child.querySelector('[data-command], [data-menu]')
      return own.dataset.command ?? own.dataset.menu
    }),
  })))

// What the line takes of its row, in pixels: the groups with what follows each, the chips and the overflow.
const usedLine = page => page.evaluate(() => {
  const outer = element => {
    const style = getComputedStyle(element)
    return element.getBoundingClientRect().width + parseFloat(style.marginLeft) + parseFloat(style.marginRight)
  }
  const row = document.querySelector('.ember-ribbon__groups')
  return [...row.children].filter(child => !child.classList.contains('ember-ribbon__space')).reduce((sum, child) => sum + outer(child), 0)
})

// What the page shows is what the solver says, drawn as the definition has it, and it fits.
async function expectLine(page, where) {
  const [groups, line, solved] = [await call(page, 'groups'), await call(page, 'line'), await call(page, 'lineSolved')]
  expect(line, where).toEqual(solved)
  const expected = []
  for (const [at, group] of groups.entries()) {
    if (line[at] === 0) continue
    const ids = await call(page, 'lineOf', group, line[at])
    expected.push({ group, ids: await call(page, 'lineMore', group, line[at]) ? [...ids, `group:${group}`] : ids })
  }
  expect((await shownLine(page)).filter(set => set.group !== 'quick'), where).toEqual(expected)
  await expect(menu(page, 'ribbon-overflow'), where).toHaveCount(line.includes(0) ? 1 : 0)
  const [room, counted] = await call(page, 'lineWidths')
  const used = await usedLine(page)
  // The overflow's room is kept whether its button shows or not.
  const kept = line.includes(0) ? 0 : 34
  expect(Math.abs(used + kept - counted), `${where}: ${used} drawn, ${counted} counted`).toBeLessThan(1)
  // It fits wherever more than the first group's first control would.
  if (line.some((count, at) => count > 1 || (at > 0 && count > 0))) expect(counted, where).toBeLessThanOrEqual(room + 0.01)
  expect(await page.locator('.ember-ribbon__groups').evaluate(row => row.scrollWidth <= row.clientWidth), where).toBe(true)
  return line
}

// ---------------------------------------------------------------------------------------------------------------------
// Auto, and the ribbon's own menu (8.1)
// ---------------------------------------------------------------------------------------------------------------------

test('by itself the ribbon is classic from 960 px of its own width, and the single line below', async ({ page }) => {
  const errors = await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  expect(await call(page, 'mode')).toBe('classic')
  await expect(ribbon(page)).toHaveAttribute('data-mode', 'classic')
  expect(await height(page)).toBe(146)
  await resize(page, 960)
  expect(await call(page, 'mode')).toBe('classic')
  await resize(page, 959)
  expect(await call(page, 'mode')).toBe('single-line')
  await expect(ribbon(page)).toHaveAttribute('data-mode', 'single-line')
  // The strip and one row: 36 and 44 px.
  expect(await height(page)).toBe(80)
  await expect(ribbon(page).getByRole('tab', { selected: true })).toHaveText('Start')
  await expect(ribbon(page).getByRole('toolbar', { name: 'Start', exact: true })).toBeVisible()
  await expect(ribbon(page).getByRole('group', { name: 'Schriftart' })).toBeVisible()
  // One Tab stop in the strip and one in the line, and the document has the focus and its selection still.
  expect(await page.locator('.ember-ribbon [tabindex="0"]').count()).toBe(2)
  expect(await inDocument(page)).toBe(true)
  expect(await page.evaluate(() => document.getSelection().toString())).toBe('Ein')
  await resize(page, 1280)
  expect(await call(page, 'mode')).toBe('classic')
  expect(await height(page)).toBe(146)
  // The width is the ribbon's own, not the window's: an editor may be a column of a page.
  await page.evaluate(() => { document.getElementById('root').style.width = '720px' })
  await settle(page)
  expect(await call(page, 'mode')).toBe('single-line')
  await page.evaluate(() => { document.getElementById('root').style.width = '' })
  await settle(page)
  expect(await call(page, 'mode')).toBe('classic')
  // Nothing of it is the application's to remember: the user chose nothing.
  expect(await call(page, 'states')).toBe(0)
  expect(errors).toEqual([])
})

test('the control that has the focus keeps it when the ribbon changes its look', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await page.keyboard.press('Control+F6')
  await command(page, 'italic').focus()
  await resize(page, 800)
  expect(await call(page, 'mode')).toBe('single-line')
  await expect(command(page, 'italic')).toBeFocused()
  await resize(page, 1500)
  await expect(command(page, 'italic')).toBeFocused()
  // What the line folds away gives the focus to what it is folded into.
  await command(page, 'strike').focus()
  await resize(page, 800)
  await expect(menu(page, 'group:font')).toBeFocused()
})

test('the ribbon\'s menu chooses classic, the single line or by the width, and it is remembered', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const entry = id => popup(page).locator(`[data-command="${id}"]`)
  const button = menu(page, 'ribbon-menu')
  await expect(button).toHaveAttribute('aria-haspopup', 'menu')
  await expect(button).toHaveAttribute('aria-label', 'Menüband-Anzeigeoptionen')
  await button.click()
  await expect(popup(page).getByRole('menuitemradio')).toHaveText(['Automatisch', 'Klassisches Menüband', 'Einzeiliges Menüband'])
  await expect(entry('ribbon-mode:auto')).toHaveAttribute('aria-checked', 'true')
  await expect(popup(page).getByRole('menuitemcheckbox')).toHaveText(['Nur Registerkarten anzeigenStrg+F1'])
  await expect(entry('ribbon-collapse')).toHaveAttribute('aria-checked', 'false')
  expect(await inDocument(page)).toBe(true)
  await entry('ribbon-mode:single-line').click()
  await expect(popup(page)).toHaveCount(0)
  expect(await call(page, 'mode')).toBe('single-line')
  expect(await height(page)).toBe(80)
  expect(await inDocument(page)).toBe(true)
  expect(await call(page, 'remembered')).toContain('mode=single-line')
  await button.click()
  await expect(entry('ribbon-mode:single-line')).toHaveAttribute('aria-checked', 'true')
  await entry('ribbon-mode:classic').click()
  expect(await call(page, 'mode')).toBe('classic')
  // What the user chose holds at every width.
  await resize(page, 700)
  expect(await call(page, 'mode')).toBe('classic')
  expect(await height(page)).toBe(146)
  expect(await call(page, 'remembered')).toContain('mode=classic')
  // With the keyboard: M of the first level, the focus on what is chosen, and back into the document.
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('m')
  await expect(entry('ribbon-mode:classic')).toBeFocused()
  await page.keyboard.press('ArrowUp')
  await expect(entry('ribbon-mode:auto')).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(popup(page)).toHaveCount(0)
  expect(await inDocument(page)).toBe(true)
  expect(await call(page, 'mode')).toBe('single-line')
  expect(await call(page, 'remembered')).not.toContain('mode=')
  await resize(page, 1500)
  expect(await call(page, 'mode')).toBe('classic')
  // Only the tabs, from the same menu.
  await button.click()
  await entry('ribbon-collapse').click()
  expect(await call(page, 'collapsed')).toBe(true)
  await expect(page.locator('.ember-ribbon__panel')).toBeHidden()
  await button.click()
  await expect(entry('ribbon-collapse')).toHaveAttribute('aria-checked', 'true')
  await entry('ribbon-collapse').click()
  expect(await call(page, 'collapsed')).toBe(false)
  await expect(page.locator('.ember-ribbon__panel')).toBeVisible()
})

test('a mode the application fixed is not the user\'s to choose, nor the width\'s', async ({ page }) => {
  await open(page, { width: 700, query: '?mode=classic' })
  expect(await call(page, 'mode')).toBe('classic')
  await menu(page, 'ribbon-menu').click()
  await expect(popup(page).getByRole('menuitemradio')).toHaveCount(0)
  await expect(popup(page).getByRole('menuitemcheckbox')).toHaveCount(1)
  await page.keyboard.press('Escape')
  await call(page, 'dispose')
  await open(page, { width: 1500, query: '?mode=single-line' })
  expect(await call(page, 'mode')).toBe('single-line')
  expect(await height(page)).toBe(80)
  await menu(page, 'ribbon-menu').click()
  await expect(popup(page).getByRole('menuitemradio')).toHaveCount(0)
})

test('the ribbon that leaves its tabs alone shows the line over the document until a command ran', async ({ page }) => {
  await open(page, { width: 800 })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const panel = page.locator('.ember-ribbon__panel')
  const top = () => page.evaluate(s => document.querySelector(s).getBoundingClientRect().top, surface)
  const before = await top()
  await page.keyboard.press('Control+F1')
  expect(await call(page, 'collapsed')).toBe(true)
  await expect(panel).toBeHidden()
  expect(before - await top()).toBe(44)
  const moved = await top()
  await tab(page, 'home').click()
  await expect(panel).toBeVisible()
  expect(await top()).toBe(moved)
  await expectLine(page, 'over the document')
  await command(page, 'bold').click()
  await expect(panel).toBeHidden()
  await page.keyboard.press('Control+F1')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
})

// ---------------------------------------------------------------------------------------------------------------------
// The single line (8.2)
// ---------------------------------------------------------------------------------------------------------------------

test('the line shows what the solver says for the measured widths, at every width and on every tab', async ({ page }, testInfo) => {
  test.setTimeout(240_000)
  const errors = await open(page, { query: '?mode=single-line' })
  const measured = []
  const follow = async id => {
    await resize(page, 1500)
    await call(page, 'selectTab', id)
    const all = await expectLine(page, `${id} 1500`)
    // For the plan: from which width on the line shows all that its groups keep, and from which none overflows.
    const from = await page.evaluate(() => {
      const widths = Array.from({ length: 1300 }, (_, at) => 300 + at)
      const full = window.ribbon.lineSolved(100000).join()
      const first = holds => widths.find(width => holds(window.ribbon.lineSolved(width - 16)))
      return [first(line => line.join() === full), first(line => !line.includes(0))]
    })
    const widths = (await call(page, 'lineMeasured')).map(group => group.map(width => Math.round(width)).join('/'))
    measured.push(`${id}: all of ${all.join(' ')} from ${from[0]}, no overflow from ${from[1]}; ${widths.join(' ')}`)
    let wider = all
    for (const width of [1280, 1024, 959, 880, 800, 720, 640, 560, 480, 400, 320]) {
      await resize(page, width)
      const line = await expectLine(page, `${id} ${width}`)
      // A narrower width shows no group more, and the first group stays.
      line.forEach((count, at) => expect(count, `${id} ${width} group ${at}`).toBeLessThanOrEqual(wider[at]))
      expect(line[0], `${id} ${width}`).toBeGreaterThan(0)
      // Whole groups go only when every group is down to one control, the last ones first.
      if (line.includes(0)) {
        expect(Math.max(...line), `${id} ${width}`).toBeLessThanOrEqual(1)
        expect(line.slice(line.indexOf(0)).every(count => count === 0), `${id} ${width}`).toBe(true)
      }
      expect(await height(page), `${id} ${width}`).toBe(80)
      wider = line
    }
  }
  for (const id of await call(page, 'tabs')) await follow(id)
  // The contextual tabs, each while its context holds (6.2).
  await resize(page, 1500)
  await call(page, 'focus')
  await call(page, 'caretInTable')
  await follow('table')
  await resize(page, 1500)
  await call(page, 'selectPicture')
  await follow('picture')
  await resize(page, 1500)
  await call(page, 'caret', 0, 0)
  await call(page, 'selectTab', 'insert')
  await command(page, 'header').click()
  await follow('header-footer')
  testInfo.annotations.push({ type: 'line', description: measured.join('\n') })
  if (process.env.EMBER_RIBBON_WIDTHS) console.log(`${testInfo.project.name}\n${measured.join('\n')}`)
  expect(errors).toEqual([])
})

test('Home in one line at 1024 and at 700 px is the line of the plan', async ({ page }) => {
  await open(page, { width: 1024, query: '?mode=single-line' })
  // Paste and the format painter; family, size, bold, italic, underline, highlight, text colour; bullets, numbering,
  // alignment; the style list; find and replace: 14 controls, each group but the styles with its arrow.
  expect(await shownLine(page)).toEqual([
    { group: 'clipboard', ids: ['paste', 'format-painter', 'group:clipboard'] },
    { group: 'font', ids: ['font-family', 'font-size', 'bold', 'italic', 'underline', 'highlight', 'text-color', 'group:font'] },
    { group: 'paragraph', ids: ['bullets', 'numbering', 'alignment', 'group:paragraph'] },
    { group: 'styles', ids: ['style'] },
    { group: 'editing', ids: ['find-replace', 'group:editing'] },
  ])
  // At 700 px the font group has given up highlight, text colour and the family, in that order: 11 controls.
  await resize(page, 700)
  expect((await shownLine(page))[1]).toEqual({ group: 'font', ids: ['font-size', 'bold', 'italic', 'underline', 'group:font'] })
  expect(await call(page, 'line')).toEqual([2, 4, 3, 1, 1])
  // The line's measures (12.3): a control of 30 px in a row of 44, its drawing 20 px; a field 28 px high.
  const box = async locator => { const { width, height } = await locator.boundingBox(); return [width, height] }
  expect(await box(command(page, 'bold'))).toEqual([30, 30])
  expect(await box(command(page, 'bold').locator('svg'))).toEqual([20, 20])
  expect(await box(page.locator('.ember-ribbon__set .ember-ribbon__split').first())).toEqual([44, 30])
  expect(await box(menu(page, 'alignment'))).toEqual([44, 30])
  expect(await box(menu(page, 'group:font'))).toEqual([16, 30])
  expect(await box(page.locator('.ember-ribbon__set .ember-ribbon__field').first())).toEqual([52, 28])
  expect(await box(menu(page, 'style'))).toEqual([132, 28])
  expect((await page.locator('.ember-ribbon__panel').boundingBox()).height).toBe(44)
})

test('every control of every tab\'s line is met with the arrow keys, and is what the golden list says', async ({ page }) => {
  test.setTimeout(180_000)
  const errors = await open(page, { query: '?mode=single-line' })
  const list = golden('word-ribbon-line.de.txt')
  const visited = []
  const visit = async id => {
    await call(page, 'selectTab', id)
    const met = await walk(page, async () => {
      await tab(page, await call(page, 'selectedTab')).focus()
      await page.keyboard.press('ArrowDown')
    })
    expect(met, id).toEqual(list.get(id))
    visited.push(id)
  }
  for (const id of await call(page, 'tabs')) await visit(id)
  await call(page, 'focus')
  await call(page, 'caretInTable')
  await visit('table')
  await call(page, 'focus')
  await call(page, 'selectPicture')
  await visit('picture')
  await call(page, 'focus')
  await call(page, 'caret', 0, 0)
  await call(page, 'selectTab', 'insert')
  await command(page, 'header').click()
  await visit('header-footer')
  expect(visited.sort()).toEqual([...list.keys()].sort())
  expect(errors).toEqual([])
})

test('a group\'s arrow opens the whole group, and a click in it leaves the focus in the document', async ({ page }) => {
  await open(page, { width: 700 })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const arrow = menu(page, 'group:font')
  await expect(arrow).toHaveAttribute('aria-label', 'Schriftart: alle Befehle')
  await expect(arrow).toHaveAttribute('aria-expanded', 'false')
  await arrow.click()
  await expect(popup(page)).toHaveCount(1)
  await expect(arrow).toHaveAttribute('aria-expanded', 'true')
  expect(await inDocument(page)).toBe(true)
  // The group as the classic ribbon has it at its widest: every control, its name, its launcher.
  await expect(popup(page).getByRole('group', { name: 'Schriftart' })).toBeVisible()
  for (const id of ['font-family', 'font-size', 'grow-font', 'clear-formatting', 'bold', 'strike', 'subscript', 'highlight', 'font-dialog'])
    await expect(popup(page).locator(`[data-command="${id}"]`).first(), id).toBeVisible()
  await popup(page).locator('[data-command="strike"]').click()
  await expect(popup(page)).toHaveCount(0)
  expect(await inDocument(page)).toBe(true)
  expect(await page.evaluate(() => document.getSelection().toString())).toBe('Ein')
  await arrow.click()
  await expect(popup(page).locator('[data-command="strike"]')).toHaveAttribute('aria-pressed', 'true')
  // The arrow that opened it closes it.
  await arrow.click()
  await expect(popup(page)).toHaveCount(0)
  // What the line shows of the group and what its popup shows are one state.
  await command(page, 'bold').click()
  await arrow.click()
  await expect(popup(page).locator('[data-command="bold"]')).toHaveAttribute('aria-pressed', 'true')
  await page.mouse.click(350, 500)
  await expect(popup(page)).toHaveCount(0)
})

test('the arrow keys walk the line, open what opens, and Escape goes back a step at a time', async ({ page }) => {
  await open(page, { width: 700 })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  await page.keyboard.press('Control+F6')
  await expect(command(page, 'paste')).toBeFocused()
  await page.keyboard.press('ArrowRight')
  await expect(command(page, 'format-painter')).toBeFocused()
  await page.keyboard.press('ArrowRight')
  await expect(menu(page, 'group:clipboard')).toBeFocused()
  await page.keyboard.press('ArrowRight')
  await expect(command(page, 'font-size')).toBeFocused()
  // By group, to its first control; to the ends of the line.
  await page.keyboard.press('Control+ArrowRight')
  await expect(command(page, 'bullets')).toBeFocused()
  await page.keyboard.press('Control+ArrowLeft')
  await expect(command(page, 'font-size')).toBeFocused()
  await page.keyboard.press('End')
  await expect(menu(page, 'group:editing')).toBeFocused()
  await page.keyboard.press('Home')
  await expect(command(page, 'paste')).toBeFocused()
  // Up is the tab; Down from it comes back to the control used last.
  await page.keyboard.press('ArrowUp')
  await expect(tab(page, 'home')).toBeFocused()
  await page.keyboard.press('ArrowDown')
  await expect(command(page, 'paste')).toBeFocused()
  // There is nothing under a control of the line: Down opens what opens.
  await menu(page, 'group:font').focus()
  await page.keyboard.press('ArrowDown')
  await expect(popup(page)).toHaveCount(1)
  expect(await popup(page).evaluate(shown => shown.contains(document.activeElement))).toBe(true)
  await expect(popup(page).locator('input[data-command="font-family"]')).toBeFocused()
  // In the group the keys are the panel's: down to what stands under the field's middle, and along the row.
  await page.keyboard.press('ArrowDown')
  await expect(popup(page).locator('[data-command="underline"]')).toBeFocused()
  await page.keyboard.press('ArrowLeft')
  await expect(popup(page).locator('[data-command="italic"]')).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(popup(page)).toHaveCount(0)
  await expect(command(page, 'italic')).toHaveAttribute('aria-pressed', 'true')
  expect(await inDocument(page)).toBe(true)
  // Escape: the popup first, to what opened it; then the ribbon, to the document.
  await page.keyboard.press('Control+F6')
  await menu(page, 'group:font').focus()
  await page.keyboard.press('Alt+ArrowDown')
  await expect(popup(page)).toHaveCount(1)
  await page.keyboard.press('Escape')
  await expect(popup(page)).toHaveCount(0)
  await expect(menu(page, 'group:font')).toBeFocused()
  await page.keyboard.press('Escape')
  expect(await inDocument(page)).toBe(true)
  // The document's keys work from the line.
  await page.keyboard.press('Control+F6')
  await page.keyboard.press('ControlOrMeta+b')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
})

test('a choice of buttons is one button in the line that wears the current option, and the styles are a list', async ({ page }) => {
  // Wider than the sheet of paper: where the page scrolls sideways to keep a centred line's caret in sight, the
  // ribbon moves with it, and a popup closes when its control moves (10.1).
  await open(page, { width: 1100, query: '?mode=single-line' })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const alignment = menu(page, 'alignment')
  await expect(alignment).toHaveAttribute('aria-label', 'Ausrichtung')
  await expect(alignment).toHaveAttribute('aria-haspopup', 'menu')
  const drawing = () => alignment.locator('svg path').first().getAttribute('d')
  const left = await drawing()
  await alignment.click()
  await expect(popup(page).getByRole('menuitemradio')).toHaveText(['Linksbündig' + 'Strg+L', 'Zentriert' + 'Strg+E', 'Rechtsbündig' + 'Strg+R', 'Blocksatz' + 'Strg+J'])
  await expect(popup(page).locator('[data-command="alignment:0"]')).toHaveAttribute('aria-checked', 'true')
  await popup(page).locator('[data-command="alignment:1"]').click()
  await expect(popup(page)).toHaveCount(0)
  expect(await drawing()).not.toBe(left)
  expect(await inDocument(page)).toBe(true)
  await alignment.click()
  await expect(popup(page).locator('[data-command="alignment:1"]')).toHaveAttribute('aria-checked', 'true')
  await alignment.click()
  // The style list shows the paragraph's style and opens the gallery whole, with its previews.
  const style = menu(page, 'style')
  await expect(style).toHaveAttribute('role', 'combobox')
  await expect(style).toHaveText('Standard')
  await style.click()
  await expect(popup(page).getByRole('listbox', { name: 'Formatvorlage' })).toBeVisible()
  await expect(popup(page).getByRole('option', { selected: true })).toHaveAttribute('aria-label', 'Standard')
  await popup(page).getByRole('option', { name: 'Überschrift 1', exact: true }).click()
  await expect(popup(page)).toHaveCount(0)
  await expect(style).toHaveText('Überschrift 1')
  expect(await inDocument(page)).toBe(true)
  // A field of the line is a field: a click selects its text, Enter sets it and goes back.
  const size = command(page, 'font-size')
  await size.click()
  await expect(size).toBeFocused()
  await page.keyboard.type('18')
  await page.keyboard.press('Enter')
  expect(await inDocument(page)).toBe(true)
  await expect(size).toHaveValue('18')
  // A colour applies with its main part and opens its swatches with its arrow.
  await menu(page, 'text-color').click()
  await popup(page).locator('[data-colour="#af491f"]').click()
  expect(await call(page, 'json')).toContain('af491f')
})

test('what the line has no room for is behind the overflow, group by group under its name', async ({ page }) => {
  await open(page, { width: 430 })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const line = await expectLine(page, 'home 430')
  expect(line.at(-1)).toBe(0)
  const more = menu(page, 'ribbon-overflow')
  await expect(more).toHaveAttribute('aria-label', 'Weitere Befehle')
  await more.click()
  await expect(popup(page)).toHaveCount(1)
  expect(await inDocument(page)).toBe(true)
  const hidden = (await call(page, 'groups')).filter((_, at) => line[at] === 0)
  expect(await popup(page).locator('[data-group]').evaluateAll(groups => groups.map(group => group.dataset.group))).toEqual(hidden)
  await expect(popup(page).getByRole('group', { name: 'Bearbeiten' })).toBeVisible()
  await popup(page).locator('[data-command="select-all"]').click()
  await expect(popup(page)).toHaveCount(0)
  expect(await call(page, 'selected')).toBe('range')
  expect(await page.evaluate(() => document.getSelection().toString().length)).toBeGreaterThan(10)
  // With the keyboard it is the line's last stop, and its groups are walked as one.
  await resize(page, 360)
  const narrow = await expectLine(page, 'home 360')
  expect(narrow.filter(count => count === 0).length).toBeGreaterThan(1)
  await page.keyboard.press('Control+F6')
  await page.keyboard.press('End')
  await expect(more).toBeFocused()
  await page.keyboard.press('ArrowDown')
  await expect(popup(page)).toHaveCount(1)
  expect(await popup(page).evaluate(shown => shown.contains(document.activeElement))).toBe(true)
  const sections = await popup(page).locator('[data-group]').count()
  expect(sections).toBe(narrow.filter(count => count === 0).length)
  // Down goes on from one group into the next.
  const group = () => page.evaluate(() => document.activeElement.closest('[data-group]').dataset.group)
  const first = await group()
  for (let step = 0; step < 6 && await group() === first; step++) await page.keyboard.press('ArrowDown')
  expect(await group()).not.toBe(first)
  await page.keyboard.press('Escape')
  await expect(more).toBeFocused()
  // Wide enough, there is no such button: a button that opens nothing is not drawn.
  await resize(page, 900)
  await expect(more).toHaveCount(0)
})

test('key tips name the same control in the line: on it, on its group\'s arrow, or on the overflow', async ({ page }) => {
  await open(page, { width: 700 })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const text = await call(page, 'text')
  const tips = () => page.locator('.ember-ribbon [data-tip]').allTextContents()
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  expect(await call(page, 'keyTips')).toBe('controls')
  const shown = await tips()
  // What shows has its own tip; what a group folds away has its tips on the group's arrow.
  for (const tip of ['V', 'P', '1', '2', '3', 'SG', 'AU', 'N', 'F', 'SU']) expect(shown, tip).toContain(tip)
  expect(shown.some(tip => tip.split(' ').includes('SA')), 'the family, on the arrow').toBe(true)
  expect(shown.some(tip => tip.split(' ').includes('AL')), 'the alignments, on their button').toBe(true)
  await page.keyboard.press('1')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  expect(await inDocument(page)).toBe(true)
  // An option of the alignment: its button opens and the key goes on to the option, which the button wears then.
  const worn = () => menu(page, 'alignment').locator('svg path').first().getAttribute('d')
  const left = await worn()
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  await page.keyboard.press('a')
  await page.keyboard.press('z')
  await expect(popup(page)).toHaveCount(0)
  expect(await worn()).not.toBe(left)
  expect(await inDocument(page)).toBe(true)
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  await page.keyboard.press('a')
  await page.keyboard.press('l')
  expect(await worn()).toBe(left)
  // The family is behind the font group's arrow at this width: the group opens, and the field is being edited.
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  await page.keyboard.press('s')
  await page.keyboard.press('a')
  await expect(popup(page)).toHaveCount(1)
  await expect(popup(page).locator('input[data-command="font-family"]')).toBeFocused()
  await expect(popup(page).locator('input[data-command="font-family"]')).toHaveAttribute('data-state', 'edit')
  await page.keyboard.press('Escape')
  await page.keyboard.press('Escape')
  await page.keyboard.press('Escape')
  expect(await inDocument(page)).toBe(true)
  // In the overflow: the group that is there opens, and the key goes on to its control.
  await resize(page, 430)
  await expect(menu(page, 'ribbon-overflow')).toHaveCount(1)
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  await page.keyboard.press('a')
  await page.keyboard.press('m')
  await expect(popup(page)).toHaveCount(0)
  expect(await call(page, 'selected')).toBe('range')
  expect(await page.evaluate(() => document.getSelection().toString().length)).toBeGreaterThan(10)
  expect(await call(page, 'text')).toBe(text)
})

// ---------------------------------------------------------------------------------------------------------------------
// The mail ribbon: one tab, no strip (6.4, 8.3)
// ---------------------------------------------------------------------------------------------------------------------

test('the mail ribbon is one line without a strip, and at 700 px the line of the design', async ({ page }) => {
  const errors = await open(page, { width: 700, query: '?base=mail' })
  await expect(ribbon(page)).toHaveAttribute('data-mode', 'single-line')
  await expect(ribbon(page)).toHaveAttribute('data-strip', 'false')
  await expect(page.locator('.ember-ribbon__strip')).toHaveCount(0)
  await expect(ribbon(page).getByRole('tab')).toHaveCount(0)
  await expect(ribbon(page).getByRole('tabpanel')).toHaveCount(0)
  await expect(ribbon(page).getByRole('toolbar', { name: 'Nachricht' })).toBeVisible()
  // No higher than a toolbar's row (6.4).
  expect(await height(page)).toBe(44)
  // The quick access items lead the line; then what the design's board has at this width.
  expect(await shownLine(page)).toEqual([
    { group: 'quick', ids: ['undo', 'redo'] },
    { group: 'styles', ids: ['style'] },
    { group: 'font', ids: ['bold', 'italic', 'underline', 'group:font'] },
    { group: 'paragraph', ids: ['bullets', 'numbering', 'alignment', 'group:paragraph'] },
    { group: 'insert', ids: ['link', 'picture', 'table-grid', 'group:insert'] },
  ])
  await expect(ribbon(page).getByRole('group', { name: 'Schnellzugriff' })).toBeVisible()
  await expectLine(page, 'mail 700')
  // One Tab stop: the line's.
  expect(await page.locator('.ember-ribbon [tabindex="0"]').count()).toBe(1)
  // Nothing is on a tab More, and nothing is lost: what a mail seldom needs is hidden on purpose.
  expect(await call(page, 'tabs')).toEqual(['mail'])
  // Wide, it shows all that its groups keep, and is the line still: one tab has no classic ribbon.
  await resize(page, 1100)
  expect((await shownLine(page)).map(set => set.ids.length)).toEqual([2, 1, 8, 4, 4])
  await resize(page, 1700)
  expect(await call(page, 'mode')).toBe('single-line')
  expect(await height(page)).toBe(44)
  // Narrow, groups go behind the overflow as in any line.
  for (const width of [640, 560, 480, 400, 320]) {
    await resize(page, width)
    await expectLine(page, `mail ${width}`)
    expect(await height(page)).toBe(44)
  }
  await expect(menu(page, 'ribbon-overflow')).toHaveCount(1)
  expect(errors).toEqual([])
})

test('every control of the mail ribbon\'s line is met with the arrow keys, and is what the golden list says', async ({ page }) => {
  await open(page, { width: 1100, query: '?base=mail' })
  await call(page, 'focus')
  const list = golden('mail-ribbon-line.de.txt')
  expect(await walk(page, async () => { await page.keyboard.press('Control+F6') })).toEqual(list.get('mail'))
})

test('without a strip the keyboard enters the line, and its key tips are one level', async ({ page }) => {
  await open(page, { width: 900, query: '?base=mail' })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  await page.keyboard.press('Alt+F10')
  await expect(command(page, 'undo')).toBeFocused()
  expect(await call(page, 'keyTips')).toBe('controls')
  const shown = await page.locator('.ember-ribbon [data-tip]').allTextContents()
  // The quick access items have their digits beside the controls' letters.
  expect(shown.slice(0, 2)).toEqual(['1', '2'])
  expect(shown.length).toBeGreaterThan(10)
  expect(new Set(shown).size).toBe(shown.length)
  const bold = await page.evaluate(() => {
    const tips = [...document.querySelectorAll('.ember-ribbon [data-tip]')]
    const box = document.querySelector('.ember-ribbon [data-command="bold"]').getBoundingClientRect()
    return tips.find(tip => { const at = tip.getBoundingClientRect(); return at.left >= box.left - 1 && at.right <= box.right + 1 }).dataset.tip
  })
  for (const key of bold.toLowerCase()) await page.keyboard.press(key)
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  expect(await inDocument(page)).toBe(true)
  // Escape leaves from the one level there is.
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('Escape')
  expect(await call(page, 'keyTips')).toBe('idle')
  expect(await inDocument(page)).toBe(true)
  // The arrow keys: the quick access is the line's first group, and there is nothing above the line.
  await page.keyboard.press('Control+F6')
  await page.keyboard.press('Home')
  await expect(command(page, 'undo')).toBeFocused()
  await page.keyboard.press('ArrowUp')
  await expect(command(page, 'undo')).toBeFocused()
  await page.keyboard.press('Control+ArrowRight')
  await expect(menu(page, 'style')).toBeFocused()
  await page.keyboard.press('Control+ArrowLeft')
  await expect(command(page, 'undo')).toBeFocused()
  await page.keyboard.press('Escape')
  // Ctrl+F1 has no tabs to leave alone here: the key is not the ribbon's.
  const cancelled = await page.evaluate(() => {
    const event = new KeyboardEvent('keydown', { key: 'F1', ctrlKey: true, bubbles: true, cancelable: true })
    document.activeElement.dispatchEvent(event)
    return event.defaultPrevented
  })
  expect(cancelled).toBe(false)
  expect(await call(page, 'collapsed')).toBe(false)
  expect(await height(page)).toBe(44)
})

// The ribbon's accent where it stands, as the browser computes it.
const accent = page => ribbon(page).evaluate(element => {
  const probe = element.appendChild(document.createElement('span'))
  probe.style.color = 'var(--ember-ribbon-accent)'
  const colour = getComputedStyle(probe).color
  probe.remove()
  return colour
})

test('in a ribbon without a strip a context is a chip at the end of the line that opens its tab\'s groups', async ({ page }) => {
  const errors = await open(page, { width: 900, query: '?base=mail' })
  await call(page, 'focus')
  await call(page, 'caret', 0, 0)
  const live = page.locator('.ember-ribbon [role="status"]')
  await live.evaluate(region => {
    window.said = []
    new MutationObserver(() => { if (region.textContent !== '') window.said.push(region.textContent) })
      .observe(region, { childList: true, characterData: true, subtree: true })
  })
  const before = await shownLine(page)
  expect(await call(page, 'chips')).toEqual([])
  await call(page, 'caretInTable')
  const table = chip(page, 'table')
  await expect(table).toBeVisible()
  await expect(table).toHaveText('Tabelle')
  await expect(table).toHaveAttribute('aria-expanded', 'false')
  expect(await call(page, 'chips')).toEqual(['table'])
  // It is said once, as commands: there is no tab to speak of.
  await expect.poll(() => page.evaluate(() => window.said)).toEqual(['Tabelle: Befehle verfügbar'])
  // In the accent, at the end of the line, which keeps its height; the line makes room for it by the solver's rule.
  expect(await table.evaluate(element => getComputedStyle(element).color)).toBe(await accent(page))
  expect(await height(page)).toBe(44)
  await expectLine(page, 'with the chip')
  const [last, at] = [await page.locator('.ember-ribbon__groups > .ember-ribbon__set').last().boundingBox(), await table.boundingBox()]
  expect(at.x).toBeGreaterThanOrEqual(last.x + last.width)
  // It opens the tab's groups, each under its name, and a click leaves the focus where it is.
  await table.click()
  await expect(popup(page)).toHaveCount(1)
  await expect(table).toHaveAttribute('aria-expanded', 'true')
  expect(await inDocument(page)).toBe(true)
  expect(await popup(page).locator('[data-group]').evaluateAll(groups => groups.map(group => group.dataset.group)))
    .toEqual(['table-format', 'rows-columns', 'merge', 'cell-alignment', 'table-props'])
  await popup(page).locator('[data-command="insert-row-below"]').click()
  await expect(popup(page)).toHaveCount(0)
  expect(await call(page, 'shapes')).toContain('3x2')
  expect(await inDocument(page)).toBe(true)
  // The caret moves on in the table: the chip stays, and nothing more is said.
  await page.keyboard.press('Tab')
  await call(page, 'refresh', 3)
  await expect(table).toBeVisible()
  expect(await page.evaluate(() => window.said)).toHaveLength(1)
  // Out of the table the chip goes, and the line is what it was.
  await call(page, 'caret', 0, 0)
  await expect(table).toHaveCount(0)
  expect(await shownLine(page)).toEqual(before)
  // A picture: a click selects it and its chip comes; a double click opens the chip, the focus where it was.
  const picture = page.locator(`${surface} img[alt="Ein Bild"]`)
  await picture.click()
  await expect(chip(page, 'picture')).toBeVisible()
  await expect(popup(page)).toHaveCount(0)
  await picture.evaluate(image => image.dispatchEvent(new MouseEvent('dblclick', { bubbles: true })))
  await expect(popup(page)).toHaveCount(1)
  await expect(popup(page).locator('[data-command="alt-text"]')).toBeVisible()
  expect(await call(page, 'selected')).toBe('picture')
  await page.keyboard.press('Escape')
  await expect(popup(page)).toHaveCount(0)
  // A chip that goes takes its popup with it.
  await chip(page, 'picture').click()
  await expect(popup(page)).toHaveCount(1)
  await call(page, 'caret', 0, 0)
  await expect(popup(page)).toHaveCount(0)
  await expect(chip(page, 'picture')).toHaveCount(0)
  expect(errors).toEqual([])
})

test('a chip is a stop of the line and has its key tip; its popup has the keyboard\'s focus then', async ({ page }) => {
  await open(page, { width: 900, query: '?base=mail' })
  await call(page, 'focus')
  await call(page, 'caretInTable')
  const table = chip(page, 'table')
  await expect(table).toBeVisible()
  await page.keyboard.press('Control+F6')
  await page.keyboard.press('End')
  await expect(table).toBeFocused()
  await page.keyboard.press('ArrowDown')
  await expect(popup(page)).toHaveCount(1)
  expect(await popup(page).evaluate(shown => shown.contains(document.activeElement))).toBe(true)
  await page.keyboard.press('Escape')
  await expect(table).toBeFocused()
  await page.keyboard.press('Escape')
  expect(await inDocument(page)).toBe(true)
  // By its key tip, which is its name's letter.
  await page.keyboard.press('Alt+F10')
  const tip = await page.evaluate(() => {
    const box = document.querySelector('.ember-ribbon [data-chip="table"]').getBoundingClientRect()
    return [...document.querySelectorAll('.ember-ribbon [data-tip]')]
      .find(tip => { const at = tip.getBoundingClientRect(); return at.left >= box.left - 1 && at.right <= box.right + 1 }).dataset.tip
  })
  expect(tip).toMatch(/^T/)
  for (const key of tip.toLowerCase()) await page.keyboard.press(key)
  await expect(popup(page)).toHaveCount(1)
  expect(await popup(page).evaluate(shown => shown.contains(document.activeElement))).toBe(true)
  // A command run there with the keyboard gives the focus back to the document.
  const rows = (await call(page, 'shapes'))[0]
  await popup(page).locator('[data-command="insert-row-below"]').focus()
  await page.keyboard.press('Enter')
  await expect(popup(page)).toHaveCount(0)
  expect((await call(page, 'shapes'))[0]).not.toBe(rows)
  expect(await inDocument(page)).toBe(true)
})

// ---------------------------------------------------------------------------------------------------------------------
// A strip too narrow for its tabs (F-RB23)
// ---------------------------------------------------------------------------------------------------------------------

test('a strip too narrow for its tabs says at each end that tabs are out of sight, and scrolls there', async ({ page }) => {
  await open(page, { width: 430 })
  const strip = page.locator('.ember-ribbon__tabs')
  const [earlier, later] = [page.locator('.ember-ribbon__more-tabs[data-side="start"]'), page.locator('.ember-ribbon__more-tabs[data-side="end"]')]
  expect(await strip.evaluate(tabs => tabs.scrollWidth > tabs.clientWidth)).toBe(true)
  await expect(later).toBeVisible()
  await expect(later).toHaveAttribute('aria-label', 'Weitere Registerkarten')
  await expect(earlier).toHaveAttribute('aria-label', 'Vorherige Registerkarten')
  // The selected tab is in sight, and no button lies over it.
  const clear = async id => {
    const box = await tab(page, id).boundingBox()
    for (const button of [earlier, later]) {
      if (!await button.isVisible()) continue
      const over = await button.boundingBox()
      expect(box.x + box.width <= over.x + 0.5 || box.x >= over.x + over.width - 0.5, `${id} under a button`).toBe(true)
    }
    const around = await strip.boundingBox()
    expect(box.x >= around.x - 0.5 && box.x + box.width <= around.x + around.width + 0.5, `${id} in sight`).toBe(true)
  }
  await clear('home')
  // To the end: the button there goes, the one at the start is there; and back.
  for (let step = 0; step < 8 && await later.isVisible(); step++) {
    await later.click()
    await settle(page)
  }
  await expect(later).toBeHidden()
  await expect(earlier).toBeVisible()
  expect(await strip.evaluate(tabs => Math.abs(tabs.scrollLeft - (tabs.scrollWidth - tabs.clientWidth)) < 2)).toBe(true)
  const last = (await call(page, 'tabs')).at(-1)
  await tab(page, last).click()
  expect(await call(page, 'selectedTab')).toBe(last)
  await clear(last)
  for (let step = 0; step < 8 && await earlier.isVisible(); step++) {
    await earlier.click()
    await settle(page)
  }
  await expect(earlier).toBeHidden()
  expect(await strip.evaluate(tabs => tabs.scrollLeft)).toBe(0)
  // A press on a button takes no focus, and the keyboard does not stop on one: the arrow keys walk the tabs.
  await call(page, 'focus')
  await later.click()
  expect(await inDocument(page)).toBe(true)
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('End')
  await expect(menu(page, 'ribbon-menu')).toBeFocused()
  await page.keyboard.press('ArrowLeft')
  await expect(tab(page, last)).toBeFocused()
  await clear(last)
  await page.keyboard.press('Home')
  await expect(command(page, 'undo')).toBeFocused()
  await page.keyboard.press('Escape')
  // A tab that appears is brought into sight, clear of the buttons.
  await call(page, 'selectTab', 'home')
  await call(page, 'focus')
  await call(page, 'caretInTable')
  await expect(tab(page, 'table')).toBeVisible()
  await clear('table')
  // Wide enough for its tabs the strip has no such button.
  await resize(page, 1500)
  await expect(earlier).toBeHidden()
  await expect(later).toBeHidden()
})

// ---------------------------------------------------------------------------------------------------------------------
// Popups, and the page around the ribbon
// ---------------------------------------------------------------------------------------------------------------------

test('no popup of the line leaves the viewport, at any of its corners, nor covers what opened it', async ({ page }) => {
  test.setTimeout(90_000)
  await open(page, { width: 900, height: 620 })
  const places = [
    'left: 0; top: 0; width: 420px',
    'right: 0; top: 0; width: 420px',
    'left: 0; bottom: 0; width: 420px; height: 200px',
    'right: 0; bottom: 0; width: 420px; height: 200px',
    'left: 0; top: 0; width: 900px',
  ]
  for (const place of places) {
    // Clipped, and no box that a driver could scroll to bring a control to its middle: a scroll of what the ribbon
    // sits in closes its popups (10.1).
    await page.evaluate(place => { document.getElementById('root').style = `position: fixed; overflow: clip; ${place}` }, place)
    for (const [id, openers] of [['home', ['group:clipboard', 'group:font', 'ribbon-overflow', 'style', 'alignment', 'paste', 'ribbon-menu']], ['insert', ['table-grid', 'picture', 'ribbon-overflow']], ['layout', ['group:page-setup', 'ribbon-overflow']]]) {
      await call(page, 'selectTab', id)
      await resize(page, 900, 620)
      expect(await call(page, 'mode')).toBe('single-line')
      for (const opener of openers) {
        const button = menu(page, opener)
        if (await button.count() === 0 || !await button.isVisible()) continue
        await button.click()
        await expect(popup(page), `${opener} ${place}`).toHaveCount(1)
        const at = await page.evaluate(opener => {
          const box = element => { const { left, top, right, bottom } = element.getBoundingClientRect(); return { left, top, right, bottom } }
          return {
            popup: box(document.querySelector('.ember-ribbon [popover]:popover-open:not([role="tooltip"])')),
            button: box(document.querySelector(`.ember-ribbon [data-menu="${opener}"]`)),
            width: document.documentElement.clientWidth, height: document.documentElement.clientHeight,
          }
        }, opener)
        const where = `${opener} ${place} ${JSON.stringify(at)}`
        expect(at.popup.left, where).toBeGreaterThanOrEqual(0)
        expect(at.popup.top, where).toBeGreaterThanOrEqual(0)
        expect(at.popup.right, where).toBeLessThanOrEqual(at.width)
        expect(at.popup.bottom, where).toBeLessThanOrEqual(at.height)
        expect(at.popup.top >= at.button.bottom || at.popup.bottom <= at.button.top, where).toBe(true)
        await button.click()
        await expect(popup(page)).toHaveCount(0)
      }
    }
  }
})

test('where the ribbon\'s own height gives the page a scroll bar or takes it, the look does not flicker', async ({ page }) => {
  await open(page, { width: 1200, height: 600 })
  expect(await call(page, 'mode')).toBe('classic')
  // What a scroll bar of 16 px does that comes with the classic ribbon's height and goes with the line's, in a place
  // 967 px wide: classic without the bar, the line with it, so that each look brings the other's width about. (The
  // engines of these tests draw no scroll bars.)
  await page.evaluate(() => {
    const [root, ribbon] = [document.getElementById('root'), document.querySelector('.ember-ribbon')]
    window.looks = []
    new MutationObserver(() => window.looks.push(ribbon.dataset.mode)).observe(ribbon, { attributes: true, attributeFilter: ['data-mode'] })
    window.bar = new ResizeObserver(() => { root.style.width = ribbon.getBoundingClientRect().height > 100 ? '951px' : '967px' })
    window.bar.observe(ribbon)
  })
  await page.waitForTimeout(700)
  const looks = await page.evaluate(() => window.looks)
  // It went to the line once, and stays it between the two widths its own height moves it.
  expect(looks, looks.join(' ')).toEqual(['single-line'])
  expect(await call(page, 'mode')).toBe('single-line')
  expect(await page.evaluate(() => document.getElementById('root').style.width)).toBe('967px')
  // Until the width has really changed.
  await page.evaluate(() => {
    window.bar.disconnect()
    document.getElementById('root').style.width = '1100px'
  })
  await settle(page)
  expect(await call(page, 'mode')).toBe('classic')
  await page.evaluate(() => { document.getElementById('root').style.width = '700px' })
  await settle(page)
  expect(await call(page, 'mode')).toBe('single-line')
})
