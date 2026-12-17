import { test, expect } from '@playwright/test'

// The caret keys, the clipboard, editing and the mouse at a page edge in the browser page view
// (WL5.4c of docs/WORD-LEVEL-PLAN.md, 5.7.4): the rest of spike S-WL2's cases, run against
// `ember-page` with Ember's input and clipboard. The caret keys and the mouse stay the browser's;
// what is checked is where the engine puts the DOM's selection when the next line is on the next
// page, and what the input makes of it.

import { EDGES, SURFACE, call, domFocus, expectSound, leaveEvidence, nextFrame, open, openAtEdge, partRects, recordDomErrors, showEdge, whole } from './page-helpers.mjs'

const texts = (page) => call(page, 'texts')

/** The selection of the session as `[paragraph, offset]` for its anchor and its focus. */
async function selected(page) {
  await nextFrame(page)
  const value = await call(page, 'selection')
  const [anchor, focus] = value.includes('-') ? value.split('-') : [value, value]
  const point = (text) => text.split(':').map(Number)
  return { anchor: point(anchor), focus: point(focus), collapsed: !value.includes('-') }
}

async function press(page, key) {
  await page.keyboard.press(key)
  const now = await selected(page)
  const dom = await domFocus(page)
  return { block: now.focus[0], offset: now.focus[1], page: dom.page, x: dom.x, y: dom.y }
}

/** The middle of a letter between two others of the same word, on the first line of a part of a
  * text block or on its last.
  */
const letterInWord = (page, at, part, last) =>
  page.evaluate(([index, which, fromEnd]) => {
    const element = window.pages.partElements(index)[which]
    const range = document.createRange()
    const lines = []
    const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
    for (let node = walker.nextNode(); node; node = walker.nextNode())
      for (let i = 0; i < node.data.length; i++) {
        range.setStart(node, i)
        range.setEnd(node, i + 1)
        const rect = range.getBoundingClientRect()
        if (rect.height === 0) continue
        const middle = (rect.top + rect.bottom) / 2
        let line = lines.find((candidate) => middle >= candidate.top && middle <= candidate.bottom)
        if (!line) lines.push((line = { top: rect.top, bottom: rect.bottom, letters: [] }))
        line.letters.push({ node, i, rect })
      }
    lines.sort((a, b) => a.top - b.top)
    const letters = (fromEnd ? lines[lines.length - 1] : lines[0])?.letters ?? []
    const word = (letter) => /\p{L}/u.test(letter.node.data[letter.i])
    for (let k = 1; k + 1 < letters.length; k++) {
      const [before, here, after] = [letters[k - 1], letters[k], letters[k + 1]]
      if (word(before) && word(here) && word(after) && before.node === here.node && after.node === here.node)
        return { x: (here.rect.left + here.rect.right) / 2, y: (here.rect.top + here.rect.bottom) / 2 }
    }
    return null
  }, [at, part, last])

/** Per character of a text block, over all its parts in order: whether it is set heavy (bold). */
const heavy = (page, at) =>
  page.evaluate((index) => {
    const flags = []
    for (const element of window.pages.partElements(index)) {
      const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
      for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        const on = Number(getComputedStyle(node.parentElement).fontWeight) >= 600
        for (let n = 0; n < node.data.length; n++) flags.push(on)
      }
    }
    return flags
  }, at)

/** What Ember's clipboard writes for a copy or a cut of the selection, as text. */
const clip = (page, type) =>
  page.evaluate(([surface, kind]) => {
    const data = new DataTransfer()
    const event = new ClipboardEvent(kind, { bubbles: true, cancelable: true, clipboardData: data })
    Object.defineProperty(event, 'clipboardData', { value: data })
    document.querySelector(surface).dispatchEvent(event)
    return { plain: data.getData('text/plain'), types: [...data.types] }
  }, [SURFACE, type])

/** Pastes text, as the browser hands a paste to the editor. */
const paste = (page, text) =>
  page.evaluate(([surface, value]) => {
    const data = new DataTransfer()
    data.setData('text/plain', value)
    const event = new ClipboardEvent('paste', { bubbles: true, cancelable: true, clipboardData: data })
    Object.defineProperty(event, 'clipboardData', { value: data })
    document.querySelector(surface).dispatchEvent(event)
  }, [SURFACE, text])

test.describe('Keys, clipboard and mouse at page edges', () => {
  test.beforeEach(async ({ page }) => recordDomErrors(page))
  test.afterEach(async ({ page }, testInfo) => {
    await leaveEvidence(page, testInfo)
    await page.evaluate(() => window.pages?.dispose()).catch(() => {})
  })

  // -------------------------------------------------------------------------------------------
  // The caret keys
  // -------------------------------------------------------------------------------------------

  for (const kind of EDGES) {
    test(`left and right step over the edge inside a paragraph (edge ${kind})`, async ({ page }) => {
      const split = await openAtEdge(page, kind)
      test.skip(split === null, `no paragraph on two pages with its edge ${kind}`)
      await showEdge(page, split.at)
      expect(await call(page, 'caret', split.at, split.edge - 3, false)).toBe(true)

      const right = []
      for (let i = 0; i < 7; i++) right.push(await press(page, 'ArrowRight'))
      let last = split.edge - 3
      for (const step of right) {
        expect(step.block).toBe(split.at)
        expect(step.offset).toBeGreaterThanOrEqual(last)
        last = step.offset
      }
      expect(right[right.length - 1].offset).toBeGreaterThan(split.edge)
      expect(right[right.length - 1].page).toBe(split.second)

      const left = []
      for (let i = 0; i < 7; i++) left.push(await press(page, 'ArrowLeft'))
      for (const step of left) {
        expect(step.block).toBe(split.at)
        expect(step.offset).toBeLessThanOrEqual(last)
        last = step.offset
      }
      expect(left[left.length - 1].offset).toBeLessThan(split.edge)
      expect(left[left.length - 1].page).toBe(split.first)
      expect(await call(page, 'errorList')).toEqual([])
    })

    test(`Home and End stay on the line at the edge (edge ${kind})`, async ({ page }) => {
      const split = await openAtEdge(page, kind)
      test.skip(split === null, `no paragraph on two pages with its edge ${kind}`)
      await showEdge(page, split.at)

      // End on the last line of the first part: the end of that part, on the first page.
      expect(await call(page, 'caret', split.at, split.edge - 30, false)).toBe(true)
      const end = await press(page, 'End')
      expect(end.block).toBe(split.at)
      expect(end.page).toBe(split.first)
      expect(end.offset).toBeGreaterThanOrEqual(split.edge - 1)
      expect(end.offset).toBeLessThanOrEqual(split.edge)

      // Home on the first line of the second part: the start of that part, on the second page.
      expect(await call(page, 'caret', split.at, split.edge + 20, false)).toBe(true)
      const home = await press(page, 'Home')
      expect(home.block).toBe(split.at)
      expect(home.page).toBe(split.second)
      expect(home.offset).toBe(split.edge)

      // What is typed after Home begins the first line of the second page.
      const before = (await texts(page))[split.at]
      await page.keyboard.type('Q')
      expect((await texts(page))[split.at]).toBe(before.slice(0, split.edge) + 'Q' + before.slice(split.edge))
      expect((await domFocus(page)).page).toBe(split.second)
      await expectSound(page)
    })
  }

  test('down and up move between the last line of a page and the first of the next', async ({ page }) => {
    const split = await openAtEdge(page)
    await showEdge(page, split.at)
    expect(await call(page, 'caret', split.at, split.edge - 30, false)).toBe(true)
    const start = await domFocus(page)
    expect(start.page).toBe(split.first)

    const down = await press(page, 'ArrowDown')
    expect(down.block).toBe(split.at)
    expect(down.page).toBe(split.second)
    expect(down.offset).toBeGreaterThanOrEqual(split.edge)
    expect(down.offset).toBeLessThan(split.edge + 110)
    // The first line of the next page, not a later one, and the column kept.
    const [, second] = await partRects(page, split.at)
    expect(down.y).toBeLessThan(second.top + second.lineHeight)
    expect(Math.abs(down.x - start.x)).toBeLessThan(40)

    const up = await press(page, 'ArrowUp')
    expect(up.block).toBe(split.at)
    expect(up.page).toBe(split.first)
    expect(up.offset).toBeLessThanOrEqual(split.edge)
    expect(up.offset).toBeGreaterThan(split.edge - 110)

    // Typing there goes into the paragraph at that place.
    const before = (await texts(page))[split.at]
    await page.keyboard.type('!')
    expect((await texts(page))[split.at]).toBe(before.slice(0, up.offset) + '!' + before.slice(up.offset))
    await expectSound(page)
  })

  test('down and up move between two paragraphs on two pages', async ({ page }) => {
    await open(page, 'prose', 12, { breaks: true })
    const all = await texts(page)
    // A paragraph that ends a page whole, and one that begins the next page whole. Not a table's:
    // into a table the caret goes to the cell below it, and under other fonts a page began with
    // one.
    const inTable = (i) => page.evaluate((index) => window.pages.partElements(index)[0].closest('table') !== null, i)
    let at = -1
    for (let i = 0; i + 1 < all.length && at < 0; i++) {
      const [here, next] = [await call(page, 'parts', i), await call(page, 'parts', i + 1)]
      if (here.length === 1 && next.length === 1 && next[0].page === here[0].page + 1 && all[i].length > 40 && all[i + 1].length > 40 &&
        !(await inTable(i)) && !(await inTable(i + 1)))
        at = i
    }
    expect(at).toBeGreaterThanOrEqual(0)
    const pageOf = (await call(page, 'parts', at))[0].page
    await showEdge(page, at)
    expect(await call(page, 'caret', at, all[at].length - 3, false)).toBe(true)

    const down = await press(page, 'ArrowDown')
    expect(down.block).toBe(at + 1)
    expect(down.page).toBe(pageOf + 1)
    expect(down.offset).toBeLessThan(110)

    const up = await press(page, 'ArrowUp')
    expect(up.block).toBe(at)
    expect(up.page).toBe(pageOf)
    expect(up.offset).toBeGreaterThan(all[at].length - 110)
    expect(await call(page, 'errorList')).toEqual([])
  })

  test('down and up step between two columns of a page', async ({ page }) => {
    // D-WL159: from the lowest line of a column to the top line of the column beside it, at the same
    // distance from its left edge, and back. The engines step there each in their own way (D-WL101).
    await open(page, 'prose', 6, { breaks: true, columns: 2 })
    const all = await texts(page)
    // A paragraph whose first part ends a column and whose second begins the one beside it.
    const split = await page.evaluate((count) => {
      for (let at = 0; at < count; at++) {
        const parts = window.pages.partElements(at)
        if (parts.length !== 2 || parts[0].tagName !== 'P') continue
        const [left, right] = [...parts].map((part) => part.parentElement)
        if (!left.matches('.ember-page-column') || !right.matches('.ember-page-column')) continue
        if (left.closest('.ember-page') !== right.closest('.ember-page')) continue
        const [a, b] = [left.getBoundingClientRect(), right.getBoundingClientRect()]
        if (b.left < a.right) continue
        return { at, edge: window.pages.parts(at)[0].length, dx: b.left - a.left }
      }
      return null
    }, all.length)
    expect(split).not.toBeNull()
    await page.evaluate((index) => window.pages.partElements(index)[0].scrollIntoView({ block: 'center' }), split.at)
    await nextFrame(page)
    // A letter of a word on the first part's last line, a whole line as the one it continues on.
    const letter = await letterInWord(page, split.at, 0, true)
    expect(letter).not.toBeNull()
    await page.mouse.click(letter.x, letter.y)
    const start = await domFocus(page)
    const from = await selected(page)
    expect(from.focus[0]).toBe(split.at)
    expect(from.focus[1]).toBeLessThan(split.edge)

    const down = await press(page, 'ArrowDown')
    expect(down.block).toBe(split.at)
    expect(down.offset).toBeGreaterThanOrEqual(split.edge)
    expect(down.offset).toBeLessThan(split.edge + 60)
    expect(down.page).toBe(start.page)
    // The first line of the column beside, at the caret's distance from the column's edge.
    expect(Math.abs(down.x - split.dx - start.x)).toBeLessThan(20)

    const up = await press(page, 'ArrowUp')
    expect(up.block).toBe(split.at)
    expect(up.offset).toBeLessThan(split.edge)
    expect(Math.abs(up.offset - from.focus[1])).toBeLessThan(4)
    expect(Math.abs(up.x - start.x)).toBeLessThan(20)
    await expectSound(page)
  })

  test('Shift and the caret keys select across the edge, and typing replaces it', async ({ page }) => {
    const split = await openAtEdge(page)
    await showEdge(page, split.at)
    const text = (await texts(page))[split.at]

    expect(await call(page, 'caret', split.at, split.edge - 4, false)).toBe(true)
    for (let i = 0; i < 9; i++) await page.keyboard.press('Shift+ArrowRight')
    let now = await selected(page)
    expect(now.collapsed).toBe(false)
    expect(now.anchor).toEqual([split.at, split.edge - 4])
    expect(now.focus[0]).toBe(split.at)
    expect(now.focus[1]).toBeGreaterThan(split.edge)

    // The copy of it is one piece of text, where the DOM's own would break at the page.
    const copied = await clip(page, 'copy')
    expect(copied.plain).toBe(text.slice(split.edge - 4, now.focus[1]))

    expect(await call(page, 'caret', split.at, split.edge - 30, false)).toBe(true)
    await page.keyboard.press('Shift+ArrowDown')
    await page.keyboard.press('Shift+ArrowDown')
    now = await selected(page)
    expect(now.anchor).toEqual([split.at, split.edge - 30])
    expect(now.focus[0]).toBe(split.at)
    expect(now.focus[1]).toBeGreaterThan(split.edge)
    expect((await domFocus(page)).page).toBe(split.second)

    await page.keyboard.type('X')
    expect((await texts(page))[split.at]).toBe(text.slice(0, split.edge - 30) + 'X' + text.slice(now.focus[1]))
    await expectSound(page)
  })

  test('typing over a selection of several pages, undo, and select all', async ({ page }) => {
    await open(page, 'prose', 8)
    const before = await texts(page)
    const firstPage = await call(page, 'parts', 2)
    // A paragraph some pages behind the third.
    let far = -1
    for (let i = before.length - 1; i > 2; i--) {
      const parts = await call(page, 'parts', i)
      if (parts[0].page > firstPage[0].page + 1) { far = i; break }
    }
    expect(far).toBeGreaterThan(2)

    expect(await call(page, 'select', 2, 4, far, 6)).toBe(true)
    await page.keyboard.type('Z')
    const after = await texts(page)
    expect(after.length).toBe(before.length - (far - 2))
    expect(after[2]).toBe(before[2].slice(0, 4) + 'Z' + before[far].slice(6))
    await expectSound(page)

    await page.keyboard.press('ControlOrMeta+z')
    expect(await texts(page)).toEqual(before)
    await expectSound(page)

    await page.keyboard.press('ControlOrMeta+a')
    const all = await selected(page)
    expect(all.collapsed).toBe(false)
    expect(all.anchor[0]).toBe(0)
    expect(all.focus[0]).toBe(before.length - 1)
  })

  // -------------------------------------------------------------------------------------------
  // The clipboard
  // -------------------------------------------------------------------------------------------

  test('copy over whole pages keeps one line per paragraph', async ({ page }) => {
    const split = await openAtEdge(page)
    const all = await texts(page)
    expect(await call(page, 'select', split.at - 1, 0, split.at + 1, all[split.at + 1].length)).toBe(true)
    const copied = await clip(page, 'copy')
    expect(copied.plain.split(/\r?\n/).filter((line) => line.length > 0)).toEqual(all.slice(split.at - 1, split.at + 2))
  })

  test('cut over the edge and paste it back', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = await texts(page)
    expect(await call(page, 'select', split.at, split.edge - 20, split.at, split.edge + 20)).toBe(true)
    const cut = await clip(page, 'cut')
    expect(cut.plain).toBe(before[split.at].slice(split.edge - 20, split.edge + 20))
    const shortened = await texts(page)
    expect(shortened[split.at]).toBe(before[split.at].slice(0, split.edge - 20) + before[split.at].slice(split.edge + 20))
    await expectSound(page)

    await paste(page, cut.plain)
    expect(await texts(page)).toEqual(before)
    await expectSound(page)
  })

  test('pasting several lines at the edge makes paragraphs that flow over the pages', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = await texts(page)
    expect(await call(page, 'caret', split.at, split.edge, false)).toBe(true)
    const lines = ['Eins zwei drei.', 'Vier fünf sechs.', 'Sieben acht neun.']
    await paste(page, lines.join('\n'))

    const after = await texts(page)
    expect(after.length).toBe(before.length + lines.length - 1)
    expect(after[split.at]).toBe(before[split.at].slice(0, split.edge) + lines[0])
    expect(after[split.at + 1]).toBe(lines[1])
    expect(after[split.at + 2]).toBe(lines[2] + before[split.at].slice(split.edge))
    await expectSound(page)
  })

  test('a correction from the browser\'s spelling menu, in either part, is read back into the paragraph', async ({ page }) => {
    const split = await openAtEdge(page)
    // The browser replaces a word itself, as its spelling menu does (the flow view's twin of this is in
    // document-editor.spec.mjs): `beforeinput` with `insertReplacementText`, the word changed in its
    // text node, then `input`. Ember lets it and reads the part back over the paragraph's parts.
    const correct = (part, last, word) =>
      page.evaluate(([at, index, fromEnd, replacement]) => {
        const element = window.pages.partElements(at)[index]
        const nodes = []
        const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
        for (let node = walker.nextNode(); node; node = walker.nextNode()) nodes.push(node)
        // The first word of four letters or more in a text node of the part, or the last one.
        const found = []
        for (const node of nodes)
          for (const match of node.data.matchAll(/\p{L}{4,}/gu)) found.push([node, match.index, match[0].length])
        const [node, offset, length] = fromEnd ? found[found.length - 1] : found[0]
        const target = node.parentElement
        const allowed = target.dispatchEvent(
          new InputEvent('beforeinput', { inputType: 'insertReplacementText', data: replacement, bubbles: true, cancelable: true })
        )
        const old = node.data.slice(offset, offset + length)
        node.replaceData(offset, length, replacement)
        window.getSelection().collapse(node, offset + replacement.length)
        target.dispatchEvent(new InputEvent('input', { inputType: 'insertReplacementText', data: replacement, bubbles: true }))
        return { allowed, old }
      }, [split.at, part, last, word])

    const before = await texts(page)
    // In the second part: its first word.
    const second = await correct(1, false, 'Korrigiert')
    expect(second.allowed).toBe(true)
    const edgeText = before[split.at].slice(split.edge)
    const at = split.edge + edgeText.indexOf(second.old)
    let expected = before[split.at].slice(0, at) + 'Korrigiert' + before[split.at].slice(at + second.old.length)
    await nextFrame(page)
    expect((await texts(page))[split.at]).toBe(expected)
    await expectSound(page)

    // In the first part: its last word.
    const firstPart = await correct(0, true, 'Verbessert')
    expect(firstPart.allowed).toBe(true)
    const end = expected.lastIndexOf(firstPart.old, split.edge)
    expected = expected.slice(0, end) + 'Verbessert' + expected.slice(end + firstPart.old.length)
    await nextFrame(page)
    expect((await texts(page))[split.at]).toBe(expected)
    expect((await texts(page)).length).toBe(before.length)
    await expectSound(page)
  })

  // -------------------------------------------------------------------------------------------
  // Editing next to an edge
  // -------------------------------------------------------------------------------------------

  for (const kind of EDGES) {
    test(`at the edge itself: typing from both sides, Backspace and Delete, Enter and the join back (edge ${kind})`, async ({ page }) => {
      const split = await openAtEdge(page, kind)
      test.skip(split === null, `no paragraph on two pages with its edge ${kind}`)
      await showEdge(page, split.at)
      const before = await texts(page)
      const text = before[split.at]
      const edge = split.edge
      const block = async () => (await texts(page))[split.at]

      // Typing with the caret at the end of the first part, and at the start of the second.
      for (const [after, letter] of [[false, 'Q'], [true, 'R']]) {
        expect(await call(page, 'caret', split.at, edge, after)).toBe(true)
        await page.keyboard.type(letter)
        expect(await block()).toBe(text.slice(0, edge) + letter + text.slice(edge))
        await expectSound(page)
        await page.keyboard.press('Backspace')
        expect(await texts(page)).toEqual(before)
        await expectSound(page)
      }

      // Backspace at the first place of the second part takes the character before the edge, and
      // Delete at the last place of the first part the one after it: a character, not a break.
      expect(await call(page, 'caret', split.at, edge, true)).toBe(true)
      await page.keyboard.press('Backspace')
      expect(await block()).toBe(text.slice(0, edge - 1) + text.slice(edge))
      expect((await texts(page)).length).toBe(before.length)
      await expectSound(page)
      await page.keyboard.press('ControlOrMeta+z')
      expect(await texts(page)).toEqual(before)

      expect(await call(page, 'caret', split.at, edge, false)).toBe(true)
      await page.keyboard.press('Delete')
      expect(await block()).toBe(text.slice(0, edge) + text.slice(edge + 1))
      expect((await texts(page)).length).toBe(before.length)
      await expectSound(page)
      await page.keyboard.press('ControlOrMeta+z')
      expect(await texts(page)).toEqual(before)
      // Redo by the keyboard brings it back, and undo takes it out again.
      await page.keyboard.press('ControlOrMeta+Shift+z')
      expect(await block()).toBe(text.slice(0, edge) + text.slice(edge + 1))
      await expectSound(page)
      await page.keyboard.press('ControlOrMeta+z')
      expect(await texts(page)).toEqual(before)
      await expectSound(page)

      // Enter at the edge splits the paragraph there; Backspace joins it back.
      expect(await call(page, 'caret', split.at, edge, false)).toBe(true)
      await page.keyboard.press('Enter')
      const parted = await texts(page)
      expect(parted[split.at]).toBe(text.slice(0, edge))
      expect(parted[split.at + 1]).toBe(text.slice(edge))
      await expectSound(page)
      await page.keyboard.press('Backspace')
      expect(await texts(page)).toEqual(before)
      expect(await call(page, 'selection')).toBe(`${split.at}:${edge}`)
      await expectSound(page)
    })
  }

  test('text that grows and shrinks moves the edge line by line', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = await texts(page)
    expect(await call(page, 'caret', split.at, 10, false)).toBe(true)
    const added = 'Wachsen und schrumpfen. '.repeat(6)
    await page.keyboard.type(added)
    const grown = await call(page, 'parts', split.at)
    expect(grown[0].length).toBeLessThanOrEqual(split.edge + added.length)
    await expectSound(page)

    for (let i = 0; i < added.length; i++) await page.keyboard.press('Backspace')
    expect(await texts(page)).toEqual(before)
    expect((await call(page, 'parts', split.at))[0].length).toBe(split.edge)
    await expectSound(page)
  })

  test('marks over the edge: bold over both parts, and undone', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = await texts(page)
    // The prose has bold runs of its own, and under other fonts one stands in the paragraph at the
    // edge: what was heavy stays heavy, and the selection is added to it, or taken off it where all
    // of it was heavy already.
    const was = await heavy(page, split.at)
    expect(was.length).toBe(before[split.at].length)
    const [from, to] = [split.edge - 15, split.edge + 15]
    const all = was.slice(from, to).every(Boolean)
    expect(await call(page, 'select', split.at, from, split.at, to)).toBe(true)
    await page.keyboard.press('ControlOrMeta+b')
    await expectSound(page)

    const now = await heavy(page, split.at)
    expect(now).toEqual(was.map((on, n) => (n >= from && n < to ? !all : on)))
    // The first part ends at the edge: both parts are changed.
    expect([now[split.edge - 1], now[split.edge]]).toEqual([!all, !all])
    expect(await texts(page)).toEqual(before)

    await page.keyboard.press('ControlOrMeta+z')
    await expectSound(page)
    expect(await heavy(page, split.at)).toEqual(was)
  })

  test('a page far off screen takes the caret and the typing', async ({ page }) => {
    await open(page, 'prose', 24)
    const all = await texts(page)
    const last = all.length - 2
    const parts = await call(page, 'parts', last)
    expect(parts[0].page).toBeGreaterThan(10)
    // The page is off screen and skipped by the engine (content-visibility).
    const skipped = await page.evaluate(([surface, at]) => {
      const box = document.querySelectorAll(`${surface} .ember-page`)[at]
      return box.getBoundingClientRect().top > window.innerHeight
    }, [SURFACE, parts[0].page])
    expect(skipped).toBe(true)

    expect(await call(page, 'caret', last, 5, false)).toBe(true)
    await page.keyboard.type('fern ')
    expect((await texts(page))[last]).toBe(all[last].slice(0, 5) + 'fern ' + all[last].slice(5))
    await expectSound(page)
  })

  // -------------------------------------------------------------------------------------------
  // The mouse
  // -------------------------------------------------------------------------------------------

  test('a click lands in the part that was clicked, a drag selects across the edge', async ({ page }) => {
    const split = await openAtEdge(page)
    await showEdge(page, split.at)
    const text = (await texts(page))[split.at]
    const [first, second] = await partRects(page, split.at)

    await page.mouse.click(second.left + 120, second.top + second.lineHeight / 2)
    let now = await selected(page)
    expect(now.collapsed).toBe(true)
    expect(now.focus[0]).toBe(split.at)
    expect(now.focus[1]).toBeGreaterThan(split.edge)
    expect((await domFocus(page)).page).toBe(split.second)

    await page.mouse.click(first.left + 120, first.bottom - first.lineHeight / 2)
    now = await selected(page)
    expect(now.focus[0]).toBe(split.at)
    expect(now.focus[1]).toBeLessThan(split.edge)
    const from = now.focus[1]

    // Shift and a click on the next page: a selection over the edge.
    await page.keyboard.down('Shift')
    await page.mouse.click(second.left + 60, second.top + second.lineHeight / 2)
    await page.keyboard.up('Shift')
    now = await selected(page)
    expect(now.anchor).toEqual([split.at, from])
    expect(now.focus[0]).toBe(split.at)
    expect(now.focus[1]).toBeGreaterThan(split.edge)
    expect((await clip(page, 'copy')).plain).toBe(text.slice(from, now.focus[1]))

    // A drag from the first part to the second, begun outside that selection (inside it the press
    // would drag the selected text).
    await page.mouse.move(...whole(first.left + 60, first.bottom - first.lineHeight / 2))
    await page.mouse.down()
    await page.mouse.move(...whole(second.left + 200, second.top + second.lineHeight / 2), { steps: 8 })
    await page.mouse.up()
    now = await selected(page)
    expect(now.collapsed).toBe(false)
    expect(now.anchor[0]).toBe(split.at)
    expect(now.focus[0]).toBe(split.at)
    expect(now.anchor[1]).toBeLessThan(split.edge)
    expect(now.focus[1]).toBeGreaterThan(split.edge)
    const copied = await clip(page, 'copy')
    expect(copied.plain).toBe(text.slice(now.anchor[1], now.focus[1]))

    // Typing over it.
    await page.keyboard.type('#')
    expect((await texts(page))[split.at]).toBe(text.slice(0, now.anchor[1]) + '#' + text.slice(now.focus[1]))
    await expectSound(page)
  })

  test('a double click selects a word in either part', async ({ page }) => {
    const split = await openAtEdge(page)
    await showEdge(page, split.at)
    const text = (await texts(page))[split.at]
    await page.evaluate((surface) => {
      window.mostClicks = 0
      document.querySelector(surface).addEventListener('mousedown', (event) => (window.mostClicks = Math.max(window.mostClicks, event.detail)), true)
    }, SURFACE)
    // A letter inside a word, on the first line of the second part and on the last line of the first:
    // a place at a fixed distance from the edge meets a space in some fonts, and a double click on a
    // space selects that space (F-WL5P-11).
    const second = await letterInWord(page, split.at, 1, false)
    const first = await letterInWord(page, split.at, 0, true)
    expect(second).not.toBeNull()
    expect(first).not.toBeNull()
    for (const [x, y, onSecond] of [
      [second.x, second.y, true],
      [first.x, first.y, false]
    ]) {
      await page.evaluate(() => (window.mostClicks = 0))
      await page.mouse.dblclick(x, y)
      if ((await page.evaluate(() => window.mostClicks)) < 2) {
        // Playwright's Firefox over WebDriver BiDi gives no second press (`detail` stays 1): the word at
        // the place clicked is selected as the engine selects it for a double click (D-WL125).
        await page.evaluate(() => {
          const selection = getSelection()
          const node = selection.focusNode
          let from = selection.focusOffset
          let to = from
          while (from > 0 && /\S/.test(node.data[from - 1])) from--
          while (to < node.data.length && /\S/.test(node.data[to])) to++
          selection.setBaseAndExtent(node, from, node, to)
        })
      }
      const now = await selected(page)
      expect(now.collapsed).toBe(false)
      expect(now.anchor[0]).toBe(split.at)
      expect(now.focus[0]).toBe(split.at)
      const from = Math.min(now.anchor[1], now.focus[1])
      const to = Math.max(now.anchor[1], now.focus[1])
      // One word, with the space behind it where the engine takes that too.
      expect(text.slice(from, to).trim()).toMatch(/^\S+$/)
      if (onSecond) expect(from).toBeGreaterThanOrEqual(split.edge)
      else expect(to).toBeLessThanOrEqual(split.edge)
      expect((await domFocus(page)).page).toBe(onSecond ? split.second : split.first)
    }
    expect(await call(page, 'errorList')).toEqual([])
  })

  test('a drag over two pages selects their text', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 1500 })
    await open(page, 'prose', 6)
    const all = await texts(page)
    let above = -1
    let below = -1
    for (let i = 0; i < all.length; i++) {
      const parts = await call(page, 'parts', i)
      if (above < 0 && parts.length === 1 && parts[0].page === 0 && all[i].length > 80) above = i
      if (below < 0 && parts.length === 1 && parts[0].page === 1 && all[i].length > 80) below = i
    }
    expect(above).toBeGreaterThanOrEqual(0)
    expect(below).toBeGreaterThan(above)
    const [from] = await partRects(page, above)
    const [to] = await partRects(page, below)
    await page.mouse.move(...whole(from.left + 150, from.top + from.lineHeight / 2))
    await page.mouse.down()
    await page.mouse.move(...whole(from.left + 200, from.top + 200), { steps: 5 })
    await page.mouse.move(...whole(to.left + 250, to.top + to.lineHeight / 2), { steps: 10 })
    await page.mouse.up()
    const now = await selected(page)
    expect(now.collapsed).toBe(false)
    expect(now.anchor[0]).toBe(above)
    expect(now.focus[0]).toBe(below)
    // One line a paragraph, whatever the pages between.
    const lines = (await clip(page, 'copy')).plain.split(/\r?\n/)
    expect(lines.length).toBe(below - above + 1)
    expect(lines.slice(1, -1)).toEqual(all.slice(above + 1, below))
    expect(await call(page, 'errorList')).toEqual([])
  })

  // -------------------------------------------------------------------------------------------
  // Tabs
  // -------------------------------------------------------------------------------------------

  test('a tab in either part ends at a stop of the column, as in the whole paragraph', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = (await texts(page))[split.at]
    // Inside the second part's first line, then inside the first part's last line: the second tab
    // lengthens that line, and what wraps goes to the next page, not the tab.
    const later = split.edge + 30
    const earlier = split.edge - 25
    expect(await call(page, 'caret', split.at, later, true)).toBe(true)
    expect(await call(page, 'insertText', '\t')).toBe(true)
    expect(await call(page, 'caret', split.at, earlier, false)).toBe(true)
    expect(await call(page, 'insertText', '\t')).toBe(true)
    expect((await texts(page))[split.at]).toBe(
      before.slice(0, earlier) + '\t' + before.slice(earlier, later) + '\t' + before.slice(later)
    )
    await expectSound(page)

    // Where the text behind each tab begins, from the content's edge of its column: a default
    // stop, every half inch (48 px).
    const behind = await page.evaluate((index) =>
      [...window.pages.partElements(index)].map((part) => {
        const column = part.closest('.ember-page-column')
        const left = column.getBoundingClientRect().left + parseFloat(getComputedStyle(column).paddingLeft)
        const walker = document.createTreeWalker(part, NodeFilter.SHOW_TEXT)
        const found = []
        let tabbed = false
        for (let node = walker.nextNode(); node; node = walker.nextNode()) {
          for (let i = 0; i < node.data.length; i++) {
            if (node.data[i] === '\t') { tabbed = true; continue }
            if (tabbed) {
              const range = document.createRange()
              range.setStart(node, i)
              range.setEnd(node, i + 1)
              found.push(range.getBoundingClientRect().left - left)
              tabbed = false
            }
          }
        }
        return found
      }), split.at)
    // One tab in each part.
    expect(behind.map((xs) => xs.length)).toEqual([1, 1])
    for (const x of behind.flat()) {
      const stop = Math.round(x / 48) * 48
      expect(Math.abs(x - stop), `text behind a tab at ${x.toFixed(1)}`).toBeLessThanOrEqual(1)
      expect(stop).toBeGreaterThan(0)
    }
  })

  // -------------------------------------------------------------------------------------------
  // Decorations
  // -------------------------------------------------------------------------------------------

  test('a search match over the edge is painted in both parts', async ({ page }) => {
    const split = await openAtEdge(page)
    const text = (await texts(page))[split.at]
    const supported = await page.evaluate(() => typeof CSS !== 'undefined' && !!CSS.highlights && typeof Highlight === 'function')
    test.skip(!supported, 'no CSS Custom Highlight API in this engine')
    // Words at both sides of the edge, the space between them included.
    const query = text.slice(split.edge - 9, split.edge + 9)
    expect(await call(page, 'search', query)).toBeGreaterThanOrEqual(1)
    await nextFrame(page)
    const painted = await page.evaluate(([surface, first, second]) => {
      const pageOf = (node) =>
        Number((node.nodeType === 3 ? node.parentElement : node).closest('.ember-page')?.getAttribute('data-ember-page')) - 1
      const found = []
      for (const [, highlight] of CSS.highlights)
        for (const range of highlight)
          if (document.querySelector(surface).contains(range.startContainer))
            found.push({ from: pageOf(range.startContainer), to: pageOf(range.endContainer), text: range.toString() })
      return found.filter((range) => range.from === first && range.to === second)
    }, [SURFACE, split.first, split.second])
    expect(painted.map((range) => range.text)).toEqual([query])
    // Typing in the second part keeps the match where it was, minus what changed.
    expect(await call(page, 'caret', split.at, split.edge + 40, true)).toBe(true)
    await page.keyboard.type('x')
    await expectSound(page)
    expect(await call(page, 'search', query)).toBeGreaterThanOrEqual(1)
  })

  test('cells dragged over two pages are one selection, painted on both', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 1500 })
    await open(page, 'table', 80, { header: 1 })
    const all = await texts(page)
    // A cell in the last row of the first page and one in the first row of the second.
    const cells = await page.evaluate((count) => {
      const at = []
      for (let i = 0; i < count; i++) {
        const element = window.pages.partElements(i)[0]
        const cell = element?.closest('td, th')
        if (!cell || cell.closest('[data-ember-header-copy]')) continue
        at.push({ i, page: Number(cell.closest('.ember-page').getAttribute('data-ember-page')) - 1 })
      }
      const lastOfFirst = at.filter((cell) => cell.page === 0).pop()
      const firstOfSecond = at.find((cell) => cell.page === 1)
      return [lastOfFirst?.i, firstOfSecond?.i]
    }, all.length)
    expect(cells[0]).toBeGreaterThanOrEqual(0)
    expect(cells[1]).toBeGreaterThan(cells[0])
    const [from] = await partRects(page, cells[0])
    const [to] = await partRects(page, cells[1])
    await page.mouse.move(...whole(from.left + 5, from.top + from.lineHeight / 2))
    await page.mouse.down()
    await page.mouse.move(...whole(from.left + 5, from.top + 80), { steps: 4 })
    await page.mouse.move(...whole(to.left + 5, to.top + to.lineHeight / 2), { steps: 10 })
    await page.mouse.up()
    await nextFrame(page)
    expect(await call(page, 'selectionKind')).toBe('TableSelection')
    // The selected cells' background, on each page, and none on a cell outside.
    const shaded = await page.evaluate(([a, b]) => {
      const background = (i) => getComputedStyle(window.pages.partElements(i)[0].closest('td, th')).backgroundColor
      return { a: background(a), b: background(b), outside: background(b + 40) }
    }, cells)
    const clear = (color) => color === 'transparent' || color === 'rgba(0, 0, 0, 0)'
    expect(clear(shaded.a)).toBe(false)
    expect(shaded.b).toBe(shaded.a)
    expect(clear(shaded.outside)).toBe(true)

    // And back up: from the second page's cell to the first page's.
    await page.mouse.click(to.left + 5, to.top + to.lineHeight / 2)
    await page.mouse.move(...whole(to.left + 5, to.top + to.lineHeight / 2))
    await page.mouse.down()
    await page.mouse.move(...whole(to.left + 5, to.top - 30), { steps: 4 })
    await page.mouse.move(...whole(from.left + 5, from.top + from.lineHeight / 2), { steps: 10 })
    await page.mouse.up()
    await nextFrame(page)
    expect(await call(page, 'selectionKind')).toBe('TableSelection')
    const back = await page.evaluate(([a, b]) => {
      const background = (i) => getComputedStyle(window.pages.partElements(i)[0].closest('td, th')).backgroundColor
      return [background(a), background(b)]
    }, cells)
    expect(back).toEqual([shaded.a, shaded.a])
    expect(await call(page, 'errorList')).toEqual([])
  })

  // -------------------------------------------------------------------------------------------
  // Layout
  // -------------------------------------------------------------------------------------------

  test('a heading is never the last thing on a page', async ({ page }) => {
    await open(page, 'prose', 16)
    const ends = await call(page, 'pageEnds')
    expect(ends.length).toBe(await call(page, 'pageCount'))
    expect(ends.slice(0, -1).filter((end) => end.startsWith('Heading'))).toEqual([])
    expect(await call(page, 'fresh')).toBe('')
  })

  test('a table row is never divided, and header rows repeat', async ({ page }) => {
    await open(page, 'table', 80, { header: 1 })
    const ends = await call(page, 'pageEnds')
    expect(ends.length).toBeGreaterThan(1)
    // The rows of a table that crosses pages: every page shows whole rows (its shell is the part).
    const rows = await page.evaluate((surface) =>
      [...document.querySelectorAll(`${surface} .ember-page`)].map((box) => {
        const body = box.querySelector('.ember-page-body').getBoundingClientRect()
        return [...box.querySelectorAll('tr')].every((row) => {
          const rect = row.getBoundingClientRect()
          return rect.top >= body.top - 1 && rect.bottom <= body.bottom + 1
        })
      }), SURFACE)
    expect(rows.every(Boolean)).toBe(true)
    expect(await call(page, 'fresh')).toBe('')
  })
})
