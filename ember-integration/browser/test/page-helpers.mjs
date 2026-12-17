import { expect } from '@playwright/test'

// What the page view's browser tests share (page-input.spec.mjs, page-keys.spec.mjs): the harness at
// `/pages`, the search for a paragraph on two pages, and the check every edit ends with.

export const SURFACE = '#root .ember-page-surface:not(.ember-page-measure)'

export async function open(page, kind, size, options = {}) {
  await page.goto('/pages')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([k, s, b, h, c]) => window.pages.mount(document.getElementById('root'), k, s, b, h, c),
    [kind, size, options.breaks ?? false, options.header ?? 1, options.columns ?? 1]
  )
  expect(error).toBe('')
  await page.evaluate(() => window.pages.focus())
}

export const call = (page, name, ...args) =>
  page.evaluate(([method, values]) => window.pages[method](...values), [name, args])

export const nextFrame = (page) =>
  page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))))

/** The two kinds of page edge in a paragraph: inside a run, where one run is shown by two
  * elements, and at a run boundary, where each page has its own runs.
  */
export const EDGES = ['inside a run', 'at a run boundary']

/** The first paragraph of the body that stands on two pages, with the offset its second part begins
  * at. A paragraph in a table cell is not one: since WL9 a row breaks across pages, and a cell is
  * narrow and has neighbours on its page, which the caret keys and the mouse reach first (F-WL10-1).
  */
export async function divided(page, kind = 'any') {
  const count = (await call(page, 'texts')).length
  for (let at = 0; at < count; at++) {
    const parts = await call(page, 'parts', at)
    if (parts.length !== 2) continue
    if (await page.evaluate((index) => window.pages.partElements(index)[0].closest('table') !== null, at)) continue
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

/** Opens prose with a paragraph on two pages whose edge is of that kind. An edge at a run boundary
  * is made rather than looked for: where an edge falls is the fonts', and on the CI's Linux none
  * fell at a boundary by chance (F-WL5P-11). The first paragraph on two pages gets a boundary at its
  * edge, the rest of the run there underlined, which moves no line. Both kinds try the prose's sizes
  * in turn: on the CI's Linux, Chromium found no such edge in the prose of 6 sections once a cell's
  * paragraph no longer counted, and the tests without one failed or were skipped (F-WL10-10).
  * EMBER_EDGE_SIZES sets other sizes, to see on any machine how the tests fare further on.
  */
export async function openAtEdge(page, kind = 'any') {
  const sizes = (process.env.EMBER_EDGE_SIZES ?? '6,12,24,48').split(',').map(Number)
  if (kind === 'at a run boundary') {
    for (const size of sizes) {
      await open(page, 'prose', size)
      const any = await divided(page)
      if (any && (await call(page, 'splitRunAt', any.at, any.edge))) {
        await nextFrame(page)
        const found = await divided(page, kind)
        if (found && found.at === any.at) return found
      }
      await call(page, 'dispose')
    }
    return null
  }
  for (const size of sizes) {
    await open(page, 'prose', size)
    const found = await divided(page, kind)
    if (found) return found
    await call(page, 'dispose')
  }
  return null
}

/** Everything that must hold after an edit: no error, and the pages a new view lays out. */
export async function expectSound(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  expect(await call(page, 'errorList')).toEqual([])
  expect(await call(page, 'fresh')).toBe('')
}

/** Where the DOM's selection focus is: the page it is on, whether it is in text, and the caret's
  * place on screen.
  */
export const domFocus = (page) =>
  page.evaluate((surface) => {
    const selection = getSelection()
    if (selection.rangeCount === 0 || selection.focusNode === null) return null
    const node = selection.focusNode
    const element = node.nodeType === Node.TEXT_NODE ? node.parentElement : node
    const pages = [...document.querySelectorAll(`${surface} .ember-page`)]
    const range = document.createRange()
    range.setStart(node, selection.focusOffset)
    range.collapse(true)
    let rect = range.getBoundingClientRect()
    if (rect.height === 0 && range.getClientRects().length > 0) rect = range.getClientRects()[0]
    return {
      page: pages.findIndex((box) => box.contains(element)),
      inText: node.nodeType === Node.TEXT_NODE,
      x: rect.left,
      y: rect.top,
    }
  }, SURFACE)

/** For every line of each part of a text block: how far its last visible character ends before the
  * part's right edge.
  */
export const lineGaps = (page, at) =>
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
export const partRects = (page, at) =>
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

/** A place on the screen in whole pixels, as a mouse gives it. Playwright hands Chromium fractions,
  * and a drag pressed at a fraction of a pixel in text set at a fraction of a pixel (a page's margin
  * in millimetres) at times only moved the caret along instead of selecting; at whole pixels it
  * selected every time (F-WL10-11).
  */
export const whole = (x, y) => [Math.round(x), Math.round(y)]

/** Scrolls so that the edge between the two parts of a text block is in the middle of the view. */
export async function showEdge(page, at) {
  await page.evaluate((index) => {
    const parts = window.pages.partElements(index)
    const first = parts[0].getBoundingClientRect()
    const second = parts[parts.length - 1].getBoundingClientRect()
    window.scrollBy(0, (first.bottom + second.top) / 2 - window.innerHeight / 2)
  }, at)
  await nextFrame(page)
}

/** What a failed page test leaves for the report, read where it failed: the fonts, the viewport, the
  * pages the engine renders, the selection in the DOM and in the session, the layout, the errors and
  * the stacks of failed DOM moves. The CI's Linux lays out other than a desk, and only its report
  * shows what it did (F-WL5P-11).
  */
export async function leaveEvidence(page, testInfo) {
  if (testInfo.status === testInfo.expectedStatus) return
  const evidence = await page
    .evaluate((surface) => {
      const pages = window.pages
      const read = (f) => {
        try { return f() } catch (error) { return String(error) }
      }
      const selection = getSelection()
      const describe = (node) => {
        if (!node) return null
        const path = []
        for (let at = node; at && at !== document.body; at = at.parentNode)
          path.push(at.nodeType === Node.TEXT_NODE ? '#text' : at.tagName.toLowerCase() + (at.className ? '.' + String(at.className).split(' ').join('.') : '') + (at.dataset?.emberPage ? '[' + at.dataset.emberPage + ']' : ''))
        return { path: path.reverse().join(' > '), text: node.nodeType === Node.TEXT_NODE ? node.data.slice(0, 60) : null }
      }
      return {
        viewport: [innerWidth, innerHeight, devicePixelRatio, scrollY],
        font: getComputedStyle(document.body).fontFamily,
        georgia: read(() => document.fonts.check('16px Georgia')),
        rendered: [...document.querySelectorAll(surface + ' .ember-page')].map((box) => {
          const body = box.querySelector('.ember-page-body')
          const rect = box.getBoundingClientRect()
          return [Math.round(rect.top), body?.checkVisibility ? body.checkVisibility({ contentVisibilityAuto: true }) : null]
        }),
        dom: selection.rangeCount ? { anchor: describe(selection.anchorNode), anchorOffset: selection.anchorOffset, focus: describe(selection.focusNode), focusOffset: selection.focusOffset } : null,
        active: describe(document.activeElement),
        session: pages ? read(() => pages.selection()) : null,
        layout: pages ? read(() => pages.layoutText()) : null,
        // Per page: the text blocks whose part elements its DOM holds, numbered as `session` and the
        // tests number them (not as `layout`, which counts the root's children), with the part's
        // number; a part that stands in no page is on page 0. Then the text block and part whose
        // element holds the DOM's focus. Firefox's caret went a page too far on the CI's Linux, and
        // these tell whether the DOM or the reading of it was off (F-WL5P-11).
        placed: pages ? read(() => {
          const boxes = [...document.querySelectorAll(surface + ' .ember-page')]
          const lines = boxes.map((_, n) => [n + 1])
          const lost = [0]
          let focus = null
          const count = pages.texts().length
          for (let block = 0; block < count; block++)
            [...pages.partElements(block)].forEach((element, part) => {
              const at = boxes.findIndex((box) => box.contains(element))
              ;(at < 0 ? lost : lines[at]).push(`${block}.${part}`)
              if (selection.focusNode && element.contains(selection.focusNode)) focus = `${block}.${part}`
            })
          return { pages: [...lines, lost].map((line) => line.join(' ')), focus }
        }) : null,
        errors: pages ? read(() => pages.errorList()) : null,
        domErrors: window.domErrors ?? [],
      }
    }, SURFACE)
    .catch((error) => ({ unreadable: String(error) }))
  await testInfo.attach('page-evidence', { body: JSON.stringify(evidence, null, 1), contentType: 'application/json' })
}

/** Keeps the stack of every DOM insertion or move that fails, for [[leaveEvidence]]: an error in a
  * listener reaches the error list with its message only. Run before the page loads.
  */
export const recordDomErrors = (page) =>
  page.addInitScript(() => {
    window.domErrors = []
    for (const name of ['insertBefore', 'moveBefore', 'removeChild', 'replaceChild']) {
      const own = Node.prototype[name] ?? Element.prototype[name]
      if (typeof own !== 'function') continue
      const owner = Node.prototype[name] ? Node.prototype : Element.prototype
      owner[name] = function (...args) {
        try {
          return own.apply(this, args)
        } catch (error) {
          window.domErrors.push(name + ': ' + error.message + '\n' + new Error().stack)
          throw error
        }
      }
    }
  })
