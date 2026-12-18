import { createServer } from 'node:http'
import { readFile } from 'node:fs/promises'
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { mediaRequest } from './media-server.mjs'

const output = new URL('../../target/ember-browser-tests/', import.meta.url)

// Laut scheitern, wenn die Scala.js-Anwendung nicht gelinkt wurde. Ein Harness, der
// stillschweigend gegen eine alte oder fehlende Ausgabe laeuft, ist schlimmer als keiner.
await readFile(new URL('main.js', output)).catch(() => {
  console.error(
    'Kein Linkeroutput. Zuerst:\n' +
      '  sbt --server "ember-integration/fullLinkJS"'
  )
  process.exit(1)
})

const html = `<!doctype html><html><body>
<div id="root"></div>
<script type="module">
import { emberFixtures, runtimeFixtures, projectionFixtures, formFixtures, selectionFixtures, editingFixtures, clipboardFixtures, mediaFixtures, highlightFixtures, tableFixtures, documentFixtures, documentEditorFixtures, editorBench } from '/main.js'
window.fixtures = emberFixtures
window.runtime = runtimeFixtures
window.projection = projectionFixtures
window.form = formFixtures
window.selection = selectionFixtures
window.editing = editingFixtures
window.clipboard = clipboardFixtures
window.media = mediaFixtures
window.highlight = highlightFixtures
window.table = tableFixtures
window.wordDocument = documentFixtures
window.documentEditor = documentEditorFixtures
window.bench = editorBench
window.ready = true
</script>
</body></html>`

// WL2: the Word profile's editor, with the toolbar's stylesheet and its icon font.
const documentEditorHtml = `<!doctype html><html lang="de"><head><meta charset="utf-8"><link rel="stylesheet" href="/toolbar.css"><style>@font-face {font-family: 'Material Icons'; src: url('/material.ttf')} .ember-toolbar .material-icons {font-family: 'Material Icons'; font-size: 20px; padding: .3rem .4rem; line-height: 1; letter-spacing: normal; text-transform: none; white-space: nowrap; font-feature-settings: 'liga'} body {font-family: system-ui, sans-serif; margin: 1rem}</style></head><body><div id="root"></div><script type="module">
import { documentEditorFixtures } from '/main.js'
window.documentEditor = documentEditorFixtures
// The hand test of WL5 (docs/WORD-LEVEL-PLAN.md, appendix O): /document-editor?view=page&prose=20 mounts at once.
const query = new URLSearchParams(location.search)
if (query.has('view')) documentEditorFixtures.mount(document.getElementById('root'), query.get('lang') ?? 'de', false, undefined, query.get('view'), Number(query.get('prose') ?? 20))
window.ready = true
</script></body></html>`

// RB3 and RB4 of docs/RIBBON-PLAN.md: the Word profile's editor under the ribbon, on a plain page; with ?base=mail a mail
// composer under the mail ribbon, with ?mode= and ?density= what an application may fix. Its font is the system's, so
// that the widths are the platform's; the ribbon brings its own stylesheet and its drawings. The page links the
// document editor's stylesheet, as an application does: the ribbon's dialogs are the editor's.
const ribbonHtml = `<!doctype html><html lang="de"><head><meta charset="utf-8"><title>Ember Menüband</title><link rel="stylesheet" href="/toolbar.css"><style>body {font-family: system-ui, sans-serif; margin: 0} #root {min-width: 0} button:hover:not(:disabled) {background: #fdd}</style></head><body><div id="root"></div><script type="module">
import { ribbonFixtures } from '/main.js'
window.ribbon = ribbonFixtures
const query = new URLSearchParams(location.search)
window.mountError = ribbonFixtures.mount(document.getElementById('root'), query.get('lang') ?? 'de', query.get('theme') ?? 'light', query.get('tab') ?? 'home', query.has('collapsed'), query.get('mode') ?? 'auto', query.get('density') ?? 'auto', query.get('base') ?? 'word')
window.ready = true
</script></body></html>`

// WL5.4: the page view, alone on its page. The CI's Linux has no Georgia and takes its `serif`:
// EMBER_PAGES_FONT sets another family, to see on any machine whether a page test holds with other
// metrics (F-WL5P-11). EMBER_PAGES_FONT_DIR serves the .ttf files of a folder as web fonts, a family
// per file name before its first '-', its style from the rest (Bold, Italic, BoldItalic): the fonts
// of a Linux on a machine that has none of them installed. The page is ready once they are loaded.
const pagesFont = process.env.EMBER_PAGES_FONT ?? 'Georgia, serif'
const pagesFontDir = process.env.EMBER_PAGES_FONT_DIR
const pagesFontFiles = pagesFontDir ? readdirSync(pagesFontDir).filter((name) => /^[A-Za-z0-9_-]+\.ttf$/.test(name)) : []
const pagesFontFaces = pagesFontFiles
  .map((name) => {
    const [family, style = ''] = name.slice(0, -4).split(/-(.*)/)
    return `@font-face {font-family: '${family}'; src: url('/pages-fonts/${name}'); font-weight: ${/Bold/.test(style) ? 700 : 400}; font-style: ${/Italic|Oblique/.test(style) ? 'italic' : 'normal'}}`
  })
  .join(' ')
const pagesHtml = `<!doctype html><html lang="de"><head><meta charset="utf-8"><style>${pagesFontFaces} body {font-family: ${pagesFont}; font-size: 16px; line-height: 1.4; margin: 0} p {margin: 0 0 .5em}</style></head><body><div id="root"></div><script type="module">
import { pageFixtures } from '/main.js'
window.pages = pageFixtures
${pagesFontFiles.length > 0 ? "await Promise.all([...document.fonts].map((face) => face.load()))" : ''}
window.ready = true
</script></body></html>`

// WL11: the handles of pictures and tables, on the Word editor's pages, with the page font. `?zoom=1.5` mounts at once
// at that zoom, for a hand test.
const handlesHtml = `<!doctype html><html lang="de"><head><meta charset="utf-8"><style>body {font-family: ${pagesFont}; font-size: 16px; line-height: 1.4; margin: 0} p {margin: 0 0 .5em}</style></head><body><div id="root"></div><script type="module">
import { handleFixtures } from '/main.js'
window.handles = handleFixtures
const query = new URLSearchParams(location.search)
if (query.has('zoom')) handleFixtures.mount(document.getElementById('root'), query.get('lang') ?? 'de', Number(query.get('zoom')))
window.ready = true
</script></body></html>`

// UI8: the editor control of ember-control on the page scalajs-ui 1.1.7's editor fixture had. Its stylesheets are in ui/:
// the component CSS of that version, whose markup the control keeps; the icons are the application's font, as there.
const editorHtml = `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><link rel="stylesheet" href="/ui-css/index.css"><style>@font-face {font-family: 'Material Icons'; src: url('/material.ttf')} .scalajs-ui-editor__surface {min-height: 6rem}</style></head><body><div id="root"></div><script type="module">
import { editorFixtures } from '/main.js'
window.fixtures = editorFixtures
window.ready = true
</script></body></html>`

// Das Modul im Serverprozess laden, um damit zu rendern. Genau das, was §15.2 zusichert -- ein
// Import darf weder `window` noch `document` lesen --, und ohne diese Zusicherung gaebe es
// kein serverseitig gerendertes Feld zum Absenden.
const { formFixtures, mediaFixtures } = await import(new URL('main.js', output).href)

/** Die Seite fuer den No-JS-Test: ein echtes Formular um das gerenderte Feld.
 *
 * §16 laesst Action, Methode, CSRF, Validierung und Persistenz ausdruecklich der Anwendung.
 * Genau das ist hier die Anwendung -- der Editor erfindet keinen Endpunkt, dieser Testserver
 * stellt einen bereit.
 */
function formPage(source) {
  return `<!doctype html><html><head><meta charset="utf-8"></head><body>
<form method="post" action="/submitted" id="editor-form">
<label for="body-source">Inhalt</label>
<div id="editor-host">${formFixtures.renderForNoScript(source)}</div>
<button type="submit" id="save">Speichern</button>
<button type="reset" id="revert">Zuruecksetzen</button>
</form>
</body></html>`
}

/** Was der Server bekommen hat, als lesbare Seite.
 *
 * Bewusst kein JSON-Body, sondern eine Seite: der No-JS-Weg ist POST/Redirect/GET (§16), und
 * ein Test, der eine Seite liest, prueft denselben Weg wie ein Benutzer.
 */
function submittedPage(fields) {
  const rows = [...fields.entries()]
    // Ein zusaetzlicher Umbruch nach `<pre>`: der HTML-Parser wirft genau einen direkt danach
    // weg -- dieselbe Regel, die §16 fuer `textarea` nennt. Ohne ihn verloere diese Seite den
    // fuehrenden Umbruch, den der Test gerade nachweisen soll.
    .map(([name, value]) => `<li data-field="${name}"><pre>
${escapeHtml(value)}</pre></li>`)
    .join('')
  return `<!doctype html><html><head><meta charset="utf-8"></head><body>
<p id="count">${fields.size}</p>
<ul id="received">${rows}</ul>
</body></html>`
}

function escapeHtml(text) {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
}

async function readBody(request) {
  const chunks = []
  for await (const chunk of request) chunks.push(chunk)
  return Buffer.concat(chunks).toString('utf-8')
}

const server = createServer(async (request, response) => {
  const url = new URL(request.url, 'http://127.0.0.1')
  const path = url.pathname
  const profileAsset = /^\/profiles\/(text|markdown|standard)\/([A-Za-z0-9_.-]+\.js)$/.exec(path)
  if (profileAsset) {
    response.setHeader('Content-Type', 'text/javascript; charset=utf-8')
    response.end(await readFile(new URL(`../../target/editor-profiles/${profileAsset[1]}/${profileAsset[2]}`, import.meta.url)))
    return
  }
  if (path === '/profile') {
    const name = url.searchParams.get('name') ?? 'text'
    if (!['text', 'markdown', 'standard'].includes(name)) { response.writeHead(404).end(); return }
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(`<!doctype html><html lang="de"><head><meta charset="utf-8"><title>Ember Profil ${name}</title></head><body>
      <h1>Profil ${name}</h1><div id="root" aria-label="Dokument"></div><button id="value">Wert lesen</button><pre id="output"></pre>
      <script type="module">import { profile } from '/profiles/${name}/main.js'; window.profile = profile;
      profile.mount(document.getElementById('root'), 'Hello');
      document.getElementById('value').onclick = () => document.getElementById('output').textContent = profile.value();
      window.ready = true;</script></body></html>`)
    return
  }
  if (await mediaRequest(request, response, url, mediaFixtures)) return
  if (path === '/acceptance-build.json') {
    const root = fileURLToPath(new URL('../../', import.meta.url))
    let metadata = null
    try { metadata = JSON.parse(await readFile(new URL('../../target/editor-metadata/ember-integration.json', import.meta.url), 'utf8')) }
    catch (error) { if (error.code !== 'ENOENT') throw error }
    // Hash linked bytes for provenance only; never inspect generated source.
    const integrationSha256 = createHash('sha256').update(await readFile(new URL('main.js', output))).digest('hex')
    response.setHeader('Content-Type', 'application/json; charset=utf-8')
    response.setHeader('Cache-Control', 'no-store')
    response.end(JSON.stringify({ capturedAt: new Date().toISOString(), integrationSha256,
      revision: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: root, encoding: 'utf8' }).trim(),
      dirty: !!execFileSync('git', ['status', '--porcelain'], { cwd: root, encoding: 'utf8' }).trim(),
      uiCore: metadata?.compileModules.find(module => module.startsWith('com.anjunar:scala-ee-ui-core_')) ?? null }))
    return
  }
  if (path === '/acceptance-trace.mjs') {
    response.setHeader('Content-Type', 'text/javascript; charset=utf-8')
    response.end(await readFile(new URL('acceptance-trace.mjs', import.meta.url)))
    return
  }

  if (path === '/toolbar.css') {
    response.setHeader('Content-Type', 'text/css; charset=utf-8')
    response.end(await readFile(new URL('../../ember-toolbar/src/main/resources/ember-toolbar.css', import.meta.url)))
    return
  }
  if (path === '/toolbar') {
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(`<!doctype html><html lang="de"><head><meta charset="utf-8">
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <title>Ember – Toolbar und Dialoge</title><link rel="stylesheet" href="/toolbar.css">
      <style>body{font:1rem/1.6 system-ui;max-width:52rem;margin:3rem auto;padding:0 1rem}#toolbar-editor{min-height:12rem;padding:1rem;border:1px solid currentColor;margin:1rem 0}</style>
      </head><body><main><h1>Text bearbeiten</h1>
      <p>Tab wechselt zwischen Text und Werkzeugleiste. In der Leiste führen die Pfeiltasten zu den Aktionen.</p>
      <div id="toolbar-editor" aria-label="Dokument"></div><div id="toolbar-host"></div>
      <label><input type="checkbox" id="readonly"> Schreibgeschützt</label>
      <p><label>Notizen außerhalb des Editors <input id="outside"></label></p>
      <div id="dialogs"></div><input id="toolbar-file" type="file" hidden accept="image/png,image/jpeg,image/gif,image/webp">
      <p>Der Demo-Upload nimmt ausschließlich die PNG-Testdatei des Medien-Harness an.</p></main>
      <script type="module">import { toolbarFixtures } from '/main.js';
      window.toolbar = toolbarFixtures;
      toolbarFixtures.mount(document.getElementById('toolbar-editor'),document.getElementById('toolbar-host'),document.getElementById('dialogs'),document.getElementById('toolbar-file'));
      document.getElementById('readonly').addEventListener('change', event => toolbarFixtures.readonly(event.target.checked));
      window.ready = true;</script>${url.searchParams.get('trace') === '1' ? '<script type="module" src="/acceptance-trace.mjs"></script>' : ''}</body></html>`)
    return
  }

  // P19b: das serverseitig gerenderte Feld, in einem echten Formular.
  if (path === '/form') {
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(formPage(url.searchParams.get('source') ?? '# Titel\n\nEin Absatz.'))
    return
  }

  if (path === '/submitted' && request.method === 'POST') {
    const fields = new URLSearchParams(await readBody(request))
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(submittedPage(fields))
    return
  }

  if (path === '/document-editor') {
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(documentEditorHtml)
    return
  }
  if (path === '/ribbon') {
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(ribbonHtml)
    return
  }
  if (pagesFontDir && path.startsWith('/pages-fonts/') && pagesFontFiles.includes(path.slice('/pages-fonts/'.length))) {
    response.writeHead(200, { 'content-type': 'font/ttf' })
    response.end(readFileSync(join(pagesFontDir, path.slice('/pages-fonts/'.length))))
    return
  }
  if (path === '/handles') {
    response.writeHead(200, { 'content-type': 'text/html; charset=utf-8' })
    response.end(handlesHtml)
    return
  }
  if (path === '/pages') {
    response.writeHead(200, { 'content-type': 'text/html; charset=utf-8' })
    response.end(pagesHtml)
    return
  }
  if (path === '/editor') {
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(editorHtml)
    return
  }
  if (/^\/ui-css\/(?:[A-Za-z0-9_-]+\/)*[A-Za-z0-9_-]+\.css$/.test(path)) {
    response.setHeader('Content-Type', 'text/css; charset=utf-8')
    try {
      response.end(await readFile(new URL('ui/' + path.slice('/ui-css/'.length), import.meta.url)))
    } catch {
      response.writeHead(404).end()
    }
    return
  }
  if (path === '/material.ttf') {
    response.setHeader('Content-Type', 'font/ttf')
    response.end(await readFile(new URL('material.ttf', import.meta.url)))
    return
  }

  if (path === '/') {
    response.setHeader('Content-Type', 'text/html; charset=utf-8')
    response.end(html)
    return
  }
  if (!/^\/[A-Za-z0-9_.-]+\.(js|map)$/.test(path)) {
    response.writeHead(404).end()
    return
  }
  try {
    response.setHeader('Content-Type', 'text/javascript')
    response.end(await readFile(new URL(path.slice(1), output)))
  } catch {
    response.writeHead(404).end()
  }
})

// 4188 unless EMBER_HARNESS_PORT names another, for a second checkout whose suites run beside this one's.
server.listen(Number(process.env.EMBER_HARNESS_PORT ?? 4188), '127.0.0.1')
