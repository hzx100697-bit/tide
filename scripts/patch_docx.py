# -*- coding: utf-8 -*-
"""对 pandoc 产出的 docx 做版式加固：页面 / 页眉页脚 / 样式 / 表格边框"""
import io, re, shutil, zipfile, os, sys

# 用法：python patch_docx.py <输入.docx> <输出.docx> [页眉左文本] [页眉右文本] [文档标题]
# 缺省值保持与原需求文档一致，向后兼容
BASE = r"C:/Users/Hezhuoxia/WorkBuddy/2026-12-02-15-51-03/tide-cbt/output/_base.docx"
SRC = sys.argv[1] if len(sys.argv) > 1 else BASE
DST = sys.argv[2] if len(sys.argv) > 2 else r"C:/Users/Hezhuoxia/WorkBuddy/2026-12-02-15-51-03/tide-cbt/output/_styled.docx"
HDR_LEFT = sys.argv[3] if len(sys.argv) > 3 else "潮汐 Tide · 软件需求分析说明书"
HDR_RIGHT = sys.argv[4] if len(sys.argv) > 4 else "V4.1"
DOC_TITLE = sys.argv[5] if len(sys.argv) > 5 else "潮汐 Tide · 软件需求分析说明书 V4.1"

NS = ('xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" '
      'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"')

BODY_W = 8504   # 正文宽度 twips = 11906 - 1701*2

FONT_BODY = ('<w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" '
             'w:eastAsia="宋体" w:cs="Times New Roman"/>')

def style_xml(sid, name, inner, based="Normal", nextst=None, extra=""):
    b = '<w:basedOn w:val="%s"/>' % based if based else ""
    n = '<w:next w:val="%s"/>' % nextst if nextst else ""
    return ('<w:style w:styleId="%s" w:type="paragraph"><w:name w:val="%s"/>%s%s'
            '<w:qFormat/>%s%s</w:style>' % (sid, name, b, n, extra, inner))

# ---------------- 样式定义 ----------------
S_NORMAL = (
 '<w:style w:default="1" w:styleId="Normal" w:type="paragraph"><w:name w:val="Normal"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="0" w:after="120" w:line="340" w:lineRule="auto"/>'
 '<w:jc w:val="both"/></w:pPr>'
 '<w:rPr>' + FONT_BODY + '<w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr></w:style>')

S_BODY = (
 '<w:style w:styleId="BodyText" w:type="paragraph"><w:name w:val="Body Text"/>'
 '<w:basedOn w:val="Normal"/><w:link w:val="BodyTextChar"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="0" w:after="120" w:line="340" w:lineRule="auto"/></w:pPr></w:style>')

S_FIRSTP = (
 '<w:style w:styleId="FirstParagraph" w:type="paragraph"><w:name w:val="First Paragraph"/>'
 '<w:basedOn w:val="BodyText"/><w:next w:val="BodyText"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="0" w:after="120" w:line="340" w:lineRule="auto"/></w:pPr></w:style>')

S_COMPACT = (
 '<w:style w:styleId="Compact" w:type="paragraph"><w:name w:val="Compact"/>'
 '<w:basedOn w:val="Normal"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="30" w:after="30" w:line="264" w:lineRule="auto"/>'
 '<w:jc w:val="left"/></w:pPr>'
 '<w:rPr>' + FONT_BODY + '<w:sz w:val="18"/><w:szCs w:val="18"/></w:rPr></w:style>')

S_TITLE = (
 '<w:style w:styleId="Title" w:type="paragraph"><w:name w:val="Title"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="Subtitle"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="3400" w:after="300" w:line="600" w:lineRule="auto"/><w:jc w:val="center"/>'
 '<w:pBdr><w:bottom w:val="single" w:sz="6" w:space="12" w:color="8FA9C4"/></w:pBdr></w:pPr>'
 '<w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:eastAsia="黑体"/>'
 '<w:b/><w:color w:val="1F3864"/><w:spacing w:val="60"/><w:sz w:val="52"/><w:szCs w:val="52"/></w:rPr></w:style>')

S_SUBTITLE = (
 '<w:style w:styleId="Subtitle" w:type="paragraph"><w:name w:val="Subtitle"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="Author"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="240" w:after="1600" w:line="360" w:lineRule="auto"/><w:jc w:val="center"/></w:pPr>'
 '<w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:eastAsia="黑体"/>'
 '<w:color w:val="2F5496"/><w:spacing w:val="120"/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr></w:style>')

S_AUTHOR = (
 '<w:style w:styleId="Author" w:type="paragraph"><w:name w:val="Author"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="Date"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="0" w:after="180"/><w:jc w:val="center"/></w:pPr>'
 '<w:rPr>' + FONT_BODY + '<w:sz w:val="26"/><w:szCs w:val="26"/></w:rPr></w:style>')

S_DATE = (
 '<w:style w:styleId="Date" w:type="paragraph"><w:name w:val="Date"/><w:basedOn w:val="Normal"/>'
 '<w:qFormat/>'
 '<w:pPr><w:spacing w:before="0" w:after="0"/><w:jc w:val="center"/></w:pPr>'
 '<w:rPr>' + FONT_BODY + '<w:color w:val="595959"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr></w:style>')

S_H1 = (
 '<w:style w:styleId="Heading1" w:type="paragraph"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="BodyText"/><w:qFormat/>'
 '<w:pPr><w:keepNext/><w:keepLines/><w:pageBreakBefore/>'
 '<w:spacing w:before="360" w:after="240" w:line="280" w:lineRule="auto"/><w:jc w:val="left"/>'
 '<w:pBdr><w:bottom w:val="single" w:sz="12" w:space="6" w:color="1F3864"/></w:pBdr>'
 '<w:outlineLvl w:val="0"/></w:pPr>'
 '<w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:eastAsia="黑体"/>'
 '<w:b/><w:color w:val="1F3864"/><w:sz w:val="34"/><w:szCs w:val="34"/></w:rPr></w:style>')

S_H2 = (
 '<w:style w:styleId="Heading2" w:type="paragraph"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="BodyText"/><w:qFormat/>'
 '<w:pPr><w:keepNext/><w:keepLines/>'
 '<w:spacing w:before="300" w:after="140" w:line="280" w:lineRule="auto"/>'
 '<w:outlineLvl w:val="1"/></w:pPr>'
 '<w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:eastAsia="黑体"/>'
 '<w:b/><w:color w:val="1F3864"/><w:sz w:val="28"/><w:szCs w:val="28"/></w:rPr></w:style>')

S_H3 = (
 '<w:style w:styleId="Heading3" w:type="paragraph"><w:name w:val="heading 3"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="BodyText"/><w:qFormat/>'
 '<w:pPr><w:keepNext/><w:keepLines/>'
 '<w:spacing w:before="240" w:after="100" w:line="280" w:lineRule="auto"/>'
 '<w:outlineLvl w:val="2"/></w:pPr>'
 '<w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:eastAsia="黑体"/>'
 '<w:b/><w:color w:val="2F5496"/><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr></w:style>')

S_H4 = (
 '<w:style w:styleId="Heading4" w:type="paragraph"><w:name w:val="heading 4"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="BodyText"/><w:qFormat/>'
 '<w:pPr><w:keepNext/><w:keepLines/>'
 '<w:spacing w:before="200" w:after="80" w:line="280" w:lineRule="auto"/>'
 '<w:outlineLvl w:val="3"/></w:pPr>'
 '<w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:eastAsia="黑体"/>'
 '<w:b/><w:color w:val="404040"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr></w:style>')

# 表格：全边框 + 表头底纹 + 加粗
S_TABLE = (
 '<w:style w:styleId="Table" w:type="table"><w:name w:val="Table"/>'
 '<w:basedOn w:val="TableNormal"/><w:qFormat/>'
 '<w:tblPr><w:tblW w:w="5000" w:type="pct"/><w:tblInd w:w="0" w:type="dxa"/>'
 '<w:tblBorders>'
 '<w:top w:val="single" w:sz="4" w:space="0" w:color="8FA9C4"/>'
 '<w:left w:val="single" w:sz="4" w:space="0" w:color="8FA9C4"/>'
 '<w:bottom w:val="single" w:sz="4" w:space="0" w:color="8FA9C4"/>'
 '<w:right w:val="single" w:sz="4" w:space="0" w:color="8FA9C4"/>'
 '<w:insideH w:val="single" w:sz="4" w:space="0" w:color="8FA9C4"/>'
 '<w:insideV w:val="single" w:sz="4" w:space="0" w:color="8FA9C4"/>'
 '</w:tblBorders>'
 '<w:tblCellMar><w:top w:w="40" w:type="dxa"/><w:left w:w="108" w:type="dxa"/>'
 '<w:bottom w:w="40" w:type="dxa"/><w:right w:w="108" w:type="dxa"/></w:tblCellMar>'
 '</w:tblPr>'
 '<w:tblStylePr w:type="firstRow"><w:rPr><w:b/><w:color w:val="1F3864"/></w:rPr>'
 '<w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="E4ECF7"/>'
 '<w:tcBorders><w:bottom w:val="single" w:sz="8" w:space="0" w:color="1F3864"/></w:tcBorders>'
 '</w:tcPr></w:tblStylePr>'
 '</w:style>')

# TableNormal 兜底（无边框基准样式，pandoc 未定义时补）
S_TABLENORMAL = (
 '<w:style w:type="table" w:default="1" w:styleId="TableNormal"><w:name w:val="Normal Table"/>'
 '<w:semiHidden/><w:uiPriority w:val="99"/><w:unhideWhenUsed/>'
 '<w:tblPr><w:tblInd w:w="0" w:type="dxa"/><w:tblCellMar>'
 '<w:top w:w="0" w:type="dxa"/><w:left w:w="108" w:type="dxa"/>'
 '<w:bottom w:w="0" w:type="dxa"/><w:right w:w="108" w:type="dxa"/>'
 '</w:tblCellMar></w:tblPr></w:style>')

S_TOC1 = ('<w:style w:styleId="TOC1" w:type="paragraph"><w:name w:val="toc 1"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="Normal"/><w:uiPriority w:val="39"/><w:qFormat/>'
 '<w:pPr><w:tabs><w:tab w:val="right" w:leader="dot" w:pos="%d"/></w:tabs>'
 '<w:spacing w:before="140" w:after="40" w:line="280" w:lineRule="auto"/><w:jc w:val="left"/></w:pPr>'
 '<w:rPr><w:b/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr></w:style>' % BODY_W)

S_TOC2 = ('<w:style w:styleId="TOC2" w:type="paragraph"><w:name w:val="toc 2"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="Normal"/><w:uiPriority w:val="39"/><w:qFormat/>'
 '<w:pPr><w:tabs><w:tab w:val="right" w:leader="dot" w:pos="%d"/></w:tabs>'
 '<w:spacing w:before="20" w:after="20" w:line="272" w:lineRule="auto"/><w:ind w:left="320"/><w:jc w:val="left"/></w:pPr>'
 '<w:rPr><w:sz w:val="20"/><w:szCs w:val="20"/></w:rPr></w:style>' % BODY_W)

S_TOC3 = ('<w:style w:styleId="TOC3" w:type="paragraph"><w:name w:val="toc 3"/><w:basedOn w:val="Normal"/>'
 '<w:next w:val="Normal"/><w:uiPriority w:val="39"/><w:qFormat/>'
 '<w:pPr><w:tabs><w:tab w:val="right" w:leader="dot" w:pos="%d"/></w:tabs>'
 '<w:spacing w:before="0" w:after="0" w:line="264" w:lineRule="auto"/><w:ind w:left="640"/><w:jc w:val="left"/></w:pPr>'
 '<w:rPr><w:color w:val="404040"/><w:sz w:val="19"/><w:szCs w:val="19"/></w:rPr></w:style>' % BODY_W)

S_TOCHEADING = ('<w:style w:styleId="TOCHeading" w:type="paragraph"><w:name w:val="TOC Heading"/>'
 '<w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:uiPriority w:val="39"/><w:qFormat/>'
 '<w:pPr><w:spacing w:before="240" w:after="240"/><w:jc w:val="center"/></w:pPr>'
 '<w:rPr><w:rFonts w:eastAsia="黑体"/><w:b/><w:color w:val="1F3864"/><w:sz w:val="36"/></w:rPr></w:style>')

S_HYPERLINK = ('<w:style w:styleId="Hyperlink" w:type="character"><w:name w:val="Hyperlink"/>'
 '<w:basedOn w:val="DefaultParagraphFont"/><w:uiPriority w:val="99"/><w:unhideWhenUsed/>'
 '<w:rPr><w:color w:val="1F3864"/><w:u w:val="none"/></w:rPr></w:style>')

S_HEADER_FOOTER = (
 '<w:style w:styleId="Header" w:type="paragraph"><w:name w:val="header"/><w:basedOn w:val="Normal"/>'
 '<w:pPr><w:tabs><w:tab w:val="right" w:pos="%d"/></w:tabs><w:spacing w:before="0" w:after="0"/></w:pPr>'
 '<w:rPr>' % BODY_W + FONT_BODY + '<w:sz w:val="18"/><w:szCs w:val="18"/><w:color w:val="7F7F7F"/></w:rPr></w:style>'
 '<w:style w:styleId="Footer" w:type="paragraph"><w:name w:val="footer"/><w:basedOn w:val="Normal"/>'
 '<w:pPr><w:spacing w:before="0" w:after="0"/></w:pPr>'
 '<w:rPr>' + FONT_BODY + '<w:sz w:val="18"/><w:szCs w:val="18"/><w:color w:val="7F7F7F"/></w:rPr></w:style>')

REPLACE = {
 "Normal": S_NORMAL, "BodyText": S_BODY, "FirstParagraph": S_FIRSTP, "Compact": S_COMPACT,
 "Title": S_TITLE, "Subtitle": S_SUBTITLE, "Author": S_AUTHOR, "Date": S_DATE,
 "Heading1": S_H1, "Heading2": S_H2, "Heading3": S_H3, "Heading4": S_H4,
 "Table": S_TABLE, "TOC1": S_TOC1, "TOC2": S_TOC2, "TOC3": S_TOC3,
 "TOCHeading": S_TOCHEADING, "Hyperlink": S_HYPERLINK,
}

def patch_styles(xml):
    for sid, new in REPLACE.items():
        pat = re.compile(r'<w:style [^>]*w:styleId="%s"[^>]*>.*?</w:style>' % sid, re.S)
        if pat.search(xml):
            xml = pat.sub(lambda m: new, xml, count=1)
        else:
            xml = xml.replace("</w:styles>", new + "</w:styles>")
    if 'w:styleId="TableNormal"' not in xml:
        xml = xml.replace("</w:styles>", S_TABLENORMAL + "</w:styles>")
    if 'w:styleId="Header"' not in xml:
        xml = xml.replace("</w:styles>", S_HEADER_FOOTER + "</w:styles>")
    # 文档默认字体：中文宋体、西文 Times New Roman、五号
    xml = re.sub(r'<w:rFonts w:asciiTheme="minorHAnsi"[^/]*/>',
                 FONT_BODY, xml, count=1)
    xml = re.sub(r'<w:sz w:val="24"\s*/>\s*<w:szCs w:val="24"\s*/>',
                 '<w:sz w:val="21"/><w:szCs w:val="21"/>', xml, count=1)
    return xml

# ---------------- 页眉页脚 ----------------
def run(t, rpr=""):
    return '<w:r><w:rPr>%s</w:rPr><w:t xml:space="preserve">%s</w:t></w:r>' % (rpr, t)

def field(code, placeholder="1"):
    return ('<w:r><w:fldChar w:fldCharType="begin"/></w:r>'
            '<w:r><w:instrText xml:space="preserve"> %s </w:instrText></w:r>'
            '<w:r><w:fldChar w:fldCharType="separate"/></w:r>'
            '<w:r><w:t>%s</w:t></w:r>'
            '<w:r><w:fldChar w:fldCharType="end"/></w:r>') % (code, placeholder)

HEADER = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
 '<w:hdr %s><w:p><w:pPr><w:pStyle w:val="Header"/>'
 '<w:pBdr><w:bottom w:val="single" w:sz="4" w:space="4" w:color="BFBFBF"/></w:pBdr>'
 '<w:tabs><w:tab w:val="right" w:pos="%d"/></w:tabs>'
 '<w:spacing w:before="0" w:after="0"/></w:pPr>'
 '%s<w:r><w:tab/></w:r>%s</w:p></w:hdr>'
 ) % (NS, BODY_W, run(HDR_LEFT), run(HDR_RIGHT))

FOOTER = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
 '<w:ftr %s><w:p><w:pPr><w:pStyle w:val="Footer"/><w:jc w:val="center"/>'
 '<w:spacing w:before="0" w:after="0"/></w:pPr>'
 '%s%s%s%s%s</w:p></w:ftr>'
 ) % (NS, run("第 "), field("PAGE"), run(" 页　·　共 "), field("NUMPAGES"), run(" 页"))

EMPTY_HF = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
            '<w:%s %s><w:p><w:pPr><w:spacing w:before="0" w:after="0"/></w:pPr></w:p></w:%s>')

SECTPR = ('<w:sectPr>'
 '<w:headerReference w:type="default" r:id="rIdHdr1"/>'
 '<w:footerReference w:type="default" r:id="rIdFtr1"/>'
 '<w:headerReference w:type="first" r:id="rIdHdr2"/>'
 '<w:footerReference w:type="first" r:id="rIdFtr2"/>'
 '<w:pgSz w:w="11906" w:h="16838"/>'
 '<w:pgMar w:top="1418" w:right="1701" w:bottom="1418" w:left="1701" '
 'w:header="851" w:footer="992" w:gutter="0"/>'
 '<w:cols w:space="425"/><w:titlePg/><w:docGrid w:type="default" w:linePitch="312"/>'
 '</w:sectPr>')

# ---------------- 打包 ----------------
zin = zipfile.ZipFile(SRC)
items = {n: zin.read(n) for n in zin.namelist() if not n.endswith("/")}
order = [n for n in zin.namelist() if not n.endswith("/")]
zin.close()

doc = items["word/document.xml"].decode("utf-8")
i = doc.rfind("<w:sectPr")
j = doc.find("</w:sectPr>", i) + len("</w:sectPr>")
doc = doc[:i] + SECTPR + doc[j:]
def fix_tables(doc):
    """表格统一占满正文宽度：tblW 100% + 固定布局 + gridCol 等比缩放到正文宽"""
    def repl(m):
        body = m.group(0)
        grid = re.search(r"<w:tblGrid>(.*?)</w:tblGrid>", body, re.S)
        if not grid:
            return body
        ws = [int(x) for x in re.findall(r'w:w="(\d+)"', grid.group(1))]
        if not ws:
            return body
        tot = float(sum(ws))
        nw = [int(round(w * BODY_W / tot)) for w in ws]
        nw[-1] += BODY_W - sum(nw)
        newgrid = "<w:tblGrid>" + "".join('<w:gridCol w:w="%d"/>' % w for w in nw) + "</w:tblGrid>"
        body = body[:grid.start()] + newgrid + body[grid.end():]
        body = re.sub(r"<w:tblW[^/]*/>", '<w:tblW w:w="5000" w:type="pct"/>', body, count=1)
        if "<w:tblLayout" not in body:
            body = body.replace('<w:tblW w:w="5000" w:type="pct"/>',
                                '<w:tblW w:w="5000" w:type="pct"/><w:tblLayout w:type="fixed"/>', 1)
        return body
    return re.sub(r"<w:tbl>.*?</w:tbl>", repl, doc, flags=re.S)

doc = fix_tables(doc)

items["word/document.xml"] = doc.encode("utf-8")

items["word/styles.xml"] = patch_styles(items["word/styles.xml"].decode("utf-8")).encode("utf-8")

st = items["word/settings.xml"].decode("utf-8")
# 强制页面视图：Web 版式下无分页，页脚页码与表格宽度都会算错
# 注意：pandoc 会写出 <w:view w:val="web"/>，必须原地改写而非仅在缺失时插入
if re.search(r'<w:view [^/>]*/>', st):
    st = re.sub(r'<w:view [^/>]*/>', '<w:view w:val="print"/>', st, count=1)
else:
    st = st.replace("<w:zoom", '<w:view w:val="print"/><w:zoom', 1)
if "updateFields" not in st:
    st = st.replace("</w:settings>", '<w:updateFields w:val="true"/></w:settings>')
items["word/settings.xml"] = st.encode("utf-8")

items["word/header1.xml"] = HEADER.encode("utf-8")
items["word/footer1.xml"] = FOOTER.encode("utf-8")
items["word/header2.xml"] = (EMPTY_HF % ("hdr", NS, "hdr")).encode("utf-8")
items["word/footer2.xml"] = (EMPTY_HF % ("ftr", NS, "ftr")).encode("utf-8")

rels = items["word/_rels/document.xml.rels"].decode("utf-8")
add = ('<Relationship Id="rIdHdr1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/header" Target="header1.xml"/>'
       '<Relationship Id="rIdFtr1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/>'
       '<Relationship Id="rIdHdr2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/header" Target="header2.xml"/>'
       '<Relationship Id="rIdFtr2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer2.xml"/>')
rels = rels.replace("</Relationships>", add + "</Relationships>")
items["word/_rels/document.xml.rels"] = rels.encode("utf-8")

ct = items["[Content_Types].xml"].decode("utf-8")
add_ct = ('<Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>'
 '<Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>'
 '<Override PartName="/word/header2.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>'
 '<Override PartName="/word/footer2.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>')
ct = ct.replace("</Types>", add_ct + "</Types>")
items["[Content_Types].xml"] = ct.encode("utf-8")

# core.xml 标题
core = items.get("docProps/core.xml", b"").decode("utf-8")
if core:
    core = re.sub(r"<dc:title>.*?</dc:title>", "<dc:title>%s</dc:title>" % DOC_TITLE, core, flags=re.S)
    items["docProps/core.xml"] = core.encode("utf-8")

for n in ["word/header1.xml", "word/footer1.xml", "word/header2.xml", "word/footer2.xml"]:
    if n not in order:
        order.append(n)

with zipfile.ZipFile(DST, "w", zipfile.ZIP_DEFLATED) as zout:
    for n in order:
        zout.writestr(n, items[n])

print("styled ok ->", DST, os.path.getsize(DST))
