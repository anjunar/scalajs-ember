import { test, expect } from '@playwright/test'
import { SURFACE, open, call, nextFrame, expectSound } from './page-helpers.mjs'

// Stories on pages in the browser page view (docs/WORD-LEVEL-PLAN.md, 5.7.6; WL6), the twins of
// the JavaFX page view's FxStorySpec: a footnote at the foot of the page of its reference, moving
// with it and numbered in order; a header on every page with each page's number, made live on any
// page by a double click and edited there; a header that pushes the body down; an endnote after
// the last block; the notes after the body in the continuous view, edited there; a table of
// contents with the pages of its headings; a line between the columns of a section. Every test
// ends with the pages a new view lays out.

async function settle(page) {
  await page.waitForFunction(() => !window.pages.composing())
  await nextFrame(page)
  await nextFrame(page)
}

test('a footnote stands at the foot of the page of its reference, with its number', async ({ page }) => {
  await open(page, 'prose', 3)
  expect(await call(page, 'note', 1, 5, 'Eine Fußnote', 'footnote')).toBe(true)
  await settle(page)
  const [note] = await call(page, 'notes')
  expect(note.label).toBe('1')
  expect(note.marker).toBe('1')
  expect(note.text).toBe('Eine Fußnote')
  expect(note.pages).toEqual([note.reference])
  expect(await call(page, 'notesBelowBody')).toBe('')
  expect(await call(page, 'selectionStory')).toBe('note')
  await expectSound(page)
})

test('a footnote moves to the next page with its reference, and is numbered in order', async ({ page }) => {
  await open(page, 'prose', 3)
  expect(await call(page, 'note', 1, 5, 'Erste', 'footnote')).toBe(true)
  await settle(page)
  const before = (await call(page, 'notes'))[0].pages[0]
  expect(await call(page, 'breakBefore', 1)).toBe(true)
  await settle(page)
  const [first] = await call(page, 'notes')
  expect(first.pages).toEqual([before + 1])
  expect(first.reference).toBe(before + 1)
  // A second note before the first takes number 1; the first becomes 2.
  expect(await call(page, 'note', 1, 1, 'Zweite', 'footnote')).toBe(true)
  await settle(page)
  const notes = await call(page, 'notes')
  expect(notes.map((n) => n.label)).toEqual(['1', '2'])
  expect(notes.map((n) => n.marker)).toEqual(['1', '2'])
  expect(notes.map((n) => n.text)).toEqual(['Zweite', 'Erste'])
  expect(await call(page, 'notesBelowBody')).toBe('')
  await expectSound(page)
})

test('a header shows on every page with that page\'s number, and a new page counts', async ({ page }) => {
  await open(page, 'prose', 3)
  expect(await call(page, 'pagedHeader')).toBe(true)
  await settle(page)
  const count = await call(page, 'pageCount')
  expect(count).toBeGreaterThanOrEqual(3)
  expect(await call(page, 'headerTexts')).toEqual(
    Array.from({ length: count }, (_, at) => `Seite ${at + 1} von ${count}`)
  )
  expect(await call(page, 'liveHeaderPage')).toBe(0)
  // Assistive technology reads the live header once: the copies on the other pages are hidden.
  expect(
    await page.evaluate(() =>
      [...document.querySelectorAll('.ember-page-story[data-ember-story=header]')].map((area) => area.getAttribute('aria-hidden'))
    )
  ).toEqual(Array.from({ length: count }, (_, at) => (at === 0 ? null : 'true')))
  // Drawn in full while the caret is in it, faint once it is in the body.
  expect((await call(page, 'headerActive')).every((on) => on)).toBe(true)
  expect(await call(page, 'select', 0, 0)).toBe(true)
  await settle(page)
  expect((await call(page, 'headerActive')).some((on) => on)).toBe(false)
  // Page breaks before paragraphs until a page is added: every page shows its number of the new
  // count.
  let more = count
  for (let at = 1; more === count && at < 12; at++) {
    expect(await call(page, 'breakBefore', at)).toBe(true)
    await settle(page)
    more = await call(page, 'pageCount')
  }
  expect(more).toBeGreaterThan(count)
  expect(await call(page, 'headerTexts')).toEqual(
    Array.from({ length: more }, (_, at) => `Seite ${at + 1} von ${more}`)
  )
  await expectSound(page)
})

test('a double click on another page\'s header makes it live there; what is typed shows on all', async ({ page }) => {
  await open(page, 'prose', 3)
  expect(await call(page, 'pagedHeader')).toBe(true)
  expect(await call(page, 'select', 0, 0)).toBe(true)
  await settle(page)
  // A single press on a header goes to the body.
  const second = page.locator(`${SURFACE} .ember-page`).nth(1).locator('.ember-page-story[data-ember-story=header]')
  await second.evaluate((element) => element.scrollIntoView({ block: 'center' }))
  const box = await second.boundingBox()
  await page.mouse.click(box.x + 4, box.y + box.height / 2)
  await settle(page)
  expect(await call(page, 'selectionStory')).toBe('body')
  expect(await call(page, 'liveHeaderPage')).toBe(0)
  // A double click: the live header moves to page 2 and takes the caret. The press before may have
  // scrolled to the caret it put in the body.
  await second.evaluate((element) => element.scrollIntoView({ block: 'center' }))
  const again = await second.boundingBox()
  await page.mouse.dblclick(again.x + 4, again.y + again.height / 2)
  await settle(page)
  expect(await call(page, 'liveHeaderPage')).toBe(1)
  expect(await call(page, 'selectionStory')).toBe('header')
  await page.keyboard.type('X')
  await settle(page)
  const count = await call(page, 'pageCount')
  const headers = await call(page, 'headerTexts')
  expect(headers.length).toBe(count)
  for (const [at, text] of headers.entries()) {
    expect(text, `page ${at}`).toContain('X')
    expect(text, `page ${at}`).toContain(`${at + 1} von ${count}`)
  }
  expect(await call(page, 'errorList')).toEqual([])
  await expectSound(page)
})

test('a header taller than the top margin moves the body down', async ({ page }) => {
  await open(page, 'prose', 3)
  const before = (await call(page, 'headerGeometry')).top
  expect(await call(page, 'pagedHeader')).toBe(true)
  for (let i = 0; i < 8; i++) {
    expect(await call(page, 'newParagraph')).toBe(true)
    expect(await call(page, 'insertText', 'Zeile')).toBe(true)
  }
  await settle(page)
  const { top, header, height } = await call(page, 'headerGeometry')
  expect(top).toBeGreaterThan(before)
  expect(Math.abs(top - (header + height))).toBeLessThan(1.5)
  // On screen: the body's first line below the header.
  const below = await page.evaluate((surface) => {
    const first = document.querySelector(`${surface} .ember-page`)
    const story = first.querySelector('.ember-page-story[data-ember-story=header]').getBoundingClientRect()
    const body = first.querySelector('.ember-page-column > *').getBoundingClientRect()
    return body.top - story.bottom
  }, SURFACE)
  expect(below).toBeGreaterThan(-0.5)
  await expectSound(page)
})

test('an endnote stands after the last block', async ({ page }) => {
  await open(page, 'prose', 2)
  expect(await call(page, 'note', 0, 3, 'Am Ende', 'endnote')).toBe(true)
  await settle(page)
  const [note] = await call(page, 'notes')
  const count = await call(page, 'pageCount')
  expect(note.kind).toBe('endnote')
  expect(note.label).toBe('i')
  expect(note.marker).toBe('i')
  expect(note.pages).toEqual([count - 1])
  const ends = await call(page, 'layoutText')
  expect(ends[ends.length - 1]).toMatch(/-1\.0\[0,\)$/)
  await expectSound(page)
})

test('a table of contents lists the headings with their pages, and follows them', async ({ page }) => {
  await open(page, 'prose', 4)
  expect(await call(page, 'tableOfContents')).toBe(true)
  await settle(page)
  const { shown, headings } = await call(page, 'tocPages')
  expect(headings.length).toBe(4)
  expect(shown).toEqual(headings)
  // A page break before the first paragraph (the contents are block 0, the first heading block 1)
  // moves every heading after it on.
  expect(await call(page, 'breakBefore', 2)).toBe(true)
  await settle(page)
  const after = await call(page, 'tocPages')
  expect(after.shown).toEqual(after.headings)
  expect(after.headings).not.toEqual(headings)
  await expectSound(page)
})

// The continuous view of the Word profile's editor with the page module.

async function openEditor(page, view, prose) {
  await page.goto('/document-editor')
  await page.waitForFunction(() => window.ready === true)
  const error = await page.evaluate(
    ([view, prose]) =>
      window.documentEditor.mount(document.getElementById('root'), 'de', false, undefined, view, prose),
    [view, prose]
  )
  expect(error).toBe('')
  await page.evaluate(() => document.fonts.ready)
}

const editor = (page, name, ...args) =>
  page.evaluate(([name, args]) => window.documentEditor[name](...args), [name, args])

test('the continuous view lists the notes after the body, where they are edited', async ({ page }) => {
  await openEditor(page, 'flow', 2)
  expect(await editor(page, 'footnote', 0, 5, 'Notiz')).toBe(true)
  const listed = page.locator('.ember-flow-notes .ember-flow-note')
  await expect(listed).toHaveCount(1)
  await expect(listed.first()).toHaveAttribute('data-ember-note-label', '1')
  await expect(listed.first()).toHaveText('Notiz')
  // The caret went into the note with it: typing goes there.
  await page.keyboard.type('!')
  await expect(listed.first()).toHaveText('Notiz!')
  expect(await editor(page, 'noteTexts')).toEqual(['Notiz!'])
  // The reference in the body shows its number.
  await expect(page.locator('.ember-document-editor__surface sup[data-ember-note]')).toHaveText('1')
  // A click at the end of the note and more typing.
  await listed.first().scrollIntoViewIfNeeded()
  const box = await listed.first().boundingBox()
  await page.mouse.click(box.x + box.width - 2, box.y + box.height / 2)
  await page.keyboard.press('End')
  await page.keyboard.type('?')
  expect(await editor(page, 'noteTexts')).toEqual(['Notiz!?'])
  // With pages the note stands at the foot of its page; back on the continuous surface, listed again.
  expect(await editor(page, 'showPages', true)).toBe(true)
  await expect(page.locator('.ember-flow-notes')).toHaveCount(0)
  await expect(page.locator('.ember-page-column [data-ember-note-label="1"]')).toHaveText('Notiz!?')
  expect(await editor(page, 'showPages', false)).toBe(false)
  await expect(page.locator('.ember-flow-notes .ember-flow-note')).toHaveText(['Notiz!?'])
})

test('a line stands in the middle of the gap between columns where the section wants one', async ({ page }) => {
  await open(page, 'prose', 6, { breaks: true, columns: 2 })
  expect((await call(page, 'columnLineBoxes')).flat().length).toBe(0)
  expect(await call(page, 'columnLines', true)).toBe(true)
  await settle(page)
  const lines = (await call(page, 'columnLineBoxes')).flat()
  expect(lines.length).toBeGreaterThan(0)
  for (const [x, height, before, after] of lines) {
    expect(height).toBeGreaterThan(20)
    expect(x).toBeGreaterThan(before)
    expect(x).toBeLessThan(after)
    expect(Math.abs(x - before - (after - x))).toBeLessThan(1.5)
  }
  // A change of the page setup that moves no block still shows each page as a new view would.
  await expectSound(page)
  expect(await call(page, 'columnLines', false)).toBe(true)
  await settle(page)
  expect((await call(page, 'columnLineBoxes')).flat().length).toBe(0)
  await expectSound(page)
})

test('a section that numbers its lines shows each number beside its line, never in the text', async ({ page }) => {
  await open(page, 'prose', 3)
  expect((await call(page, 'lineNumberBoxes')).flat().length).toBe(0)
  expect(await call(page, 'lineNumbers', 1)).toBe(true)
  await settle(page)
  const pages = await call(page, 'lineNumberBoxes')
  expect(pages.length).toBeGreaterThan(1)
  for (const numbers of pages) {
    // Each page counts from 1, every line, left of the first column, in a layer never edited.
    expect(numbers.map(([n]) => n)).toEqual(numbers.map((_, i) => String(i + 1)))
    for (const [, right, , column, closed] of numbers) {
      expect(right).toBeLessThan(column)
      expect(closed).toBe(true)
    }
  }
  // The numbers of the first paragraph stand in the middle of its lines.
  const middles = await call(page, 'lineMiddles', 0)
  expect(middles.length).toBeGreaterThan(1)
  middles.forEach((middle, i) => expect(Math.abs(pages[0][i][2] - middle)).toBeLessThan(2))
  await expectSound(page)
  // Every second line, then none.
  expect(await call(page, 'lineNumbers', 2)).toBe(true)
  await settle(page)
  expect((await call(page, 'lineNumberBoxes'))[0].slice(0, 3).map(([n]) => n)).toEqual(['2', '4', '6'])
  expect(await call(page, 'lineNumbers', 0)).toBe(true)
  await settle(page)
  expect((await call(page, 'lineNumberBoxes')).flat().length).toBe(0)
  await expectSound(page)
})

test('a document that hyphenates says so to the engine in its language, but not where a paragraph leaves itself out', async ({ page }) => {
  await open(page, 'prose', 3)
  const before = await call(page, 'hyphens', 2)
  expect(before.on).toBe(false)
  expect(before.lang).toBe('en-US')
  expect(before.blocks).toEqual(['manual', 'manual'])
  expect(await call(page, 'hyphenation', true)).toBe(true)
  await settle(page)
  expect(await call(page, 'hyphens', 2)).toEqual({ on: true, lang: 'en-US', blocks: ['auto', 'auto'] })
  await expectSound(page)
  expect(await call(page, 'suppressHyphenation', 1)).toBe(true)
  await settle(page)
  expect((await call(page, 'hyphens', 2)).blocks).toEqual(['auto', 'manual'])
  await expectSound(page)
  expect(await call(page, 'undo')).toBe(true)
  expect(await call(page, 'undo')).toBe(true)
  await settle(page)
  expect(await call(page, 'hyphens', 2)).toEqual({ on: false, lang: 'en-US', blocks: ['manual', 'manual'] })
  await expectSound(page)
})

test('a part that ends at a soft hyphen shows the hyphen its line had', async ({ page }) => {
  await open(page, 'prose', 3)
  expect(await call(page, 'softHyphens', 0, 400)).toBe(true)
  await settle(page)
  expect(await call(page, 'partsOf', 0)).toBeGreaterThan(1)
  const pieces = await call(page, 'hyphenPieces')
  expect(pieces.length).toBeGreaterThan(0)
  for (const [last, after] of pieces) {
    expect(last).toBe('00ad')
    expect(after).toBe('"-"')
  }
  await expectSound(page)
})
