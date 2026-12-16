package com.pptupdater.core.binding;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.AxisConfig;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.ChartMapping;
import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.config.ColumnSpec;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ChartXml;
import com.pptupdater.core.pptx.NamedShape;
import com.pptupdater.core.pptx.ShapeIndex;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xddf.usermodel.chart.XDDFChart;
import org.apache.poi.xslf.usermodel.XSLFChart;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Chart-Binding (F10): schreibt Kategorien und Reihen in einen nativen PowerPoint-Chart.
 *
 * <ul>
 *   <li>Die Reihen des Charts werden in ihrer Reihenfolge den Spalten aus {@code mapping.series}
 *       zugeordnet. Name, Farbe und Formatierung jeder Reihe bleiben wie in der Vorlage.</li>
 *   <li>Lange Form ({@code mapping.seriesColumn}/{@code valueColumn}): eine Zeile je Kategorie und Reihe;
 *       die Reihen und ihre Namen kommen aus den Daten.</li>
 *   <li>Braucht es mehr Reihen als die Vorlage hat, werden Kopien der letzten Reihe angehängt (Farben aus der
 *       Palette in {@code colors.json}, sonst automatisch aus dem Design); überzählige Reihen der Vorlage werden
 *       entfernt.</li>
 *   <li>CI-Farben: feste Farbe je Reihenname ({@code seriesColors}, {@code colors.json → series}) und je Kategorie
 *       bei Charts mit einer Reihe ({@code categoryColors}, {@code colors.json → categories}).</li>
 *   <li>Die Daten stehen im Chart-Cache und in der eingebetteten Arbeitsmappe, damit
 *       „Daten bearbeiten“ in PowerPoint dieselben Werte zeigt. Die Zellen werden über die
 *       Bezüge der Vorlage gefunden (z. B. {@code Tabelle1!$B$2:$B$7}).</li>
 *   <li>Unterstützt: Balken/Säulen, Linie, Torte/Ring, Fläche, Netz, Punkt (auch 3D-Varianten).
 *       Nicht unterstützt: neuere Charttypen (Wasserfall, Treemap, …) und think-cell.</li>
 * </ul>
 */
public final class ChartBinder implements Binder<NamedShape> {

    /** Wo eine Reihe in der Arbeitsmappe steht. */
    private record Layout(String sheet, int catCol, int valCol, int firstRow, int oldLastRow, String titleCell) {
    }

    /** Vorbereitete Werte einer Reihe; {@code name} = {@code null}: Name der Vorlage bleibt. */
    private record Planned(ChartXml.Series series, Layout layout, List<Double> values, String name) {
    }

    /**
     * Reihen für den Chart.
     *
     * @param names         Name je Reihe (Spaltenname bzw. Wert aus den Daten)
     * @param values        Werte je Reihe, eine Liste je Reihe in Kategorienreihenfolge
     * @param namesFromData true: auch Reihen der Vorlage erhalten den Namen aus den Daten (lange Form)
     */
    private record SeriesData(List<String> names, List<List<Double>> values, boolean namesFromData) {
    }

    /**
     * Arbeitsmappe mit den Daten eines Charts; {@code null}, wenn keine lesbar ist (dann werden nur die Chartdaten
     * aktualisiert).
     */
    @FunctionalInterface
    public interface Workbooks {
        XSSFWorkbook of(XDDFChart chart, BindingReport report, String where);
    }

    @Override
    public void apply(List<NamedShape> targets, BindingConfig binding, BindingData data,
                      ValueFormatter formatter, BindingReport report) throws BindingException {
        checkBinding(binding, data);
        List<XDDFChart> charts = new ArrayList<>();
        List<String> wheres = new ArrayList<>();
        for (NamedShape target : targets) {
            charts.add(chartOf(target));
            wheres.add(targets.size() > 1 ? " (" + tr("Folie %d", target.slideNumber()) + ")" : "");
        }
        write(charts, wheres, ChartBinder::workbook, binding, data, formatter, report,
                tr("%d Kategorien, %d Reihe(n) geschrieben in %d Charts"));
    }

    private static void checkBinding(BindingConfig binding, BindingData data) throws BindingException {
        if (data.result() == null) {
            throw new BindingException(tr("Chart-Binding braucht eine Abfrage"));
        }
        if (binding.mapping() == null) {
            throw new BindingException(tr("Chart-Binding braucht ein 'mapping'"));
        }
    }

    /**
     * Schreibt die Daten in Charts eines beliebigen Formats.
     *
     * @param wheres    Ortsangabe je Chart für Meldungen (z. B. {@code " (Folie 3)"}; leer bei einem Chart)
     * @param workbooks Arbeitsmappe mit den Daten je Chart (eingebettet oder die Arbeitsmappe selbst)
     * @param several   Meldung für mehrere Charts, mit Platzhaltern für Kategorien, Reihen und Charts
     */
    public void write(List<? extends XDDFChart> charts, List<String> wheres, Workbooks workbooks,
                      BindingConfig binding, BindingData data, ValueFormatter formatter, BindingReport report,
                      String several) throws BindingException {
        checkBinding(binding, data);
        QueryResult result = data.result();
        ChartMapping mapping = binding.mapping();

        ColumnSpec categorySpec = ColumnSpec.parse(mapping.category());
        int categoryIndex = column(result, categorySpec.column());
        List<Object> rawCategories = new ArrayList<>();
        SeriesData series;
        if (mapping.isLong()) {
            int seriesIndex = column(result, mapping.seriesColumn());
            int valueIndex = column(result, mapping.valueColumn());
            if (result.isEmpty()) {
                report.warn(tr("Abfrage lieferte keine Zeilen; Chart bleibt wie in der Vorlage"));
                return;
            }
            series = pivot(result, categoryIndex, seriesIndex, valueIndex, mapping, rawCategories, formatter);
        } else {
            List<Integer> seriesIndexes = new ArrayList<>();
            for (String s : mapping.series()) {
                seriesIndexes.add(column(result, s));
            }
            if (result.isEmpty()) {
                report.warn(tr("Abfrage lieferte keine Zeilen; Chart bleibt wie in der Vorlage"));
                return;
            }
            result.rows().forEach(r -> rawCategories.add(r.get(categoryIndex)));
            List<List<Double>> values = new ArrayList<>();
            for (int i = 0; i < seriesIndexes.size(); i++) {
                values.add(numbers(result, seriesIndexes.get(i), mapping.series().get(i)));
            }
            series = new SeriesData(mapping.series(), values, false);
        }
        List<String> textCategories = textCategories(rawCategories, categorySpec.format(), formatter);
        List<String> groups = mapping.categoryGroup() == null || mapping.categoryGroup().isBlank() ? null
                : groups(result, categoryIndex, column(result, mapping.categoryGroup()), rawCategories, formatter);
        List<Double> sizes = mapping.size() == null || mapping.size().isBlank() ? null
                : sizes(result, categoryIndex, column(result, mapping.size()), rawCategories, mapping.size());

        for (int i = 0; i < charts.size(); i++) {
            String where = wheres.get(i);
            fill(charts.get(i), workbooks.of(charts.get(i), report, where), categorySpec.column(), rawCategories,
                    textCategories, series, report, where, binding, data.colors(), groups, sizes);
        }
        report.info(charts.size() > 1
                ? String.format(several, rawCategories.size(), series.values().size(), charts.size())
                : tr("%d Kategorien, %d Reihe(n) geschrieben", rawCategories.size(), series.values().size()));
    }

    /**
     * Lange Form: eine Zeile je Kategorie und Reihe. Kategorien und Reihen in der Reihenfolge ihres ersten
     * Auftretens; fehlende Kombinationen bleiben leer.
     */
    private static SeriesData pivot(QueryResult result, int categoryIndex, int seriesIndex, int valueIndex,
                                    ChartMapping mapping, List<Object> rawCategories, ValueFormatter formatter)
            throws BindingException {
        java.util.Map<Object, Integer> categories = new java.util.LinkedHashMap<>();
        java.util.Map<String, Integer> names = new java.util.LinkedHashMap<>();
        for (List<Object> row : result.rows()) {
            categories.putIfAbsent(row.get(categoryIndex), categories.size());
            names.putIfAbsent(seriesName(row.get(seriesIndex), formatter), names.size());
        }
        List<List<Double>> values = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            values.add(new ArrayList<>(java.util.Collections.nCopies(categories.size(), (Double) null)));
        }
        boolean[][] seen = new boolean[names.size()][categories.size()];
        for (int r = 0; r < result.rowCount(); r++) {
            List<Object> row = result.rows().get(r);
            String name = seriesName(row.get(seriesIndex), formatter);
            int s = names.get(name);
            int c = categories.get(row.get(categoryIndex));
            if (seen[s][c]) {
                throw new BindingException(tr("Kategorie '%s' und Reihe '%s' kommen mehrfach vor (Zeile %d)",
                        formatter.format(row.get(categoryIndex)), name, r + 1));
            }
            seen[s][c] = true;
            Object v = row.get(valueIndex);
            if (v != null && !(v instanceof Number)) {
                throw new BindingException(tr("Wert '%s' in Zeile %d, Spalte '%s' ist keine Zahl", v, r + 1,
                        mapping.valueColumn()));
            }
            values.get(s).set(c, v == null ? null : ((Number) v).doubleValue());
        }
        rawCategories.addAll(categories.keySet());
        return new SeriesData(List.copyOf(names.keySet()), values, true);
    }

    /** Äußere Kategorienebene je Kategorie (erste Zeile der Kategorie zählt). */
    private static List<String> groups(QueryResult result, int categoryIndex, int groupIndex, List<Object> categories,
                                       ValueFormatter formatter) {
        java.util.Map<Object, String> byCategory = new java.util.LinkedHashMap<>();
        for (List<Object> row : result.rows()) {
            byCategory.putIfAbsent(row.get(categoryIndex), seriesName(row.get(groupIndex), formatter));
        }
        return categories.stream().map(c -> byCategory.getOrDefault(c, "")).toList();
    }

    /** Blasengröße je Kategorie (erste Zeile der Kategorie zählt). */
    private static List<Double> sizes(QueryResult result, int categoryIndex, int sizeIndex, List<Object> categories,
                                      String column) throws BindingException {
        java.util.Map<Object, Double> byCategory = new java.util.LinkedHashMap<>();
        for (int r = 0; r < result.rowCount(); r++) {
            Object v = result.rows().get(r).get(sizeIndex);
            if (v != null && !(v instanceof Number)) {
                throw new BindingException(tr("Wert '%s' in Zeile %d, Spalte '%s' ist keine Zahl", v, r + 1, column));
            }
            byCategory.putIfAbsent(result.rows().get(r).get(categoryIndex),
                    v == null ? null : ((Number) v).doubleValue());
        }
        return categories.stream().map(byCategory::get).toList();
    }

    private static String seriesName(Object value, ValueFormatter formatter) {
        if (value instanceof Number n && ValueFormatter.isIntegral(n)) {
            return n instanceof BigDecimal bd ? bd.toPlainString() : n.toString();
        }
        String text = formatter.format(value);
        return text.isBlank() ? "(leer)" : text;
    }

    private static XSLFChart chartOf(NamedShape target) throws BindingException {
        if (!(target.shape() instanceof XSLFGraphicFrame frame) || !frame.hasChart()) {
            throw new BindingException(tr("Shape auf Folie %d ist kein unterstützter Chart, sondern %s (neuere"
                    + " Charttypen wie Wasserfall oder think-cell-Charts werden nicht unterstützt)",
                    target.slideNumber(), ShapeIndex.kindLabel(target.kind())));
        }
        XSLFChart chart = frame.getChart();
        Set<String> unsupported = new LinkedHashSet<>(ChartXml.groups(chart));
        unsupported.removeAll(ChartXml.SUPPORTED_GROUPS);
        if (!unsupported.isEmpty()) {
            throw new BindingException(tr("Charttyp %s auf Folie %d wird nicht unterstützt", unsupported,
                    target.slideNumber()));
        }
        if (ChartXml.series(chart).isEmpty()) {
            throw new BindingException(tr("Chart auf Folie %d hat keine Datenreihen", target.slideNumber()));
        }
        return chart;
    }

    private static int column(QueryResult result, String name) throws BindingException {
        var index = result.columnIndex(name);
        if (index.isEmpty()) {
            throw new BindingException(tr("Spalte '%s' fehlt im Abfrageergebnis; vorhanden: %s", name,
                    result.columns()));
        }
        return index.getAsInt();
    }

    private static List<Double> numbers(QueryResult result, int column, String name) throws BindingException {
        List<Double> values = new ArrayList<>();
        for (int r = 0; r < result.rowCount(); r++) {
            Object v = result.rows().get(r).get(column);
            if (v == null) {
                values.add(null);
            } else if (v instanceof Number n) {
                values.add(n.doubleValue());
            } else {
                throw new BindingException(tr("Wert '%s' in Zeile %d, Spalte '%s' ist keine Zahl", v, r + 1, name));
            }
        }
        return values;
    }

    /** Kategorien als Text; Ganzzahlen (z. B. Jahre) ohne Tausenderpunkt. */
    private static List<String> textCategories(List<Object> raw, String format, ValueFormatter formatter)
            throws BindingException {
        List<String> texts = new ArrayList<>();
        for (Object v : raw) {
            try {
                if (format == null && v instanceof Number n && ValueFormatter.isIntegral(n)) {
                    texts.add(n instanceof BigDecimal bd ? bd.toPlainString() : n.toString());
                } else {
                    texts.add(formatter.format(v, format));
                }
            } catch (IllegalArgumentException e) {
                throw new BindingException(tr("Kategorie: %s", e.getMessage()), e);
            }
        }
        return texts;
    }

    /**
     * Datumsachse: erstes und letztes Datum immer beschriftet. Gilt, wenn die Kategorien Datumswerte sind und als
     * Zahlen (nicht als Text mit Format) in einen Chart mit Datumsachse geschrieben wurden.
     */
    private static void dateAxisEnds(XDDFChart chart, List<Object> rawCategories, List<Planned> planned,
                                      BindingReport report, String where) {
        if (planned.stream().noneMatch(p -> p.series().numericCategories())) {
            return;
        }
        LocalDate first = null;
        LocalDate last = null;
        for (Object v : rawCategories) {
            LocalDate d = switch (v) {
                case LocalDate date -> date;
                case LocalDateTime dt -> dt.toLocalDate();
                case null, default -> null;
            };
            if (d == null) {
                return;
            }
            first = first == null || d.isBefore(first) ? d : first;
            last = last == null || d.isAfter(last) ? d : last;
        }
        if (first == null) {
            return;
        }
        int steps = ChartXml.setDateAxisEnds(chart, first, last);
        if (steps > 0) {
            var date = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy");
            report.info(tr("Datumsachse von %s bis %s, %d Abschnitt(e)", date.format(first), date.format(last),
                    steps) + where);
        }
    }

    /** Kategorien als Zahlen (Datum als Excel-Seriennummer); {@code null}, wenn ein Wert nicht passt. */
    private static List<Double> numericCategories(List<Object> raw) {
        List<Double> numbers = new ArrayList<>();
        for (Object v : raw) {
            switch (v) {
                case Number n -> numbers.add(n.doubleValue());
                case LocalDate d -> numbers.add(DateUtil.getExcelDate(d));
                case LocalDateTime dt -> numbers.add(DateUtil.getExcelDate(dt));
                case null, default -> {
                    return null;
                }
            }
        }
        return numbers;
    }

    private void fill(XDDFChart chart, XSSFWorkbook workbook, String categoryColumn, List<Object> rawCategories, List<String> textCategories,
                      SeriesData data, BindingReport report, String where, BindingConfig binding,
                      ColorConfig colors, List<String> groups, List<Double> sizes) throws BindingException {
        List<ChartXml.Series> all = ChartXml.series(chart);
        int templateCount = all.size();
        int needed = data.values().size();
        int used = Math.min(templateCount, needed);
        int n = rawCategories.size();
        List<Double> numericCategories = numericCategories(rawCategories);
        Colors planColors = planColors(all, data, textCategories, binding, colors, where);
        if (groups != null && all.stream().anyMatch(s -> s.cat() != null && !s.multiLevelCategories())) {
            throw new BindingException(tr("'mapping.categoryGroup' braucht einen Chart mit mehrstufigen Kategorien in"
                    + " der Vorlage (in PowerPoint unter „Daten bearbeiten“ zwei Kategorienspalten markieren)") + where);
        }

        // Vorab prüfen, damit bei einem Fehler nichts verändert ist
        AxisPlan axisPlan = planAxis(chart, all, data, binding.axis(), report, where);
        for (int i = 0; i < Math.max(used, 1); i++) {
            if (all.get(Math.min(i, templateCount - 1)).isScatter() && numericCategories == null) {
                throw new BindingException(tr("Punktdiagramm braucht Zahlen oder Datumswerte als X-Werte in Spalte '%s'",
                        categoryColumn) + where);
            }
        }

        List<Layout> layouts = new ArrayList<>();
        for (int i = 0; i < used; i++) {
            layouts.add(layout(all.get(i), i, workbook));
        }
        // Zusätzliche Reihen: Kopien der letzten Reihe, in der Arbeitsmappe jeweils eine Spalte weiter rechts
        if (needed > templateCount) {
            Layout last = layouts.getLast();
            CellReference lastTitle = new CellReference(last.titleCell());
            long idx = ChartXml.maxIndex(chart);
            for (int k = 1; k <= needed - templateCount; k++) {
                ChartXml.insertCopyAfter(ChartXml.series(chart).get(templateCount + k - 2), idx + k);
                String title = new CellReference(lastTitle.getSheetName() != null ? lastTitle.getSheetName()
                        : last.sheet(), lastTitle.getRow(), lastTitle.getCol() + k, true, true).formatAsString();
                layouts.add(new Layout(last.sheet(), last.catCol(), last.valCol() + k, last.firstRow(),
                        last.oldLastRow(), title));
            }
            all = ChartXml.series(chart);
        }

        List<Planned> planned = new ArrayList<>();
        for (int i = 0; i < needed && i < all.size(); i++) {
            String name = data.namesFromData() || i >= templateCount ? data.names().get(i) : null;
            planned.add(new Planned(all.get(i), layouts.get(i), data.values().get(i), name));
        }

        for (Planned p : planned) {
            Layout l = p.layout();
            int lastRow = l.firstRow() + n - 1;
            String catFormula = ChartXml.formula(l.sheet(), l.catCol(), l.firstRow(), lastRow);
            String valFormula = ChartXml.formula(l.sheet(), l.valCol(), l.firstRow(), lastRow);
            boolean numeric = numericCategories != null && (p.series().isScatter() || p.series().numericCategories());
            if (p.series().cat() != null && groups != null) {
                String multiFormula = ChartXml.formula(l.sheet(), l.catCol(), l.firstRow(), lastRow)
                        .replaceFirst(":\\$[A-Z]+\\$", ":\\$" + org.apache.poi.ss.util.CellReference
                                .convertNumToColString(l.catCol() + 1) + "\\$");
                ChartXml.setMultiLevelCategories(p.series(), multiFormula, textCategories, groups);
            } else if (p.series().cat() != null) {
                if (numeric) {
                    ChartXml.setNumericCategories(p.series(), catFormula, numericCategories);
                } else {
                    ChartXml.setCategories(p.series(), catFormula, textCategories);
                }
            }
            ChartXml.setValues(p.series(), valFormula, p.values());
            if (sizes != null && p.series().bubbleSize() != null) {
                String sizeFormula = ChartXml.formula(l.sheet(), l.valCol() + 1, l.firstRow(), lastRow);
                ChartXml.setBubbleSizes(p.series(), sizeFormula, sizes);
                if (workbook != null) {
                    writeNumbers(sheet(workbook, l.sheet()), l.valCol() + 1, l.firstRow(), sizes, l.oldLastRow());
                }
            }
            if (binding.numberFormat() != null && !binding.numberFormat().isBlank()) {
                ChartXml.setNumberFormat(p.series(), binding.numberFormat());
            }
            if (binding.dataLabels() != null) {
                ChartXml.setDataLabels(p.series(), binding.dataLabels(), binding.numberFormat());
            }
            if (p.name() != null) {
                ChartXml.setName(p.series(), l.titleCell(), p.name());
            }
            if (workbook != null) {
                XSSFSheet sheet = sheet(workbook, l.sheet());
                if (groups != null) {
                    writeTexts(sheet, l.catCol(), l.firstRow(), groups, l.oldLastRow());
                    writeTexts(sheet, l.catCol() + 1, l.firstRow(), textCategories, l.oldLastRow());
                } else if (numeric) {
                    writeNumbers(sheet, l.catCol(), l.firstRow(), numericCategories, l.oldLastRow());
                } else {
                    writeTexts(sheet, l.catCol(), l.firstRow(), textCategories, l.oldLastRow());
                }
                writeNumbers(sheet, l.valCol(), l.firstRow(), p.values(), l.oldLastRow());
                writeTitle(sheet, l.titleCell(), p.name() != null ? p.name() : p.series().name());
                resizeTables(sheet, l, lastRow);
            }
        }

        applyColors(planned, planColors, report, where);
        if (axisPlan != null) {
            axisPlan.apply(chart);
        }
        dateAxisEnds(chart, rawCategories, planned, report, where);

        // Lücken als Lücken zeigen, wenn die Vorlage nichts festlegt (sonst zeichnet z. B. LibreOffice 0)
        boolean gaps = planned.stream().anyMatch(p -> p.values().contains(null));
        if (gaps && !chart.getCTChart().isSetDispBlanksAs()) {
            chart.getCTChart().addNewDispBlanksAs().setVal(
                    org.openxmlformats.schemas.drawingml.x2006.chart.STDispBlanksAs.GAP);
        }

        if (needed > templateCount) {
            report.info((colors.effectivePalette().isEmpty()
                    ? tr("Vorlage hat %d Reihe(n); ergänzt: %s mit automatischen Farben", templateCount,
                            data.names().subList(templateCount, needed))
                    : tr("Vorlage hat %d Reihe(n); ergänzt: %s mit Farben der Palette", templateCount,
                            data.names().subList(templateCount, needed))) + where);
        } else if (needed < templateCount) {
            List<String> removed = new ArrayList<>();
            for (int i = templateCount - 1; i >= used; i--) {
                removed.addFirst(all.get(i).name());
                ChartXml.remove(all.get(i));
            }
            String message = (data.namesFromData()
                    ? tr("Chart hat %d Reihen, Daten liefern %d; Reihe(n) %s entfernt", templateCount, needed, removed)
                    : tr("Chart hat %d Reihen, Mapping nennt %d; Reihe(n) %s entfernt", templateCount, needed,
                            removed)) + where;
            if (data.namesFromData()) {
                report.info(message);
            } else {
                report.warn(message);
            }
        }

        // Kein saveWorkbook(): POI schreibt die geladene Arbeitsmappe beim Speichern der Präsentation
        // selbst (XDDFChart.commit). Ein zusätzlicher Aufruf hängt eine zweite Kopie an den Part an
        // und macht die eingebettete Datei für PowerPoint und LibreOffice unlesbar.
    }

    /**
     * Geplante Werteachse. {@code clear}: feste Grenzen der Vorlage entfernen (PowerPoint skaliert selbst).
     */
    private record AxisPlan(boolean clear, Double min, Double max, Double majorUnit, String format) {

        void apply(XDDFChart chart) {
            if (clear) {
                ChartXml.clearValueAxisScaling(chart);
            }
            ChartXml.setValueAxis(chart, min, max, majorUnit, format);
        }
    }

    /**
     * Plant Skalierung und Format der Werteachse nach {@code axis}. Bei {@code data} zählen die Werte aller Reihen,
     * deren Diagrammgruppe an der Werteachse hängt; bei gestapelten Gruppen die Summen je Kategorie.
     */
    private static AxisPlan planAxis(XDDFChart chart, List<ChartXml.Series> template, SeriesData data,
                                     AxisConfig axis, BindingReport report, String where) throws BindingException {
        if (axis == null) {
            return null;
        }
        String format = axis.format() == null || axis.format().isBlank() ? null : axis.format();
        switch (axis.effectiveScale()) {
            case TEMPLATE -> {
                return format == null ? null : new AxisPlan(false, null, null, null, format);
            }
            case FIXED -> {
                return new AxisPlan(false, axis.min(), axis.max(), axis.majorUnit(), format);
            }
            case AUTO -> {
                return new AxisPlan(true, null, null, null, format);
            }
            default -> {
                // DATA, weiter unten
            }
        }
        var valueAxis = ChartXml.valueAxis(chart);
        if (valueAxis == null) {
            report.warn(tr("Chart hat keine Werteachse; 'axis' wird ignoriert") + where);
            return null;
        }
        long axId = valueAxis.getAxId().getVal();
        List<Double> values = new ArrayList<>();
        java.util.Map<String, List<List<Double>>> stacked = new java.util.LinkedHashMap<>();
        for (int i = 0; i < data.values().size(); i++) {
            // Zusätzliche Reihen sind Kopien der letzten Reihe der Vorlage
            ChartXml.Series s = template.get(Math.min(i, template.size() - 1));
            if (!ChartXml.onAxis(s, axId)) {
                continue;
            }
            String grouping = ChartXml.grouping(s);
            if (grouping.equals("percentStacked")) {
                report.warn(tr("'axis': 100-%%-gestapelter Chart, Skalierung aus den Daten nicht möglich; "
                        + "Achse bleibt wie in der Vorlage") + where);
                return format == null ? null : new AxisPlan(false, null, null, null, format);
            }
            if (grouping.equals("stacked")) {
                stacked.computeIfAbsent(s.group(), k -> new ArrayList<>())
                        .add(data.values().get(i));
            } else {
                values.addAll(data.values().get(i));
            }
        }
        for (List<List<Double>> group : stacked.values()) {
            int n = group.stream().mapToInt(List::size).max().orElse(0);
            for (int k = 0; k < n; k++) {
                double positive = 0;
                double negative = 0;
                for (List<Double> series : group) {
                    Double v = k < series.size() ? series.get(k) : null;
                    if (v != null && v > 0) {
                        positive += v;
                    } else if (v != null) {
                        negative += v;
                    }
                }
                values.add(positive);
                values.add(negative);
            }
        }
        AxisScaling.Range range;
        try {
            range = AxisScaling.compute(values, axis);
        } catch (BindingException e) {
            throw new BindingException(e.getMessage() + where);
        }
        if (range == null) {
            report.warn(tr("'axis': keine Werte für die Skalierung; Achse bleibt wie in der Vorlage") + where);
            return format == null ? null : new AxisPlan(false, null, null, null, format);
        }
        report.info(tr("Werteachse aus den Daten: %s bis %s, Intervall %s", plain(range.min()), plain(range.max()),
                plain(range.majorUnit())) + where);
        return new AxisPlan(false, range.min(), range.max(), range.majorUnit(), format);
    }

    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /**
     * Geplante Farben: je Reihe (Position im Chart → RRGGBB) und je Datenpunkt der einzigen Reihe. Wird vor allen
     * Änderungen ermittelt, damit eine unbekannte Farbe nichts verändert.
     */
    private record Colors(java.util.Map<Integer, String> series, java.util.Map<Integer, String> points) {
    }

    private static Colors planColors(List<ChartXml.Series> template, SeriesData data, List<String> categories,
                                     BindingConfig binding, ColorConfig colors, String where) throws BindingException {
        java.util.Map<Integer, String> series = new java.util.LinkedHashMap<>();
        java.util.Map<Integer, String> points = new java.util.LinkedHashMap<>();
        int templateCount = template.size();
        List<String> palette = colors.effectivePalette();
        try {
            for (int i = 0; i < data.values().size(); i++) {
                String group = template.get(Math.min(i, templateCount - 1)).group();
                if (!ChartXml.POINT_COLOR_GROUPS.contains(group) || group.startsWith("bar")) {
                    String name = data.namesFromData() || i >= templateCount ? data.names().get(i)
                            : template.get(i).name();
                    var color = colors.lookup(name, binding.seriesColors(), colors.series());
                    if (color.isEmpty() && i >= templateCount && !palette.isEmpty()) {
                        color = java.util.Optional.of(palette.get(i % palette.size()));
                    }
                    final int index = i;
                    color.ifPresent(c -> series.put(index, c));
                }
            }
            if (data.values().size() == 1 && ChartXml.POINT_COLOR_GROUPS.contains(template.getFirst().group())) {
                for (int c = 0; c < categories.size(); c++) {
                    final int index = c;
                    colors.lookup(categories.get(c), binding.categoryColors(), colors.categories())
                            .ifPresent(color -> points.put(index, color));
                }
            }
        } catch (IllegalArgumentException e) {
            throw new BindingException(e.getMessage() + where, e);
        }
        return new Colors(series, points);
    }

    private static void applyColors(List<Planned> planned, Colors colors, BindingReport report, String where) {
        colors.series().forEach((i, color) -> ChartXml.setSeriesColor(planned.get(i).series(), color));
        if (!planned.isEmpty()) {
            colors.points().forEach((point, color) -> ChartXml.setPointColor(planned.getFirst().series(), point,
                    color));
        }
        if (!colors.series().isEmpty() || !colors.points().isEmpty()) {
            report.info(tr("CI-Farben: %d Reihe(n), %d Datenpunkt(e)", colors.series().size(),
                    colors.points().size()) + where);
        }
    }

    /** Eingebettete Arbeitsmappe eines Charts (PowerPoint, Word); {@code null}, wenn sie nicht lesbar ist. */
    public static XSSFWorkbook workbook(XDDFChart chart, BindingReport report, String where) {
        try {
            embedExternalWorkbook(chart, report, where);
            return chart.getWorkbook();
        } catch (Exception e) {
            report.warn(tr("Eingebettete Arbeitsmappe nicht lesbar (%s); nur die Chartdaten wurden aktualisiert",
                    e.getMessage()) + where);
            return null;
        }
    }

    /**
     * Charts, deren Daten mit einer externen Arbeitsmappe verknüpft sind (z. B. auf SharePoint), erhalten stattdessen
     * eine eingebettete Arbeitsmappe mit den neuen Daten. Sonst würde PowerPoint beim Bearbeiten oder Aktualisieren
     * die alten Werte aus der externen Datei holen. Die neue Arbeitsmappe bekommt einen eindeutigen Namen (POI würde
     * sonst für mehrere solche Charts denselben Teil anlegen).
     */
    static void embedExternalWorkbook(XDDFChart chart, BindingReport report, String where) throws Exception {
        var space = chart.getCTChartSpace();
        if (!space.isSetExternalData()) {
            return;
        }
        String id = space.getExternalData().getId();
        var part = chart.getPackagePart();
        var rel = id == null ? null : part.getRelationship(id);
        if (rel == null || rel.getTargetMode() != org.apache.poi.openxml4j.opc.TargetMode.EXTERNAL) {
            return;
        }
        space.unsetExternalData();
        part.removeRelationship(id);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\.xml$")
                .matcher(part.getPartName().getName());
        int index = 1000 + (m.find() ? Integer.parseInt(m.group(1)) : 0);
        var pkg = part.getPackage();
        while (pkg.containPart(org.apache.poi.openxml4j.opc.PackagingURIHelper.createPartName(
                "/ppt/embeddings/Microsoft_Excel_Worksheet" + index + ".xlsx"))) {
            index++;
        }
        chart.setChartIndex(index);
        report.info(tr("Verknüpfung zur externen Arbeitsmappe %s durch eingebettete Daten ersetzt",
                rel.getTargetURI()) + where);
    }

    /**
     * Ermittelt die Zellen der Reihe aus den Bezügen der Vorlage. Ohne Bezüge gilt der Standardaufbau
     * von PowerPoint: Kategorien in Spalte A, Reihe i in Spalte i+2, Daten ab Zeile 2.
     */
    private static Layout layout(ChartXml.Series s, int index, XSSFWorkbook workbook) {
        String sheet = workbook != null && workbook.getNumberOfSheets() > 0 ? workbook.getSheetName(0) : "Sheet1";
        int catCol = 0;
        int valCol = index + 1;
        int firstRow = 1;
        int oldLast = firstRow;
        AreaReference val = parse(s.valFormula());
        if (val != null) {
            sheet = val.getFirstCell().getSheetName() != null ? val.getFirstCell().getSheetName() : sheet;
            valCol = val.getFirstCell().getCol();
            firstRow = val.getFirstCell().getRow();
            oldLast = val.getLastCell().getRow();
        }
        AreaReference cat = parse(s.catFormula());
        if (cat != null) {
            catCol = cat.getFirstCell().getCol();
            oldLast = Math.max(oldLast, cat.getLastCell().getRow());
        }
        String titleCell = s.titleFormula() != null ? s.titleFormula()
                : new CellReference(sheet, firstRow - 1 < 0 ? 0 : firstRow - 1, valCol, true, true).formatAsString();
        return new Layout(sheet, catCol, valCol, firstRow, oldLast, titleCell);
    }

    private static AreaReference parse(String formula) {
        if (formula == null || formula.isBlank()) {
            return null;
        }
        try {
            return ChartXml.parse(formula);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static XSSFSheet sheet(XSSFWorkbook workbook, String name) {
        XSSFSheet sheet = workbook.getSheet(name);
        return sheet != null ? sheet : workbook.createSheet(name);
    }

    private static void writeTexts(XSSFSheet sheet, int col, int firstRow, List<String> values, int oldLastRow) {
        for (int i = 0; i < values.size(); i++) {
            cell(sheet, firstRow + i, col, firstRow).setCellValue(values.get(i));
        }
        clearBelow(sheet, col, firstRow + values.size(), oldLastRow);
    }

    private static void writeNumbers(XSSFSheet sheet, int col, int firstRow, List<Double> values, int oldLastRow) {
        for (int i = 0; i < values.size(); i++) {
            Cell cell = cell(sheet, firstRow + i, col, firstRow);
            if (values.get(i) == null) {
                cell.setBlank();
            } else {
                cell.setCellValue(values.get(i));
            }
        }
        clearBelow(sheet, col, firstRow + values.size(), oldLastRow);
    }

    private static void writeTitle(XSSFSheet sheet, String titleCell, String name) {
        if (name == null || name.isEmpty()) {
            return;
        }
        var ref = new CellReference(titleCell);
        if (ref.getSheetName() == null || ref.getSheetName().equals(sheet.getSheetName())) {
            Cell cell = cell(sheet, ref.getRow(), ref.getCol(), ref.getRow());
            if (cell.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING
                    || !name.equals(cell.getStringCellValue())) {
                cell.setCellValue(name);
            }
        }
    }

    /** Zelle holen oder anlegen; neue Zellen übernehmen das Format der ersten Datenzeile. */
    private static Cell cell(XSSFSheet sheet, int row, int col, int styleRow) {
        Row r = sheet.getRow(row) != null ? sheet.getRow(row) : sheet.createRow(row);
        Cell c = r.getCell(col);
        if (c == null) {
            c = r.createCell(col);
            Row template = sheet.getRow(styleRow);
            if (template != null && template.getCell(col) != null && row != styleRow) {
                c.setCellStyle(template.getCell(col).getCellStyle());
            }
        }
        return c;
    }

    private static void clearBelow(XSSFSheet sheet, int col, int fromRow, int toRow) {
        for (int r = fromRow; r <= toRow; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getCell(col) != null) {
                row.removeCell(row.getCell(col));
            }
        }
    }

    /** Excel-Tabellen (ListObjects), die die Daten umfassen, auf die neue Zeilenzahl bringen. */
    private static void resizeTables(XSSFSheet sheet, Layout l, int lastRow) {
        for (XSSFTable table : sheet.getTables()) {
            var start = table.getStartCellReference();
            var end = table.getEndCellReference();
            boolean covers = start.getCol() <= Math.min(l.catCol(), l.valCol())
                    && end.getCol() >= Math.max(l.catCol(), l.valCol())
                    && start.getRow() <= l.firstRow() && end.getRow() >= l.firstRow() - 1;
            if (covers && end.getRow() != lastRow) {
                table.setArea(new AreaReference(start,
                        new CellReference(lastRow, end.getCol()), org.apache.poi.ss.SpreadsheetVersion.EXCEL2007));
            }
        }
    }
}
