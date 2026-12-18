import { readFileSync } from 'node:fs'
import { test, expect } from '@playwright/test'

// RB3 and RB5 of docs/RIBBON-PLAN.md: the ribbon in the document editor, in three engines (13.8 and the gates of RB3 and
// RB5). The single line, the ribbon's menu, the mail ribbon and its chips are ribbon-line.spec.mjs (RB4).

const call = (page, name, ...args) => page.evaluate(([name, args]) => window.ribbon[name](...args), [name, args])
const ribbon = page => page.locator('.ember-ribbon')
const command = (page, id) => page.locator(`.ember-ribbon [data-command="${id}"]`).first()
const menu = (page, id) => page.locator(`.ember-ribbon [data-menu="${id}"]`).first()
const tab = (page, id) => page.locator(`.ember-ribbon [data-tab="${id}"][role="tab"]`)
const popup = page => page.locator('.ember-ribbon [popover]:popover-open:not([role="tooltip"])')
const surface = '.ember-document-editor__surface:not(.ember-page-measure)'
const inDocument = page => page.evaluate(s => document.querySelector(s).contains(document.activeElement), surface)

async function open(page, { width = 1500, height = 800, query = '' } = {}) {
  await page.setViewportSize({ width, height })
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await page.goto(`/ribbon${query}`)
  await page.waitForFunction(() => window.ready === true)
  expect(await page.evaluate(() => window.mountError)).toBe('')
  await page.evaluate(() => document.fonts.ready)
  return errors
}

// The size the ribbon follows is seen in the next frame.
async function resize(page, width, height = 800) {
  await page.setViewportSize({ width, height })
  await page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => setTimeout(done)))))
}

test.afterEach(async ({ page }) => page.evaluate(() => window.ribbon?.dispose()).catch(() => {}))

// The golden list of what each control is and its name, which the JavaFX ribbon's tests walk too.
const golden = new Map(
  readFileSync(new URL('../../../ember-ribbon-core/src/test/golden/word-ribbon-walk.de.txt', import.meta.url), 'utf8')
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

test('the ribbon stands where the toolbar was, with its landmarks, and there is no toolbar in the page', async ({ page }) => {
  const errors = await open(page)
  await expect(page.locator('.ember-toolbar')).toHaveCount(0)
  await expect(page.getByRole('region', { name: 'Menüband' })).toBeVisible()
  // The File tab is the templates' and the options' here; one starts on Home all the same, as in Word.
  await expect(ribbon(page).getByRole('tab')).toHaveText(['Datei', 'Start', 'Einfügen', 'Layout', 'Referenzen', 'Sendungen', 'Überprüfen', 'Ansicht'])
  await expect(ribbon(page).getByRole('tab', { selected: true })).toHaveText('Start')
  await expect(page.getByRole('tabpanel', { name: 'Start' })).toBeVisible()
  await expect(ribbon(page).getByRole('toolbar', { name: 'Start', exact: true })).toBeVisible()
  await expect(ribbon(page).getByRole('group', { name: 'Zwischenablage' })).toBeVisible()
  const box = await ribbon(page).boundingBox()
  expect(box.height).toBe(146)
  // One Tab stop in the strip and one in the panel (9.3).
  expect(await page.locator('.ember-ribbon [tabindex="0"]').count()).toBe(2)
  // The stylesheet is the ribbon's own, before the page's in the head, so that the page's rules win.
  expect(await page.evaluate(() => {
    const [own, others] = [document.getElementById('ember-ribbon-styles'), document.head.querySelector('style:not([id])')]
    return (own.compareDocumentPosition(others) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0
  })).toBe(true)
  expect(errors).toEqual([])
})

// From every control found in all four directions, as one who looks for a control; what was met, in the page's order.
async function walk(page) {
  const focused = () => page.evaluate(said => {
    const element = document.activeElement
    if (element.getAttribute('role') === 'tab') return null
    window.met ??= new Map()
    if (window.met.has(element)) return null
    window.met.set(element, window.met.size)
    return window.met.size - 1
  })
  await page.evaluate(() => { window.met = new Map() })
  await tab(page, await call(page, 'selectedTab')).focus()
  await page.keyboard.press('ArrowDown')
  const queue = [await focused()]
  while (queue.length > 0) {
    const from = queue.shift()
    for (const key of ['ArrowRight', 'ArrowDown', 'ArrowLeft', 'ArrowUp']) {
      await page.evaluate(at => [...window.met.keys()][at].focus(), from)
      await page.keyboard.press(key)
      // Down on a control with nothing under it opens its popup.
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

test('every control of every tab is met with the arrow keys, and is what the golden list says', async ({ page }) => {
  test.setTimeout(180_000)
  const errors = await open(page)
  const visited = []
  const visit = async id => {
    await call(page, 'selectTab', id)
    expect(await walk(page), id).toEqual(golden.get(id))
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
  expect(visited.sort()).toEqual([...golden.keys()].sort())
  expect(errors).toEqual([])
})

test('the layouts follow the width as the solver says for the measured widths', async ({ page }, testInfo) => {
  test.setTimeout(180_000)
  // The classic ribbon at every width: by itself it gives way to the single line below 960 px (ribbon-line.spec.mjs).
  const errors = await open(page, { query: '?mode=classic' })
  const measured = []
  const measure = async id => {
    // Every layout of the tab is built, measured and chosen in one go (S-RB2).
    const took = await page.evaluate(id => {
      const from = performance.now()
      window.ribbon.selectTab(id)
      document.querySelector('.ember-ribbon').getBoundingClientRect()
      return performance.now() - from
    }, id)
    // For the plan's tables: from which width on every group has its widest layout, and none is collapsed.
    const from = await page.evaluate(() => {
      const widths = Array.from({ length: 1300 }, (_, at) => 300 + at)
      const first = holds => widths.find(width => holds(window.ribbon.solved(width - 12)))
      return [first(layouts => layouts.every(at => at === 0)), first(layouts => !layouts.includes(-1))]
    })
    const groups = (await call(page, 'widths')).map(group => group.map(width => Math.round(width)).join('/'))
    measured.push(`${id} shown after ${took.toFixed(1)} ms: widest from ${from[0]}, none collapsed from ${from[1]}; ${groups.join(' ')}`)
    for (const width of [1500, 1280, 1152, 1024, 960, 880, 800, 720, 640, 520, 400]) {
      await resize(page, width)
      const shown = await page.evaluate(() => ({
        ribbon: document.querySelector('.ember-ribbon').getBoundingClientRect().width,
        height: document.querySelector('.ember-ribbon').getBoundingClientRect().height,
        groups: [...document.querySelectorAll('.ember-ribbon__groups > *')].map(group => group.getBoundingClientRect().width),
      }))
      const layouts = await call(page, 'layouts')
      expect(layouts, `${id} ${width}`).toEqual(await call(page, 'solved', shown.ribbon - 12))
      // What the panel shows is as wide as it was measured out of sight, and never wider than the ribbon
      // while a group has a narrower layout left.
      const widths = await call(page, 'widths')
      const told = layouts.map((at, group) => at < 0 ? widths[group].at(-1) : widths[group][at])
      shown.groups.forEach((wide, group) => expect(Math.abs(wide - told[group]), `${id} ${width} group ${group}`).toBeLessThan(1))
      if (layouts.some((at, group) => at >= 0 && at < widths[group].length - 2))
        expect(shown.groups.reduce((sum, wide) => sum + wide, 0)).toBeLessThanOrEqual(shown.ribbon)
      // The document under it stands still, and the ribbon does not grow to the side.
      expect(shown.height).toBe(146)
      expect(shown.ribbon).toBeLessThanOrEqual(width)
      // From 960 pixels on no tab collapses a group (7.5), under the plan's font, Segoe UI on Windows. The CI's Linux
      // sets the ribbon in DejaVu Sans, whose labels are wider: Insert keeps every group from 988 px on there, not
      // from 913, so there it is held from 1,024 px (F-WL11-5 of docs/WORD-LEVEL-PLAN.md).
      if (width >= (id === 'insert' && process.platform !== 'win32' ? 1024 : 960))
        expect(layouts, `${id} ${width}`).not.toContain(-1)
    }
    await resize(page, 1500)
  }
  for (const id of await call(page, 'tabs')) await measure(id)
  // The contextual tabs, each while its context holds (6.2).
  await call(page, 'focus')
  await call(page, 'caretInTable')
  await measure('table')
  await call(page, 'selectPicture')
  await measure('picture')
  await call(page, 'caret', 0, 0)
  await call(page, 'selectTab', 'insert')
  await command(page, 'header').click()
  await measure('header-footer')
  await command(page, 'close-header-footer').click()
  // What a change of the selection costs: the states of the visible tab, read again.
  await resize(page, 1500)
  await call(page, 'selectTab', 'home')
  const again = await page.evaluate(() => {
    window.ribbon.refresh(200)
    const from = performance.now()
    window.ribbon.refresh(200)
    return (performance.now() - from) / 200
  })
  measured.push(`home read again in ${again.toFixed(3)} ms`)
  testInfo.annotations.push({ type: 'widths', description: measured.join('\n') })
  if (process.env.EMBER_RIBBON_WIDTHS) console.log(`${testInfo.project.name}\n${measured.join('\n')}`)
  expect(errors).toEqual([])
})

// ---------------------------------------------------------------------------------------------------------------------
// The pointer
// ---------------------------------------------------------------------------------------------------------------------

test('a click leaves the focus and the selection in the document', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const here = async what => {
    expect(await inDocument(page), what).toBe(true)
    expect(await page.evaluate(() => document.getSelection().toString()), what).toBe('Ein')
    expect(await call(page, 'selected'), what).toBe('range')
  }
  await here('before')
  await command(page, 'bold').click()
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  await here('a toggle')
  await menu(page, 'line-spacing').click()
  await expect(popup(page)).toHaveCount(1)
  await here('a menu')
  await page.locator('.ember-ribbon [data-command="line-spacing:1"]').click()
  await expect(popup(page)).toHaveCount(0)
  await here('an entry')
  await menu(page, 'text-color').click()
  await here('the swatches')
  await menu(page, 'text-color').click()
  await expect(popup(page)).toHaveCount(0)
  await command(page, 'style:open').click()
  await expect(popup(page)).toHaveCount(1)
  await here('a gallery')
  await tab(page, 'view').click()
  await expect(popup(page)).toHaveCount(0)
  await here('a tab')
  await command(page, 'show-ruler').click()
  await expect(command(page, 'show-ruler')).toHaveAttribute('aria-checked', 'false')
  await here('a check')
  await tab(page, 'layout').click()
  await page.locator('.ember-ribbon__stepper').filter({ has: page.locator('[data-command="paragraph-indent-start"]') })
    .locator('[data-step="up"]').click()
  await expect(command(page, 'paragraph-indent-start')).not.toHaveValue('0 cm')
  await here('a step')
})

test('a toggle that is on keeps its look under the pointer, and the page\'s own buttons\' does not reach the ribbon', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const look = id => command(page, id).evaluate(button => {
    const { backgroundColor, boxShadow } = getComputedStyle(button)
    return { backgroundColor, boxShadow }
  })
  const off = await look('italic')
  await command(page, 'italic').hover()
  const hover = await look('italic')
  expect(hover).not.toEqual(off)
  // The harness page gives its buttons a pink ground under the pointer.
  expect(hover.backgroundColor).not.toBe('rgb(255, 221, 221)')
  await command(page, 'bold').click()
  const under = await look('bold')
  await page.mouse.move(700, 600)
  const on = await look('bold')
  expect(under).toEqual(on)
  expect(on).not.toEqual(off)
  expect(on).not.toEqual(hover)
})

test('a press beside an open popup closes it and reaches what it is on', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  await menu(page, 'text-color').click()
  await expect(popup(page)).toHaveCount(1)
  await command(page, 'italic').click()
  await expect(popup(page)).toHaveCount(0)
  await expect(command(page, 'italic')).toHaveAttribute('aria-pressed', 'true')
  // Typing goes on without a popup the pointer opened.
  await menu(page, 'text-color').click()
  await page.keyboard.type('Das')
  await expect(popup(page)).toHaveCount(0)
  expect(await call(page, 'text')).toMatch(/^Das Satz hier\./)
})

test('a field takes the focus: a click selects its text, Enter sets it and goes back', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const size = command(page, 'font-size')
  await size.click()
  await expect(size).toBeFocused()
  expect(await size.evaluate(input => input.value.length > 0 && input.selectionEnd - input.selectionStart === input.value.length)).toBe(true)
  // The page has one selection, the field's now: what is selected in the document is painted.
  const painted = () => page.evaluate(() => [...CSS.highlights.values()].flatMap(highlight => [...highlight].map(range => range.toString())))
  expect(await painted()).toEqual(['Ein'])
  await page.keyboard.type('18')
  await page.keyboard.press('Enter')
  expect(await inDocument(page)).toBe(true)
  await expect(size).toHaveValue('18')
  expect(await painted()).toEqual([])
  expect(await call(page, 'text')).toMatch(/^Ein Satz/)
  // A press on another control sets what was typed first, and gives the focus back.
  await size.click()
  await page.keyboard.type('20')
  await command(page, 'bold').click()
  await expect(size).toHaveValue('20')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  expect(await inDocument(page)).toBe(true)
  // Its own list does not.
  await size.click()
  await menu(page, 'font-size').click()
  await expect(size).toBeFocused()
  await page.locator('.ember-ribbon [data-command="font-size"][data-label="18"], .ember-ribbon [data-label="18"]').first().click()
  await expect(size).toHaveValue('18')
  expect(await inDocument(page)).toBe(true)
  // Escape restores, and leaves the field as a cell.
  await size.click()
  await page.keyboard.type('7')
  await page.keyboard.press('Escape')
  await expect(size).toBeFocused()
  await expect(size).toHaveValue('18')
  await page.keyboard.press('Escape')
  expect(await inDocument(page)).toBe(true)
})

// ---------------------------------------------------------------------------------------------------------------------
// The keyboard (9.2 and 9.3)
// ---------------------------------------------------------------------------------------------------------------------

test('Alt+F10 enters with key tips, Escape leaves; Alt, F10 and F6 alone stay the browser\'s', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  await page.keyboard.press('Alt+F10')
  await expect(tab(page, 'home')).toBeFocused()
  expect(await call(page, 'keyTips')).toBe('tabs')
  await expect(page.locator('.ember-ribbon [data-tip]')).toHaveText(['1', '2', 'D', 'S', 'E', 'L', 'R', 'N', 'U', 'A', 'M'])
  await page.keyboard.press('Escape')
  expect(await inDocument(page)).toBe(true)
  await expect(page.locator('.ember-ribbon [data-tip]')).toHaveCount(0)
  expect(await page.evaluate(() => document.getSelection().toString())).toBe('Ein')
  // What the ribbon does not take, the page does not cancel: the browser does with it what it does.
  for (const key of ['Alt', 'F10', 'F6']) {
    const cancelled = await page.evaluate(key => {
      const event = new KeyboardEvent('keydown', { key, altKey: key === 'Alt', bubbles: true, cancelable: true })
      document.activeElement.dispatchEvent(event)
      return event.defaultPrevented
    }, key)
    expect(cancelled, key).toBe(false)
    expect(await call(page, 'keyTips'), key).toBe('idle')
  }
})

test('Ctrl+F6 walks document, ribbon and status bar, without key tips', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await page.keyboard.press('Control+F6')
  await expect(command(page, 'paste')).toBeFocused()
  expect(await call(page, 'keyTips')).toBe('idle')
  await page.keyboard.press('ArrowRight')
  const used = await page.evaluate(() => document.activeElement.getAttribute('data-command'))
  await page.keyboard.press('Control+F6')
  expect(await page.evaluate(() => document.querySelector('.ember-document-editor__status').contains(document.activeElement))).toBe(true)
  await page.keyboard.press('Control+F6')
  expect(await inDocument(page)).toBe(true)
  await page.keyboard.press('Control+Shift+F6')
  expect(await page.evaluate(() => document.querySelector('.ember-document-editor__status').contains(document.activeElement))).toBe(true)
  // The control used last is where one comes back to.
  await page.keyboard.press('Control+Shift+F6')
  await expect(command(page, used)).toBeFocused()
})

test('Ctrl+F1 leaves the tabs alone; a tab shows its panel over the document until a command ran', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const panel = page.locator('.ember-ribbon__panel')
  const top = () => page.evaluate(s => document.querySelector(s).getBoundingClientRect().top, surface)
  const before = await top()
  await page.keyboard.press('Control+F1')
  expect(await call(page, 'collapsed')).toBe(true)
  await expect(panel).toBeHidden()
  expect(await inDocument(page)).toBe(true)
  const moved = await top()
  expect(before - moved).toBe(110)
  await tab(page, 'home').click()
  await expect(panel).toBeVisible()
  expect(await top()).toBe(moved)
  await command(page, 'bold').click()
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  await expect(panel).toBeHidden()
  await tab(page, 'home').click()
  await expect(panel).toBeVisible()
  // Beside it, it goes as well.
  await page.mouse.click(700, 600)
  await expect(panel).toBeHidden()
  // Twice on a tab brings it back.
  await tab(page, 'home').evaluate(button => button.dispatchEvent(new MouseEvent('dblclick', { bubbles: true })))
  expect(await call(page, 'collapsed')).toBe(false)
  await expect(panel).toBeVisible()
})

test('a command run with the keyboard gives the focus back; key tips run, open and go on', async ({ page }) => {
  await open(page, { query: '?mode=classic' })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const text = await call(page, 'text')
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  expect(await call(page, 'keyTips')).toBe('controls')
  await page.keyboard.press('1')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  expect(await inDocument(page)).toBe(true)
  expect(await call(page, 'selected')).toBe('range')
  // Two keys, with the tips that cannot follow gone after the first.
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  await page.keyboard.press('a')
  const left = await page.locator('.ember-ribbon [data-tip]').allTextContents()
  expect(left.length).toBeGreaterThan(1)
  expect(left.every(tip => tip.startsWith('A'))).toBe(true)
  await page.keyboard.press('z')
  await expect(page.locator('.ember-ribbon [aria-label="Zentriert"]')).toHaveAttribute('aria-checked', 'true')
  // What cannot be used shows its tip dimmed and does not run.
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('2')
  expect(await call(page, 'keyTips')).toBe('tabs')
  await page.keyboard.press('Escape')
  // The paste menu, with the focus on its first entry; Escape goes back one step at a time.
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  await page.keyboard.press('v')
  await expect(popup(page)).toHaveCount(1)
  expect(await popup(page).evaluate(shown => shown.contains(document.activeElement))).toBe(true)
  await page.keyboard.press('Escape')
  await expect(popup(page)).toHaveCount(0)
  await expect(command(page, 'paste')).toBeFocused()
  await page.keyboard.press('Escape')
  // In a narrow ribbon a control is in a group's popup; its tip is the same.
  await resize(page, 400)
  expect(await call(page, 'layouts')).toContain(-1)
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('s')
  await page.keyboard.press('1')
  await expect(popup(page)).toHaveCount(0)
  expect(await inDocument(page)).toBe(true)
  await resize(page, 1500)
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'false')
  expect(await call(page, 'text')).toBe(text)
})

test('arrow keys in the strip, in fields and into the panel', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await page.keyboard.press('Alt+F10')
  await page.keyboard.press('ArrowRight')
  expect(await call(page, 'keyTips')).toBe('idle')
  await expect(tab(page, 'insert')).toBeFocused()
  expect(await call(page, 'selectedTab')).toBe('insert')
  await page.keyboard.press('End')
  await expect(menu(page, 'ribbon-menu')).toBeFocused()
  await page.keyboard.press('Home')
  await expect(command(page, 'undo')).toBeFocused()
  await page.keyboard.press('Control+ArrowRight')
  await expect(tab(page, 'view')).toBeFocused()
  await page.keyboard.press('ArrowDown')
  await page.keyboard.press('Control+ArrowRight')
  await expect(command(page, 'show-ruler')).toBeFocused()
  await page.keyboard.press('ArrowUp')
  await expect(tab(page, 'view')).toBeFocused()
  // Enter goes into the panel too, to the control used last.
  await page.keyboard.press('Enter')
  await expect(command(page, 'show-ruler')).toBeFocused()
  // A field reached with the arrow keys is a cell: they pass over it, typing starts editing it.
  await call(page, 'selectTab', 'home')
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const [family, size] = [command(page, 'font-family'), command(page, 'font-size')]
  await page.keyboard.press('Control+F6')
  await family.focus()
  await page.keyboard.press('ArrowRight')
  await expect(size).toBeFocused()
  await page.keyboard.press('ArrowLeft')
  await expect(family).toBeFocused()
  await page.keyboard.press('ArrowRight')
  const before = await size.inputValue()
  await page.keyboard.press('Delete')
  await page.keyboard.press('Backspace')
  await expect(size).toHaveValue(before)
  await page.keyboard.type('24')
  await expect(size).toHaveValue('24')
  await page.keyboard.press('Enter')
  expect(await inDocument(page)).toBe(true)
  await expect(size).toHaveValue('24')
  // Alt+Down opens the list.
  await page.keyboard.press('Control+F6')
  await size.focus()
  await page.keyboard.press('Alt+ArrowDown')
  await expect(popup(page)).toHaveCount(1)
  await page.keyboard.press('7')
  await page.keyboard.press('Enter')
  await expect(size).toHaveValue('72')
  expect(await inDocument(page)).toBe(true)
})

test('the document\'s keys work from the ribbon', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  await command(page, 'bold').click()
  await page.keyboard.press('Control+F6')
  await page.keyboard.press('ControlOrMeta+z')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'false')
  expect(await inDocument(page)).toBe(false)
  await page.keyboard.press('ControlOrMeta+b')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
})

// ---------------------------------------------------------------------------------------------------------------------
// Popups
// ---------------------------------------------------------------------------------------------------------------------

test('no popup leaves the viewport, at any of its corners, nor covers what opened it', async ({ page }) => {
  test.setTimeout(90_000)
  await open(page, { width: 900, height: 620, query: '?mode=classic' })
  const places = [
    'left: 0; top: 0; width: 420px',
    'right: 0; top: 0; width: 420px',
    'left: 0; bottom: 0; width: 420px; height: 200px',
    'right: 0; bottom: 0; width: 420px; height: 200px',
    'left: 0; top: 0; width: 900px',
  ]
  for (const place of places) {
    await page.evaluate(place => { document.getElementById('root').style = `position: fixed; overflow: hidden; ${place}` }, place)
    for (const [id, openers] of [['home', ['group:font', 'group:clipboard', 'font-size', 'text-color', 'paste']], ['insert', ['symbol', 'table-grid', 'picture']], ['view', []]]) {
      await call(page, 'selectTab', id)
      await resize(page, 900, 620)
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

test('the grid picker inserts what the arrow keys chose, the swatches set a colour', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'selectTab', 'insert')
  const before = await call(page, 'tables')
  await menu(page, 'table-grid').focus()
  await page.keyboard.press('Enter')
  await expect(popup(page)).toHaveCount(1)
  await page.keyboard.press('ArrowRight')
  await page.keyboard.press('ArrowRight')
  await page.keyboard.press('ArrowDown')
  expect(await page.evaluate(() => document.activeElement.getAttribute('aria-label'))).toBe('Tabelle 3 × 2')
  await page.keyboard.press('Enter')
  expect(await call(page, 'tables')).toBe(before + 1)
  expect(await inDocument(page)).toBe(true)
  await call(page, 'caret', 0, 3)
  await call(page, 'selectTab', 'home')
  await menu(page, 'text-color').click()
  await popup(page).locator('[data-colour="#af491f"]').click()
  await expect(popup(page)).toHaveCount(0)
  expect(await call(page, 'json')).toContain('af491f')
})

// ---------------------------------------------------------------------------------------------------------------------
// Contexts and pictures
// ---------------------------------------------------------------------------------------------------------------------

test('the tabs of a table, a picture and a header come and go with the selection', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 0)
  expect(await call(page, 'tabs')).not.toContain('table')
  await call(page, 'caretInTable')
  await expect(tab(page, 'table')).toBeVisible()
  // It appears and does not take the tab one works in, and a screen reader hears of it (6.2).
  expect(await call(page, 'selectedTab')).toBe('home')
  await expect(page.locator('.ember-ribbon [role="status"]')).toHaveText(/Tabelle/)
  await tab(page, 'table').click()
  await call(page, 'caret', 0, 0)
  await expect(tab(page, 'table')).toHaveCount(0)
  expect(await call(page, 'selectedTab')).toBe('home')
  // A click on the picture selects it, a double click opens its tab.
  const picture = page.locator(`${surface} img[alt="Ein Bild"]`)
  await picture.click()
  expect(await call(page, 'selected')).toBe('picture')
  await expect(tab(page, 'picture')).toBeVisible()
  expect(await call(page, 'selectedTab')).toBe('home')
  await picture.evaluate(image => image.dispatchEvent(new MouseEvent('dblclick', { bubbles: true })))
  expect(await call(page, 'selectedTab')).toBe('picture')
  await page.keyboard.press('Delete')
  expect(await call(page, 'pictures')).toBe(0)
  await call(page, 'caret', 0, 0)
  await call(page, 'selectTab', 'insert')
  await command(page, 'header').click()
  expect(await call(page, 'selectedTab')).toBe('header-footer')
  await command(page, 'close-header-footer').click()
  await expect(tab(page, 'header-footer')).toHaveCount(0)
})

// The ribbon's accent where it stands, as the browser computes it.
const accent = page => ribbon(page).evaluate(element => {
  const probe = element.appendChild(document.createElement('span'))
  probe.style.color = 'var(--ember-ribbon-accent)'
  const colour = getComputedStyle(probe).color
  probe.remove()
  return colour
})
const colourOf = locator => locator.evaluate(element => getComputedStyle(element).color)
const body = page => page.locator(surface).getByText('Ein Satz hier.').first()

test('a header is left by its button, by Escape and by a click in the body, back to the tab one came from', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 0)
  const enter = async () => {
    await call(page, 'selectTab', 'insert')
    await command(page, 'header').click()
    await expect(tab(page, 'header-footer')).toHaveAttribute('aria-selected', 'true')
    expect(await call(page, 'inHeader')).toBe(true)
    expect(await inDocument(page)).toBe(true)
  }
  const left = async how => {
    await expect(tab(page, 'header-footer'), how).toHaveCount(0)
    expect(await call(page, 'selectedTab'), how).toBe('insert')
    expect(await call(page, 'inHeader'), how).toBe(false)
    expect(await inDocument(page), how).toBe(true)
  }
  await enter()
  // Selected, the tab is in the ink of every selected tab; the way out is in the accent (the canvas, "Kontext-Tabelle").
  const ink = await colourOf(tab(page, 'header-footer'))
  expect(await colourOf(command(page, 'close-header-footer'))).toBe(await accent(page))
  expect(await colourOf(command(page, 'remove-header-footer'))).not.toBe(await accent(page))
  await command(page, 'close-header-footer').click()
  await left('its button')
  expect(await colourOf(tab(page, 'insert'))).toBe(ink)
  await enter()
  await page.keyboard.press('Escape')
  await left('Escape')
  // With no header to leave, Escape is the document's again.
  await page.keyboard.press('Escape')
  expect(await call(page, 'selectedTab')).toBe('insert')
  await enter()
  await body(page).click()
  await left('a click in the body')
})

test('a table in a header shows both tabs, and leaving the header takes both', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 0)
  await call(page, 'selectTab', 'insert')
  await command(page, 'header').click()
  expect(await call(page, 'insertTable')).toBe(true)
  // Both, in the definition's order; entering the header chose its tab, and a table takes no tab away (6.2).
  expect((await call(page, 'tabs')).slice(-2)).toEqual(['table', 'header-footer'])
  await expect(ribbon(page).getByRole('tab')).toHaveText([/./, /./, /./, /./, /./, /./, /./, /./, 'Tabelle', 'Kopf- und Fußzeile'])
  expect(await call(page, 'selectedTab')).toBe('header-footer')
  // Until it is selected a contextual tab is in the accent.
  expect(await colourOf(tab(page, 'table'))).toBe(await accent(page))
  await tab(page, 'table').click()
  expect(await colourOf(tab(page, 'table'))).not.toBe(await accent(page))
  // Its commands are about the table in the header.
  await command(page, 'insert-row-below').click()
  expect(await call(page, 'shapes')).toContain('3x2')
  expect(await call(page, 'inHeader')).toBe(true)
  // Escape is the way out of the header, whatever tab is selected: both tabs go, and the tab one came from is back.
  await page.keyboard.press('Escape')
  expect(await call(page, 'inHeader')).toBe(false)
  expect(await call(page, 'tabs')).toEqual(['file', 'home', 'insert', 'layout', 'references', 'mailings', 'review', 'view'])
  expect(await call(page, 'selectedTab')).toBe('insert')
})

test('a contextual tab is announced when it appears, once, and again when it comes again', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 0)
  const live = page.locator('.ember-ribbon [role="status"]')
  await expect(live).toHaveAttribute('aria-live', 'polite')
  // Every line the region gets, as a screen reader is told of them.
  await live.evaluate(region => {
    window.said = []
    new MutationObserver(() => { if (region.textContent !== '') window.said.push(region.textContent) })
      .observe(region, { childList: true, characterData: true, subtree: true })
  })
  const said = () => page.evaluate(() => window.said)
  await call(page, 'caretInTable')
  await expect.poll(said).toEqual(['Tabelle: Registerkarte verfügbar'])
  // The caret goes on in the table and the states are read again: nothing more is said.
  await page.keyboard.press('Tab')
  await call(page, 'refresh', 3)
  await page.waitForTimeout(150)
  expect(await said()).toHaveLength(1)
  // Gone and back, the same line is said again, though the region still had it.
  await call(page, 'caret', 0, 0)
  await call(page, 'caretInTable')
  await expect.poll(said).toEqual(['Tabelle: Registerkarte verfügbar', 'Tabelle: Registerkarte verfügbar'])
  // A tab that is selected as it appears is told the same way.
  await call(page, 'caret', 0, 0)
  await call(page, 'selectTab', 'insert')
  await command(page, 'header').click()
  await expect.poll(async () => (await said()).at(-1)).toBe('Kopf- und Fußzeile: Registerkarte verfügbar')
  // The line does not stay for one who reads the page later.
  await expect(live).toHaveText('', { timeout: 8000 })
  expect(await said()).toHaveLength(3)
})

test('in a strip too narrow for its tabs the tab that appears is in sight', async ({ page }) => {
  await open(page, { width: 430 })
  const strip = page.locator('.ember-ribbon__tabs')
  const inSight = async id => {
    const [box, around] = [await tab(page, id).boundingBox(), await strip.boundingBox()]
    return box.x >= around.x - 0.5 && box.x + box.width <= around.x + around.width + 0.5
  }
  expect(await strip.evaluate(tabs => tabs.scrollWidth > tabs.clientWidth)).toBe(true)
  expect(await inSight('home')).toBe(true)
  await call(page, 'focus')
  await call(page, 'caretInTable')
  await expect(tab(page, 'table')).toBeVisible()
  expect(await inSight('table')).toBe(true)
  // The tab one works in is still the selected one; the new one is a click away.
  expect(await call(page, 'selectedTab')).toBe('home')
  await tab(page, 'table').click()
  expect(await call(page, 'selectedTab')).toBe('table')
  expect(await inSight('table')).toBe(true)
  await call(page, 'caret', 0, 0)
  expect(await inSight('home')).toBe(true)
})

// ---------------------------------------------------------------------------------------------------------------------
// The dialogs (10.7)
// ---------------------------------------------------------------------------------------------------------------------

const dialog = page => page.locator('dialog.ember-form-dialog[open]')
const field = (page, name) => dialog(page).locator(`[name="${name}"]`)
const refusal = page => dialog(page).locator('.ember-dialog-error')
const ok = page => dialog(page).getByRole('button', { name: 'OK' })
const painted = page => page.evaluate(() => [...CSS.highlights.values()].flatMap(highlight => [...highlight].map(range => range.toString())))
// Where the fields of the open dialog begin, each beside its label: one place for all of them, whatever group they
// are in.
const fieldEdges = page => dialog(page).evaluate(element => [...new Set(
  [...element.querySelectorAll('input:not([type="checkbox"]), select')].map(control => {
    const [field, label] = [control.getBoundingClientRect(), control.closest('label').querySelector('span').getBoundingClientRect()]
    return label.right <= field.left && label.top < field.bottom && label.bottom > field.top ? Math.round(field.left) : 'apart'
  }))])
// The grey pixel of the fixture's picture.
const pixel = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYGD4DwABBAEAX+XDSwAAAABJRU5ErkJggg=='

test('the link dialog links a text of its own, reads an address as one types it, and edits the link the caret is in', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 14, 14)
  await call(page, 'selectTab', 'insert')
  await command(page, 'link').click()
  await expect(dialog(page)).toHaveAttribute('aria-label', 'Link einfügen')
  await expect(dialog(page).getByRole('heading')).toHaveText('Link einfügen')
  // One group of fields needs no name beside the title.
  await expect(dialog(page).locator('legend')).toHaveCount(0)
  await expect(dialog(page).locator('label')).toHaveText(['Adresse', 'Anzuzeigender Text', 'QuickInfo'])
  expect(await fieldEdges(page)).toEqual([expect.any(Number)])
  await expect(field(page, 'link-address')).toBeFocused()
  // Without an address it says what is missing, and stays.
  await page.keyboard.press('Enter')
  await expect(refusal(page)).toHaveText('Geben Sie eine Adresse ein.')
  // What a browser would run is no address.
  await field(page, 'link-address').fill('javascript:alert(1)')
  await page.keyboard.press('Enter')
  await expect(refusal(page)).toContainText('javascript:alert(1)')
  expect(await call(page, 'links')).toEqual([])
  await field(page, 'link-address').fill('www.example.org')
  await field(page, 'link-text').fill('Beispiel')
  await field(page, 'link-title').fill('Ein Beispiel')
  await page.keyboard.press('Enter')
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'links')).toEqual(['https://www.example.org|Ein Beispiel|Beispiel'])
  expect(await call(page, 'text')).toMatch(/^Ein Satz hier\.Beispiel/)
  expect(await inDocument(page)).toBe(true)
  // In the link the dialog edits it: its address is there, and there is no text to type.
  await page.keyboard.press('ArrowLeft')
  await command(page, 'link').click()
  await expect(dialog(page)).toHaveAttribute('aria-label', 'Link bearbeiten')
  await expect(field(page, 'link-address')).toHaveValue('https://www.example.org')
  await expect(field(page, 'link-title')).toHaveValue('Ein Beispiel')
  await expect(field(page, 'link-text')).toHaveCount(0)
  await field(page, 'link-address').fill('name@example.org')
  await ok(page).click()
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'links')).toEqual(['mailto:name@example.org|Ein Beispiel|Beispiel'])
  // Escape leaves the link as it is and gives the focus back.
  await command(page, 'link').click()
  await field(page, 'link-address').fill('https://example.org/anders')
  await page.keyboard.press('Escape')
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'links')).toEqual(['mailto:name@example.org|Ein Beispiel|Beispiel'])
  expect(await inDocument(page)).toBe(true)
  // The arrow beside the button takes the link away.
  await menu(page, 'link').click()
  await page.locator('.ember-ribbon [data-command="remove-link"]').click()
  expect(await call(page, 'links')).toEqual([])
  // A selected text is linked as it is; it stays painted while the dialog has the page's one selection.
  await call(page, 'caret', 0, 3)
  await command(page, 'link').click()
  await expect(field(page, 'link-text')).toHaveCount(0)
  expect(await painted(page)).toEqual(['Ein'])
  await field(page, 'link-address').fill('https://example.org/ein')
  await page.keyboard.press('Enter')
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'links')).toEqual(['https://example.org/ein||Ein'])
  expect(await painted(page)).toEqual([])
  // And it was one step.
  await page.keyboard.press('ControlOrMeta+z')
  expect(await call(page, 'links')).toEqual([])
})

test('a picture comes by its address with its alternative text, and the selected one shows its own', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 14, 14)
  await call(page, 'selectTab', 'insert')
  const ask = async () => {
    await menu(page, 'picture').click()
    await page.locator('.ember-ribbon [data-command="picture-url"]').click()
    await expect(dialog(page)).toHaveAttribute('aria-label', 'Bild aus Adresse')
  }
  await ask()
  await expect(dialog(page).locator('legend')).toHaveCount(0)
  await expect(dialog(page).locator('label')).toHaveText(['Adresse', 'Alternativtext'])
  await expect(field(page, 'picture-address')).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(refusal(page)).toHaveText('Geben Sie eine Adresse ein.')
  // The profile takes pictures over https and as data, and nothing else.
  await field(page, 'picture-address').fill('ftp://example.org/bild.png')
  await page.keyboard.press('Enter')
  await expect(refusal(page)).toContainText('ftp://example.org/bild.png')
  expect(await call(page, 'pictures')).toBe(1)
  await field(page, 'picture-address').fill(pixel)
  await field(page, 'picture-alt').fill('Ein Punkt')
  await page.keyboard.press('Enter')
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'pictureTexts')).toEqual([`Ein Punkt|${pixel}`, `Ein Bild|${pixel}`])
  expect(await inDocument(page)).toBe(true)
  // With a picture selected the dialog is about that one.
  await call(page, 'selectPicture')
  await ask()
  await expect(field(page, 'picture-address')).toHaveValue(pixel)
  await expect(field(page, 'picture-alt')).toHaveValue('Ein Punkt')
  await field(page, 'picture-alt').fill('Ein grauer Punkt')
  await page.keyboard.press('Enter')
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'pictureTexts')).toEqual([`Ein grauer Punkt|${pixel}`, `Ein Bild|${pixel}`])
})

test('the alternative text is a text of several lines under the line that says what to write', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'selectPicture')
  await call(page, 'selectTab', 'picture')
  await command(page, 'alt-text').click()
  await expect(dialog(page)).toHaveAttribute('aria-label', 'Alternativtext')
  const text = field(page, 'picture-alt')
  await expect(text).toBeFocused()
  await expect(text).toHaveValue('Ein Bild')
  expect(await text.evaluate(area => area.tagName)).toBe('TEXTAREA')
  // The label is a sentence: it stands over the text and is as wide, and the dialog stays a dialog.
  const [label, area, box] = [await dialog(page).locator('label > span').boundingBox(), await text.boundingBox(), await dialog(page).boundingBox()]
  expect(label.y + label.height).toBeLessThanOrEqual(area.y + 0.5)
  expect(Math.abs(label.x - area.x)).toBeLessThan(2)
  expect(label.width).toBeLessThanOrEqual(area.width + 1)
  // The text is as wide as its columns ask in the page's font, not as its sentence, and the dialog is the text and its
  // frame (F-WL11-6: a width in pixels held only for Segoe UI).
  const asked = await text.evaluate(area => {
    const alone = area.cloneNode()
    alone.style.cssText = 'position: absolute; width: auto; visibility: hidden'
    area.after(alone)
    const wide = alone.getBoundingClientRect().width
    alone.remove()
    return wide
  })
  expect(area.width).toBeLessThanOrEqual(asked + 1)
  expect(box.width).toBeLessThan(asked + 100)
  // Enter makes a line here; the lines are one text to a screen reader.
  await text.fill('')
  await page.keyboard.type('Ein grauer Punkt')
  await page.keyboard.press('Enter')
  await page.keyboard.type('auf weißem Grund')
  await expect(dialog(page)).toHaveCount(1)
  await ok(page).click()
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'pictureTexts')).toEqual([`Ein grauer Punkt auf weißem Grund|${pixel}`])
  await expect(page.locator(`${surface} img[alt="Ein grauer Punkt auf weißem Grund"]`)).toHaveCount(1)
  // The picture is still the selection, and its tab the selected one.
  expect(await call(page, 'selected')).toBe('picture')
  expect(await call(page, 'selectedTab')).toBe('picture')
  // A picture that only decorates has none.
  await command(page, 'alt-text').click()
  await field(page, 'picture-alt').fill('')
  await ok(page).click()
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'pictureTexts')).toEqual([`|${pixel}`])
})

test('Insert Table asks for the size, and says what a size may be', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 14, 14)
  await call(page, 'selectTab', 'insert')
  await menu(page, 'table-grid').click()
  await page.locator('.ember-ribbon [data-command="insert-table-dialog"]').click()
  await expect(dialog(page)).toHaveAttribute('aria-label', 'Tabelle einfügen')
  await expect(dialog(page).locator('legend')).toHaveText(['Tabellengröße'])
  await expect(dialog(page).locator('label')).toHaveText(['Spaltenanzahl', 'Zeilenanzahl'])
  await expect(field(page, 'table-columns')).toHaveValue('5')
  await expect(field(page, 'table-rows')).toHaveValue('2')
  await expect(field(page, 'table-columns')).toBeFocused()
  await field(page, 'table-columns').fill('64')
  await page.keyboard.press('Enter')
  await expect(refusal(page)).toContainText('63')
  await field(page, 'table-columns').fill('3')
  await field(page, 'table-rows').fill('vier')
  await page.keyboard.press('Enter')
  await expect(refusal(page)).toContainText('500')
  expect(await call(page, 'shapes')).toEqual(['2x2'])
  await field(page, 'table-rows').fill('4')
  await page.keyboard.press('Enter')
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'shapes')).toEqual(['4x3', '2x2'])
  expect(await inDocument(page)).toBe(true)
})

test('Table Properties shows what the table has and changes what was changed, in one step', async ({ page }) => {
  await open(page)
  await call(page, 'focus')
  await call(page, 'caretInTable')
  await tab(page, 'table').click()
  const ask = async () => {
    await command(page, 'table-properties').click()
    await expect(dialog(page)).toHaveAttribute('aria-label', 'Tabelleneigenschaften')
  }
  const values = () => dialog(page).evaluate(element => Object.fromEntries([...element.querySelectorAll('[name]')]
    .map(input => [input.name, input.type === 'checkbox' ? (input.indeterminate ? '' : String(input.checked)) : input.value])))
  await ask()
  await expect(dialog(page).locator('legend')).toHaveText(['Tabelle', 'Zeile', 'Spalte', 'Zelle'])
  // Four groups, and their fields in one line.
  expect(await fieldEdges(page)).toEqual([expect.any(Number)])
  const before = await values()
  expect(before).toEqual({
    'table-width': '', 'table-place': 'start', 'table-indent': '0 cm', 'table-header': 'false',
    'row-height': '', 'row-rule': 'at-least', 'row-break': 'true', 'column-width': '', 'cell-vertical': 'top',
  })
  // Nothing changed, nothing done: no step for undo.
  const json = await call(page, 'json')
  await ok(page).click()
  await expect(dialog(page)).toHaveCount(0)
  expect(await call(page, 'json')).toBe(json)
  await ask()
  await field(page, 'row-height').fill('hoch')
  await page.keyboard.press('Enter')
  await expect(refusal(page)).toHaveText('Höhe: keine gültige Maßangabe')
  expect(await call(page, 'json')).toBe(json)
  await field(page, 'table-width').fill('50 %')
  await field(page, 'table-place').selectOption('center')
  await field(page, 'table-header').check()
  await field(page, 'row-height').fill('1 cm')
  await field(page, 'row-rule').selectOption('exactly')
  await field(page, 'row-break').uncheck()
  await field(page, 'column-width').fill('3 cm')
  await field(page, 'cell-vertical').selectOption('center')
  await ok(page).click()
  await expect(dialog(page)).toHaveCount(0)
  expect(await inDocument(page)).toBe(true)
  // The ribbon's own check for the header row follows.
  await expect(command(page, 'header-row')).toHaveAttribute('aria-checked', 'true')
  await ask()
  expect(await values()).toEqual({
    ...before,
    'table-width': '50 %', 'table-place': 'center', 'table-header': 'true',
    'row-height': '1 cm', 'row-rule': 'exactly', 'row-break': 'false', 'column-width': '3 cm', 'cell-vertical': 'center',
  })
  await page.keyboard.press('Escape')
  await expect(dialog(page)).toHaveCount(0)
  // All of it was one step.
  await page.keyboard.press('ControlOrMeta+z')
  expect(await call(page, 'json')).toBe(json)
})

// ---------------------------------------------------------------------------------------------------------------------
// The clipboard's buttons (13.6)
// ---------------------------------------------------------------------------------------------------------------------

test('copy and paste by the buttons keep what Ember knows of the text @chromium', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  await command(page, 'bold').click()
  await command(page, 'copy').click()
  await call(page, 'caret', 14, 14)
  await command(page, 'paste').click()
  await expect.poll(() => call(page, 'text')).toMatch(/^Ein Satz hier\.Ein/)
  // The asynchronous clipboard hands a page HTML and text; the fragment came along in the HTML (XT-RB2).
  const html = await page.evaluate(async () => {
    const [item] = await navigator.clipboard.read()
    return (await item.getType('text/html')).text()
  })
  expect(html).toContain('data-ember-fragment')
  await page.keyboard.press('Shift+ArrowLeft')
  await expect(command(page, 'bold')).toHaveAttribute('aria-pressed', 'true')
  // Cut, and the text alone from the menu.
  await call(page, 'caret', 0, 3)
  await command(page, 'cut').click()
  await expect.poll(() => call(page, 'text')).toMatch(/^ Satz hier\.Ein/)
  await menu(page, 'paste').click()
  await page.locator('.ember-ribbon [data-command="paste-plain"]').click()
  await expect.poll(() => call(page, 'text')).toMatch(/^Ein Satz hier\.Ein/)
})

test('copy by the button writes the clipboard; a paste the browser refuses says so and changes nothing', async ({ page, browserName }) => {
  await open(page)
  // A browser that asks first, and whose user says no: the same in every engine.
  await page.evaluate(() => {
    const refuse = () => Promise.reject(new DOMException('Read permission denied.', 'NotAllowedError'))
    Object.defineProperty(navigator.clipboard, 'read', { configurable: true, value: refuse })
    Object.defineProperty(navigator.clipboard, 'readText', { configurable: true, value: refuse })
  })
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  const text = await call(page, 'text')
  await page.evaluate(() => {
    const set = DataTransfer.prototype.setData
    window.copiedTypes = []
    DataTransfer.prototype.setData = function (type, data) { window.copiedTypes.push(type); return set.call(this, type, data) }
  })
  await command(page, 'copy').click()
  await expect.poll(() => page.evaluate(() => window.copiedTypes)).toContain('text/html')
  expect(await page.evaluate(() => window.copiedTypes)).toContain('text/plain')
  await command(page, 'paste').click()
  await expect(page.locator('.ember-ribbon__notice')).toBeVisible()
  expect((await call(page, 'message')).length, browserName).toBeGreaterThan(10)
  expect(await call(page, 'text')).toBe(text)
  expect(await inDocument(page)).toBe(true)
})

// ---------------------------------------------------------------------------------------------------------------------
// The rest
// ---------------------------------------------------------------------------------------------------------------------

test('the screen tip names a control, its keys and what it does, after a rest', async ({ page }) => {
  await open(page)
  await command(page, 'bold').hover()
  const tip = page.locator('.ember-ribbon [role="tooltip"]')
  await expect(tip).toBeVisible()
  await expect(tip).toContainText('Fett')
  await expect(tip).toContainText(/(Strg\+|⌘)B/)
  const described = await command(page, 'bold').getAttribute('aria-describedby')
  expect(described).toBe(await tip.getAttribute('id'))
  await expect(command(page, 'bold')).toHaveAttribute('aria-keyshortcuts', /^(Control|Meta)\+B$/)
  await page.mouse.move(700, 600)
  await expect(tip).toBeHidden()
})

test('under forced colours a state is told by more than a fill @chromium', async ({ page }, testInfo) => {
  await page.emulateMedia({ forcedColors: 'active' })
  await open(page)
  await call(page, 'focus')
  await call(page, 'caret', 0, 3)
  await command(page, 'bold').click()
  const look = id => command(page, id).evaluate(button => {
    const style = getComputedStyle(button)
    return { background: style.backgroundColor, color: style.color, border: style.borderTopColor }
  })
  // The pointer is on the toggle that is on, and then it is not: the state wins.
  const under = await look('bold')
  await page.mouse.move(700, 600)
  const [on, off, unavailable] = [await look('bold'), await look('italic'), await look('indent-decrease')]
  expect([under.background, under.color]).toEqual([on.background, on.color])
  expect(on.background).not.toBe(off.background)
  expect(on.color).not.toBe(off.color)
  expect(unavailable.color).not.toBe(off.color)
  await page.screenshot({ path: testInfo.outputPath('forced-colors.png') })
})

test('a page that links the stylesheet itself gets no second one', async ({ page }) => {
  await page.route('**/ribbon', async route => {
    const answer = await route.fetch()
    const body = (await answer.text()).replace('<head>', '<head><style id="ember-ribbon-styles">.ember-ribbon {color: rgb(1, 2, 3)}</style>')
    await route.fulfill({ response: answer, body })
  })
  await open(page)
  expect(await page.locator('#ember-ribbon-styles').count()).toBe(1)
  expect(await ribbon(page).evaluate(element => getComputedStyle(element).color)).toBe('rgb(1, 2, 3)')
})
