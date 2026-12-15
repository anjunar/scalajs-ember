import { test, expect } from '@playwright/test'

// WL2 of docs/WORD-LEVEL-PLAN.md: the Word profile in the browser. `DocumentSample` is mounted with
// `ember-document`'s views in the editor profile; every block and run is held against
// `DocumentLook`, the look worked out from the model alone. `FxDocumentLookSpec` holds JavaFX
// against the same look on the same sample, so the two views agree by agreeing with it.

async function open(page) {
  await page.goto('/')
  await page.waitForFunction(() => window.ready === true)
  await page.evaluate(() => window.wordDocument.mount(document.getElementById('root')))
  // The sample names Calibri, Calibri Light and Times New Roman: measure after they are loaded.
  await page.evaluate(() => document.fonts.ready)
}

/** What the browser shows of every block and run: computed styles and line positions. */
async function measure(page) {
  return page.evaluate(() => {
    const looks = JSON.parse(window.wordDocument.looks())
    const rgb = value => {
      const parts = value.match(/[\d.]+/g)
      if (!parts) return null
      if (parts.length === 4 && Number(parts[3]) === 0) return null
      return (Number(parts[0]) << 16) | (Number(parts[1]) << 8) | Number(parts[2])
    }
    const px = value => parseFloat(value)
    const node = id => document.querySelector(`[data-ember-node="${id}"]`)

    const blocks = looks.blocks.map(look => {
      const element = node(look.id)
      const style = getComputedStyle(element)
      const side = name => {
        const width = px(style[`border${name}Width`])
        return width > 0 && style[`border${name}Style`] !== 'none'
          ? { width, color: rgb(style[`border${name}Color`]) }
          : null
      }
      // The line boxes: distinct tops of the text's rectangles, in a block of one run (runs of
      // several sizes on one line have several tops).
      const single = element.querySelectorAll('[data-ember-node]').length === 1
      const range = document.createRange()
      range.selectNodeContents(element)
      const tops = [...new Set([...range.getClientRects()].map(rect => Math.round(rect.top * 2) / 2))]
        .sort((a, b) => a - b)
      const align = style.textAlign
      return {
        look,
        shown: {
          align: align === 'start' ? 'left' : align === 'end' ? 'right' : align,
          marginTop: px(style.marginTop),
          marginRight: px(style.marginRight),
          marginBottom: px(style.marginBottom),
          marginLeft: px(style.marginLeft),
          paddingTop: px(style.paddingTop),
          paddingRight: px(style.paddingRight),
          paddingBottom: px(style.paddingBottom),
          paddingLeft: px(style.paddingLeft),
          borderTop: side('Top'),
          borderRight: side('Right'),
          borderBottom: side('Bottom'),
          borderLeft: side('Left'),
          background: rgb(style.backgroundColor),
          firstLine: px(style.textIndent),
          linePitch: single && tops.length > 2 ? tops[2] - tops[1] : null,
          lineHeight: style.lineHeight,
          top: element.getBoundingClientRect().top,
          bottom: element.getBoundingClientRect().bottom,
        },
      }
    })

    const runs = looks.runs.map(look => {
      const wrapper = node(look.id)
      let inner = wrapper
      while (inner.firstElementChild) inner = inner.firstElementChild
      const style = getComputedStyle(inner)
      const outer = getComputedStyle(wrapper)
      // Decorations are not inherited: they stand on the element that draws them.
      const lines = []
      for (let at = inner; at; at = at === wrapper ? null : at.parentElement) {
        const s = getComputedStyle(at)
        if (s.textDecorationLine !== 'none')
          lines.push({ line: s.textDecorationLine, style: s.textDecorationStyle, color: s.textDecorationColor })
      }
      const underline = lines.find(found => found.line.includes('underline'))
      return {
        look,
        shown: {
          family: style.fontFamily.split(',')[0].trim().replace(/^["']|["']$/g, ''),
          size: px(style.fontSize),
          bold: Number(style.fontWeight) >= 600,
          italic: style.fontStyle === 'italic',
          underline: underline ? underline.style : null,
          underlineColor: underline ? rgb(underline.color) : null,
          strike: lines.some(found => found.line.includes('line-through')),
          color: rgb(style.color),
          background: rgb(outer.backgroundColor),
          script: outer.verticalAlign,
          caps: style.textTransform === 'uppercase' ? 'all' : style.fontVariantCaps === 'small-caps' ? 'small' : 'none',
          display: outer.display,
        },
      }
    })
    return { blocks, runs }
  })
}

const near = (actual, expected, what, tolerance = 0.5) =>
  expect(Math.abs(actual - expected), `${what}: ${actual} against ${expected}`).toBeLessThanOrEqual(tolerance)

const strokes = { single: 'solid', thick: 'solid', double: 'double', dotted: 'dotted', dashed: 'dashed', wavy: 'wavy' }

test.describe('The Word profile in the browser', () => {
  test('shows every block of the sample as the look has it', async ({ page }) => {
    await open(page)
    const { blocks } = await measure(page)
    expect(blocks.length).toBeGreaterThan(15)
    for (const { look, shown } of blocks) {
      const what = name => `${look.id} ${name}`
      expect(shown.align, what('alignment')).toBe(look.align)
      for (const name of ['marginTop', 'marginRight', 'marginBottom', 'marginLeft', 'paddingTop', 'paddingRight', 'paddingBottom', 'paddingLeft', 'firstLine'])
        near(shown[name], look[name], what(name))
      for (const name of ['borderTop', 'borderRight', 'borderBottom', 'borderLeft']) {
        if (look[name] === null) expect(shown[name], what(name)).toBeNull()
        else {
          expect(shown[name], what(name)).not.toBeNull()
          near(shown[name].width, look[name].width, what(`${name} width`))
          expect(shown[name].color, what(`${name} colour`)).toBe(look[name].color)
        }
      }
      expect(shown.background, what('shading')).toBe(look.background)
      if (shown.linePitch !== null) near(shown.linePitch, look.linePitch, what('line pitch'), 1)
    }
  })

  test('adds the space after one paragraph and before the next, as Word does', async ({ page }) => {
    await open(page)
    const { blocks } = await measure(page)
    const byId = Object.fromEntries(blocks.map(block => [block.look.id, block]))
    // `first-line` then `hanging`: margins add up in the editor's column, CSS alone would collapse them.
    const gap = byId['hanging'].shown.top - byId['first-line'].shown.bottom
    near(gap, byId['first-line'].look.marginBottom + byId['hanging'].look.marginTop, 'gap')
  })

  test('shows every run of the sample as the look has it', async ({ page }) => {
    await open(page)
    const { runs } = await measure(page)
    expect(runs.length).toBeGreaterThan(15)
    for (const { look, shown } of runs) {
      const what = name => `${look.block}/${look.text.trim()} ${name}`
      expect(shown.family, what('family')).toBe(look.family)
      near(shown.size, look.script === 'baseline' ? look.size : (look.size * 2) / 3, what('size'), 0.05)
      expect(shown.bold, what('bold')).toBe(look.bold)
      expect(shown.italic, what('italic')).toBe(look.italic)
      expect(shown.underline, what('underline')).toBe(look.underline === null ? null : strokes[look.underline])
      if (look.underlineColor !== null) expect(shown.underlineColor, what('underline colour')).toBe(look.underlineColor)
      expect(shown.strike, what('strike')).toBe(look.strike)
      expect(shown.color, what('colour')).toBe(look.color)
      expect(shown.background, what('highlight')).toBe(look.background)
      expect(shown.script, what('script')).toBe(look.script)
      expect(shown.caps, what('capitals')).toBe(look.caps)
      // Hidden text stays in the editor, dotted, where the caret can reach it.
      expect(shown.display, what('display')).not.toBe('none')
    }
  })

  // The tab stops (5.6): each tab of a paragraph in an element of its own, sized after measuring.
  // Where the text behind each tab lines up, from the column's edge.
  async function tabs(page) {
    return page.evaluate(() => {
      const root = document.querySelector('[data-ember-node="root"]')
      const rootStyle = getComputedStyle(root)
      const column =
        root.getBoundingClientRect().left + parseFloat(rootStyle.borderLeftWidth) + parseFloat(rootStyle.paddingLeft)
      return JSON.parse(window.wordDocument.tabChecks()).map(({ block, checks }) => {
        const element = document.querySelector(`[data-ember-node="${block}"]`)
        const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT)
        const texts = []
        for (let node = walker.nextNode(); node; node = walker.nextNode()) texts.push(node)
        // The text nodes behind each tab, up to the next one.
        const groups = []
        let group = null
        for (const text of texts) {
          if (text.data === '\t') {
            group = { tab: text.parentElement, texts: [] }
            groups.push(group)
          } else if (group) group.texts.push(text)
        }
        const shown = groups.map(({ tab, texts }) => {
          const range = document.createRange()
          range.setStart(texts[0], 0)
          range.setEnd(texts[texts.length - 1], texts[texts.length - 1].length)
          const box = range.getBoundingClientRect()
          const whole = texts.map(text => text.data).join('')
          const at = whole.search(/[.,]/)
          let decimal = null
          if (at >= 0) {
            let left = at
            let index = 0
            while (index < texts.length - 1 && left >= texts[index].length) {
              left -= texts[index].length
              index++
            }
            const part = document.createRange()
            part.setStart(texts[index], left)
            part.setEnd(texts[index], left + 1)
            decimal = part.getBoundingClientRect().left - column
          }
          const tabStyle = getComputedStyle(tab)
          return {
            start: box.left - column,
            end: box.right - column,
            centre: (box.left + box.right) / 2 - column,
            decimal,
            leader: tabStyle.backgroundImage,
          }
        })
        return { block, checks, shown }
      })
    })
  }

  function lineUp(check, shown) {
    switch (check.align) {
      case 'Center': return shown.centre
      case 'End': return shown.end
      case 'Decimal': return shown.decimal
      default: return shown.start
    }
  }

  test('ends every tab at its stop: start, centre, end, decimal, default, hanging', async ({ page }) => {
    await open(page)
    for (const { block, checks, shown } of await tabs(page)) {
      expect(shown.length, `${block}: tabs`).toBe(checks.length)
      checks.forEach((check, index) =>
        near(lineUp(check, shown[index]), check.position, `${block}, tab ${index + 1} (${check.align})`, 1)
      )
    }
  })

  test('fills a tab with its leader and keeps the stops while text is typed', async ({ page }) => {
    await open(page)
    const before = await tabs(page)
    const aligned = before.find(entry => entry.block === 'tabs-aligned')
    expect(aligned.shown[1].leader).toContain('gradient')
    expect(aligned.shown[0].leader).toBe('none')
    // Longer text before the first tab and behind the centred one: the stops hold.
    expect(await page.evaluate(() => window.wordDocument.insertAt('tabs-left', 0, 0, 'Long '))).toBe(true)
    expect(await page.evaluate(() => window.wordDocument.insertAt('tabs-aligned', 0, 6, 'and more '))).toBe(true)
    expect(await page.evaluate(() => window.wordDocument.error())).toBe('')
    for (const { block, checks, shown } of await tabs(page)) {
      checks.forEach((check, index) =>
        near(lineUp(check, shown[index]), check.position, `${block}, tab ${index + 1} after typing`, 1)
      )
    }
  })

  test('redraws every paragraph a style reaches, and their neighbours', async ({ page }) => {
    await open(page)
    expect(await page.evaluate(() => window.wordDocument.restyle(20))).toBe(true)
    const size = await page.evaluate(
      () => getComputedStyle(document.querySelector('[data-ember-node="justify.0"]')).fontSize
    )
    near(parseFloat(size), (20 * 4) / 3, 'Normal at 20 points', 0.05)
    // `quote` takes `list-2`'s style: both drop the space between them (contextual spacing).
    expect(await page.evaluate(() => window.wordDocument.applyStyle('quote', 'ListParagraph'))).toBe(true)
    const [after, before] = await page.evaluate(() => [
      getComputedStyle(document.querySelector('[data-ember-node="list-2"]')).marginBottom,
      getComputedStyle(document.querySelector('[data-ember-node="quote"]')).marginTop,
    ])
    expect(after).toBe('0px')
    expect(before).toBe('0px')
    expect(await page.evaluate(() => window.wordDocument.error())).toBe('')
    const { blocks, runs } = await measure(page)
    for (const { look, shown } of blocks) near(shown.marginBottom, look.marginBottom, `${look.id} after the change`)
    for (const { look, shown } of runs)
      near(shown.size, look.script === 'baseline' ? look.size : (look.size * 2) / 3, `${look.id} after the change`, 0.05)
  })
})
