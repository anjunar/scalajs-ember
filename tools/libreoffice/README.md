# DOCX and ODT through LibreOffice

The checks of [appendices R and W of the Word-level plan](../../docs/WORD-LEVEL-PLAN.md): Ember's DOCX and ODT exports opened in
LibreOffice, headless, beside Ember's own page view of the same files, and the nine open points of style
resolution (appendix H.2) as small files whose rendering shows which reading a program takes. Windows paths;
LibreOffice 26.8 was used. The scripts write nothing into the repository; give them a folder outside it.

| File | What it does |
| --- | --- |
| `h2_cases.py` | writes the thirteen cases of H.2 that turn on a point, controls beside them, and `cases.json` with each probe and the values of both readings |
| `lo_check.py` | loads each DOCX and ODT in one headless LibreOffice with a profile of its own (update check off), without an interaction handler and without repair, so that a file LibreOffice would only open after asking to repair it fails; writes PDF, DOCX, with `--odt` ODT (`<name>.lo.odt`) and with `--pages` a PNG per page at 144 dpi; reads the probes of `cases.json` |
| `ember-pages.mjs` | starts the browser harness on port 4188, reads each DOCX with `documentEditor.mountDocx` and each ODT with `mountOdt` (`ember-docx` and `ember-odt` in the browser, the Word profile with pages) and writes every page as PNG at 144 dpi; reads the same probes from the computed page |

In PowerShell, from the repository, with `$out` a folder outside it:

```powershell
$py = "C:\Program Files\LibreOffice\program\python.exe"
& $py -I tools\libreoffice\h2_cases.py "$out\h2"
& $py -I tools\libreoffice\lo_check.py --out "$out\lo-h2" --profile "$out\profile" --cases "$out\h2\cases.json" "$out\h2"
& $py -I tools\libreoffice\lo_check.py --out "$out\lo-handcheck" --profile "$out\profile" --pages target\word-handcheck
sbt --client "ember-integration/fullLinkJS"
node tools\libreoffice\ember-pages.mjs --out "$out\ember-h2" --cases "$out\h2\cases.json" "$out\h2"
node tools\libreoffice\ember-pages.mjs --out "$out\ember-handcheck" target\word-handcheck
sbt --client "ember-odtJVM/Test/runMain ember.editor.odt.OdtHandcheck --write $out\odt target/word-handcheck"
& $py -I tools\libreoffice\lo_check.py --out "$out\lo-odt" --profile "$out\profile" --odt --pages "$out\odt"
& $py -I tools\libreoffice\lo_check.py --out "$out\lo-odt-from-docx" --profile "$out\profile" --odt target\word-handcheck
node tools\libreoffice\ember-pages.mjs --out "$out\ember-odt" "$out\odt"
```

`target\word-handcheck` comes from `sbt --client "ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck"`, a
sample of corpus exports from `ember-docxJVM/Test/runMain ember.editor.docx.CorpusRun --write <folder> 20
<corpus folder>`, and DX3's set, the documents made in Ember and the export of every corpus file with
sections, fields or notes, from `CorpusRun --dx3 <folder> <corpus folder>`, which holds back the files named below
and says how many; `--dx4` writes the same for comments and tracked changes, and `--wl9` for line numbers,
hyphenation, floating pictures and text boxes (appendices U and V of the plan). Give LibreOffice only Ember's exports, never the public test files themselves, and hold back a
file with an external target other than a hyperlink, or a field that loads one: nothing is to be fetched online.

`cases.json` gives a colour as `0xRRGGBB` in decimal, a weight as 100 or 150, a colour of `-1` for automatic, and
lengths in hundredths of a millimetre; an indent probe gives where the ink of the first line and of the second
begins, measured from the left margin on the rendered page. The files of `h2_cases.py` are also the ones to open
in Word for the points LibreOffice cannot decide.

For ODT (appendix W), `OdtHandcheck --write` writes the test sample and Ember's DOCX documents as ODT; LibreOffice
reads them and writes them again (`--odt`), and converts Ember's DOCX documents to ODT. `OdtHandcheck --read` on
those folders, with the files they came from beside them, says whether Ember reads LibreOffice's ODT back to the
same text.
