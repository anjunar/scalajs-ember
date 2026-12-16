"""The nine open points of style resolution (docs/WORD-LEVEL-PLAN.md, appendix H.2) as DOCX files.

Each of the thirteen cases of H.2 that turn on a point is written as a small WordprocessingML
document with exactly the style sheet, table and paragraph of its fixture in
ember-format/src/test/scala-3/ember/editor/format/ResolutionCases.scala, so that another program
(LibreOffice through lo_check.py, Word by hand) shows which reading it takes. Control cases beside
them show whether the program applies the mechanism at all: toggles between two style levels, row
bands, corners, a default character style, a numbered paragraph style. TBL-5 and TBL-6 are written
a second time with the regions of the style in the reverse order, to see whether a program applies
them in the order of the file.

Run with any Python 3 (LibreOffice's own will do):

    python h2_cases.py <folder>

It writes <id>.docx for every case and cases.json, which names for each case the probe and the
values of both readings in LibreOffice's units: a colour as 0xRRGGBB, a weight as 100 or 150, a
length in hundredths of a millimetre. Nothing is read; the files are written from the data below.
"""

import json
import os
import sys
import zipfile

W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

# The colours of ResolutionCases.scala.
WHITE = 0xFFFFFF
HEAD_FILL = 0x1F3864
FOOT_FILL = 0x2F5496
FIRST_FILL = 0x8EAADB
LAST_FILL = 0xB4C6E7
ROW_ODD = 0xD9E2F3
ROW_EVEN = 0xF2F2F2
COLUMN_ODD = 0xFFF2CC
COLUMN_EVEN = 0xFBE5D6
CORNER_NW = 0xC00000
CORNER_SE = 0x7030A0
GREY = 0x808080

BOLD = 150.0
NORMAL = 100.0


def mm100(twips):
    """Twips in hundredths of a millimetre, as LibreOffice's API gives lengths."""
    return round(twips * 2540 / 1440)


def shd(rgb):
    return '<w:shd w:val="clear" w:color="auto" w:fill="%06X"/>' % rgb


# ---------------------------------------------------------------------------------------------
# Styles
# ---------------------------------------------------------------------------------------------


def paragraph_style(sid, based_on=None, default=False, ppr="", rpr=""):
    return (
        '<w:style w:type="paragraph" w:styleId="%s"%s><w:name w:val="%s"/>%s%s%s</w:style>'
        % (
            sid,
            ' w:default="1"' if default else "",
            sid,
            '<w:basedOn w:val="%s"/>' % based_on if based_on else "",
            "<w:pPr>%s</w:pPr>" % ppr if ppr else "",
            "<w:rPr>%s</w:rPr>" % rpr if rpr else "",
        )
    )


def character_style(sid, default=False, rpr=""):
    return '<w:style w:type="character" w:styleId="%s"%s><w:name w:val="%s"/><w:rPr>%s</w:rPr></w:style>' % (
        sid,
        ' w:default="1"' if default else "",
        sid,
        rpr,
    )


def region(kind, ppr="", rpr="", tcpr=""):
    return '<w:tblStylePr w:type="%s">%s%s%s</w:tblStylePr>' % (
        kind,
        "<w:pPr>%s</w:pPr>" % ppr if ppr else "",
        "<w:rPr>%s</w:rPr>" % rpr if rpr else "",
        "<w:tcPr>%s</w:tcPr>" % tcpr if tcpr else "",
    )


def table_style(sid, based_on=None, ppr="", rpr="", tcpr="", regions=(), row_band=None):
    tblpr = '<w:tblStyleRowBandSize w:val="%d"/>' % row_band if row_band else ""
    return '<w:style w:type="table" w:styleId="%s"><w:name w:val="%s"/>%s%s%s%s%s%s</w:style>' % (
        sid,
        sid,
        '<w:basedOn w:val="%s"/>' % based_on if based_on else "",
        "<w:pPr>%s</w:pPr>" % ppr if ppr else "",
        "<w:rPr>%s</w:rPr>" % rpr if rpr else "",
        "<w:tblPr>%s</w:tblPr>" % tblpr if tblpr else "",
        "<w:tcPr>%s</w:tcPr>" % tcpr if tcpr else "",
        "".join(regions),
    )


# The regions of the style Grid, in the order Word writes them.
GRID_REGIONS = [
    region("firstRow", ppr='<w:jc w:val="center"/>', rpr="<w:b/>", tcpr=shd(HEAD_FILL)),
    region("lastRow", tcpr=shd(FOOT_FILL)),
    region("firstCol", rpr="<w:b/>", tcpr=shd(FIRST_FILL)),
    region("lastCol", tcpr=shd(LAST_FILL)),
    region("band1Vert", tcpr=shd(COLUMN_ODD)),
    region("band2Vert", tcpr=shd(COLUMN_EVEN)),
    region("band1Horz", tcpr=shd(ROW_ODD)),
    region("band2Horz", tcpr=shd(ROW_EVEN)),
    region("nwCell", tcpr=shd(CORNER_NW)),
    region("seCell", tcpr=shd(CORNER_SE)),
]
CORNERS = (GRID_REGIONS[8], GRID_REGIONS[9])


def grid(sid="Grid", regions=GRID_REGIONS):
    return table_style(
        sid,
        ppr='<w:jc w:val="left"/>',
        rpr='<w:sz w:val="20"/><w:szCs w:val="20"/>',
        tcpr=shd(WHITE),
        regions=regions,
    )


def grid_without_corners(reverse=False):
    regions = [r for r in GRID_REGIONS if r not in CORNERS]
    return grid("Plain", list(reversed(regions)) if reverse else regions)


def rows_style(sid="Rows", row_band=None):
    return table_style(
        sid,
        tcpr=shd(WHITE),
        regions=[
            region("firstRow", tcpr=shd(HEAD_FILL)),
            region("band1Horz", tcpr=shd(ROW_ODD)),
            region("band2Horz", tcpr=shd(ROW_EVEN)),
        ],
        row_band=row_band,
    )


BOLD_TABLE = table_style("T", rpr="<w:b/>")
LOUD = paragraph_style("P", rpr="<w:b/>")
LOUD_RUN = character_style("C", rpr="<w:b/>")
NORMAL_STYLE = paragraph_style("Normal", default=True)


def styles_xml(styles, ppr_default=""):
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<w:styles xmlns:w="%s"><w:docDefaults><w:rPrDefault><w:rPr>'
        '<w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Calibri" w:cs="Calibri"/>'
        '<w:sz w:val="22"/><w:szCs w:val="22"/><w:lang w:val="de-DE"/></w:rPr></w:rPrDefault>'
        "<w:pPrDefault>%s</w:pPrDefault></w:docDefaults>%s</w:styles>"
        % (W, "<w:pPr>%s</w:pPr>" % ppr_default if ppr_default else "", "".join(styles))
    )


# ---------------------------------------------------------------------------------------------
# Numbering: the standard's own example, as the NUM cases have it
# ---------------------------------------------------------------------------------------------


def numbering_xml(level0_style=None):
    level0 = (
        '<w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="decimal"/>%s'
        '<w:lvlText w:val="%%1."/><w:lvlJc w:val="left"/><w:pPr><w:tabs><w:tab w:val="num" w:pos="720"/></w:tabs>'
        '<w:ind w:left="720" w:hanging="360"/></w:pPr><w:rPr><w:b/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr></w:lvl>'
        % ('<w:pStyle w:val="%s"/>' % level0_style if level0_style else "")
    )
    level1 = (
        '<w:lvl w:ilvl="1"><w:start w:val="1"/><w:numFmt w:val="decimal"/><w:lvlText w:val="%1.%2."/>'
        '<w:lvlJc w:val="left"/><w:pPr><w:ind w:left="1440" w:hanging="360"/></w:pPr></w:lvl>'
    )
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:numbering xmlns:w="%s">'
        '<w:abstractNum w:abstractNumId="0"><w:multiLevelType w:val="multilevel"/>%s%s</w:abstractNum>'
        '<w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num></w:numbering>' % (W, level0, level1)
    )


# ---------------------------------------------------------------------------------------------
# Bodies
# ---------------------------------------------------------------------------------------------

LONG = (
    "This paragraph is long enough to wrap, so that its first line and the lines after it can be "
    "measured apart: the indent of the first line, the indent of the other lines, and where a "
    "label stands. Every line after the first begins at the left indent."
)


def paragraph(text, ppr="", rpr=""):
    return "<w:p>%s<w:r>%s<w:t xml:space=\"preserve\">%s</w:t></w:r></w:p>" % (
        "<w:pPr>%s</w:pPr>" % ppr if ppr else "",
        "<w:rPr>%s</w:rPr>" % rpr if rpr else "",
        text,
    )


def look(first_row=False, last_row=False, first_column=False, last_column=False, row_bands=False, column_bands=False):
    """A tblLook as Word 2010 and later write it: the hex value and the attributes."""
    value = (
        (0x0020 if first_row else 0)
        | (0x0040 if last_row else 0)
        | (0x0080 if first_column else 0)
        | (0x0100 if last_column else 0)
        | (0 if row_bands else 0x0200)
        | (0 if column_bands else 0x0400)
    )
    return (
        '<w:tblLook w:val="%04X" w:firstRow="%d" w:lastRow="%d" w:firstColumn="%d" w:lastColumn="%d" '
        'w:noHBand="%d" w:noVBand="%d"/>'
        % (value, first_row, last_row, first_column, last_column, not row_bands, not column_bands)
    )


BARE = look()


def table(style, tbl_look, probe_row, probe_column, probe_text, probe_ppr="", probe_rpr=""):
    """A table of four rows and three columns; the probe's paragraph stands at its place."""
    rows = []
    for r in range(4):
        cells = []
        for c in range(3):
            if (r, c) == (probe_row, probe_column):
                content = paragraph(probe_text, probe_ppr, probe_rpr)
            else:
                content = paragraph("r%dc%d" % (r, c))
            cells.append('<w:tc><w:tcPr><w:tcW w:w="3000" w:type="dxa"/></w:tcPr>%s</w:tc>' % content)
        rows.append("<w:tr>%s</w:tr>" % "".join(cells))
    return '<w:tbl><w:tblPr>%s<w:tblW w:w="0" w:type="auto"/>%s</w:tblPr><w:tblGrid>%s</w:tblGrid>%s</w:tbl>' % (
        '<w:tblStyle w:val="%s"/>' % style if style else "",
        tbl_look or "",
        '<w:gridCol w:w="3000"/>' * 3,
        "".join(rows),
    )


def cell_name(row, column):
    """LibreOffice's name of a cell: the column's letter and the row from 1."""
    return "%s%d" % ("ABC"[column], row + 1)


SECTION = (
    '<w:sectPr><w:pgSz w:w="11906" w:h="16838"/>'
    '<w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440" w:header="708" w:footer="708" w:gutter="0"/>'
    "</w:sectPr>"
)


def document_xml(body):
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<w:document xmlns:w="%s" xmlns:r="%s"><w:body>%s%s</w:body></w:document>' % (W, R, body, SECTION)
    )


SETTINGS = (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:settings xmlns:w="%s">'
    '<w:defaultTabStop w:val="720"/><w:compat><w:compatSetting w:name="compatibilityMode" '
    'w:uri="http://schemas.microsoft.com/office/word" w:val="15"/></w:compat></w:settings>' % W
)


def package(path, styles, body, numbering=None):
    overrides = [
        ("/word/document.xml", "document.main"),
        ("/word/styles.xml", "styles"),
        ("/word/settings.xml", "settings"),
    ]
    relationships = [("styles", "styles.xml"), ("settings", "settings.xml")]
    if numbering:
        overrides.append(("/word/numbering.xml", "numbering"))
        relationships.append(("numbering", "numbering.xml"))
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>%s</Types>'
        % "".join(
            '<Override PartName="%s" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.%s+xml"/>'
            % (name, kind)
            for name, kind in overrides
        )
    )
    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" '
        'Target="word/document.xml"/></Relationships>'
    )
    document_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">%s</Relationships>'
        % "".join(
            '<Relationship Id="rId%d" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/%s" Target="%s"/>'
            % (n + 1, kind, target)
            for n, (kind, target) in enumerate(relationships)
        )
    )
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("[Content_Types].xml", content_types)
        archive.writestr("_rels/.rels", root_rels)
        archive.writestr("word/document.xml", document_xml(body))
        archive.writestr("word/_rels/document.xml.rels", document_rels)
        archive.writestr("word/styles.xml", styles)
        archive.writestr("word/settings.xml", SETTINGS)
        if numbering:
            archive.writestr("word/numbering.xml", numbering)


# ---------------------------------------------------------------------------------------------
# The cases
# ---------------------------------------------------------------------------------------------


def cell_case(cid, question, styles, style, tbl_look, at, literal, other, title, ppr="", rpr="", control=False):
    text = "Probe %s" % cid
    return {
        "id": cid,
        "question": question,
        "control": control,
        "title": title,
        "styles": styles_xml(styles),
        "body": table(style, tbl_look, at[0], at[1], text, ppr, rpr) + "<w:p/>",
        "probe": {"kind": "cell", "cell": cell_name(*at), "property": "BackColor", "text": text},
        "literal": literal,
        "other": other,
    }


def weight_case(cid, question, styles, at, literal, other, title, ppr="", rpr="", control=False, in_table=True):
    text = "Probe %s" % cid
    if in_table:
        body = table("T", BARE, at[0], at[1], text, ppr, rpr) + "<w:p/>"
        probe = {"kind": "run", "cell": cell_name(*at), "property": "CharWeight", "text": text}
    else:
        body = paragraph(text, ppr, rpr)
        probe = {"kind": "run", "property": "CharWeight", "text": text}
    return {
        "id": cid,
        "question": question,
        "control": control,
        "title": title,
        "styles": styles_xml(styles),
        "body": body,
        "probe": probe,
        "literal": literal,
        "other": other,
    }


def cases():
    out = []
    # Toggle: TOG-3, TOG-4, TOG-5; TOG-1 as control (no table: does the program toggle at all?).
    out.append(
        weight_case(
            "TOG-1",
            "Toggle",
            [NORMAL_STYLE, LOUD, LOUD_RUN],
            None,
            NORMAL,
            NORMAL,
            "control: a bold character style in a bold paragraph style is not bold (17.7.3)",
            ppr='<w:pStyle w:val="P"/>',
            rpr='<w:rStyle w:val="C"/>',
            control=True,
            in_table=False,
        )
    )
    out.append(
        weight_case(
            "TOG-3",
            "Toggle",
            [NORMAL_STYLE, BOLD_TABLE, LOUD, LOUD_RUN],
            (1, 1),
            BOLD,
            NORMAL,
            "bold in the table style, the paragraph style and the character style",
            ppr='<w:pStyle w:val="P"/>',
            rpr='<w:rStyle w:val="C"/>',
        )
    )
    out.append(
        weight_case(
            "TOG-4",
            "Toggle",
            [NORMAL_STYLE, BOLD_TABLE, LOUD],
            (1, 1),
            NORMAL,
            BOLD,
            "a bold paragraph style in a table whose style is bold",
            ppr='<w:pStyle w:val="P"/>',
        )
    )
    out.append(
        weight_case(
            "TOG-5",
            "Toggle",
            [NORMAL_STYLE, BOLD_TABLE, paragraph_style("P", rpr='<w:b w:val="0"/>')],
            (1, 1),
            BOLD,
            NORMAL,
            "a paragraph style that says \"not bold\" in a table whose style is bold",
            ppr='<w:pStyle w:val="P"/>',
        )
    )
    # Controls for the regions: bands, corners, a region that is off.
    out.append(
        cell_case(
            "TBL-4",
            "RegionOrder",
            [NORMAL_STYLE, grid()],
            "Grid",
            look(row_bands=True),
            (1, 1),
            ROW_EVEN,
            ROW_EVEN,
            "control: row bands, the second row is in the even band",
            control=True,
        )
    )
    out.append(
        cell_case(
            "TBL-7",
            "Corners",
            [NORMAL_STYLE, grid()],
            "Grid",
            look(first_row=True, first_column=True),
            (0, 0),
            CORNER_NW,
            CORNER_NW,
            "control: a corner format lies over row and column",
            control=True,
        )
    )
    out.append(
        cell_case(
            "TBL-9",
            "LookDefault",
            [NORMAL_STYLE, grid()],
            "Grid",
            BARE,
            (0, 1),
            WHITE,
            WHITE,
            "control: a region that the table does not switch on is not applied",
            control=True,
        )
    )
    # RegionOrder: TBL-5, TBL-6, each also with the style's regions in the reverse order.
    for suffix, reverse in (("", False), ("r", True)):
        regions = list(reversed(GRID_REGIONS)) if reverse else GRID_REGIONS
        out.append(
            cell_case(
                "TBL-5" + suffix,
                "RegionOrder",
                [NORMAL_STYLE, grid(regions=regions)],
                "Grid",
                look(row_bands=True, column_bands=True),
                (0, 1),
                ROW_ODD,
                COLUMN_EVEN,
                "a cell in a row band and in a column band" + (", regions in reverse order" if reverse else ""),
            )
        )
        out.append(
            cell_case(
                "TBL-6" + suffix,
                "RegionOrder",
                [NORMAL_STYLE, grid_without_corners(reverse)],
                "Plain",
                look(first_row=True, first_column=True),
                (0, 0),
                FIRST_FILL,
                HEAD_FILL,
                "the cell where the first row meets the first column, in a style without corners"
                + (", regions in reverse order" if reverse else ""),
            )
        )
    out.append(
        cell_case(
            "TBL-8",
            "Corners",
            [NORMAL_STYLE, grid()],
            "Grid",
            look(first_row=True),
            (0, 0),
            CORNER_NW,
            HEAD_FILL,
            "the top left cell when only the first row is switched on",
        )
    )
    out.append(
        cell_case(
            "TBL-10",
            "LookDefault",
            [NORMAL_STYLE, rows_style()],
            "Rows",
            None,
            (0, 1),
            ROW_ODD,
            HEAD_FILL,
            "a table that says nothing about its look",
        )
    )
    out.append(
        cell_case(
            "TBL-12",
            "BandStart",
            [NORMAL_STYLE, rows_style()],
            "Rows",
            look(first_row=True, row_bands=True),
            (1, 1),
            ROW_EVEN,
            ROW_ODD,
            "the row below a first row that has a format of its own",
        )
    )
    out.append(
        cell_case(
            "TBL-12v",
            "BandStart",
            [
                NORMAL_STYLE,
                table_style(
                    "Columns",
                    tcpr=shd(WHITE),
                    regions=[
                        region("firstCol", tcpr=shd(HEAD_FILL)),
                        region("band1Vert", tcpr=shd(COLUMN_ODD)),
                        region("band2Vert", tcpr=shd(COLUMN_EVEN)),
                    ],
                ),
            ],
            "Columns",
            look(first_column=True, column_bands=True),
            (1, 1),
            COLUMN_EVEN,
            COLUMN_ODD,
            "TBL-12 for columns: the column right of a first column that has a format of its own",
        )
    )
    out.append(
        cell_case(
            "TBL-14",
            "TableInheritance",
            [
                NORMAL_STYLE,
                table_style("Parent", regions=[region("firstRow", tcpr=shd(HEAD_FILL))]),
                table_style("Child", based_on="Parent", tcpr=shd(WHITE)),
            ],
            "Child",
            look(first_row=True),
            (0, 1),
            HEAD_FILL,
            WHITE,
            "a table style whose parent formats the first row and which itself formats the whole table",
        )
    )
    out.append(
        cell_case(
            "TBL-14c",
            "TableInheritance",
            [
                NORMAL_STYLE,
                table_style("Parent", regions=[region("firstRow", tcpr=shd(HEAD_FILL))]),
                table_style("Child", based_on="Parent"),
            ],
            "Child",
            look(first_row=True),
            (0, 1),
            HEAD_FILL,
            HEAD_FILL,
            "control: a table style that formats nothing itself takes the first row of its parent",
            control=True,
        )
    )
    # StyleNumbering: NUM-5; NUM-4 as control (does a numbered style's own indent beat the level's?).
    out.append(
        {
            "id": "NUM-4",
            "question": "StyleNumbering",
            "control": True,
            "title": "control: numbering through a paragraph style, the style's indent beats the level's",
            "styles": styles_xml(
                [
                    NORMAL_STYLE,
                    paragraph_style(
                        "ListNumber",
                        ppr='<w:numPr><w:numId w:val="1"/></w:numPr><w:ind w:left="1080"/>',
                    ),
                ]
            ),
            "numbering": numbering_xml("ListNumber"),
            "body": paragraph(LONG, '<w:pStyle w:val="ListNumber"/>'),
            "probe": {"kind": "indent", "text": LONG[:40]},
            "literal": {"left": mm100(1080), "first": mm100(-360)},
            "other": {"left": mm100(1080), "first": mm100(-360)},
        }
    )
    out.append(
        {
            "id": "NUM-5",
            "question": "StyleNumbering",
            "control": False,
            "title": "a numbered style that is based on a style with an indent",
            "styles": styles_xml(
                [
                    NORMAL_STYLE,
                    paragraph_style("Base", ppr='<w:spacing w:after="100"/><w:ind w:left="240"/>'),
                    paragraph_style("Numbered", based_on="Base", ppr='<w:numPr><w:numId w:val="1"/></w:numPr>'),
                ]
            ),
            "numbering": numbering_xml("Numbered"),
            "body": paragraph(LONG, '<w:pStyle w:val="Numbered"/>'),
            "probe": {"kind": "indent", "text": LONG[:40]},
            "literal": {"left": mm100(240), "first": mm100(-360)},
            "other": {"left": mm100(720), "first": mm100(-360)},
        }
    )
    # MissingStyle: PAR-9 with DEF-3 as its second paragraph; CHR-5 with CHR-4 as its second.
    out.append(
        {
            "id": "PAR-9",
            "question": "MissingStyle",
            "control": False,
            "title": "a paragraph that names a style which is not there (second paragraph: DEF-3, none named)",
            "styles": styles_xml(
                [paragraph_style("Normal", default=True, ppr='<w:spacing w:after="160"/><w:jc w:val="left"/>')],
                ppr_default='<w:spacing w:after="200"/>',
            ),
            "body": paragraph("Probe PAR-9", '<w:pStyle w:val="Gone"/>') + paragraph("Probe DEF-3"),
            "probe": {"kind": "paragraph", "property": "ParaBottomMargin", "text": "Probe PAR-9", "control": "Probe DEF-3"},
            "literal": mm100(200),
            "other": mm100(160),
        }
    )
    out.append(
        {
            "id": "CHR-5",
            "question": "MissingStyle",
            "control": False,
            "title": "a run that names a character style which is not there (second paragraph: CHR-4, none named)",
            "styles": styles_xml([NORMAL_STYLE, character_style("Base", default=True, rpr='<w:color w:val="808080"/>')]),
            "body": paragraph("Probe CHR-5", rpr='<w:rStyle w:val="Gone"/>') + paragraph("Probe CHR-4"),
            "probe": {"kind": "run", "property": "CharColor", "text": "Probe CHR-5", "control": "Probe CHR-4"},
            "literal": -1,
            "other": GREY,
        }
    )
    # FirstLine: PAR-11.
    out.append(
        {
            "id": "PAR-11",
            "question": "FirstLine",
            "control": False,
            "title": "a first-line indent on a paragraph whose style has a hanging indent",
            "styles": styles_xml([NORMAL_STYLE, paragraph_style("Hanging", ppr='<w:ind w:left="720" w:hanging="360"/>')]),
            "body": paragraph(LONG, '<w:pStyle w:val="Hanging"/><w:ind w:firstLine="720"/>'),
            "probe": {"kind": "indent", "text": LONG[:40]},
            "literal": {"left": mm100(720), "first": mm100(-360)},
            "other": {"left": mm100(720), "first": mm100(720)},
        }
    )
    return out


def main(folder):
    os.makedirs(folder, exist_ok=True)
    manifest = []
    for case in cases():
        name = case["id"] + ".docx"
        package(os.path.join(folder, name), case["styles"], case["body"], case.get("numbering"))
        manifest.append({k: v for k, v in case.items() if k not in ("styles", "body", "numbering")} | {"file": name})
    with open(os.path.join(folder, "cases.json"), "w", encoding="utf-8", newline="\n") as out:
        json.dump(manifest, out, indent=1)
        out.write("\n")
    print("%d files in %s" % (len(manifest), folder))


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print(__doc__)
        sys.exit(2)
    main(sys.argv[1])
