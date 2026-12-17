"""DOCX and ODT files through LibreOffice, headless (docs/WORD-LEVEL-PLAN.md, appendices R and W).

Run with LibreOffice's own Python, which has its UNO bridge:

    "C:\\Program Files\\LibreOffice\\program\\python.exe" -I lo_check.py --out <folder> --profile <folder>
        [--cases <cases.json>] [--pages] [--odt] [--soffice <soffice.exe>] <file or folder>...

For every .docx and .odt it is given, in one LibreOffice process:

* loads the file hidden, with no interaction handler and no repair, so that a file LibreOffice would
  only open after asking to repair it fails to load;
* writes it as PDF (<name>.pdf) and as DOCX again (<name>.lo.docx), with --odt as ODT (<name>.lo.odt),
  and with --pages every page as PNG at 144 dpi (<name>-<page>.png);
* counts its pages, paragraphs and tables;
* for a file that cases.json of h2_cases.py names, reads the probe: a cell's shading, a run's weight
  or colour, a paragraph's spacing, or the place of a paragraph's first and second line on the
  rendered page.

It writes results.json into --out and prints one line per file. LibreOffice runs with a profile of
its own under --profile, which the script makes, with the update check off; it reads no settings of
the user's own profile and changes none. The process is ended when the script ends.
"""

import json
import os
import subprocess
import sys
import time
import uuid

PROGRAM = r"C:\Program Files\LibreOffice\program"
sys.path.insert(0, PROGRAM)

import uno  # noqa: E402
from com.sun.star.beans import PropertyValue  # noqa: E402

REGISTRY = """<?xml version="1.0" encoding="UTF-8"?>
<oor:items xmlns:oor="http://openoffice.org/2001/registry" xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
<item oor:path="/org.openoffice.Office.Jobs/Jobs/org.openoffice.Office.Jobs:Job['UpdateCheck']/Arguments"><prop oor:name="AutoCheckEnabled" oor:op="fuse"><value>false</value></prop></item>
<item oor:path="/org.openoffice.Office.Common/Misc"><prop oor:name="FirstRun" oor:op="fuse"><value>false</value></prop></item>
</oor:items>
"""


def props(**values):
    out = []
    for name, value in values.items():
        p = PropertyValue()
        p.Name = name
        p.Value = value
        out.append(p)
    return tuple(out)


def file_url(path):
    return uno.systemPathToFileUrl(os.path.abspath(path))


class Office:
    """One headless LibreOffice with a profile of its own, reached through a named pipe."""

    def __init__(self, soffice, profile):
        os.makedirs(os.path.join(profile, "user"), exist_ok=True)
        registry = os.path.join(profile, "user", "registrymodifications.xcu")
        if not os.path.exists(registry):
            with open(registry, "w", encoding="utf-8", newline="\n") as out:
                out.write(REGISTRY)
        self.pipe = "ember-lo-" + uuid.uuid4().hex[:12]
        self.process = subprocess.Popen(
            [
                soffice,
                "--headless",
                "--invisible",
                "--nologo",
                "--norestore",
                "--nodefault",
                "--nolockcheck",
                "-env:UserInstallation=" + file_url(profile),
                "--accept=pipe,name=%s;urp;" % self.pipe,
            ],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        local = uno.getComponentContext()
        resolver = local.ServiceManager.createInstanceWithContext("com.sun.star.bridge.UnoUrlResolver", local)
        context = None
        for _ in range(120):
            try:
                context = resolver.resolve("uno:pipe,name=%s;urp;StarOffice.ComponentContext" % self.pipe)
                break
            except Exception:
                if self.process.poll() is not None:
                    raise RuntimeError("LibreOffice ended at start with %s" % self.process.returncode)
                time.sleep(0.5)
        if context is None:
            self.close()
            raise RuntimeError("LibreOffice did not answer")
        self.desktop = context.ServiceManager.createInstanceWithContext("com.sun.star.frame.Desktop", context)

    def close(self):
        try:
            self.desktop.terminate()
        except Exception:
            pass
        try:
            self.process.wait(30)
        except subprocess.TimeoutExpired:
            self.process.kill()
            self.process.wait(30)
        return self.process.returncode


# ---------------------------------------------------------------------------------------------
# Reading a document
# ---------------------------------------------------------------------------------------------


def paragraphs(text):
    """The paragraphs of a text, those in tables included."""
    out = []
    enum = text.createEnumeration()
    while enum.hasMoreElements():
        element = enum.nextElement()
        if element.supportsService("com.sun.star.text.TextTable"):
            for name in element.getCellNames():
                out.extend(paragraphs(element.getCellByName(name).getText()))
        else:
            out.append(element)
    return out


def portion_with(paragraph, text):
    enum = paragraph.createEnumeration()
    while enum.hasMoreElements():
        portion = enum.nextElement()
        if text in portion.getString():
            return portion
    return None


def find_paragraph(doc, text, cell=None):
    if cell:
        table = doc.getTextTables().getByIndex(0)
        found = paragraphs(table.getCellByName(cell).getText())
    else:
        found = paragraphs(doc.getText())
    for paragraph in found:
        if paragraph.getString().startswith(text):
            return paragraph
    return None


def page_count(doc):
    cursor = doc.getCurrentController().getViewCursor()
    cursor.jumpToLastPage()
    return cursor.getPage()


def page_sizes(doc, count):
    """Width and height of each page in hundredths of a millimetre, from the page style it has."""
    cursor = doc.getCurrentController().getViewCursor()
    styles = doc.getStyleFamilies().getByName("PageStyles")
    sizes = []
    for page in range(1, count + 1):
        cursor.jumpToPage(page)
        style = styles.getByName(cursor.getPropertyValue("PageStyleName"))
        sizes.append((style.getPropertyValue("Width"), style.getPropertyValue("Height")))
    return sizes


def counts(doc):
    all_paragraphs = paragraphs(doc.getText())
    graphics = doc.getGraphicObjects()
    pictures = []
    for n in range(graphics.getCount()):
        graphic = graphics.getByIndex(n)
        size = graphic.getPropertyValue("Size")
        pictures.append(
            {
                "mm": [round(size.Width / 100, 1), round(size.Height / 100, 1)],
                "anchor": graphic.getPropertyValue("AnchorType").value,
                "has_title": bool(graphic.getPropertyValue("Title")),
                "has_description": bool(graphic.getPropertyValue("Description")),
            }
        )
    return {
        "pages": page_count(doc),
        "paragraphs": len(all_paragraphs),
        "tables": doc.getTextTables().getCount(),
        "graphics": graphics.getCount(),
        "pictures": pictures,
        **review_counts(doc),
    }


def review_counts(doc):
    """The tracked changes LibreOffice sees, by its kind, its comments and how many of them are
    resolved, and whether it records changes (DX4)."""
    redlines = {}
    enumeration = doc.getRedlines().createEnumeration()
    while enumeration.hasMoreElements():
        kind = enumeration.nextElement().getPropertyValue("RedlineType")
        redlines[kind] = redlines.get(kind, 0) + 1
    comments = resolved = 0
    fields = doc.getTextFields().createEnumeration()
    while fields.hasMoreElements():
        field = fields.nextElement()
        if field.supportsService("com.sun.star.text.TextField.Annotation"):
            comments += 1
            if field.getPropertySetInfo().hasPropertyByName("Resolved") and field.getPropertyValue("Resolved"):
                resolved += 1
    return {
        "redlines": redlines,
        "comments": comments,
        "resolved": resolved,
        "records_changes": bool(doc.getPropertyValue("RecordChanges")),
    }


def ink_lines(png):
    """The rows of ink of a page PNG and, per line of text, the leftmost dark pixel. Needs no library:
    the PNG LibreOffice writes is read with zlib."""
    import struct
    import zlib

    with open(png, "rb") as f:
        data = f.read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    at = 8
    width = height = 0
    color = depth = 0
    idat = b""
    while at < len(data):
        length = struct.unpack(">I", data[at : at + 4])[0]
        kind = data[at + 4 : at + 8]
        chunk = data[at + 8 : at + 8 + length]
        if kind == b"IHDR":
            width, height, depth, color = struct.unpack(">IIBB", chunk[:10])
        elif kind == b"IDAT":
            idat += chunk
        at += 12 + length
    channels = {0: 1, 2: 3, 4: 2, 6: 4}[color]
    assert depth == 8, "8-bit PNG expected"
    raw = zlib.decompress(idat)
    stride = width * channels
    rows = []
    previous = bytearray(stride)
    at = 0
    for _ in range(height):
        kind = raw[at]
        line = bytearray(raw[at + 1 : at + 1 + stride])
        at += 1 + stride
        for i in range(stride):
            a = line[i - channels] if i >= channels else 0
            b = previous[i]
            c = previous[i - channels] if i >= channels else 0
            if kind == 1:
                line[i] = (line[i] + a) & 0xFF
            elif kind == 2:
                line[i] = (line[i] + b) & 0xFF
            elif kind == 3:
                line[i] = (line[i] + ((a + b) >> 1)) & 0xFF
            elif kind == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 0xFF
        rows.append(bytes(line))
        previous = line
    lefts = []
    for row in rows:
        left = None
        for x in range(width):
            pixel = row[x * channels : x * channels + min(channels, 3)]
            if sum(pixel) / len(pixel) < 128:
                left = x
                break
        lefts.append(left)
    lines = []
    current = None
    for y, left in enumerate(lefts):
        if left is not None:
            if current is None:
                current = [y, y, left]
            else:
                current[1] = y
                current[2] = min(current[2], left)
        elif current is not None:
            lines.append(current)
            current = None
    if current is not None:
        lines.append(current)
    return width, [{"top": l[0], "bottom": l[1], "left": l[2]} for l in lines]


def probe(doc, case, pngs, sizes):
    p = case["probe"]
    kind = p["kind"]
    if kind == "cell":
        table = doc.getTextTables().getByIndex(0)
        return table.getCellByName(p["cell"]).getPropertyValue(p["property"])
    if kind == "run":
        paragraph = find_paragraph(doc, p["text"], p.get("cell"))
        portion = portion_with(paragraph, p["text"])
        value = portion.getPropertyValue(p["property"])
        if "control" in p:
            other = find_paragraph(doc, p["control"])
            return {"probe": value, "control": portion_with(other, p["control"]).getPropertyValue(p["property"])}
        return value
    if kind == "paragraph":
        paragraph = find_paragraph(doc, p["text"])
        value = paragraph.getPropertyValue(p["property"])
        style = paragraph.getPropertyValue("ParaStyleName")
        control = find_paragraph(doc, p["control"])
        return {
            "probe": value,
            "probe_style": style,
            "control": control.getPropertyValue(p["property"]),
            "control_style": control.getPropertyValue("ParaStyleName"),
        }
    if kind == "indent":
        paragraph = find_paragraph(doc, p["text"])
        api = {
            "ParaLeftMargin": paragraph.getPropertyValue("ParaLeftMargin"),
            "ParaFirstLineIndent": paragraph.getPropertyValue("ParaFirstLineIndent"),
            "NumberingIsNumber": paragraph.getPropertyValue("NumberingIsNumber"),
            "ListLabelString": paragraph.getPropertyValue("ListLabelString"),
        }
        # On the page, whose left margin the case files set to 1440 twips (one inch, 96 px at 96
        # dpi): a line's ink begins where its text or label begins.
        width, lines = ink_lines(pngs[0])
        scale = width / (sizes[0][0] / 2540 * 96)
        margin = 96 * scale
        to_mm100 = 2540 / (96 * scale)
        first, second = lines[0], lines[1]
        return {
            "api": api,
            "first_line_start": round((first["left"] - margin) * to_mm100),
            "other_lines_start": round((second["left"] - margin) * to_mm100),
        }
    raise ValueError(kind)


def check(office, path, out, cases, pages, odt=False):
    name = os.path.splitext(os.path.basename(path))[0]
    result = {"file": os.path.basename(path)}
    started = time.time()
    try:
        doc = office.desktop.loadComponentFromURL(
            file_url(path), "_blank", 0, props(Hidden=True, RepairPackage=False, UpdateDocMode=0)
        )
    except Exception as error:  # noqa: BLE001
        result["loaded"] = False
        result["error"] = "%s: %s" % (type(error).__name__, getattr(error, "Message", str(error)))
        return result
    if doc is None:
        result["loaded"] = False
        result["error"] = "no document"
        return result
    try:
        result["loaded"] = True
        result.update(counts(doc))
        pdf = os.path.join(out, name + ".pdf")
        doc.storeToURL(file_url(pdf), props(FilterName="writer_pdf_Export"))
        result["pdf"] = os.path.getsize(pdf)
        docx = os.path.join(out, name + ".lo.docx")
        doc.storeToURL(file_url(docx), props(FilterName="MS Word 2007 XML"))
        result["docx"] = os.path.getsize(docx)
        if odt:
            again = os.path.join(out, name + ".lo.odt")
            doc.storeToURL(file_url(again), props(FilterName="writer8"))
            result["odt"] = os.path.getsize(again)
        pngs = []
        sizes = page_sizes(doc, result["pages"])
        result["page_sizes_mm"] = [[round(w / 100, 1), round(h / 100, 1)] for w, h in sizes]
        if pages or name in cases:
            cursor = doc.getCurrentController().getViewCursor()
            for page, (width, height) in enumerate(sizes, 1):
                png = os.path.join(out, "%s-%d.png" % (name, page))
                # The PNG filter draws the page the view cursor is on and passes PageRange by, so the
                # cursor goes there first; page_sizes left it on the last page.
                cursor.jumpToPage(page)
                # 144 dpi in the page's own size, so that a page across or of another format is not
                # squeezed.
                filter_data = uno.Any(
                    "[]com.sun.star.beans.PropertyValue",
                    props(
                        PageRange=str(page),
                        PixelWidth=round(width / 2540 * 144),
                        PixelHeight=round(height / 2540 * 144),
                    ),
                )
                doc.storeToURL(file_url(png), props(FilterName="writer_png_Export", FilterData=filter_data))
                pngs.append(png)
        if name in cases:
            result["probe"] = probe(doc, cases[name], pngs, sizes)
    except Exception as error:  # noqa: BLE001
        result["error"] = "%s: %s" % (type(error).__name__, getattr(error, "Message", str(error)))
    finally:
        doc.close(True)
    result["seconds"] = round(time.time() - started, 2)
    return result


def main(argv):
    out = profile = cases_file = None
    soffice = os.path.join(PROGRAM, "soffice.exe")
    pages = False
    odt = False
    inputs = []
    rest = list(argv)
    while rest:
        arg = rest.pop(0)
        if arg == "--out":
            out = rest.pop(0)
        elif arg == "--profile":
            profile = rest.pop(0)
        elif arg == "--cases":
            cases_file = rest.pop(0)
        elif arg == "--soffice":
            soffice = rest.pop(0)
        elif arg == "--pages":
            pages = True
        elif arg == "--odt":
            odt = True
        else:
            inputs.append(arg)
    if not out or not profile or not inputs:
        print(__doc__)
        return 2
    cases = {}
    if cases_file:
        with open(cases_file, encoding="utf-8") as f:
            cases = {os.path.splitext(c["file"])[0]: c for c in json.load(f)}
    files = []
    for item in inputs:
        if os.path.isdir(item):
            files.extend(
                os.path.join(item, n)
                for n in sorted(os.listdir(item))
                if n.lower().endswith((".docx", ".odt")) and not n.endswith((".lo.docx", ".lo.odt"))
            )
        else:
            files.append(item)
    os.makedirs(out, exist_ok=True)
    office = Office(soffice, profile)
    results = []
    try:
        for path in files:
            result = check(office, path, out, cases, pages, odt)
            results.append(result)
            line = "%-28s %s" % (result["file"], "loaded" if result.get("loaded") else "NOT LOADED")
            if result.get("loaded"):
                line += "  pages %s  paragraphs %s  tables %s  graphics %s" % (
                    result.get("pages"),
                    result.get("paragraphs"),
                    result.get("tables"),
                    result.get("graphics"),
                )
                if result.get("redlines") or result.get("comments"):
                    line += "  changes %s  comments %s (%s resolved)%s" % (
                        sum(result["redlines"].values()),
                        result["comments"],
                        result["resolved"],
                        "  recording" if result.get("records_changes") else "",
                    )
            if "probe" in result:
                line += "  probe %s" % json.dumps(result["probe"])
            if "error" in result:
                line += "  ERROR %s" % result["error"]
            print(line, flush=True)
    finally:
        code = office.close()
        print("LibreOffice ended with %s" % code)
    with open(os.path.join(out, "results.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(results, f, indent=1)
        f.write("\n")
    return 0 if all(r.get("loaded") and "error" not in r for r in results) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
