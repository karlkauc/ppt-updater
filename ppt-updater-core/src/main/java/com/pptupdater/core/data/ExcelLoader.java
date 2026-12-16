package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;

/**
 * Reads an Excel workbook ({@code .xlsx}, {@code .xlsm}, {@code .xls}) as tables: one table per sheet
 * (first non-empty row = column names) and one table per named Excel table ("Format as Table") with
 * its name. In addition one table per named range of the workbook (Name Manager, scope "Workbook")
 * with its name: first row = column names; a single cell gives one row with the column {@code VALUE}.
 * For equal names: Excel table before named range before sheet.
 *
 * <p>Named ranges that do not describe a fixed cell range (formulas such as {@code OFFSET}/{@code
 * BEREICH.VERSCHIEBEN}, constants, several ranges, references to {@code #REF!}) are skipped and logged;
 * likewise names that apply to one sheet only and Excel's internal names (print area, filter).
 *
 * <p>Formulas are not recalculated; the value Excel saved last applies.
 */
final class ExcelLoader {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ExcelLoader.class);

    /** Column name for a named range from a single cell. */
    static final String SINGLE_CELL_COLUMN = "VALUE";

    private final DataFormatter formatter = new DataFormatter();

    /** Reads all sheets and Excel tables. */
    Map<String, QueryResult> read(Path file) throws QueryException {
        if (!Files.isRegularFile(file)) {
            throw new QueryException(tr("Datei nicht gefunden: %s", file));
        }
        Map<String, QueryResult> sheets = new LinkedHashMap<>();
        Map<String, QueryResult> tables = new LinkedHashMap<>();
        Map<String, QueryResult> names = new LinkedHashMap<>();
        try (Workbook workbook = WorkbookFactory.create(file.toFile(), null, true)) {
            for (Sheet sheet : workbook) {
                QueryResult data = readSheet(sheet);
                if (data != null) {
                    sheets.put(sheet.getSheetName(), data);
                }
                if (sheet instanceof XSSFSheet xssf) {
                    for (XSSFTable table : xssf.getTables()) {
                        tables.put(table.getName(), readTable(sheet, table));
                    }
                }
            }
            for (Name name : workbook.getAllNames()) {
                readName(workbook, name, file).ifPresent(data -> names.put(name.getNameName(), data));
            }
        } catch (IOException | RuntimeException e) {
            throw new QueryException(tr("Excel-Datei nicht lesbar: %s (%s)", file, e.getMessage()), e);
        }
        // precedence for equal names: Excel table before named range before sheet
        Map<String, QueryResult> result = new LinkedHashMap<>();
        java.util.Set<String> taken = new java.util.HashSet<>();
        tables.keySet().forEach(name -> taken.add(H2TableWriter.identifier(name, "TABELLE")));
        Map<String, QueryResult> namedRanges = new LinkedHashMap<>();
        names.forEach((name, data) -> {
            if (taken.add(H2TableWriter.identifier(name, "TABELLE"))) {
                namedRanges.put(name, data);
            }
        });
        sheets.forEach((name, data) -> {
            if (!taken.contains(H2TableWriter.identifier(name, "TABELLE"))) {
                result.put(name, data);
            }
        });
        result.putAll(namedRanges);
        result.putAll(tables);
        return result;
    }

    /** Named range as a table; empty if it does not describe a fixed cell range of the workbook. */
    private java.util.Optional<QueryResult> readName(Workbook workbook, Name name, Path file) {
        String n = name.getNameName();
        if (n == null || n.startsWith("_xlnm.") || n.startsWith("_xlfn.") || name.isFunctionName() || name.isHidden()) {
            return java.util.Optional.empty();
        }
        if (name.getSheetIndex() >= 0) {
            LOG.info("Benannter Bereich {} in {} gilt nur für ein Blatt und wird übersprungen", n, file.getFileName());
            return java.util.Optional.empty();
        }
        String formula = name.getRefersToFormula();
        AreaReference area;
        try {
            if (formula == null || formula.contains("#REF!")
                    || !AreaReference.isContiguous(formula)) {
                throw new IllegalArgumentException(formula);
            }
            area = new AreaReference(formula, workbook.getSpreadsheetVersion());
        } catch (RuntimeException e) {
            LOG.warn("Benannter Bereich {} in {} ist kein fester Zellbereich ({}) und wird übersprungen", n,
                    file.getFileName(), formula);
            return java.util.Optional.empty();
        }
        String sheetName = area.getFirstCell().getSheetName();
        Sheet sheet = sheetName == null ? null : workbook.getSheet(sheetName);
        if (sheet == null) {
            LOG.warn("Benannter Bereich {} in {} verweist auf ein unbekanntes Blatt ({}) und wird übersprungen", n,
                    file.getFileName(), formula);
            return java.util.Optional.empty();
        }
        // whole columns (:): POI returns row -1; column names in the first used row
        boolean wholeColumns = area.isWholeColumnReference() || area.getFirstCell().getRow() < 0;
        int firstCol = Math.max(0, area.getFirstCell().getCol());
        int lastCol = area.getLastCell().getCol();
        if (area.isSingleCell() && !wholeColumns) {
            int r = area.getFirstCell().getRow();
            Row row = sheet.getRow(r);
            Object value = row == null ? null : value(row.getCell(firstCol));
            List<List<Object>> rows = new ArrayList<>();
            rows.add(java.util.Collections.singletonList(value));
            return java.util.Optional.of(new QueryResult(List.of(SINGLE_CELL_COLUMN), rows));
        }
        int firstRow = wholeColumns ? Math.max(0, sheet.getFirstRowNum()) : area.getFirstCell().getRow();
        int lastRow = wholeColumns || area.getLastCell().getRow() < 0 ? sheet.getLastRowNum()
                : Math.min(area.getLastCell().getRow(), sheet.getLastRowNum());
        if (area.getFirstCell().getCol() < 0 || lastCol < firstCol
                || lastCol >= workbook.getSpreadsheetVersion().getLastColumnIndex()) {
            // whole rows (:): columns up to the last used cell of the header row
            Row header = sheet.getRow(firstRow);
            lastCol = header == null ? firstCol : Math.max(firstCol, header.getLastCellNum() - 1);
        }
        return java.util.Optional.of(read(sheet, firstRow, Math.max(firstRow, lastRow), firstCol, lastCol));
    }

    /** Whole sheet from the first non-empty row; {@code null} for an empty sheet. */
    private QueryResult readSheet(Sheet sheet) {
        Row header = null;
        for (Row row : sheet) {
            if (!isEmpty(row, 0, Math.max(0, row.getLastCellNum()))) {
                header = row;
                break;
            }
        }
        if (header == null) {
            return null;
        }
        int first = Math.max(0, header.getFirstCellNum());
        int last = header.getLastCellNum() - 1;
        // ignore trailing empty headings on the right
        while (last > first && text(header.getCell(last)).isEmpty()) {
            last--;
        }
        return read(sheet, header.getRowNum(), sheet.getLastRowNum(), first, last);
    }

    private QueryResult readTable(Sheet sheet, XSSFTable table) {
        AreaReference area = table.getArea();
        int firstRow = area.getFirstCell().getRow();
        int lastRow = area.getLastCell().getRow() - Math.max(0, table.getTotalsRowCount());
        return read(sheet, firstRow, lastRow, area.getFirstCell().getCol(), area.getLastCell().getCol());
    }

    /** Column names from {@code headerRow}, data below up to {@code lastRow}; empty rows are skipped. */
    private QueryResult read(Sheet sheet, int headerRow, int lastRow, int firstCol, int lastCol) {
        List<String> columns = new ArrayList<>();
        Row header = sheet.getRow(headerRow);
        for (int c = firstCol; c <= lastCol; c++) {
            columns.add(header == null ? "" : text(header.getCell(c)));
        }
        List<List<Object>> rows = new ArrayList<>();
        for (int r = headerRow + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null || isEmpty(row, firstCol, lastCol + 1)) {
                continue;
            }
            List<Object> values = new ArrayList<>(columns.size());
            for (int c = firstCol; c <= lastCol; c++) {
                values.add(value(row.getCell(c)));
            }
            rows.add(values);
        }
        return new QueryResult(columns, rows);
    }

    private boolean isEmpty(Row row, int fromCol, int toColExclusive) {
        for (int c = fromCol; c < toColExclusive; c++) {
            if (value(row.getCell(c)) != null) {
                return false;
            }
        }
        return true;
    }

    private String text(Cell cell) {
        return cell == null ? "" : formatter.formatCellValue(cell).strip();
    }

    /** Value of a cell: number as BigDecimal, date, text, boolean; empty and errors = {@code null}. */
    static Object value(Cell cell) {
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    LocalDateTime dt = cell.getLocalDateTimeCellValue();
                    yield dt.toLocalTime().equals(java.time.LocalTime.MIDNIGHT) ? (Object) dt.toLocalDate() : dt;
                }
                yield BigDecimal.valueOf(cell.getNumericCellValue());
            }
            case STRING -> {
                String s = cell.getStringCellValue();
                yield s == null || s.isBlank() ? null : s.strip();
            }
            case BOOLEAN -> cell.getBooleanCellValue();
            default -> null;
        };
    }
}
