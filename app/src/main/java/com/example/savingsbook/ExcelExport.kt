package com.example.savingsbook

import android.content.Context
import android.net.Uri
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Xuất danh sách sổ tiết kiệm ra file Excel (.xlsx) mà không cần thư viện ngoài. */
object ExcelExport {
    const val MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private val headers = listOf(
        "STT", "Tên ngân hàng", "Tên sổ", "Tiền gốc (đ)", "Lãi suất (%/năm)", "Kỳ hạn (tháng)",
        "Số tiền lãi (đ)", "Gốc + lãi (đ)", "Loại sổ", "Ngày mở sổ", "Ngày đến hạn (tất toán)",
        "Tình trạng", "Tự động gia hạn", "Số lần gia hạn", "Số sổ / tài khoản", "Ghi chú"
    )
    private val widths = listOf(6, 22, 24, 18, 14, 12, 16, 18, 12, 14, 18, 14, 14, 12, 18, 36)

    // Ngày Excel = số ngày kể từ 30/12/1899; 1/1/1970 tương ứng 25569
    private const val EXCEL_EPOCH_OFFSET = 25569L

    // style: 0 chữ, 1 tiêu đề, 2 tiền, 3 ngày, 4 lãi suất, 5 số nguyên giữa ô, 6 nhãn đậm, 7 tiền đậm, 8 ghi chú
    private fun esc(s: String): String = buildString {
        for (c in s) {
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                c.code >= 0x20 || c == '\n' || c == '\t' || c == '\r' -> append(c)
            }
        }
    }

    private fun col(i: Int): String = ('A' + i).toString()

    private fun str(ref: String, style: Int, v: String): String =
        "<c r=\"" + ref + "\" s=\"" + style + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">" +
            esc(v) + "</t></is></c>"

    private fun num(ref: String, style: Int, v: String): String =
        "<c r=\"" + ref + "\" s=\"" + style + "\"><v>" + v + "</v></c>"

    private fun sheetXml(rows: List<SavingsBook>, bankNames: Map<Long, String>): String {
        val today = LocalDate.now().toEpochDay()
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        sb.append("<sheetViews><sheetView workbookViewId=\"0\">")
        sb.append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        sb.append("<selection pane=\"bottomLeft\"/></sheetView></sheetViews>")
        sb.append("<cols>")
        widths.forEachIndexed { i, w ->
            sb.append("<col min=\"" + (i + 1) + "\" max=\"" + (i + 1) + "\" width=\"" + w + "\" customWidth=\"1\"/>")
        }
        sb.append("</cols><sheetData>")

        sb.append("<row r=\"1\" ht=\"32\" customHeight=\"1\">")
        headers.forEachIndexed { i, h -> sb.append(str(col(i) + "1", 1, h)) }
        sb.append("</row>")

        rows.forEachIndexed { idx, b ->
            val r = idx + 2
            val interest = b.expectedInterest
            val status = when {
                b.settled -> "Đã tất toán"
                b.maturityDate < today -> "Quá hạn"
                else -> "Đang gửi"
            }
            sb.append("<row r=\"" + r + "\">")
            sb.append(num("A" + r, 5, (idx + 1).toString()))
            sb.append(str("B" + r, 0, bankNames[b.bankId].orEmpty()))
            sb.append(str("C" + r, 0, b.name))
            sb.append(num("D" + r, 2, b.principal.toString()))
            sb.append(num("E" + r, 4, b.interestRate.toString()))
            sb.append(num("F" + r, 5, b.termMonths.toString()))
            sb.append(num("G" + r, 2, interest.toString()))
            sb.append(num("H" + r, 2, (b.principal + interest).toString()))
            sb.append(str("I" + r, 0, b.type.label))
            sb.append(num("J" + r, 3, (b.startDate + EXCEL_EPOCH_OFFSET).toString()))
            sb.append(num("K" + r, 3, (b.maturityDate + EXCEL_EPOCH_OFFSET).toString()))
            sb.append(str("L" + r, 0, status))
            sb.append(str("M" + r, 0, if (b.autoRenew) "Có" else "Không"))
            sb.append(num("N" + r, 5, b.renewCount.toString()))
            sb.append(str("O" + r, 0, b.accountNumber))
            sb.append(str("P" + r, 8, b.note))
            sb.append("</row>")
        }

        // Dòng tổng: chỉ tính các sổ đang gửi (chưa tất toán)
        val active = rows.filter { !it.settled }
        val r = rows.size + 2
        sb.append("<row r=\"" + r + "\">")
        sb.append(str("B" + r, 6, "Tổng (" + active.size + " sổ đang gửi)"))
        sb.append(num("D" + r, 7, active.sumOf { it.principal }.toString()))
        sb.append(num("G" + r, 7, active.sumOf { it.expectedInterest }.toString()))
        sb.append(num("H" + r, 7, active.sumOf { it.principal + it.expectedInterest }.toString()))
        sb.append("</row>")

        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun write(ctx: Context, uri: Uri, rows: List<SavingsBook>, bankNames: Map<Long, String>) {
        val out = ctx.contentResolver.openOutputStream(uri, "w")
            ?: error("Không mở được file để ghi")
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", CONTENT_TYPES)
            entry("_rels/.rels", ROOT_RELS)
            entry("xl/workbook.xml", WORKBOOK)
            entry("xl/_rels/workbook.xml.rels", WORKBOOK_RELS)
            entry("xl/styles.xml", STYLES)
            entry("xl/worksheets/sheet1.xml", sheetXml(rows, bankNames))
        }
    }

    private const val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>"""
    private const val ROOT_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
    private const val WORKBOOK = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Sổ tiết kiệm" sheetId="1" r:id="rId1"/></sheets></workbook>"""
    private const val WORKBOOK_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>"""
    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="1"><numFmt numFmtId="164" formatCode="dd/mm/yyyy"/></numFmts><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFD9EAD3"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color auto="1"/></left><right style="thin"><color auto="1"/></right><top style="thin"><color auto="1"/></top><bottom style="thin"><color auto="1"/></bottom><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="9"><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf><xf numFmtId="3" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/><xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf><xf numFmtId="2" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf><xf numFmtId="1" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center"/></xf><xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1"/><xf numFmtId="3" fontId="1" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1"/><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
}
