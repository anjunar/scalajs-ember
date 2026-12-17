import { test, expect } from '@playwright/test'

// Input over page edges in the browser page view (WL5.4c of docs/WORD-LEVEL-PLAN.md, 5.7.4): the
// cases spike S-WL2 checked on its own page view, run against `ember-page` with Ember's input. A
// paragraph on two pages is two elements, and an offset at the edge is two places in the DOM.
//
// What stands here for an input method is its protocol, as in `composition.spec.mjs`:
// compositionstart, the text node changed as an input method changes it, compositionend. The hand
// test with a real one is in the plan (appendix F).

import { EDGES, SURFACE, call, divided, domFocus, expectSound, leaveEvidence, lineGaps, nextFrame, open, openAtEdge, partRects, recordDomErrors, showEdge } from './page-helpers.mjs'

// ---------------------------------------------------------------------------------------------
// Composition
// ---------------------------------------------------------------------------------------------

const start = (page) =>
  page.evaluate((surface) =>
    document.querySelector(surface).dispatchEvent(new CompositionEvent('compositionstart', { bubbles: true })), SURFACE)

/** The key an input method takes: every engine reports it as key code 229, before anything else. */
const processKey = (page) =>
  page.evaluate((surface) =>
    document.querySelector(surface).dispatchEvent(
      new KeyboardEvent('keydown', { keyCode: 229, key: 'Process', bubbles: true, cancelable: true })), SURFACE)

/** Puts `text` where the composition's text is, as an input method does: into the text node. */
const compose = (page, text) =>
  page.evaluate(([surface, value]) => {
    const selection = getSelection()
    const state = (window.composing ??= { node: selection.focusNode, at: selection.focusOffset, length: 0 })
    const host = document.querySelector(surface)
    state.node.replaceData(state.at, state.length, value)
    state.length = value.length
    selection.collapse(state.node, state.at + value.length)
    host.dispatchEvent(new CompositionEvent('compositionupdate', { bubbles: true, data: value }))
    host.dispatchEvent(new InputEvent('input', { inputType: 'insertCompositionText', data: value, bubbles: true, isComposing: true }))
  }, [SURFACE, text])

const end = async (page, text) => {
  await page.evaluate(([surface, value]) => {
    window.composing = undefined
    document.querySelector(surface).dispatchEvent(new CompositionEvent('compositionend', { bubbles: true, data: value }))
  }, [SURFACE, text])
  await page.waitForFunction(() => !window.pages.composing())
}

/** Marks the elements of a text block and its runs, to see afterwards whether they are the same. */
const mark = (page, at) =>
  page.evaluate((index) => {
    window.pages.partElements(index).forEach((element, n) => (element.pageMark = `part${n + 1}`))
    window.pages.runElements(index).forEach((element, n) => (element.pageMark = `run${n + 1}`))
  }, at)

const marks = (page, at) =>
  page.evaluate((index) => ({
    parts: [...window.pages.partElements(index)].map((element) => element.pageMark ?? ''),
    runs: [...window.pages.runElements(index)].map((element) => element.pageMark ?? ''),
    lengths: [...window.pages.partElements(index)].map((element) => element.textContent.length),
  }), at)

/** Opens prose with a paragraph on two pages whose first part holds a text node longer than its
  * whole second part: the paragraph, and the offset where that node ends. Replaced by one
  * character, the node leaves a paragraph that fits where its first part stood.
  */
async function openAtLongNode(page) {
  for (const size of [6, 12, 24]) {
    await open(page, 'prose', size)
    const found = await page.evaluate(() => {
      const count = window.pages.texts().length
      for (let at = 0; at < count; at++) {
        const parts = window.pages.parts(at)
        if (parts.length !== 2) continue
        // A paragraph of the body: a cell's may break with its row since WL9 (F-WL10-1).
        if (window.pages.partElements(at)[0].closest('table') !== null) continue
        const walker = document.createTreeWalker(window.pages.partElements(at)[0], NodeFilter.SHOW_TEXT)
        let offset = 0
        for (let node = walker.nextNode(); node; node = walker.nextNode()) {
          offset += node.data.length
          if (node.data.length > parts[1].length + 8) return { at, offset }
        }
      }
      return null
    })
    if (found) return found
    await call(page, 'dispose')
  }
  return null
}

test.describe('Input over page edges', () => {
  test.beforeEach(async ({ page }) => recordDomErrors(page))
  test.afterEach(async ({ page }, testInfo) => {
    await leaveEvidence(page, testInfo)
    await page.evaluate(() => window.pages?.dispose()).catch(() => {})
  })

  for (const kind of EDGES) for (const side of ['end of the first part', 'start of the second part']) {
    test(`a composition at the ${side} holds the pages until it ends (edge ${kind})`, async ({ page }) => {
      const split = await openAtEdge(page, kind)
      test.skip(split === null, `no paragraph on two pages with its edge ${kind}`)
      const before = (await call(page, 'texts'))[split.at]
      const second = side.startsWith('start')
      expect(await call(page, 'caret', split.at, split.edge, second)).toBe(true)
      expect((await domFocus(page)).page).toBe(second ? split.second : split.first)
      // From compositionstart on, nothing may compose or move. Before it the view may still lay out
      // again: Firefox sets system-font text anew a moment after the load (D-WL92).
      await start(page)
      await mark(page, split.at)
      const quiet = await call(page, 'stats')
      const held = await marks(page, split.at)

      for (const step of ['n', 'に', 'にh', 'にほ', 'にほn', 'にほん']) await compose(page, step)
      await nextFrame(page)

      // While it runs: the document follows the text, the pages are not composed again, the
      // elements are the same elements, and the text stands where the input method put it.
      expect(await call(page, 'composing')).toBe(true)
      expect((await call(page, 'stats')).compositions).toBe(quiet.compositions)
      expect((await call(page, 'texts'))[split.at]).toBe(
        before.slice(0, split.edge) + 'にほん' + before.slice(split.edge)
      )
      const during = await marks(page, split.at)
      expect(during.parts).toEqual(held.parts)
      expect(during.runs).toEqual(held.runs)
      expect(during.lengths[second ? 1 : 0]).toBe(held.lengths[second ? 1 : 0] + 3)
      expect(during.lengths[second ? 0 : 1]).toBe(held.lengths[second ? 0 : 1])

      await end(page, 'にほん')
      expect((await call(page, 'texts'))[split.at]).toBe(
        before.slice(0, split.edge) + 'にほん' + before.slice(split.edge)
      )
      expect(await call(page, 'selection')).toBe(`${split.at}:${split.edge + 3}`)
      await expectSound(page)

      // One composition is one step of history.
      await page.keyboard.press('ControlOrMeta+z')
      expect((await call(page, 'texts'))[split.at]).toBe(before)
      await expectSound(page)
      // And typing goes on at once.
      await page.keyboard.type('weiter')
      expect((await call(page, 'texts'))[split.at].includes('weiter')).toBe(true)
      await expectSound(page)
    })
  }

  test('a composition that outgrows its page is laid out again only when it ends', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = (await call(page, 'texts'))[split.at]
    const at = Math.max(0, split.edge - 40)
    expect(await call(page, 'caret', split.at, at, false)).toBe(true)
    const long = 'かな漢字変換の長い文節。'.repeat(8)
    await start(page)
    await mark(page, split.at)
    const quiet = await call(page, 'stats')
    await compose(page, long.slice(0, 30))
    await compose(page, long)
    await nextFrame(page)
    expect((await marks(page, split.at)).parts).toEqual(['part1', 'part2'])
    expect((await call(page, 'stats')).compositions).toBe(quiet.compositions)
    // The text that no longer fits shows below the body, in the page's own bottom margin.
    const overflow = await page.evaluate((index) => {
      const element = window.pages.partElements(index)[0]
      const body = element.closest('.ember-page-body').getBoundingClientRect()
      return element.getBoundingClientRect().bottom - body.bottom
    }, split.at)
    expect(overflow).toBeGreaterThan(0)

    await end(page, long)
    expect((await call(page, 'texts'))[split.at]).toBe(before.slice(0, at) + long + before.slice(at))
    await expectSound(page)
    const parts = await call(page, 'parts', split.at)
    expect(parts.length).toBeGreaterThanOrEqual(2)
    expect(parts[0].length).not.toBe(split.edge)
  })

  test('an input method over a selection across the edge finds a caret', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = (await call(page, 'texts'))[split.at]
    const from = split.edge - 5
    const to = split.edge + 5
    expect(await call(page, 'select', split.at, from, split.at, to)).toBe(true)

    // The key comes first: the document takes the selection out, and the input method writes at a
    // caret, in one element.
    await processKey(page)
    expect((await call(page, 'texts'))[split.at]).toBe(before.slice(0, from) + before.slice(to))
    expect(await call(page, 'selection')).toBe(`${split.at}:${from}`)
    await start(page)
    await compose(page, '日本')
    await end(page, '日本')
    expect((await call(page, 'texts'))[split.at]).toBe(before.slice(0, from) + '日本' + before.slice(to))
    await expectSound(page)
  })

  test('a composition whose end never comes is over at the next key that is not its own', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = (await call(page, 'texts'))[split.at]
    expect(await call(page, 'caret', split.at, split.edge, false)).toBe(true)
    await start(page)
    await compose(page, 'か')
    await page.evaluate(() => (window.composing = undefined))
    expect(await call(page, 'composing')).toBe(true)

    // No compositionend: the next key that is not the input method's says it is over.
    await page.keyboard.type('x')
    expect(await call(page, 'composing')).toBe(false)
    expect((await call(page, 'texts'))[split.at]).toBe(
      before.slice(0, split.edge) + 'かx' + before.slice(split.edge)
    )
    await expectSound(page)
  })

  test('what the browser writes into another block while it composes is put back', async ({ page }) => {
    const split = await openAtEdge(page)
    const others = await call(page, 'texts')
    expect(await call(page, 'caret', split.at, split.edge, false)).toBe(true)

    await start(page)
    await compose(page, 'ね')
    // An engine that writes where it should not: into the paragraph before, outside the run that
    // composes.
    await page.evaluate((index) => {
      const element = window.pages.partElements(index)[0]
      const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
      walker.nextNode().appendData('ZZ')
    }, split.at - 1)
    await end(page, 'ね')

    const texts = await call(page, 'texts')
    expect(texts[split.at - 1]).toBe(others[split.at - 1])
    expect(texts[split.at]).toBe(others[split.at].slice(0, split.edge) + 'ね' + others[split.at].slice(split.edge))
    await expectSound(page)
  })

  test('a part the browser takes out of its column while it composes is built again', async ({ page }) => {
    // F-WL5P-12: Chromium, joining a paragraph over an edge, takes the second part's element out of
    // its column, which names no block. The view kept the part, which showed nothing, and a later
    // placement before it failed in the DOM. No claim on the text, as in F-WL5P-10.
    const split = await openAtEdge(page)
    expect(await call(page, 'caret', split.at, split.edge - 3, false)).toBe(true)

    await start(page)
    await compose(page, 'ね')
    await page.evaluate((index) => window.pages.partElements(index)[1].remove(), split.at)
    await end(page, 'ね')

    await expectSound(page)
    expect(await call(page, 'inputState')).toBe('Ready')
  })

  test('a composition that ends with its paragraph on one page waits for the part the browser took out', async ({ page }) => {
    // F-WL5P-13: the input reads the composition's text in the task of its end, after the view has
    // stopped holding the pages, and the view laid that commit out at once. The paragraph, shorter,
    // now stood on its first page: the next block went to the top of the second page's column,
    // before the part the browser had taken out, and the DOM refused the move. Under the CI's
    // fonts the test above came to that by itself; here the composition replaces a text node longer
    // than the whole second part, which lays the paragraph out on one page under any fonts.
    const found = await openAtLongNode(page)
    expect(found).not.toBeNull()
    await showEdge(page, found.at)
    expect(await call(page, 'caret', found.at, found.offset, false)).toBe(true)

    await start(page)
    await page.evaluate(() => {
      const selection = getSelection()
      window.composing = { node: selection.focusNode, at: 0, length: selection.focusOffset }
    })
    await compose(page, 'ね')
    await page.evaluate((index) => window.pages.partElements(index)[1].remove(), found.at)
    await end(page, 'ね')

    await expectSound(page)
    expect(await call(page, 'inputState')).toBe('Ready')
    expect((await call(page, 'parts', found.at)).length).toBe(1)
  })

  test('an input without beforeinput in the second part is read back over both parts', async ({ page }) => {
    const split = await openAtEdge(page)
    const before = (await call(page, 'texts'))[split.at]
    expect(await call(page, 'caret', split.at, split.edge + 5, false)).toBe(true)
    expect((await domFocus(page)).page).toBe(split.second)

    // What autocorrect or a dictation does: the text node changes, and only `input` says so.
    await page.evaluate((surface) => {
      const selection = getSelection()
      selection.focusNode.insertData(selection.focusOffset, 'Q')
      selection.collapse(selection.focusNode, selection.focusOffset + 1)
      document.querySelector(surface).dispatchEvent(new InputEvent('input', { inputType: 'insertText', data: 'Q', bubbles: true }))
    }, SURFACE)

    expect((await call(page, 'texts'))[split.at]).toBe(
      before.slice(0, split.edge + 5) + 'Q' + before.slice(split.edge + 5)
    )
    await expectSound(page)
  })

  // -------------------------------------------------------------------------------------------
  // Chromium's own input method pipeline
  // -------------------------------------------------------------------------------------------
  //
  // S-WL2 drove Chromium's input method through the DevTools protocol besides the protocol above:
  // the engine writes the composition itself, as it does for a real input method. The other engines
  // have no such door. These tests carry the tag @chromium, and the projects of the other engines
  // leave them out instead of skipping them (D-WL125, playwright.config.mjs).

  const pipeline = (page) => page.context().newCDPSession(page)

  for (const kind of EDGES) for (const second of [false, true]) {
    test(`Chromium's own input method at the ${second ? 'start of the second part' : 'end of the first part'} (edge ${kind})`, { tag: '@chromium' }, async ({ page }) => {
      const split = await openAtEdge(page, kind)
      await showEdge(page, split.at)
      const before = (await call(page, 'texts'))[split.at]
      expect(await call(page, 'caret', split.at, split.edge, second)).toBe(true)
      expect((await domFocus(page)).page).toBe(second ? split.second : split.first)
      await nextFrame(page)
      await mark(page, split.at)
      const quiet = await call(page, 'stats')
      const held = await marks(page, split.at)

      const client = await pipeline(page)
      await client.send('Input.imeSetComposition', { text: 'n', selectionStart: 1, selectionEnd: 1 })
      await client.send('Input.imeSetComposition', { text: 'に', selectionStart: 1, selectionEnd: 1 })
      await client.send('Input.imeSetComposition', { text: 'にほん', selectionStart: 3, selectionEnd: 3 })
      await nextFrame(page)

      // While it runs nothing is composed again, the elements are the same, and the composed text
      // stands in the part where the caret was.
      expect(await call(page, 'composing')).toBe(true)
      expect((await call(page, 'stats')).compositions).toBe(quiet.compositions)
      const during = await marks(page, split.at)
      expect(during.parts).toEqual(held.parts)
      expect(during.runs).toEqual(held.runs)
      expect(during.lengths[second ? 1 : 0]).toBe(held.lengths[second ? 1 : 0] + 3)
      expect(during.lengths[second ? 0 : 1]).toBe(held.lengths[second ? 0 : 1])

      // The candidate is chosen: the composition is replaced by the final text, one step of history.
      await client.send('Input.insertText', { text: '日本' })
      await page.waitForFunction(() => !window.pages.composing())
      expect((await call(page, 'texts'))[split.at]).toBe(before.slice(0, split.edge) + '日本' + before.slice(split.edge))
      expect(await call(page, 'selection')).toBe(`${split.at}:${split.edge + 2}`)
      await expectSound(page)
      await page.keyboard.press('ControlOrMeta+z')
      expect((await call(page, 'texts'))[split.at]).toBe(before)
      await expectSound(page)
      await page.keyboard.type('weiter')
      expect((await call(page, 'texts'))[split.at].includes('weiter')).toBe(true)
      await expectSound(page)
    })
  }

  // Over a selection across the edge, begun with the input method's key as a keyboard's input
  // method begins it (D-WL93), with the paragraph on screen and with its pages scrolled away and
  // skipped by the engine (content-visibility).
  for (const kind of EDGES) for (const shown of [true, false]) {
    test(`Chromium's own input method over a selection across the edge, begun with its key (edge ${kind}, pages ${shown ? 'on screen' : 'off screen'})`, { tag: '@chromium' }, async ({ page }) => {
      const split = await openAtEdge(page, kind)
      const before = (await call(page, 'texts'))[split.at]
      const count = (await call(page, 'texts')).length
      const from = split.edge - 6
      const to = split.edge + 6
      if (shown) await showEdge(page, split.at)
      expect(await call(page, 'select', split.at, from, split.at, to)).toBe(true)
      if (!shown) await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight))
      await nextFrame(page)
      const onScreen = await page.evaluate((index) => {
        const rect = window.pages.partElements(index)[0].getBoundingClientRect()
        return rect.bottom > 0 && rect.top < window.innerHeight
      }, split.at)
      expect(onScreen).toBe(shown)

      const client = await pipeline(page)
      await processKey(page)
      await client.send('Input.imeSetComposition', { text: 'に', selectionStart: 1, selectionEnd: 1 })
      await client.send('Input.imeSetComposition', { text: 'にほん', selectionStart: 3, selectionEnd: 3 })
      await client.send('Input.insertText', { text: '日本' })
      await page.waitForTimeout(250)
      // An end that never came is told by the next key that is not the input method's (D-WL94).
      if (await call(page, 'composing')) await page.keyboard.press('End')
      await page.waitForFunction(() => !window.pages.composing())
      expect((await call(page, 'texts'))[split.at]).toBe(before.slice(0, from) + '日本' + before.slice(to))
      expect((await call(page, 'texts')).length).toBe(count)
      await expectSound(page)
    })
  }

  // Without the key, the engine is left to itself over two elements (F-WL2-8). No claim on the text:
  // what must hold is that the editor hears the next key and that the pages are the document's.
  for (const kind of EDGES) for (const shown of [true, false]) {
    test(`Chromium's own input method over a selection across the edge without its key leaves the editor sound (edge ${kind}, pages ${shown ? 'on screen' : 'off screen'})`, { tag: '@chromium' }, async ({ page }) => {
      const split = await openAtEdge(page, kind)
      if (shown) await showEdge(page, split.at)
      expect(await call(page, 'select', split.at, split.edge - 6, split.at, split.edge + 6)).toBe(true)
      if (!shown) await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight))
      await nextFrame(page)

      const client = await pipeline(page)
      await client.send('Input.imeSetComposition', { text: 'にほん', selectionStart: 3, selectionEnd: 3 })
      await nextFrame(page)
      await client.send('Input.insertText', { text: '日本' })
      await page.waitForTimeout(250)
      await page.keyboard.press('End')
      await page.waitForFunction(() => !window.pages.composing())
      await expectSound(page)
      // The editor hears the next key: it lands once, in the paragraph where the pages are on
      // screen. Off screen, Chromium writes the composition into a block near the view, and the
      // caret is there (F-WL5P-10).
      expect(await call(page, 'inputState')).toBe('Ready')
      const text = async () => shown ? (await call(page, 'texts'))[split.at] : (await call(page, 'texts')).join('\n')
      const ready = await text()
      await page.keyboard.type('x')
      const typed = await text()
      expect(typed.length).toBe(ready.length + 1)
      expect(typed.split('x').length).toBe(ready.split('x').length + 1)
      await expectSound(page)
    })
  }

  // -------------------------------------------------------------------------------------------
  // Justified text
  // -------------------------------------------------------------------------------------------

  test('justified text: the last line before a page edge is set like the lines above it', async ({ page }) => {
    const split = await openAtEdge(page)
    const plain = await call(page, 'parts', split.at)
    expect(await call(page, 'justify')).toBe(true)
    await expectSound(page)

    // Justified or not, the lines are the same lines.
    expect(await call(page, 'parts', split.at)).toEqual(plain)
    const gaps = await lineGaps(page, split.at)
    expect(gaps.length).toBe(2)
    const flush = (gap) => Math.abs(gap) <= 1.5
    // The engine justifies text whose white space is kept: an inner line of the first part.
    expect(gaps[0].slice(0, -1).every(flush)).toBe(true)
    // The last line before the edge reaches the right edge like the lines above it.
    expect(gaps[0][gaps[0].length - 1], `gaps ${gaps[0].map((g) => g.toFixed(1))}`).toBeLessThanOrEqual(1.5)
    // The paragraph's own last line stays ragged.
    expect(gaps[1][gaps[1].length - 1]).toBeGreaterThan(1.5)
    // And the text of the first part still ends in its body: the line the generated box takes has
    // no ink, and its height the part's margin takes back.
    const overflow = await page.evaluate((index) => {
      const element = window.pages.partElements(index)[0]
      const range = document.createRange()
      range.selectNodeContents(element)
      const ink = [...range.getClientRects()].filter((rect) => rect.width > 0)
      return Math.max(...ink.map((rect) => rect.bottom)) - element.closest('.ember-page-body').getBoundingClientRect().bottom
    }, split.at)
    expect(overflow).toBeLessThanOrEqual(1)
  })

  // -------------------------------------------------------------------------------------------
  // The mouse
  // -------------------------------------------------------------------------------------------

  test('a triple click selects the paragraph on both pages', async ({ page }) => {
    const split = await openAtEdge(page)
    await showEdge(page, split.at)
    const [, second] = await partRects(page, split.at)
    await page.evaluate((surface) => {
      window.mostClicks = 0
      document.querySelector(surface).addEventListener('mousedown', (event) => (window.mostClicks = Math.max(window.mostClicks, event.detail)), true)
    }, SURFACE)
    const x = second.left + 100
    const y = second.top + second.lineHeight / 2
    await page.mouse.click(x, y, { clickCount: 3 })
    if ((await page.evaluate(() => window.mostClicks)) < 3) {
      // Playwright's Firefox over WebDriver BiDi counts no third press (`detail` stops at 2). The press
      // the engine sends for a third click is sent here: it is what the view answers (D-WL100, D-WL125).
      await page.evaluate(({ x, y }) => {
        const target = document.elementFromPoint(x, y)
        const init = { bubbles: true, cancelable: true, composed: true, clientX: x, clientY: y, button: 0, detail: 3, view: window }
        target.dispatchEvent(new MouseEvent('mousedown', init))
        target.dispatchEvent(new MouseEvent('mouseup', init))
        target.dispatchEvent(new MouseEvent('click', init))
      }, { x, y })
    }
    await nextFrame(page)
    expect(await call(page, 'selection')).toBe(`${split.at}:0-${split.at}:${split.length}`)
    expect(await call(page, 'errorList')).toEqual([])
  })

  test('a press beside the text lands at the nearest place of the nearest body', async ({ page }) => {
    const split = await openAtEdge(page)
    await showEdge(page, split.at)
    const before = await call(page, 'texts')
    const [first, second] = await partRects(page, split.at)
    const lastLine = first.bottom - first.lineHeight / 2
    const pages = await page.evaluate((surface) =>
      [...document.querySelectorAll(`${surface} .ember-page`)].map((box) => {
        const rect = box.getBoundingClientRect()
        return { top: rect.top, bottom: rect.bottom }
      }), SURFACE)
    const above = pages[split.first]
    const belowPage = pages[split.second]
    const places = {
      bottomMargin: [first.left + 200, above.bottom - 20, [split.edge]],
      gapNearAbove: [first.left + 200, above.bottom + 4, [split.edge]],
      gapNearBelow: [first.left + 200, belowPage.top - 4, [split.edge]],
      topMargin: [second.left + 200, belowPage.top + 20, [split.edge]],
      rightOfText: [first.right + 40, lastLine, [split.edge - 1, split.edge]],
    }
    for (const [name, [x, y, expected]] of Object.entries(places)) {
      expect(await call(page, 'caret', split.at, 3, false)).toBe(true)
      await page.mouse.click(x, y)
      await nextFrame(page)
      const now = await call(page, 'selection')
      const [block, offset] = now.split(':').map(Number)
      expect(block, `${name}: ${now}`).toBe(split.at)
      expect(expected, `${name}: ${now}`).toContain(offset)
      // What is typed there goes into the document at that place.
      await page.keyboard.type('q')
      const typed = await call(page, 'texts')
      expect(typed[split.at], name).toBe(before[split.at].slice(0, offset) + 'q' + before[split.at].slice(offset))
      await page.keyboard.press('Backspace')
      expect(await call(page, 'texts')).toEqual(before)
    }
    // Left of a line: its start, which is a line start of the paragraph before the edge.
    expect(await call(page, 'caret', split.at, 3, false)).toBe(true)
    await page.mouse.click(first.left - 40, lastLine)
    await nextFrame(page)
    const [block, offset] = (await call(page, 'selection')).split(':').map(Number)
    expect(block).toBe(split.at)
    expect(offset).toBeGreaterThan(0)
    expect(offset).toBeLessThan(split.edge)
    expect(await call(page, 'errorList')).toEqual([])
    await expectSound(page)
  })
})

