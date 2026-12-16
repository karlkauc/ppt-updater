package com.pptupdater.core.xlsx;

import com.pptupdater.core.config.StyleRule;
import com.pptupdater.core.format.ValueFormatter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Zellen einer Arbeitsmappe schreiben: Werte mit Typ und Formatvorlagen für Regeln. */
public final class XlsxCells {

    private final XSSFWorkbook workbook;
    private final ValueFormatter formatter;
    private final Map<StyleKey, XSSFCellStyle> styles = new HashMap<>();

    private record StyleKey(int base, String format, String color, String fill, boolean bold, boolean italic) {
    }

    public XlsxCells(XSSFWorkbook workbook, ValueFormatter formatter) {
        this.workbook = workbook;
        this.formatter = formatter;
    }

    /** Zelle der Zeile; legt Zeile und Zelle an, wenn es sie nicht gibt. */
    public static XSSFCell cell(XSSFSheet sheet, int row, int col) {
        XSSFRow r = sheet.getRow(row);
        if (r == null) {
            r = sheet.createRow(row);
        }
        XSSFCell c = r.getCell(col);
        return c != null ? c : r.createCell(col);
    }

    /** Text einer Textzelle; {@code null} für andere Zellen. */
    public static String text(XSSFCell cell) {
        return cell != null && cell.getCellType() == CellType.STRING ? cell.getStringCellValue() : null;
    }

    /**
     * Schreibt einen Wert mit seinem Typ: Zahlen als Zahl, Datumswerte als Datum (bekommt die Zelle ohne
     * Datumsformat eines), Wahrheitswerte als Wahrheitswert, sonst Text. So rechnen Formeln und Diagramme weiter.
     */
    public void write(XSSFCell cell, Object value) {
        switch (value) {
            case null -> cell.setBlank();
            case Number n -> cell.setCellValue(n.doubleValue());
            case LocalDate d -> {
                cell.setCellValue(d);
                dateFormat(cell, formatter.locale().getLanguage().equals("de") ? "dd.mm.yyyy" : "yyyy-mm-dd");
            }
            case LocalDateTime dt -> {
                cell.setCellValue(dt);
                dateFormat(cell, formatter.locale().getLanguage().equals("de") ? "dd.mm.yyyy hh:mm"
                        : "yyyy-mm-dd hh:mm");
            }
            case OffsetDateTime odt -> write(cell, odt.toLocalDateTime());
            case Boolean b -> cell.setCellValue(b);
            case String s -> cell.setCellValue(s);
            default -> cell.setCellValue(formatter.format(value));
        }
    }

    private void dateFormat(XSSFCell cell, String format) {
        if (!DateUtil.isCellDateFormatted(cell)) {
            cell.setCellStyle(style(cell.getCellStyle(), format, null, null, false, false));
        }
    }

    /**
     * Farbe als ARGB: Excel verlangt in {@code styles.xml} vier Bytes ({@code ST_UnsignedIntHex}); mit drei Bytes
     * meldet es die Datei als beschädigt.
     */
    public static XSSFColor color(byte[] rgb) {
        if (rgb.length == 4) {
            return new XSSFColor(rgb, null);
        }
        return new XSSFColor(new byte[] {(byte) 0xFF, rgb[0], rgb[1], rgb[2]}, null);
    }

    /** Wendet Schriftfarbe, Hintergrund, fett und kursiv auf eine Zelle an (eine Formatvorlage je Kombination). */
    public void apply(XSSFCell cell, String color, String fill, boolean bold, boolean italic) {
        if (color == null && fill == null && !bold && !italic) {
            return;
        }
        cell.setCellStyle(style(cell.getCellStyle(), null, color, fill, bold, italic));
    }

    /** Wendet eine Regel an. */
    public void apply(XSSFCell cell, StyleRule rule) {
        apply(cell, rule.color(), rule.fill(), rule.bold(), rule.italic());
    }

    private XSSFCellStyle style(XSSFCellStyle base, String format, String color, String fill, boolean bold,
                                boolean italic) {
        StyleKey key = new StyleKey(base.getIndex(), format, color, fill, bold, italic);
        return styles.computeIfAbsent(key, k -> {
            XSSFCellStyle style = workbook.createCellStyle();
            style.cloneStyleFrom(base);
            if (format != null) {
                style.setDataFormat(workbook.createDataFormat().getFormat(format));
            }
            if (color != null || bold || italic) {
                XSSFFont font = workbook.createFont();
                font.getCTFont().set(base.getFont().getCTFont().copy());
                if (color != null) {
                    font.setColor(color(StyleRule.rgb(color)));
                }
                if (bold) {
                    font.setBold(true);
                }
                if (italic) {
                    font.setItalic(true);
                }
                style.setFont(font);
            }
            if (fill != null) {
                style.setFillForegroundColor(color(StyleRule.rgb(fill)));
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            return style;
        });
    }
}
