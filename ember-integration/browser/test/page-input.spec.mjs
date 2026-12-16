import { test, expect } from '@playwright/test'

// Input over page edges in the browser page view (WL5.4c of docs/WORD-LEVEL-PLAN.md, 5.7.4): the
// cases spike S-WL2 checked on its own page view, run against `ember-page` with Ember's input. A
// paragraph on two pages is two elements, and an offset at the edge is two places in the DOM.
//
// What stands here for an input method is its protocol, as in `composition.spec.mjs`:
// compositionstart, the text node changed as an input method changes it, compositionend. The hand
// test with a real one is in the plan (appendix F).

const SURFACE = '#root .ember-page-surface:not(.ember-page-measure)'

async function open(page, kind, size, options = {}) {
  await page.goto('/pages')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([k, s, b, h]) => window.pages.mount(document.getElementById('root'), k, s, b, h),
    [kind, size, options.breaks ?? false, options.header ?? 1]
  )
  expect(error).toBe('')
  await page.evaluate(() => window.pages.focus())
}

const call = (page, name, ...args) =>
  page.evaluate(([method, values]) => window.pages[method](...values), [name, args])

const nextFrame = (page) =>
  page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))))

/** The two kinds of page edge in a paragraph: inside a run, where one run is shown by two
  * elements, and at a run boundary, where each page has its own runs.
  */
const EDGES = ['inside a run', 'at a run boundary']

/** The first text block that stands on two pages, with the offset its second part begins at. */
async function divided(page, kind = 'any') {
  const count = (await call(page, 'texts')).length
  for (let at = 0; at < count; at++) {
    const parts = await call(page, 'parts', at)
    if (parts.length !== 2) continue
    const edge = parts[0].length
    const runs = await call(page, 'runLengths', at)
    const boundaries = []
    let sum = 0
    for (const length of runs) boundaries.push((sum += length))
    const atBoundary = boundaries.includes(edge)
    if (kind === 'inside a run' && atBoundary) continue
    if (kind === 'at a run boundary' && !atBoundary) continue
    return { at, edge, first: parts[0].page, second: parts[1].page, length: edge + parts[1].length }
  }
  return null
}

/** Opens prose with a paragraph on two pages whose edge is of that kind. */
async function openAtEdge(page, kind = 'any') {
  for (const size of [6, 12, 24, 48]) {
    await open(page, 'prose', size)
    const found = await divided(page, kind)
    if (found) return found
    await call(page, 'dispose')
  }
  return null
}

/** Everything that must hold after an edit: no error, and the pages a new view lays out. */
async function expectSound(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  expect(await call(page, 'errorList')).toEqual([])
  expect(await call(page, 'fresh')).toBe('')
}

/** Where the DOM's selection focus is: the page it is on, and whether it is in text. */
const domFocus = (page) =>
  page.evaluate((surface) => {
    const selection = getSelection()
    if (selection.rangeCount === 0 || selection.focusNode === null) return null
    const node = selection.focusNode
    const element = node.nodeType === Node.TEXT_NODE ? node.parentElement : node
    const pages = [...document.querySelectorAll(`${surface} .ember-page`)]
    return {
      page: pages.findIndex((box) => box.contains(element)),
      inText: node.nodeType === Node.TEXT_NODE,
    }
  }, SURFACE)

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

test.describe('Input over page edges', () => {
  test.afterEach(async ({ page }) => {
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
    await page.mouse.click(second.left + 100, second.top + second.lineHeight / 2, { clickCount: 3 })
    test.skip((await page.evaluate(() => window.mostClicks)) < 3, 'the driver gives no triple click in this engine: by hand')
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

/** For every line of each part of a text block: how far its last visible character ends before the
  * part's right edge.
  */
const lineGaps = (page, at) =>
  page.evaluate((index) => {
    return [...window.pages.partElements(index)].map((element) => {
      const right = element.getBoundingClientRect().right - parseFloat(getComputedStyle(element).paddingRight)
      const range = document.createRange()
      const lines = []
      const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
      for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        for (let i = 0; i < node.data.length; i++) {
          if (node.data[i] === ' ') continue
          range.setStart(node, i)
          range.setEnd(node, i + 1)
          const rect = range.getBoundingClientRect()
          if (rect.height === 0) continue
          const middle = (rect.top + rect.bottom) / 2
          let line = lines.find((candidate) => middle >= candidate.top && middle <= candidate.bottom)
          if (!line) lines.push((line = { top: rect.top, bottom: rect.bottom, right: rect.right }))
          line.right = Math.max(line.right, rect.right)
        }
      }
      return lines.sort((a, b) => a.top - b.top).map((line) => right - line.right)
    })
  }, at)

/** The rectangles of the parts of a text block, with their line height. */
const partRects = (page, at) =>
  page.evaluate((index) =>
    [...window.pages.partElements(index)].map((element) => {
      const rect = element.getBoundingClientRect()
      const style = getComputedStyle(element)
      const probe = document.createRange()
      probe.selectNodeContents(element)
      const lines = [...probe.getClientRects()].filter((r) => r.height > 0)
      return {
        left: rect.left,
        top: rect.top,
        right: rect.right,
        bottom: rect.bottom,
        lineHeight: lines.length > 0 ? lines[0].height : parseFloat(style.lineHeight) || 20,
      }
    }), at)

/** Scrolls so that the edge between the two parts of a text block is in the middle of the view. */
async function showEdge(page, at) {
  await page.evaluate((index) => {
    const parts = window.pages.partElements(index)
    const first = parts[0].getBoundingClientRect()
    const second = parts[parts.length - 1].getBoundingClientRect()
    window.scrollBy(0, (first.bottom + second.top) / 2 - window.innerHeight / 2)
  }, at)
  await nextFrame(page)
}
