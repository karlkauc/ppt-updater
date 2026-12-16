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
 * Liest eine Excel-Arbeitsmappe ({@code .xlsx}, {@code .xlsm}, {@code .xls}) als Tabellen: je Blatt eine Tabelle
 * (erste nicht leere Zeile = Spaltennamen) und je benannter Excel-Tabelle („Als Tabelle formatieren“) eine Tabelle mit
 * deren Namen. Dazu kommt je benanntem Bereich der Arbeitsmappe (Namensmanager, Bereich „Arbeitsmappe“) eine Tabelle
 * mit dessen Namen: erste Zeile = Spaltennamen; eine einzelne Zelle ergibt eine Zeile mit der Spalte {@code VALUE}.
 * Bei gleichen Namen gilt: Excel-Tabelle vor benanntem Bereich vor Blatt.
 *
 * <p>Benannte Bereiche, die keinen festen Zellbereich beschreiben (Formeln wie {@code BEREICH.VERSCHIEBEN}/{@code
 * OFFSET}, Konstanten, mehrere Bereiche, Verweise auf {@code #BEZUG!}), werden übersprungen und im Log vermerkt;
 * ebenso Namen, die nur für ein Blatt gelten, und die internen Namen von Excel (Druckbereich, Filter).
 *
 * <p>Formeln werden nicht neu berechnet; es gilt der Wert, den Excel zuletzt gespeichert hat.
 */
final class ExcelLoader {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ExcelLoader.class);

    /** Spaltenname für einen benannten Bereich aus einer einzelnen Zelle. */
    static final String SINGLE_CELL_COLUMN = "VALUE";

    private final DataFormatter formatter = new DataFormatter();

    /** Liest alle Blätter und Excel-Tabellen. */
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
        // Vorrang bei gleichem Namen: Excel-Tabelle vor benanntem Bereich vor Blatt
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

    /** Benannter Bereich als Tabelle; leer, wenn er keinen festen Zellbereich der Arbeitsmappe beschreibt. */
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
        // ganze Spalten ($A:$C): POI liefert Zeile -1; Spaltennamen in der ersten belegten Zeile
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
            // ganze Zeilen ($1:$5): Spalten bis zur letzten belegten Zelle der Kopfzeile
            Row header = sheet.getRow(firstRow);
            lastCol = header == null ? firstCol : Math.max(firstCol, header.getLastCellNum() - 1);
        }
        return java.util.Optional.of(read(sheet, firstRow, Math.max(firstRow, lastRow), firstCol, lastCol));
    }

    /** Ganzes Blatt ab der ersten nicht leeren Zeile; {@code null} bei leerem Blatt. */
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
        // rechts abschließende leere Überschriften ignorieren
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

    /** Spaltennamen aus {@code headerRow}, Daten darunter bis {@code lastRow}; leere Zeilen werden übersprungen. */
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

    /** Wert einer Zelle: Zahl als BigDecimal, Datum, Text, Wahrheitswert; leer und Fehler = {@code null}. */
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
